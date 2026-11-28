package dev.redstonefps.mixin.piston;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.redstonefps.piston.MovingBlockLimiter;
import net.minecraft.client.renderer.blockentity.PistonHeadRenderer;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #3: snap / simplified drawing. {@code PistonHeadRenderer.extractRenderState} reads the
 * moving block's offset ({@code getXOff/getYOff/getZOff}) and progress ({@code getProgress}) for
 * the current partial tick. When snapping we report the end of the move: offset 0, progress 1, so
 * the block is drawn at its final position. Only the render state changes, never the entity.
 */
@Mixin(PistonHeadRenderer.class)
public abstract class PistonHeadRendererMixin {
    private static final String EXTRACT = "extractRenderState(Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;"
            + "Lnet/minecraft/client/renderer/blockentity/state/PistonHeadRenderState;FLnet/minecraft/world/phys/Vec3;"
            + "Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V";

    /**
     * Decided once per extraction (at the first offset read) and shared with the other reads
     * through a MixinExtras {@code @Share} local: 0 = not decided, 1 = animate, 2 = snap.
     */
    private static boolean redstonefps$snap(PistonMovingBlockEntity be, Vec3 camera, LocalIntRef decision) {
        if (decision.get() == 0) decision.set(MovingBlockLimiter.snap(be, camera) ? 2 : 1);
        return decision.get() == 2;
    }

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;getXOff(F)F"))
    private float redstonefps$snapX(PistonMovingBlockEntity be, float partial, Operation<Float> original,
                                    @Local(argsOnly = true) Vec3 camera, @Share("snap") LocalIntRef decision) {
        return redstonefps$snap(be, camera, decision) ? 0f : original.call(be, partial);
    }

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;getYOff(F)F"))
    private float redstonefps$snapY(PistonMovingBlockEntity be, float partial, Operation<Float> original,
                                    @Local(argsOnly = true) Vec3 camera, @Share("snap") LocalIntRef decision) {
        return redstonefps$snap(be, camera, decision) ? 0f : original.call(be, partial);
    }

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;getZOff(F)F"))
    private float redstonefps$snapZ(PistonMovingBlockEntity be, float partial, Operation<Float> original,
                                    @Local(argsOnly = true) Vec3 camera, @Share("snap") LocalIntRef decision) {
        return redstonefps$snap(be, camera, decision) ? 0f : original.call(be, partial);
    }

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;getProgress(F)F"))
    private float redstonefps$snapProgress(PistonMovingBlockEntity be, float partial, Operation<Float> original,
                                           @Local(argsOnly = true) Vec3 camera, @Share("snap") LocalIntRef decision) {
        return redstonefps$snap(be, camera, decision) ? 1f : original.call(be, partial);
    }
}
