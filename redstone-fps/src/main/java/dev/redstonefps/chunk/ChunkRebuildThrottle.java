package dev.redstonefps.chunk;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import dev.redstonefps.core.CameraView;
import dev.redstonefps.core.CoalescingThrottler;
import dev.redstonefps.core.RedstoneStateChanges;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Feature #1: chunk section rebuild throttling for fast redstone clocks.
 *
 * <h2>Where it hooks</h2>
 * In 26.3 every client block change marks the 3x3x3 block neighbourhood's sections dirty through
 * <em>two</em> calls in {@code ClientLevel}:
 * {@code sendBlockUpdated -> LevelExtractor.blockChanged(pos, flags)} and
 * {@code setBlocksDirty -> LevelExtractor.setBlockDirty(pos, old, new)}. We wrap both forwarding
 * calls (see {@code mixin.chunk.ClientLevelMixin}):
 * <ul>
 *   <li>Not a signal-only change, or flagged "important" (player-caused, bit 8): vanilla, untouched.</li>
 *   <li>Signal-only change: each affected section goes through {@link CoalescingThrottler}.
 *       Sections whose interval has elapsed are marked dirty immediately; the others are deferred.</li>
 * </ul>
 * Once per frame ({@code mixin.chunk.LevelExtractorMixin}, head of {@code LevelExtractor.extract})
 * due sections are released via the public {@code LevelExtractor.setSectionDirty(x, y, z)}.
 *
 * <h2>Sodium</h2>
 * Sodium overwrites {@code LevelExtractor.setSectionDirty(int,int,int,boolean)} and
 * {@code setBlockDirty}, but not {@code ClientLevel.sendBlockUpdated} or the public 3-int
 * {@code setSectionDirty}. Our hook sits upstream of Sodium, and our deferred rebuilds go through
 * the public method, which Sodium routes into its own renderer. So the same code works with and
 * without Sodium (and Iris, which renders through Sodium).
 *
 * <p>All methods run on the client render thread.
 */
public final class ChunkRebuildThrottle {
    /** Minecraft's Block.UPDATE_IMMEDIATE: the change should be shown in the same frame (player action). */
    public static final int FLAG_IMMEDIATE = 8;
    private static final CoalescingThrottler THROTTLER = new CoalescingThrottler();
    private static final SectionPrioritizer PRIORITIZER = new SectionPrioritizer();

    private ChunkRebuildThrottle() {
    }

