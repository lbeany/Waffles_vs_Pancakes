package dev.redstonefps.mixin.tnt;

import dev.redstonefps.tnt.TntLimiter;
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

/** Feature #7: trim primed TNT / falling blocks to the nearest N right after entity extraction. */
@Mixin(value = LevelExtractor.class, priority = 1100)
public abstract class LevelExtractorTntMixin {
    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
            shift = At.Shift.AFTER))
    private void redstonefps$capTntAndFallingBlocks(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci) {
        TntLimiter.afterExtraction(levelRenderState.entityRenderStates);
    }
}
