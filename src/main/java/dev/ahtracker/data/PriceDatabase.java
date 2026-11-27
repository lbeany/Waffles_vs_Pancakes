package dev.ahtracker.data;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import dev.ahtracker.AhTrackerClient;
import dev.ahtracker.config.AhConfig;
import dev.ahtracker.parse.AhParser;

/**
 * Local price history, persisted to {@code .minecraft/config/ahtracker/prices.json}.
 * Only touched from the client thread; disk writes happen on a background thread from a snapshot.
 */
public final class PriceDatabase {
    public static final long HOUR = 3_600_000L;
    public static final long DAY = 24 * HOUR;
    public static final long WEEK = 7 * DAY;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final PriceDatabase INSTANCE = new PriceDatabase();

    private final Map<String, List<PriceEntry>> byKey = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** listing signature -> last time it was logged (for de-duplication). */
    private final Map<String, Long> recentlyLogged = new HashMap<>();
    private final Map<String, CachedStats> statsCache = new HashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AH Tracker IO");
        t.setDaemon(true);
        return t;
    });
    private boolean dirty;

    private record CachedStats(long computedAt, PriceStats day, PriceStats week) {}

    /** File layout: {"version":1,"entries":[...]} */
    private static final class FileData {
        int version = 1;
        List<PriceEntry> entries = new ArrayList<>();
    }

    public static PriceDatabase get() {
        return INSTANCE;
    }

    private static Path file() {
        return AhConfig.dir().resolve("prices.json");
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        Path f = file();
        if (!Files.exists(f)) return;
        try (Reader r = Files.newBufferedReader(f)) {
            FileData data = GSON.fromJson(r, FileData.class);
            if (data != null && data.entries != null) {
                for (PriceEntry e : data.entries) {
                    if (e != null && e.key() != null && e.price() > 0) addInternal(e);
                }
            }
            prune();
            AhTrackerClient.LOGGER.info("Loaded {} price entries for {} items", size(), byKey.size());
        } catch (Exception e) {
            AhTrackerClient.LOGGER.error("Could not read {}; starting with empty history", f, e);
        }
    }

    /** Called every few seconds from the tick loop; writes only if something changed. */
    public void saveIfDirty() {
        if (!dirty) return;
        dirty = false;
        prune();
        FileData snapshot = new FileData();
        byKey.values().forEach(snapshot.entries::addAll);
        snapshot.entries.sort(Comparator.comparingLong(PriceEntry::timestamp));
        io.execute(() -> write(snapshot));
    }

    public void shutdown() {
        saveIfDirty();
        io.shutdown();
        try {
            io.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void write(FileData data) {
        try {
            Files.createDirectories(AhConfig.dir());
            Path tmp = file().resolveSibling("prices.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp)) {
                GSON.toJson(data, w);
            }
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            AhTrackerClient.LOGGER.error("Could not save price history", e);
        }
    }

    // ------------------------------------------------------------------ recording

    /**
     * Record a listing seen on screen. Returns true if it was logged, false if it was a
     * duplicate of something seen within the de-dupe window.
     */
    public boolean record(AhParser.Listing l, long now) {
        String sig = l.key() + "|" + l.quantity() + "|" + l.price() + "|" + l.seller();
        long window = AhConfig.get().dedupeMinutes * 60_000L;
        Long last = recentlyLogged.get(sig);
        if (last != null && now - last < window) return false;
        recentlyLogged.put(sig, now);
        addInternal(new PriceEntry(l.key(), l.name(), l.quantity(), l.price(), l.seller(), now));
        dirty = true;
        return true;
    }

    private void addInternal(PriceEntry e) {
        byKey.computeIfAbsent(e.key(), k -> new ArrayList<>()).add(e);
        names.put(e.key(), e.name());
        statsCache.remove(e.key());
    }

    private void prune() {
        long cutoff = System.currentTimeMillis() - AhConfig.get().retentionDays * DAY;
        Iterator<Map.Entry<String, List<PriceEntry>>> it = byKey.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, List<PriceEntry>> en = it.next();
            en.getValue().removeIf(e -> e.timestamp() < cutoff);
            if (en.getValue().isEmpty()) {
                names.remove(en.getKey());
                it.remove();
            }
        }
        long dedupeCutoff = System.currentTimeMillis() - AhConfig.get().dedupeMinutes * 60_000L;
        recentlyLogged.values().removeIf(t -> t < dedupeCutoff);
        statsCache.clear();
    }

    public void clearAll() {
        byKey.clear();
        names.clear();
        recentlyLogged.clear();
        statsCache.clear();
        dirty = true;
    }

    // ------------------------------------------------------------------ queries

    public int size() {
        return byKey.values().stream().mapToInt(List::size).sum();
    }

    public PriceStats stats24h(String key) {
        return cached(key).day();
    }

    public PriceStats stats7d(String key) {
        return cached(key).week();
    }

    private CachedStats cached(String key) {
        long now = System.currentTimeMillis();
        CachedStats c = statsCache.get(key);
        if (c != null && now - c.computedAt() < 60_000L) return c;
        c = new CachedStats(now, PriceStats.of(since(key, now - DAY)), PriceStats.of(since(key, now - WEEK)));
        statsCache.put(key, c);
        return c;
    }

    public List<PriceEntry> since(String key, long fromMillis) {
        List<PriceEntry> all = byKey.get(key);
        if (all == null) return List.of();
        List<PriceEntry> out = new ArrayList<>();
        for (PriceEntry e : all) if (e.timestamp() >= fromMillis) out.add(e);
        return out;
    }

    /** Median unit price for each of the last {@code days} days (oldest first); NaN where no data. */
    public double[] dailyMedians(String key, int days) {
        long now = System.currentTimeMillis();
        double[] out = new double[days];
        for (int i = 0; i < days; i++) {
            long from = now - (long) (days - i) * DAY;
            long to = from + DAY;
            List<PriceEntry> bucket = new ArrayList<>();
            for (PriceEntry e : byKey.getOrDefault(key, List.of())) {
                if (e.timestamp() >= from && e.timestamp() < to) bucket.add(e);
            }
            out[i] = bucket.isEmpty() ? Double.NaN : PriceStats.of(bucket).median();
        }
        return out;
    }

    public String nameOf(String key) {
        return names.getOrDefault(key, key);
    }

    /** Item keys whose name or id contains {@code query}, most-seen first. */
    public List<String> search(String query, int limit) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        return byKey.keySet().stream()
                .filter(k -> q.isEmpty() || k.toLowerCase(Locale.ROOT).contains(q)
                        || nameOf(k).toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparingInt((String k) -> byKey.get(k).size()).reversed())
                .limit(limit)
                .toList();
    }
}
