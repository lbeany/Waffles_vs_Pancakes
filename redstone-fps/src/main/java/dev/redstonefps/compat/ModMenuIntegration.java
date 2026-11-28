package dev.redstonefps.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.redstonefps.config.ClothConfigScreen;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Mod Menu entry. The config screen needs Cloth Config; without it Mod Menu shows no config
 * button and settings can still be edited in {@code config/redstonefps.json}.
 */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        if (FabricLoader.getInstance().isModLoaded("cloth-config")) {
            return ClothConfigScreen::create;
        }
        return parent -> null;
    }
}
