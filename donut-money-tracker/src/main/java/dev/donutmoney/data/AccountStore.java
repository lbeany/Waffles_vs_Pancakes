package dev.donutmoney.data;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import dev.donutmoney.DonutMoneyClient;
import dev.donutmoney.config.ModConfig;

/**
 * History and goals of the Minecraft account that is currently logged in. Every account gets
 * its own folder: {@code config/donutmoney/accounts/<uuid>/history.json} and {@code goals.json}.
 * Only touched from the client thread; files are written on a background thread.
 */
public final class AccountStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "DonutMoneyTracker-IO");
        t.setDaemon(true);
        return t;
    });
    private static final AccountStore INSTANCE = new AccountStore();

    /** Stored in history.json. */
    public static class History {
        public String accountName;
        public List<Transaction> transactions = new ArrayList<>();
        public List<BalancePoint> balances = new ArrayList<>();
    }

    /** Stored in goals.json. */
    public static class Goals {
        public Goal active;
        public List<Goal> completed = new ArrayList<>();
    }

    private UUID account;
    private History history = new History();
    private Goals goals = new Goals();
    private boolean historyDirty;
    private boolean goalsDirty;
    /** Bumped on every change so screens can cache computed stats. */
    private int revision;

    public static AccountStore get() {
        return INSTANCE;
    }

    // ------------------------------------------------------------------ loading / saving

    /** Switches to the given account (no-op if it's already loaded). */
    public void ensureAccount(UUID uuid, String name) {
        if (uuid == null || uuid.equals(account)) return;
        saveNow();
        account = uuid;
        history = read(historyFile(), History.class, new History());
        goals = read(goalsFile(), Goals.class, new Goals());
        if (history.transactions == null) history.transactions = new ArrayList<>();
        if (history.balances == null) history.balances = new ArrayList<>();
        history.transactions.removeIf(t -> t == null || t.type == null);
        history.balances.removeIf(b -> b == null);
        history.transactions.sort((a, b) -> Long.compare(a.time, b.time));
        history.balances.sort((a, b) -> Long.compare(a.time, b.time));
        if (goals.completed == null) goals.completed = new ArrayList<>();
        if (name != null && !name.equals(history.accountName)) {
            history.accountName = name;
            historyDirty = true;
        }
        revision++;
        DonutMoneyClient.LOGGER.info("Loaded money history for {} ({} payments)", name, history.transactions.size());
    }

    public boolean hasAccount() {
        return account != null;
    }

    private Path accountDir() {
        return ModConfig.dir().resolve("accounts").resolve(account.toString());
    }

    private Path historyFile() {
        return accountDir().resolve("history.json");
    }

    private Path goalsFile() {
        return accountDir().resolve("goals.json");
    }

    private static <T> T read(Path f, Class<T> type, T fallback) {
        if (!Files.exists(f)) return fallback;
        try (Reader r = Files.newBufferedReader(f)) {
            T v = GSON.fromJson(r, type);
            return v != null ? v : fallback;
        } catch (Exception e) {
            DonutMoneyClient.LOGGER.error("Could not read {}; keeping a backup and starting fresh", f, e);
            try {
                Files.copy(f, f.resolveSibling(f.getFileName() + ".broken-" + System.currentTimeMillis()));
            } catch (Exception ignored) {
                // best effort
            }
            return fallback;
        }
    }

    /** Queues a background write of whatever changed. */
    public void saveIfDirty() {
        if (account == null) return;
        if (historyDirty) {
            String json = GSON.toJson(history);
            Path f = historyFile();
            IO.execute(() -> JsonFiles.writeAtomic(f, json));
            historyDirty = false;
        }
        if (goalsDirty) {
            String json = GSON.toJson(goals);
            Path f = goalsFile();
            IO.execute(() -> JsonFiles.writeAtomic(f, json));
            goalsDirty = false;
        }
    }

    /** Writes synchronously (used on disconnect / game exit). */
    public void saveNow() {
        if (account == null) return;
        if (historyDirty) JsonFiles.writeAtomic(historyFile(), GSON.toJson(history));
        if (goalsDirty) JsonFiles.writeAtomic(goalsFile(), GSON.toJson(goals));
        historyDirty = false;
        goalsDirty = false;
    }

    // ------------------------------------------------------------------ history

    public int revision() {
        return revision;
    }

    public List<Transaction> transactions() {
        return history.transactions;
    }

    public List<BalancePoint> balances() {
        return history.balances;
    }

    /** Last known balance, or null if none was ever seen. */
    public Double lastBalance() {
        List<BalancePoint> b = history.balances;
        return b.isEmpty() ? null : b.get(b.size() - 1).balance;
    }

    public void addTransaction(Transaction t) {
        history.transactions.add(t);
        if (t.balanceAfter != null) addBalance(new BalancePoint(t.time, t.balanceAfter, "payment"));
        historyDirty = true;
        revision++;
    }

    public void addBalance(BalancePoint p) {
        List<BalancePoint> b = history.balances;
        // Same value as the last point within a minute: just skip it to keep the file small.
        if (!b.isEmpty()) {
            BalancePoint last = b.get(b.size() - 1);
            if (last.balance == p.balance && p.time - last.time < 60_000L) return;
        }
        b.add(p);
        historyDirty = true;
        revision++;
    }

    public void clearHistory() {
        history.transactions.clear();
        history.balances.clear();
        historyDirty = true;
        revision++;
        saveIfDirty();
    }

    /** Writes the payment history to config/donutmoney/exports/ and returns the file. */
    public Path exportCsv() throws java.io.IOException {
        DateTimeFormatter iso = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        StringBuilder sb = new StringBuilder("timestamp,date,type,player,amount,balance_after\n");
        for (Transaction t : history.transactions) {
            String date = LocalDateTime.ofInstant(Instant.ofEpochMilli(t.time), ZoneId.systemDefault()).format(iso);
            sb.append(t.time).append(',')
                    .append(date).append(',')
                    .append(t.type).append(',')
                    .append(csv(t.player)).append(',')
                    .append(plain(t.amount)).append(',')
                    .append(t.balanceAfter == null ? "" : plain(t.balanceAfter)).append('\n');
        }
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
        String who = history.accountName == null ? account.toString() : history.accountName;
        Path out = ModConfig.dir().resolve("exports").resolve(who + "-" + stamp + ".csv");
        Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString());
        return out;
    }

    private static String plain(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }

    private static String csv(String s) {
        if (s == null) return "";
        // Neutralise spreadsheet formulas and quote when needed.
        String v = !s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
        return v.contains(",") || v.contains("\"") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    // ------------------------------------------------------------------ goals

    public Goal activeGoal() {
        return goals.active;
    }

    public List<Goal> completedGoals() {
        return goals.completed;
    }

    public void setGoal(Goal g) {
        goals.active = g;
        goalsDirty = true;
        revision++;
        saveIfDirty();
    }

    public void completeActiveGoal(long when) {
        Goal g = goals.active;
        if (g == null) return;
        g.completedAt = when;
        goals.completed.add(0, g);
        goals.active = null;
        goalsDirty = true;
        revision++;
        saveIfDirty();
    }

    public void goalsChanged() {
        goalsDirty = true;
        revision++;
    }

    public void clearCompletedGoals() {
        goals.completed.clear();
        goalsChanged();
        saveIfDirty();
    }
}
