package dev.redstonefps.tnt;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.FallingBlockRenderState;
import net.minecraft.client.renderer.entity.state.TntRenderState;

import java.util.Arrays;
import java.util.List;

/**
 * Feature #7: TNT and slime contraptions (TNT dupers, world eaters, sand/gravel/concrete machines).
 *
 * <ul>
 *   <li><b>Explosion particles:</b> every explosion spawns a blast particle, then debris particles
 *       over the next ticks ({@code ClientExplosionTracker}), and big explosions an emitter that
 *       spawns more puffs for several ticks. Together these share a per-tick budget,
 *       {@code maxExplosionParticlesPerTick}. Over budget, further explosion particles that tick are
 *       skipped. Other particles are never touched.</li>
 *   <li><b>Primed TNT / falling blocks:</b> after the frame's entities are extracted, primed TNT and
 *       falling block render states are each trimmed to the nearest {@code maxPrimedTnt} /
 *       {@code maxFallingBlocks}, before anything is drawn.</li>
 * </ul>
 * Rendering only: explosions, TNT fuses, falling blocks and their landing are untouched.
 */
public final class TntLimiter {
    private static int particlesThisTick;
    private static int lastTickParticles;

    private static int lastFrameTnt, lastFrameFalling;
    // Ordering diagnostics for the in-game test: {farthest kept, nearest dropped} per type.
    private static final double[] lastOrderTnt = {0, Double.POSITIVE_INFINITY};
    private static final double[] lastOrderFalling = {0, Double.POSITIVE_INFINITY};

    private static double[] dist = new double[256];

    private TntLimiter() {
    }

    // ---- explosion particles -----------------------------------------------------------------

    /** @return whether this explosion particle may spawn */
    public static boolean allowExplosionParticle() {
        if (Feature.TNT.active()) {
            int max = RfConfig.get().tnt.maxExplosionParticlesPerTick;
            if (max > 0 && particlesThisTick >= max) {
                Stats.inc(Stats.Counter.EXPLOSION_PARTICLES_SUPPRESSED);
                return false;
            }
        }
        particlesThisTick++;
        Stats.inc(Stats.Counter.EXPLOSION_PARTICLES_SHOWN);
        return true;
    }

    /** End of every client tick. */
    public static void onClientTick() {
        lastTickParticles = particlesThisTick;
        particlesThisTick = 0;
    }

    // ---- primed TNT / falling blocks ---------------------------------------------------------

    /** Right after entity extraction: keep the nearest N of each type. */
    public static void afterExtraction(List<EntityRenderState> states) {
        if (!Feature.TNT.active()) {
            lastFrameTnt = count(states, TntRenderState.class);
            lastFrameFalling = count(states, FallingBlockRenderState.class);
            Stats.add(Stats.Counter.TNT_RENDERED, lastFrameTnt);
            Stats.add(Stats.Counter.FALLING_RENDERED, lastFrameFalling);
            return;
        }
        RfConfig.Tnt cfg = RfConfig.get().tnt;
        lastFrameTnt = trim(states, TntRenderState.class, cfg.maxPrimedTnt, lastOrderTnt,
                Stats.Counter.TNT_RENDERED, Stats.Counter.TNT_CULLED);
        lastFrameFalling = trim(states, FallingBlockRenderState.class, cfg.maxFallingBlocks, lastOrderFalling,
                Stats.Counter.FALLING_RENDERED, Stats.Counter.FALLING_CULLED);
    }

    /** Keeps the nearest {@code max} states of {@code type} (ties kept in list order). Returns the kept count. */
    private static int trim(List<EntityRenderState> states, Class<? extends EntityRenderState> type, int max,
                            double[] order, Stats.Counter rendered, Stats.Counter culled) {
        int n = 0;
        for (EntityRenderState s : states) {
            if (type.isInstance(s)) {
                if (n == dist.length) dist = Arrays.copyOf(dist, n * 2);
                dist[n++] = s.distanceToCameraSq;
            }
        }
        order[0] = 0;
        order[1] = Double.POSITIVE_INFINITY;
        if (max <= 0 || n <= max) {
            for (int i = 0; i < n; i++) order[0] = Math.max(order[0], dist[i]);
            order[0] = Math.sqrt(order[0]);
            Stats.add(rendered, n);
            return n;
        }
        double[] sorted = Arrays.copyOf(dist, n);
        Arrays.sort(sorted);
        double cut = sorted[max - 1];
        int below = 0;
        for (int i = 0; i < n; i++) if (dist[i] < cut) below++;
        int tiesAllowed = max - below;
        double maxKept = 0, minDropped = Double.MAX_VALUE;
        int write = 0, kept = 0;
        for (int read = 0, size = states.size(); read < size; read++) {
            EntityRenderState s = states.get(read);
            if (type.isInstance(s)) {
                double d = s.distanceToCameraSq;
                boolean keep = d < cut || (d == cut && tiesAllowed-- > 0);
                if (!keep) {
                    minDropped = Math.min(minDropped, d);
                    continue;
                }
                maxKept = Math.max(maxKept, d);
                kept++;
            }
            states.set(write++, s);
        }
        states.subList(write, states.size()).clear();
        order[0] = Math.sqrt(maxKept);
        order[1] = Math.sqrt(minDropped);
        Stats.add(rendered, kept);
        Stats.add(culled, n - kept);
        return kept;
    }

    private static int count(List<EntityRenderState> states, Class<? extends EntityRenderState> type) {
        int n = 0;
        for (EntityRenderState s : states) if (type.isInstance(s)) n++;
        return n;
    }

    // ---- diagnostics (F3 and tests) ----------------------------------------------------------

    public static int lastTickParticles() {
        return lastTickParticles;
    }

    public static int lastFrameTnt() {
        return lastFrameTnt;
    }

    public static int lastFrameFalling() {
        return lastFrameFalling;
    }

    /** {farthest kept TNT, nearest dropped TNT, farthest kept falling block, nearest dropped falling block}, in blocks. */
    public static double[] lastFrameOrdering() {
        return new double[]{lastOrderTnt[0], lastOrderTnt[1], lastOrderFalling[0], lastOrderFalling[1]};
    }
}
