package dev.redstonefps.mixin.tnt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.tnt.TntLimiter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.HugeExplosionSeedParticle;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Feature #7: the puffs a big explosion's emitter keeps spawning for several ticks. */
@Mixin(HugeExplosionSeedParticle.class)
public abstract class HugeExplosionSeedParticleMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void redstonefps$capEmitterParticle(ClientLevel level, ParticleOptions particle, double x, double y, double z,
                                                double vx, double vy, double vz, Operation<Void> original) {
        if (TntLimiter.allowExplosionParticle()) original.call(level, particle, x, y, z, vx, vy, vz);
    }
}
