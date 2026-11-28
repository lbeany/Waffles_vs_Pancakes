package dev.redstonefps.core;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Snapshot of the camera used to prioritise deferred work: distance and "is it on screen".
 * Refreshed once per flush; uses the real culling frustum when available and a view cone otherwise.
 * Shared by every feature that defers work (#1 rebuilds, #2 light checks, ...).
 */
public final class CameraView {
    /** About cos(70°): within ~70° of the look direction counts as "in view" without a frustum. */
    private static final double VIEW_CONE_COS = 0.34;

    private double camX, camY, camZ;
    private double fwdX, fwdY, fwdZ;
    private double nearDistSq;
    private Frustum frustum;

    /**
     * @param nearBlocks anything closer than this always counts as in view
     */
    public void update(Camera camera, double nearBlocks) {
        Vec3 p = camera.position();
        camX = p.x;
        camY = p.y;
        camZ = p.z;
        Vector3fc f = camera.forwardVector();
        fwdX = f.x();
        fwdY = f.y();
        fwdZ = f.z();
        nearDistSq = nearBlocks * nearBlocks;
        try {
            frustum = camera.getCullFrustum();
        } catch (Throwable t) {
            frustum = null;
        }
    }

    public double distanceSq(double x, double y, double z) {
        double dx = x - camX, dy = y - camY, dz = z - camZ;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Whether the box is (probably) on screen. */
    public boolean inView(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double cx = (minX + maxX) * 0.5, cy = (minY + maxY) * 0.5, cz = (minZ + maxZ) * 0.5;
        if (distanceSq(cx, cy, cz) <= nearDistSq) return true;
        if (frustum != null) {
            try {
                return frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
            } catch (Throwable ignored) {
                frustum = null; // fall back to the view cone from now on
            }
        }
        double dx = cx - camX, dy = cy - camY, dz = cz - camZ;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return (dx * fwdX + dy * fwdY + dz * fwdZ) / len >= VIEW_CONE_COS;
    }
}
