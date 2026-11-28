package dev.redstonefps.core;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * Counters for the F3 overlay, reported as "per second".
 *
 * <p>All increments happen on the client (render) thread, so plain longs are enough. Every
 * second {@link #roll(long)} copies the running counters into the {@code last*} snapshot that the
 * overlay displays and resets them.
 */
public final class Stats {
    public enum Counter {
        /** Every section-dirty mark through LevelExtractor (vanilla, light, ours). Repeats included. */
        SECTION_DIRTY_TOTAL,
        /**
         * Distinct sections marked dirty per frame, summed. The renderer compiles a dirty section
         * once no matter how often it was marked, so this is close to the real mesh rebuild count.
         */
        SECTION_REBUILDS,
        /** Section rebuilds we let through immediately for a redstone change (interval already elapsed). */
        REDSTONE_REBUILD_IMMEDIATE,
        /** Redstone-driven section updates we held back and merged into a later rebuild. */
        REDSTONE_REBUILD_THROTTLED,
        /** Deferred rebuilds we released later (the coalesced result of the throttled ones). */
        REDSTONE_REBUILD_FLUSHED,
        /** Light sources toggled by a signal change (each costs one light check in vanilla). Always counted. */
        LIGHT_SOURCE_TOGGLES,
        /** Light checks run immediately (source had not toggled within the delay). */
        LIGHT_CHECK_IMMEDIATE,
        /** Light source toggles merged into a later check instead of being computed. */
        LIGHT_CHECK_BATCHED,
        /** Deferred light checks released (the merged result of the batched toggles). */
        LIGHT_CHECK_RELEASED,
        /** Sections whose light data changed (each normally causes a mesh rebuild). */
        LIGHT_SECTION_CHANGED,
        /** Light-driven section rebuilds held back and merged into a later rebuild. */
        LIGHT_REBUILD_THROTTLED,
        /** Moving block draws (one per moving block per frame). */
        MOVING_RENDERED,
        /** Moving block draws skipped because they were beyond the cull distance. */
        MOVING_CULLED_DISTANCE,
        /** Moving block draws dropped by the per-frame cap (the farthest ones). */
        MOVING_CULLED_LIMIT,
        /** Moving block draws snapped to their final position (no animation). */
        MOVING_SNAPPED,
        /** Toggle sounds (doors, trapdoors, note blocks, pistons, ...) requested. Always counted. */
        TOGGLE_SOUNDS,
        /** Toggle sounds muted because the same block toggled faster than the interval. */
        TOGGLE_SOUNDS_RATE_LIMITED,
        /** Toggle sounds muted because the per-tick cap was reached. */
        TOGGLE_SOUNDS_CAPPED,
        /** Particles from block/level events (toggles) that were spawned. */
        TOGGLE_PARTICLES_SHOWN,
        /** Particles from block/level events (toggles) that were suppressed. */
        TOGGLE_PARTICLES_SUPPRESSED,
        /** Item entity draws (stacks or groups) per frame, summed. */
        ITEMS_RENDERED,
        /** Item entities not drawn because "hide all item entities" is on. */
        ITEMS_HIDDEN,
        /** Item entities not drawn because they were beyond the render distance. */
        ITEMS_CULLED_DISTANCE,
        /** Item entities merged into a nearby identical stack (drawn once, with a count). */
        ITEMS_GROUPED,
        /** Item stacks/groups dropped by the per-frame cap (the farthest ones). */
        ITEMS_CULLED_LIMIT,
        /** Explosion particles spawned. Counted with the feature off too, for A/B. */
        EXPLOSION_PARTICLES_SHOWN,
        /** Explosion particles dropped by the per-tick cap. */
        EXPLOSION_PARTICLES_SUPPRESSED,
        /** Primed TNT draws (per frame, summed). */
        TNT_RENDERED,
        /** Primed TNT draws dropped by the cap (the farthest ones). */
        TNT_CULLED,
        /** Falling block draws (per frame, summed). */
        FALLING_RENDERED,
        /** Falling block draws dropped by the cap (the farthest ones). */
        FALLING_CULLED,
        /** Dust particles we did not spawn. */
        DUST_SUPPRESSED,
        /** Dust particles we let through. */
        DUST_SPAWNED
    }

    private static final Counter[] COUNTERS = Counter.values();
    private static final long[] running = new long[COUNTERS.length];
    private static final long[] lastSecond = new long[COUNTERS.length];
    private static long windowStartNanos = System.nanoTime();
    private static final LongOpenHashSet dirtyThisFrame = new LongOpenHashSet();

    private Stats() {
    }

    public static void inc(Counter c) {
        running[c.ordinal()]++;
    }

    public static void add(Counter c, long n) {
        running[c.ordinal()] += n;
    }

    /** A section was marked dirty (any source). */
    public static void sectionDirty(long sectionKey) {
        running[Counter.SECTION_DIRTY_TOTAL.ordinal()]++;
        dirtyThisFrame.add(sectionKey);
    }

    /**
     * A section will be rebuilt this frame, seen from a path where we cannot (or must not) count it
     * as a "dirty mark". Only affects the distinct-per-frame count, so double reporting is harmless.
     */
    public static void sectionTouched(long sectionKey) {
        dirtyThisFrame.add(sectionKey);
    }

    /** Frame boundary: count each section dirtied during the last frame once. */
    public static void endFrame() {
        running[Counter.SECTION_REBUILDS.ordinal()] += dirtyThisFrame.size();
        dirtyThisFrame.clear();
    }

    /** Value over the last full second. */
    public static long perSecond(Counter c) {
        return lastSecond[c.ordinal()];
    }

    /** Call once per frame; rolls the window when a second has passed. */
    public static void roll(long nowNanos) {
        long elapsed = nowNanos - windowStartNanos;
        if (elapsed < 1_000_000_000L) return;
        // Normalise to exactly one second in case a frame hitch made the window longer.
        double scale = 1_000_000_000.0 / elapsed;
        for (int i = 0; i < running.length; i++) {
            lastSecond[i] = Math.round(running[i] * scale);
            running[i] = 0;
        }
        windowStartNanos = nowNanos;
    }
}
