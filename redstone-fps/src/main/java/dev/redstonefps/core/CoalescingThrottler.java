package dev.redstonefps.core;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import java.util.function.LongConsumer;

/**
 * Per-key "leading edge + coalesced trailing edge" rate limiter, shared by several features:
 * <ul>
 *   <li>#1: keys are chunk sections ({@code SectionPos.asLong}), the work is a mesh rebuild.</li>
 *   <li>#2: keys are block positions ({@code BlockPos.asLong}), the work is a light check.</li>
 * </ul>
 * The words below say "section" and "rebuild" for #1, but nothing here depends on that.
 *
 * <p>This class is pure logic (no Minecraft types) so it can be unit tested with a fake clock.
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li><b>Leading edge is free.</b> If a key has not done its work within the interval, it does
 *       it immediately. Slow clocks see zero added latency.</li>
 *   <li><b>Coalesce inside the window.</b> Further events within the interval only set a
 *       "pending" bit. Ten events become one piece of work.</li>
 *   <li><b>Trailing edge is guaranteed.</b> A pending key is always released once its interval
 *       has elapsed. The work (mesh build, light check) reads the <em>current</em> world state
 *       when it runs, so the final state is always shown and nothing stays wrong.</li>
 *   <li><b>Same batch is free.</b> The work is queued and executed later in one batch (meshes once
 *       per frame, light checks once per light pass). A key already queued in the current batch
 *       needs nothing for further events. {@link #beginFrame} marks the start of a batch.</li>
 *   <li><b>Priority.</b> On flush, due keys that are in view come first, then nearest first.
 *       Off-screen keys use a longer interval (multiplier). The number released per flush is
 *       capped so a burst cannot cause a hitch; leftovers are released on the following flushes.</li>
 * </ul>
 */
public final class CoalescingThrottler {

    /** Where a pending section is relative to the camera. Supplied by the caller each flush. */
    public interface Prioritizer {
        /** Squared distance (any unit) from the camera to the section. */
        double distanceSq(long sectionKey);

        /** Whether the section is (probably) on screen. */
        boolean inView(long sectionKey);
    }

    /** Result of {@link #onRedstoneChange}. */
    public enum Decision {
        /** Mark the section dirty now. */
        REBUILD_NOW,
        /** Already dirty this frame; the pending compile will pick the change up. Do nothing. */
        ALREADY_DIRTY,
        /** Deferred; {@link #flush} releases it later. */
        DEFERRED
    }

    /** Time the section was last marked dirty (by us or by a vanilla path we observed). */
    private final Long2LongOpenHashMap lastRebuild = new Long2LongOpenHashMap();
    /** Sections with a change that has not been rebuilt yet. Insertion ordered for fairness. */
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();

    // Scratch buffers reused across flushes to avoid allocation every frame.
    private final LongArrayList dueKeys = new LongArrayList();
    private double[] dueScores = new double[64];

    private long lastSweepNanos;
    /** Start of the current frame; Long.MAX_VALUE until the first {@link #beginFrame}. */
    private long frameStartNanos = Long.MAX_VALUE;

    public CoalescingThrottler() {
        lastRebuild.defaultReturnValue(Long.MIN_VALUE);
    }

    /**
     * Call at the start of every frame, before releasing sections. Also prunes old timestamps.
     *
     * @param maxIntervalNanos the longest interval in use (for the pruning horizon)
     */
    public void beginFrame(long nowNanos, long maxIntervalNanos) {
        frameStartNanos = nowNanos;
        sweep(nowNanos, maxIntervalNanos);
    }

    /** Record a throttleable event for a key and decide what the caller should do. */
    public Decision onEvent(long section, long nowNanos, long intervalNanos) {
        if (pending.contains(section)) {
            return Decision.DEFERRED; // already scheduled; this change is merged into that rebuild
        }
        long last = lastRebuild.get(section);
        if (last != Long.MIN_VALUE && last >= frameStartNanos) {
            return Decision.ALREADY_DIRTY;
        }
        if (last == Long.MIN_VALUE || nowNanos - last >= intervalNanos) {
            lastRebuild.put(section, nowNanos);
            return Decision.REBUILD_NOW;
        }
        pending.add(section);
        return Decision.DEFERRED;
    }

