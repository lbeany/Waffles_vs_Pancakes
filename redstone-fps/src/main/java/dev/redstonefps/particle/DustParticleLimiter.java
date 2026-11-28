package dev.redstonefps.particle;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Feature #4: redstone dust particles.
 *
 * <p>Powered redstone dust spawns small red particles from {@code RedstoneWireBlock.animateTick},
 * which only runs on the client (random display ticks around the player). A large powered wire
 * field spawns thousands per second, each one a particle the engine must tick and render.
 *
 * <p>Three controls, applied in order:
 * <ol>
 *   <li>{@code disableCompletely}: skip {@code animateTick} entirely (cheapest).</li>
 *   <li>{@code spawnChancePercent}: keep each particle with this probability.</li>
 *   <li>{@code maxPerTick}: hard cap per client tick, so huge wire fields cannot flood the engine.</li>
 * </ol>
 * Purely cosmetic. The block's power level and behaviour are never touched.
 */
public final class DustParticleLimiter {
    private static int spawnedThisTick;

    private DustParticleLimiter() {
    }

    /** @return true if {@code animateTick} should be skipped altogether. */
    public static boolean skipAnimateTick() {
        return Feature.DUST_PARTICLES.active() && RfConfig.get().dust.disableCompletely;
    }

    /** @return true if this one dust particle may be spawned. */
    public static boolean allowParticle() {
        if (!Feature.DUST_PARTICLES.active()) return true;
        RfConfig.Dust cfg = RfConfig.get().dust;
        if (cfg.disableCompletely
                || (cfg.spawnChancePercent < 100 && ThreadLocalRandom.current().nextInt(100) >= cfg.spawnChancePercent)
                || (cfg.maxPerTick > 0 && spawnedThisTick >= cfg.maxPerTick)) {
            Stats.inc(Stats.Counter.DUST_SUPPRESSED);
            return false;
        }
        spawnedThisTick++;
        Stats.inc(Stats.Counter.DUST_SPAWNED);
        return true;
    }

    /** Called at the end of every client tick. */
    public static void onClientTick() {
        spawnedThisTick = 0;
    }
}
