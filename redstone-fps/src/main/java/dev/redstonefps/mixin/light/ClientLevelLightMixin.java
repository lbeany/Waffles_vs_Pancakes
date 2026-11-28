package dev.redstonefps.mixin.light;

import dev.redstonefps.light.LightUpdateBatcher;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #2 light pass boundaries. {@code ClientLevel.update()} is where the client runs
 * {@code lightEngine.runLightUpdates()}: release due checks right before it, and start a new
 * batch window right after it.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelLightMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private void redstonefps$releaseBatchedLight(CallbackInfo ci) {
        LightUpdateBatcher.beforeLightPass((ClientLevel) (Object) this);
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void redstonefps$startLightBatch(CallbackInfo ci) {
        LightUpdateBatcher.afterLightPass();
    }
}