    /**
     * The same work is happening right away through an unthrottled path (e.g. a block placed in
     * the section). That work already includes any pending state, so the pending entry is
     * dropped, and the key counts as done now.
     */
    public void onUnthrottled(long section, long nowNanos) {
        pending.remove(section);
        lastRebuild.put(section, nowNanos);
    }

    /**
     * Release due pending sections.
     *
     * @param intervalNanos       base interval
     * @param offscreenMultiplier off-screen sections wait {@code interval * multiplier}
     * @param budget              max sections released by this call
     * @param sink                receives each released section key
     * @return number of sections released
     */
    public int flush(long nowNanos, long intervalNanos, int offscreenMultiplier, int budget,
                     Prioritizer prioritizer, LongConsumer sink) {
        if (pending.isEmpty()) return 0;

        // 1. Collect due sections with a priority score (lower = more urgent).
        dueKeys.clear();
        int n = 0;
        for (LongIterator it = pending.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            boolean visible = prioritizer.inView(key);
            long wait = visible ? intervalNanos : intervalNanos * Math.max(1, offscreenMultiplier);
            if (nowNanos - lastRebuild.get(key) < wait) continue;
            if (n == dueScores.length) dueScores = java.util.Arrays.copyOf(dueScores, n * 2);
            // In-view sections sort before every off-screen one; within a group, nearest first.
            dueScores[n++] = (visible ? 0.0 : 1.0e18) + prioritizer.distanceSq(key);
            dueKeys.add(key);
        }
        if (n == 0) return 0;

        // 2. Release the best `budget` of them.
        int released = Math.min(budget, n);
        if (released < n) {
            sortByScore(n);
        }
        for (int i = 0; i < released; i++) {
            long key = dueKeys.getLong(i);
            pending.remove(key);
            lastRebuild.put(key, nowNanos);
            sink.accept(key);
        }
        return released;
    }

    /** Release everything immediately (feature turned off, mod toggled, level unloading). */
    public int flushAll(LongConsumer sink) {
        int n = pending.size();
        for (LongIterator it = pending.iterator(); it.hasNext(); ) {
            sink.accept(it.nextLong());
        }
        pending.clear();
        return n;
    }

    public void clear() {
        pending.clear();
        lastRebuild.clear();
    }

    public int pendingCount() {
        return pending.size();
    }

    public boolean isPending(long section) {
        return pending.contains(section);
    }

    /**
     * Forget timestamps of sections that are long idle, so memory stays bounded while you fly
     * around. Runs at most once per second.
     */
    private void sweep(long nowNanos, long maxIntervalNanos) {
        if (nowNanos - lastSweepNanos < 1_000_000_000L) return;
        lastSweepNanos = nowNanos;
        long horizon = Math.max(maxIntervalNanos * 2, 5_000_000_000L);
        for (var it = lastRebuild.long2LongEntrySet().fastIterator(); it.hasNext(); ) {
            Long2LongMap.Entry e = it.next();
            if (nowNanos - e.getLongValue() > horizon && !pending.contains(e.getLongKey())) {
                it.remove();
            }
        }
    }

    /** Sort the first n entries of dueKeys/dueScores together, by ascending score. */
    private void sortByScore(int n) {
        it.unimi.dsi.fastutil.Arrays.quickSort(0, n,
                (a, b) -> Double.compare(dueScores[a], dueScores[b]),
                (a, b) -> {
                    double s = dueScores[a];
                    dueScores[a] = dueScores[b];
                    dueScores[b] = s;
                    long k = dueKeys.getLong(a);
                    dueKeys.set(a, dueKeys.getLong(b));
                    dueKeys.set(b, k);
                });
    }
}
