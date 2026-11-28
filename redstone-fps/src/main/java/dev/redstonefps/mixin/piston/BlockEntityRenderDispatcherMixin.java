package dev.redstonefps.mixin.piston;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.piston.MovingBlockLimiter;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #3: distance cutoff + count cap. Every block entity, in vanilla and in Sodium's own
 * block entity pass, is extracted through {@code tryExtractRenderState}, which asks the renderer's
 * {@code shouldRender}. We add our verdict for moving blocks after vanilla's.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @WrapOperation(
            method = "tryExtractRenderState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean redstonefps$limitMovingBlocks(BlockEntityRenderer<BlockEntity, ?> renderer, BlockEntity be, Vec3 camera,
                                                  Operation<Boolean> original) {
        boolean vanilla = original.call(renderer, be, camera);
        if (vanilla && be instanceof PistonMovingBlockEntity moving) {
            return MovingBlockLimiter.shouldRender(moving, camera);
        }
        return vanilla;
    }
}
