package dev.redstonefps.mixin.light;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.redstonefps.light.LightUpdateBatcher;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #2 entry point. {@code LevelChunk} is shared by client and (integrated) server; we only
 * ever change behaviour when the chunk belongs to a {@link ClientLevel}.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    @WrapOperation(
            method = "setBlockState",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/LevelLightEngine;checkBlock(Lnet/minecraft/core/BlockPos;)V"))
    private void redstonefps$batchLightCheck(LevelLightEngine engine, BlockPos pos, Operation<Void> original,
                                             @Local(argsOnly = true) BlockState newState,
                                             @Local(ordinal = 1) BlockState oldState) {
        Level level = ((LevelChunk) (Object) this).getLevel();
        if (!(level instanceof ClientLevel clientLevel)
                || LightUpdateBatcher.onLightCheck(clientLevel, pos, oldState, newState)) {
            original.call(engine, pos);
        }
    }
}
