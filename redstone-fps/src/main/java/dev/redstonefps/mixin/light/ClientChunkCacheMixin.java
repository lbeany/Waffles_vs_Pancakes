package dev.redstonefps.mixin.light;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.chunk.ChunkRebuildThrottle;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #2, part 2: {@code onLightUpdate} marks a section dirty whenever its light data changes.
 * Route that through the per-section rebuild limiter so a lamp wall cannot trigger a mesh rebuild
 * of every nearby section on every toggle.
 */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {
    @WrapOperation(
            method = "onLightUpdate",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setSectionDirty(III)V"))
    private void redstonefps$throttleLightRebuild(LevelExtractor extractor, int x, int y, int z, Operation<Void> original) {
        if (ChunkRebuildThrottle.onLightSectionChanged(x, y, z)) {
            original.call(extractor, x, y, z);
        }
    }
}
