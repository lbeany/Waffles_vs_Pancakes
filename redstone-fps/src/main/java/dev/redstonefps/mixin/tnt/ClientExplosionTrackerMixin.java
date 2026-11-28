package dev.redstonefps.mixin.tnt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.tnt.TntLimiter;
import net.minecraft.client.multiplayer.ClientExplosionTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Feature #7: debris particles an explosion keeps spawning for a few ticks afterwards. */
@Mixin(ClientExplosionTracker.class)
public abstract class ClientExplosionTrackerMixin {
    @WrapOperation(method = "addParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void redstonefps$capDebrisParticle(ClientLevel level, ParticleOptions particle, double x, double y, double z,
                                               double vx, double vy, double vz, Operation<Void> original) {
        if (TntLimiter.allowExplosionParticle()) original.call(level, particle, x, y, z, vx, vy, vz);
    }
}
