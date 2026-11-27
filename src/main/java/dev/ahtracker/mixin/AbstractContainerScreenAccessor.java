package dev.ahtracker.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read-only accessor for the container screen's top-left corner, so deal outlines can be
 * drawn exactly over each slot. It only reads two ints: it changes no behaviour.
 */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int ahtracker$getLeftPos();

    @Accessor("topPos")
    int ahtracker$getTopPos();
}
