package dev.redstonefps.mixin.sound;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.sound.ToggleEffectLimiter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelEventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #5 hooks in {@code ClientLevel}:
 * <ul>
 *   <li>{@code playSound(x, y, z, ...)}: the private method every positional world sound ends in.</li>
 *   <li>{@code levelEvent}: the call into {@code LevelEventHandler} (dispenser smoke, torch burnout,
 *       ...) runs inside an "event context" for particle limiting.</li>
 *   <li>{@code doAddParticle}: the private method {@code addParticle}/{@code addAlwaysVisibleParticle}
 *       end in; only acts inside an event context.</li>
 * </ul>
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelSoundMixin {
    @Inject(method = "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V",
            at = @At("HEAD"), cancellable = true)
    private void redstonefps$limitToggleSound(double x, double y, double z, SoundEvent sound, SoundSource source,
                                             float volume, float pitch, boolean distanceDelay, long seed, CallbackInfo ci) {
        if (!ToggleEffectLimiter.allowSound(x, y, z, sound)) ci.cancel();
    }

    @WrapOperation(method = "levelEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelEventHandler;levelEvent(ILnet/minecraft/core/BlockPos;I)V"))
    private void redstonefps$levelEventContext(LevelEventHandler handler, int type, BlockPos pos, int data,
                                               Operation<Void> original) {
        ToggleEffectLimiter.beginEvent(pos);
        try {
            original.call(handler, type, pos, data);
        } finally {
            ToggleEffectLimiter.endEvent();
        }
    }

    @Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
    private void redstonefps$limitToggleParticle(ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow,
                                                 double x, double y, double z, double vx, double vy, double vz,
                                                 CallbackInfo ci) {
        if (!ToggleEffectLimiter.allowParticle()) ci.cancel();
    }
}
