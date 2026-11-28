package dev.redstonefps.mixin.debug;

import dev.redstonefps.core.Stats;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.core.SectionPos;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Measurement only: counts section-dirty marks (vanilla, light updates and ours) and the distinct
 * sections dirtied per frame for the F3 "section rebuilds/s" line. Every path in {@code LevelExtractor} funnels into this private method.
 * Sodium {@code @Overwrite}s it; injections still apply to the overwritten body. If the injection
 * cannot apply, only this stat line disappears (feature DEBUG_STATS), nothing else.
 */
@Mixin(value = LevelExtractor.class, priority = 1100)
public abstract class LevelExtractorStatsMixin {
    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void redstonefps$countSectionDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        Stats.sectionDirty(SectionPos.asLong(x, y, z));
    }

    /** Frame boundary for the distinct-sections-per-frame count. */
    @Inject(method = "extract", at = @At("HEAD"))
    private void redstonefps$frameBoundary(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci) {
        Stats.endFrame();
    }
}