    /**
     * Called instead of {@code levelExtractor.blockChanged(pos, flags)} or
     * {@code levelExtractor.setBlockDirty(pos, old, new)}.
     *
     * @param immediate the change asked to be shown in the same frame (flag bit 8: a local player action)
     * @return true if the caller should still run the vanilla call (nothing was throttled)
     */
    public static boolean onBlockChanged(LevelExtractor extractor, BlockPos pos, BlockState oldState,
                                         BlockState newState, boolean immediate) {
        boolean throttleable = !immediate
                && Feature.CHUNK_THROTTLE.active()
                && RedstoneStateChanges.isSignalOnlyChange(oldState, newState);

        // Same neighbourhood vanilla uses: the block ±1 in every axis, mapped to sections.
        int minX = SectionPos.blockToSectionCoord(pos.getX() - 1), maxX = SectionPos.blockToSectionCoord(pos.getX() + 1);
        int minY = SectionPos.blockToSectionCoord(pos.getY() - 1), maxY = SectionPos.blockToSectionCoord(pos.getY() + 1);
        int minZ = SectionPos.blockToSectionCoord(pos.getZ() - 1), maxZ = SectionPos.blockToSectionCoord(pos.getZ() + 1);
        long now = System.nanoTime();

        if (!throttleable) {
            // Vanilla marks these sections dirty now; that rebuild includes any pending redstone state.
            boolean active = Feature.CHUNK_THROTTLE.active();
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        long key = SectionPos.asLong(x, y, z);
                        if (active) THROTTLER.onUnthrottled(key, now);
                        // For the F3 count; needed because Sodium's overwrite bypasses our stats hook.
                        Stats.sectionTouched(key);
                    }
                }
            }
            return true;
        }

        long interval = intervalNanos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    switch (THROTTLER.onEvent(SectionPos.asLong(x, y, z), now, interval)) {
                        case REBUILD_NOW -> {
                            extractor.setSectionDirty(x, y, z);
                            Stats.inc(Stats.Counter.REDSTONE_REBUILD_IMMEDIATE);
                        }
                        case DEFERRED -> Stats.inc(Stats.Counter.REDSTONE_REBUILD_THROTTLED);
                        case ALREADY_DIRTY -> { /* free: compiled once this frame anyway */ }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Feature #2 part 2: a section's light data changed ({@code ClientChunkCache.onLightUpdate}),
     * which normally marks it dirty at once. Light changes from batched light sources are rate
     * limited with the same per-section limiter (and interval) as redstone rebuilds.
     *
     * @return true if the caller should mark the section dirty now (vanilla)
     */
    public static boolean onLightSectionChanged(int x, int y, int z) {
        Stats.inc(Stats.Counter.LIGHT_SECTION_CHANGED);
        long key = SectionPos.asLong(x, y, z);
        Stats.sectionTouched(key);
        if (!lightRebuildsActive()) return true;
        switch (THROTTLER.onEvent(key, System.nanoTime(), intervalNanos())) {
            case REBUILD_NOW -> {
                return true;
            }
            case DEFERRED -> Stats.inc(Stats.Counter.LIGHT_REBUILD_THROTTLED);
            case ALREADY_DIRTY -> { /* compiled this frame anyway */ }
        }
        return false;
    }

    /**
     * Light rebuild throttling needs #1's per-frame flush hook, so it is only used while #1's
     * mixins are healthy (even if #1 itself is switched off in the config).
     */
    private static boolean lightRebuildsActive() {
        return Feature.LIGHT_BATCH.active() && RfConfig.get().light.throttleLightRebuilds
                && Feature.CHUNK_THROTTLE.healthy();
    }

    /** Called once per frame before the level is extracted for rendering. */
    public static void onFrame(LevelExtractor extractor, Camera camera) {
        RfConfig.Chunk cfg = RfConfig.get().chunk;
        long now = System.nanoTime();
        THROTTLER.beginFrame(now, intervalNanos() * cfg.offscreenMultiplier);
        if (THROTTLER.pendingCount() == 0) return;
        if (!Feature.CHUNK_THROTTLE.active() && !lightRebuildsActive()) {
            // Feature or mod switched off: show the true state right away.
            THROTTLER.flushAll(key -> markDirty(extractor, key));
            return;
        }
        PRIORITIZER.view.update(camera, (cfg.nearRadiusSections + 0.5) * 16.0);
        THROTTLER.flush(now, intervalNanos(), cfg.offscreenMultiplier, cfg.maxFlushPerFrame,
                PRIORITIZER, key -> markDirty(extractor, key));
    }

    /** New level / disconnect: pending sections belong to the old level, just forget them. */
    public static void reset() {
        THROTTLER.clear();
    }

    public static int pendingCount() {
        return THROTTLER.pendingCount();
    }

    private static void markDirty(LevelExtractor extractor, long key) {
        extractor.setSectionDirty(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
        Stats.inc(Stats.Counter.REDSTONE_REBUILD_FLUSHED);
    }

    private static long intervalNanos() {
        return RfConfig.get().chunk.minIntervalMs * 1_000_000L;
    }

    /** Scores sections by camera distance and visibility. Re-used every frame (no allocation). */
    private static final class SectionPrioritizer implements CoalescingThrottler.Prioritizer {
        final CameraView view = new CameraView();

        @Override
        public double distanceSq(long key) {
            return view.distanceSq(SectionPos.x(key) * 16 + 8, SectionPos.y(key) * 16 + 8, SectionPos.z(key) * 16 + 8);
        }

        @Override
        public boolean inView(long key) {
            int x = SectionPos.x(key) * 16, y = SectionPos.y(key) * 16, z = SectionPos.z(key) * 16;
            return view.inView(x, y, z, x + 16, y + 16, z + 16);
        }
    }
}
