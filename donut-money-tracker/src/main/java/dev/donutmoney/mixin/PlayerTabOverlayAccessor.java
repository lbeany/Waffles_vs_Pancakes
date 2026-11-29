package dev.donutmoney.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;

/** Read-only access to the tab list header and footer (where some servers show your balance). */
@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
    @Accessor("header")
    Component donutmoney$getHeader();

    @Accessor("footer")
    Component donutmoney$getFooter();
}
