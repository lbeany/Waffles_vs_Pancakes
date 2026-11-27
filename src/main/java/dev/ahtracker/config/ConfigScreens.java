package dev.ahtracker.config;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Picks the Cloth Config screen when Cloth is installed, otherwise the built-in one. */
public final class ConfigScreens {
    private ConfigScreens() {}

    public static Screen create(Screen parent) {
        if (FabricLoader.getInstance().isModLoaded("cloth-config")) {
            // Only referenced when Cloth is present, so the class never loads without it.
            return ClothConfigScreen.create(parent);
        }
        return new SimpleConfigScreen(parent);
    }
}
