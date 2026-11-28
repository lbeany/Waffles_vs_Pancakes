package dev.redstonefps.mixin.chunk;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.chunk.ChunkRebuildThrottle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #1 entry points. In 26.3 a client block change reaches the renderer through two calls,
 * both in {@code ClientLevel}; we wrap each so redstone-only changes can be rate limited.
 * The block change itself (the world state) is never touched; only when the mesh is rebuilt.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    /** Path 1: {@code sendBlockUpdated(pos, old, new, flags) -> levelExtractor.blockChanged(pos, flags)}. */
    @WrapOperation(
            method = "sendBlockUpdated",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;blockChanged(Lnet/minecraft/core/BlockPos;I)V"))
    private void redstonefps$throttleBlockChanged(LevelExtractor extractor, BlockPos pos, int flags,
                                                  Operation<Void> original,
                                                  BlockPos pos2, BlockState oldState, BlockState newState, int flags2) {
        boolean immediate = (flags & ChunkRebuildThrottle.FLAG_IMMEDIATE) != 0;
        if (ChunkRebuildThrottle.onBlockChanged(extractor, pos, oldState, newState, immediate)) {
            original.call(extractor, pos, flags);
        }
    }

    /** Path 2: {@code setBlocksDirty(pos, old, new) -> levelExtractor.setBlockDirty(pos, old, new)}. */
    @WrapOperation(
            method = "setBlocksDirty",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void redstonefps$throttleSetBlockDirty(LevelExtractor extractor, BlockPos pos, BlockState oldState,
                                                   BlockState newState, Operation<Void> original) {
        if (ChunkRebuildThrottle.onBlockChanged(extractor, pos, oldState, newState, false)) {
            original.call(extractor, pos, oldState, newState);
        }
    }
}
