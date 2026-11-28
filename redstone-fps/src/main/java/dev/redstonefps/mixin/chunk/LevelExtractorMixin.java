package dev.redstonefps.mixin.chunk;

import dev.redstonefps.chunk.ChunkRebuildThrottle;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #1 per-frame flush. Runs at the start of level extraction, before vanilla (or Sodium)
 * decides which dirty sections to compile this frame, so released sections are picked up at once.
 * Priority 1100 makes us run after Sodium's own {@code extract} injections set up its renderer.
 */
@Mixin(value = LevelExtractor.class, priority = 1100)
public abstract class LevelExtractorMixin {
    @Inject(method = "extract", at = @At("HEAD"))
    private void redstonefps$flushThrottledSections(DeltaTracker deltaTracker, Camera camera, float partialTick,
                                                    CallbackInfo ci) {
        ChunkRebuildThrottle.onFrame((LevelExtractor) (Object) this, camera);
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void redstonefps$resetOnLevelChange(ClientLevel level, CallbackInfo ci) {
        ChunkRebuildThrottle.reset();
    }
}
