package dev.redstonefps.mixin.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.redstonefps.item.ItemEntityLimiter;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature #6 hooks in the entity extraction of {@code LevelExtractor}:
 * visibility (hide / distance) for item entities, recording extracted item states, and grouping
 * plus the cap once all entities are extracted.
 */
@Mixin(value = LevelExtractor.class, priority = 1100)
public abstract class LevelExtractorItemMixin {
    @Shadow
    @Final
    private LevelRenderState levelRenderState;

    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;isEntityVisible(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDFJ)Z"))
    private boolean redstonefps$itemVisibility(LevelExtractor self, Entity entity, Frustum frustum, double camX, double camY,
                                               double camZ, float partialTick, long time, Operation<Boolean> original) {
        if (entity instanceof ItemEntity item && !ItemEntityLimiter.shouldExtract(item, camX, camY, camZ)) return false;
        return original.call(self, entity, frustum, camX, camY, camZ, partialTick, time);
    }

    @WrapOperation(method = "extractVisibleEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState redstonefps$recordItemState(LevelExtractor self, Entity entity, float partialTick,
                                                          Operation<EntityRenderState> original) {
        EntityRenderState state = original.call(self, entity, partialTick);
        if (entity instanceof ItemEntity item) ItemEntityLimiter.onExtracted(item, state);
        return state;
    }

    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V",
            shift = At.Shift.AFTER))
    private void redstonefps$groupAndCapItems(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo ci) {
        ItemEntityLimiter.afterExtraction(levelRenderState.entityRenderStates, camera.position());
    }
}
