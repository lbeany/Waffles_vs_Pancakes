package dev.redstonefps.mixin.sound;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.sound.ToggleEffectLimiter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feature #5: block events from the server (note blocks playing, pistons moving, ...) run inside an
 * "event context" so the particles they spawn can be limited per position. The event itself
 * (including the client-side piston movement) always runs in full.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @WrapOperation(method = "handleBlockEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;blockEvent(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;II)V"))
    private void redstonefps$blockEventContext(ClientLevel level, BlockPos pos, Block block, int b0, int b1,
                                               Operation<Void> original) {
        ToggleEffectLimiter.beginEvent(pos);
        try {
            original.call(level, pos, block, b0, b1);
        } finally {
            ToggleEffectLimiter.endEvent();
        }
    }
}
