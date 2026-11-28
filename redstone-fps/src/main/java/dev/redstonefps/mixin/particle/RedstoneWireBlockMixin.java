package dev.redstonefps.mixin.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.particle.DustParticleLimiter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #4. {@code animateTick} is a client-only display hook (it is never called by the
 * server tick), so cancelling it or dropping particles changes nothing but visuals.
 */
@Mixin(RedstoneWireBlock.class)
public abstract class RedstoneWireBlockMixin {
    @Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
    private void redstonefps$skipDustAnimateTick(BlockState state, Level level, BlockPos pos, RandomSource random,
                                                 CallbackInfo ci) {
        if (DustParticleLimiter.skipAnimateTick()) ci.cancel();
    }

    @WrapOperation(
            method = "spawnParticlesAlongLine",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private static void redstonefps$limitDustParticle(Level level, ParticleOptions particle,
                                                      double x, double y, double z, double vx, double vy, double vz,
                                                      Operation<Void> original) {
        if (DustParticleLimiter.allowParticle()) {
            original.call(level, particle, x, y, z, vx, vy, vz);
        }
    }
}
