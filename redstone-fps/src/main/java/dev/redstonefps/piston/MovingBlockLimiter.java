package dev.redstonefps.piston;

import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Feature;
import dev.redstonefps.core.Stats;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.state.PistonHeadRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

/**
 * Feature #3: piston / moving block rendering.
 *
 * <p>While a piston moves blocks, every moved block (and the piston head) is a
 * {@link PistonMovingBlockEntity}. Unlike normal terrain, these are meshed and drawn block by
 * block every frame, interpolated between start and end position. Flying machines, piston walls
 * and slime contraptions can put thousands of them on screen.
 *
 * <ul>
 *   <li><b>Distance cutoff:</b> moving blocks farther than {@code cullDistance} are not extracted at
 *       all (they reappear as normal terrain once they stop, a few ticks later).</li>
 *   <li><b>Count cap, nearest first:</b> after the frame's block entities have been extracted (by
 *       vanilla or by Sodium), the moving block render states are trimmed to the nearest
 *       {@code maxRendered}. This is exact for the current frame, and it happens before anything
 *       is meshed or drawn, which is where the cost is.</li>
 *   <li><b>Snap / simplified:</b> with {@code snapAnimation}, or beyond {@code simplifyDistance},
 *       moving blocks are drawn at their final position instead of being animated.</li>
 * </ul>
 * Rendering only: the block entities, their movement and collisions are untouched.
 */
public final class MovingBlockLimiter {
    private static int[] idx = new int[256];
    private static double[] dist = new double[256];
    private static boolean[] keep = new boolean[256];

    private static int lastFrameRendered;
    // Ordering diagnostics (used by the in-game test): farthest kept vs nearest dropped by the cap.
    private static double lastMaxDrawnDist, lastMinCappedDist = Double.POSITIVE_INFINITY;

    private MovingBlockLimiter() {
    }

    /**
     * Distance cutoff, applied while extracting (after vanilla's own {@code shouldRender} said yes).
     *
     * @return whether to extract this moving block
     */
    public static boolean shouldRender(PistonMovingBlockEntity be, Vec3 camera) {
        if (!Feature.MOVING_BLOCKS.active()) return true;
        int cull = RfConfig.get().piston.cullDistance;
        if (distSq(be.getBlockPos(), camera) > (double) cull * cull) {
            Stats.inc(Stats.Counter.MOVING_CULLED_DISTANCE);
            return false;
        }
        return true;
    }

    /**
     * Count cap. Called right after the frame's block entity render states were extracted: keeps
     * the nearest {@code maxRendered} moving blocks and removes the rest from the list.
     */
    public static void trim(List<BlockEntityRenderState> states, Vec3 camera) {
        lastMaxDrawnDist = 0;
        lastMinCappedDist = Double.POSITIVE_INFINITY;
        if (!Feature.MOVING_BLOCKS.active()) {
            lastFrameRendered = 0;
            return;
        }
        // 1. Find the moving blocks and their distances.
        int n = 0;
        for (int i = 0, size = states.size(); i < size; i++) {
            if (states.get(i) instanceof PistonHeadRenderState s && s.blockPos != null) {
                if (n == idx.length) grow();
                idx[n] = i;
                dist[n] = distSq(s.blockPos, camera);
                n++;
            }
        }
        int max = RfConfig.get().piston.maxRendered;
        if (max <= 0 || n <= max) {
            lastFrameRendered = n;
            Stats.add(Stats.Counter.MOVING_RENDERED, n);
            for (int i = 0; i < n; i++) lastMaxDrawnDist = Math.max(lastMaxDrawnDist, dist[i]);
            lastMaxDrawnDist = Math.sqrt(lastMaxDrawnDist);
            return;
        }
        // 2. Distance of the max-th nearest = the cut. Ties at the cut are kept in list order.
        double[] sorted = Arrays.copyOf(dist, n);
        Arrays.sort(sorted);
        double cut = sorted[max - 1];
        int kept = 0;
        for (int i = 0; i < n; i++) {
            keep[i] = dist[i] < cut;
            if (keep[i]) kept++;
        }
        for (int i = 0; i < n && kept < max; i++) {
            if (!keep[i] && dist[i] == cut) {
                keep[i] = true;
                kept++;
            }
        }
        // 3. Remove the dropped ones in one pass, keeping everything else in order.
        int write = 0, m = 0;
        double maxKept = 0, minDropped = Double.MAX_VALUE;
        for (int read = 0, size = states.size(); read < size; read++) {
            BlockEntityRenderState s = states.get(read);
            if (m < n && idx[m] == read) {
                boolean k = keep[m];
                if (k) maxKept = Math.max(maxKept, dist[m]);
                else minDropped = Math.min(minDropped, dist[m]);
                m++;
                if (!k) continue;
            }
            states.set(write++, s);
        }
        states.subList(write, states.size()).clear();

        lastFrameRendered = kept;
        lastMaxDrawnDist = Math.sqrt(maxKept);
        lastMinCappedDist = Math.sqrt(minDropped);
        Stats.add(Stats.Counter.MOVING_RENDERED, kept);
        Stats.add(Stats.Counter.MOVING_CULLED_LIMIT, n - kept);
    }

    /** Whether this moving block should be drawn at its final position (no animation). */
    public static boolean snap(PistonMovingBlockEntity be, Vec3 camera) {
        if (!Feature.MOVING_BLOCKS.active()) return false;
        RfConfig.Piston cfg = RfConfig.get().piston;
        boolean snap = cfg.snapAnimation
                || (cfg.simplifyDistance > 0
                    && distSq(be.getBlockPos(), camera) > (double) cfg.simplifyDistance * cfg.simplifyDistance);
        if (snap) Stats.inc(Stats.Counter.MOVING_SNAPPED);
        return snap;
    }

    /** Moving blocks drawn in the last frame (for F3 and tests). */
    public static int lastFrameRendered() {
        return lastFrameRendered;
    }

    /**
     * Last frame's ordering: {farthest drawn, nearest dropped by the cap} in blocks (the second is
     * +infinity if the cap dropped nothing). Nearest first means first <= second.
     */
    public static double[] lastFrameOrdering() {
        return new double[]{lastMaxDrawnDist, lastMinCappedDist};
    }

    private static void grow() {
        idx = Arrays.copyOf(idx, idx.length * 2);
        dist = Arrays.copyOf(dist, dist.length * 2);
        keep = Arrays.copyOf(keep, keep.length * 2);
    }

    private static double distSq(BlockPos pos, Vec3 cam) {
        double dx = pos.getX() + 0.5 - cam.x, dy = pos.getY() + 0.5 - cam.y, dz = pos.getZ() + 0.5 - cam.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
