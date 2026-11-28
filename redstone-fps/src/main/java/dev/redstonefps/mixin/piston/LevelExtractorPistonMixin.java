package dev.redstonefps.mixin.piston;

import dev.redstonefps.piston.MovingBlockLimiter;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #3 count cap. Runs right after the call to {@code extractVisibleBlockEntities} inside
 * {@code extract}. Hooking the call site (not the method's tail) also works when Sodium replaces
 * that method with its own block entity pass, because both fill the same render state list.
 */
@Mixin(value = LevelExtractor.class, priority = 1100)
public abstract class LevelExtractorPistonMixin {
    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleBlockEntities(Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
            shift = At.Shift.AFTER))
    private void redstonefps$capMovingBlocks(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci) {
        MovingBlockLimiter.trim(levelRenderState.blockEntityRenderStates, camera.position());
    }
}
