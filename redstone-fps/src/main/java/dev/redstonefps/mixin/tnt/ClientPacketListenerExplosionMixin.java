package dev.redstonefps.mixin.tnt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.tnt.TntLimiter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Feature #7: the blast particle an explosion packet spawns (explosion sound and knockback untouched). */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerExplosionMixin {
    @WrapOperation(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void redstonefps$capBlastParticle(ClientLevel level, ParticleOptions particle, double x, double y, double z,
                                              double vx, double vy, double vz, Operation<Void> original) {
        if (TntLimiter.allowExplosionParticle()) original.call(level, particle, x, y, z, vx, vy, vz);
    }
}
