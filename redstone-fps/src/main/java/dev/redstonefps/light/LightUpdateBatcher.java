package dev.redstonefps.light;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.CameraView;
import dev.redstonefps.core.CoalescingThrottler;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.RedstoneStateChanges;
import dev.redstonefps.core.Stats;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * Feature #2: light update batching for rapidly toggling light sources (redstone lamps, redstone
 * torches, copper bulbs, ...).
 *
 * <h2>Where client light comes from</h2>
 * When a block's light properties change, {@code LevelChunk.setBlockState} calls
 * {@code lightEngine.checkBlock(pos)}. Once per light pass, {@code ClientLevel.update()} runs
 * {@code lightEngine.runLightUpdates()}, which propagates light up to 15 blocks in every direction.
 * Every section whose light changed then gets a mesh rebuild ({@code ClientChunkCache.onLightUpdate}).
 * A lamp wall on a fast clock repeats all of that for every toggle.
 *
 * <h2>What we do</h2>
 * Only for the client level, and only when the block stays the same and just a signal property
 * changes ({@code lit}, {@code powered}, ..., see {@link RedstoneStateChanges}):
 * <ul>
 *   <li>The light check for that position goes through a {@link CoalescingThrottler} keyed by block
 *       position: the first toggle is computed immediately, further toggles within {@code delayMs}
 *       are merged into a single check at the end of the window.</li>
 *   <li>Deferred checks are released right before the next light pass, in view and nearest first,
 *       capped per pass.</li>
 * </ul>
 * {@code checkBlock} reads the <em>current</em> block state when the light pass runs, so the result
 * is always the correct final lighting; a lamp that went on and off inside the window costs one
 * check instead of two. Placing/breaking blocks, opacity changes etc. are never deferred.
 *
 * <p>The server's own lighting (and the light data it sends) is untouched: the hook checks for
 * {@link ClientLevel}, so the integrated server in singleplayer runs vanilla code.
 */
public final class LightUpdateBatcher {
    private static final CoalescingThrottler THROTTLER = new CoalescingThrottler();
    private static final BlockPrioritizer PRIORITIZER = new BlockPrioritizer();
    /** Level the pending positions belong to; a different level means we switched worlds. */
    private static ClientLevel pendingLevel;

    private LightUpdateBatcher() {
    }

    /**
     * Called instead of {@code lightEngine.checkBlock(pos)} from {@code LevelChunk.setBlockState}
     * of a client level.
     *
     * @return true if the caller should run the vanilla check now
     */
    public static boolean onLightCheck(ClientLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        boolean signalOnly = RedstoneStateChanges.isSignalOnlyChange(oldState, newState);
        if (signalOnly) Stats.inc(Stats.Counter.LIGHT_SOURCE_TOGGLES); // counted even when off, for A/B
        if (!Feature.LIGHT_BATCH.active() || !signalOnly) {
            if (THROTTLER.pendingCount() > 0) {
                // This check runs now and covers any pending check for the same position.
                THROTTLER.onUnthrottled(pos.asLong(), System.nanoTime());
            }
            return true;
        }
        if (pendingLevel != level) {
            THROTTLER.clear();
            pendingLevel = level;
        }
        long interval = RfConfig.get().light.delayMs * 1_000_000L;
        switch (THROTTLER.onEvent(pos.asLong(), System.nanoTime(), interval)) {
            case REBUILD_NOW -> {
                Stats.inc(Stats.Counter.LIGHT_CHECK_IMMEDIATE);
                return true;
            }
            case DEFERRED -> {
                Stats.inc(Stats.Counter.LIGHT_CHECK_BATCHED);
                return false;
            }
            default -> { // ALREADY_DIRTY: already queued for the coming light pass
                Stats.inc(Stats.Counter.LIGHT_CHECK_BATCHED);
                return false;
            }
        }
    }

    /** Head of {@code ClientLevel.update()}: release due checks so this light pass computes them. */
    public static void beforeLightPass(ClientLevel level) {
        if (THROTTLER.pendingCount() == 0) return;
        if (pendingLevel != level) { // world changed: old positions are meaningless
            THROTTLER.clear();
            pendingLevel = level;
            return;
        }
        LevelLightEngine engine = level.getChunkSource().getLightEngine();
        if (!Feature.LIGHT_BATCH.active()) {
            THROTTLER.flushAll(key -> release(level, engine, key)); // switched off: settle now
            return;
        }
        RfConfig.Light cfg = RfConfig.get().light;
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        PRIORITIZER.view.update(camera, 16.0);
        THROTTLER.flush(System.nanoTime(), cfg.delayMs * 1_000_000L, cfg.offscreenMultiplier, cfg.maxChecksPerPass,
                PRIORITIZER, key -> release(level, engine, key));
    }

    /** Tail of {@code ClientLevel.update()}: checks queued from now on belong to the next pass. */
    public static void afterLightPass() {
        RfConfig.Light cfg = RfConfig.get().light;
        THROTTLER.beginFrame(System.nanoTime(), cfg.delayMs * 1_000_000L * cfg.offscreenMultiplier);
    }

    public static int pendingCount() {
        return THROTTLER.pendingCount();
    }

    private static void release(ClientLevel level, LevelLightEngine engine, long key) {
        BlockPos pos = BlockPos.of(key);
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return; // chunk unloaded meanwhile
        engine.checkBlock(pos);
        Stats.inc(Stats.Counter.LIGHT_CHECK_RELEASED);
    }

    /** Scores block positions by camera distance and visibility. */
    private static final class BlockPrioritizer implements CoalescingThrottler.Prioritizer {
        final CameraView view = new CameraView();

        @Override
        public double distanceSq(long key) {
            return view.distanceSq(BlockPos.getX(key) + 0.5, BlockPos.getY(key) + 0.5, BlockPos.getZ(key) + 0.5);
        }

        @Override
        public boolean inView(long key) {
            // A light source affects up to 15 blocks around it; test that whole area.
            int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
            return view.inView(x - 15, y - 15, z - 15, x + 16, y + 16, z + 16);
        }
    }
}
