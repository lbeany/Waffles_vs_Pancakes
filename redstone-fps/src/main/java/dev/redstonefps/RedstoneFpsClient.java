package dev.redstonefps;

import com.mojang.blaze3d.platform.InputConstants;
import dev.redstonefps.config.RfConfig;
import dev.redstonefps.core.Compat;
import dev.redstonefps.core.Log;
import dev.redstonefps.core.Stats;
import dev.redstonefps.debug.RedstoneFpsDebugEntry;
import dev.redstonefps.particle.DustParticleLimiter;
import dev.redstonefps.sound.ToggleEffectLimiter;
import dev.redstonefps.tnt.TntLimiter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Client entrypoint: loads the config, registers the A/B keybind and the F3 entry, and drives
 * per-tick housekeeping. Everything feature-specific lives in its own package
 * ({@code chunk}, {@code particle}, ...); this class only wires them up.
 */
public final class RedstoneFpsClient implements ClientModInitializer {
    public static final String MOD_ID = "redstonefps";

    private static KeyMapping toggleKey;

    @Override
    public void onInitializeClient() {
        RfConfig.load();
        Compat.logEnvironment();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.redstonefps.toggle", InputConstants.Type.KEYBOARD, InputConstants.KEY_RBRACKET, category));

        RedstoneFpsDebugEntry.register();

        ClientTickEvents.END_CLIENT_TICK.register(RedstoneFpsClient::onEndTick);
        Log.LOGGER.info("[Redstone FPS] Initialised (master switch {})", RfConfig.get().enabled ? "ON" : "OFF");
    }

    private static void onEndTick(Minecraft mc) {
        Stats.roll(System.nanoTime());
        DustParticleLimiter.onClientTick();
        ToggleEffectLimiter.onClientTick();
        TntLimiter.onClientTick();
        RedstoneFpsDebugEntry.syncVisibility(mc);

        while (toggleKey.consumeClick()) {
            RfConfig cfg = RfConfig.get();
            cfg.enabled = !cfg.enabled;
            RfConfig.save();
            if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.translatable(
                        cfg.enabled ? "redstonefps.toggle.on" : "redstonefps.toggle.off"));
            }
        }
    }
}
