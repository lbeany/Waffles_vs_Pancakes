package dev.redstonefps.chunk;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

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
 *   <li>Signal-only change: each affected section goes through {@link SectionRebuildThrottler}.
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
    /** About cos(70°): sections within ~70° of the look direction count as "in view" if no frustum is available. */
    private static final double VIEW_CONE_COS = 0.34;

    private static final SectionRebuildThrottler THROTTLER = new SectionRebuildThrottler();
    private static final CameraPrioritizer PRIORITIZER = new CameraPrioritizer();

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
                        if (active) THROTTLER.onUnthrottledRebuild(key, now);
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
                    switch (THROTTLER.onRedstoneChange(SectionPos.asLong(x, y, z), now, interval)) {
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

    /** Called once per frame before the level is extracted for rendering. */
    public static void onFrame(LevelExtractor extractor, Camera camera) {
        RfConfig.Chunk cfg = RfConfig.get().chunk;
        long now = System.nanoTime();
        THROTTLER.beginFrame(now, intervalNanos() * cfg.offscreenMultiplier);
        if (THROTTLER.pendingCount() == 0) return;
        if (!Feature.CHUNK_THROTTLE.active()) {
            // Feature or mod switched off: show the true state right away.
            THROTTLER.flushAll(key -> markDirty(extractor, key));
            return;
        }
        PRIORITIZER.update(camera, cfg.nearRadiusSections);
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
    private static final class CameraPrioritizer implements SectionRebuildThrottler.Prioritizer {
        private double camX, camY, camZ;
        private double fwdX, fwdY, fwdZ;
        private double nearDistSq;
        private Frustum frustum;

        void update(Camera camera, int nearRadiusSections) {
            Vec3 p = camera.position();
            camX = p.x;
            camY = p.y;
            camZ = p.z;
            Vector3fc f = camera.forwardVector();
            fwdX = f.x();
            fwdY = f.y();
            fwdZ = f.z();
            double near = (nearRadiusSections + 0.5) * 16.0;
            nearDistSq = near * near;
            try {
                frustum = camera.getCullFrustum();
            } catch (Throwable t) {
                frustum = null; // fall back to the view cone below
            }
        }

        @Override
        public double distanceSq(long key) {
            double dx = SectionPos.x(key) * 16 + 8 - camX;
            double dy = SectionPos.y(key) * 16 + 8 - camY;
            double dz = SectionPos.z(key) * 16 + 8 - camZ;
            return dx * dx + dy * dy + dz * dz;
        }

        @Override
        public boolean inView(long key) {
            if (distanceSq(key) <= nearDistSq) return true;
            int x = SectionPos.x(key) * 16, y = SectionPos.y(key) * 16, z = SectionPos.z(key) * 16;
            if (frustum != null) {
                try {
                    return frustum.isVisible(new AABB(x, y, z, x + 16, y + 16, z + 16));
                } catch (Throwable ignored) {
                    frustum = null;
                }
            }
            double dx = x + 8 - camX, dy = y + 8 - camY, dz = z + 8 - camZ;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            return (dx * fwdX + dy * fwdY + dz * fwdZ) / len >= VIEW_CONE_COS;
        }
    }
}
