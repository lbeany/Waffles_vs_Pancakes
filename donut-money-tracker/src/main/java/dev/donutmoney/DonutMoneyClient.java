package dev.donutmoney;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.platform.InputConstants;

import dev.donutmoney.config.ModConfig;
import dev.donutmoney.data.AccountStore;
import dev.donutmoney.gui.SettingsScreen;
import dev.donutmoney.gui.TrackerScreen;
import dev.donutmoney.hud.HudRenderer;
import dev.donutmoney.track.MessagePatterns;
import dev.donutmoney.track.MoneyTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Donut Money Tracker: a client-side, read-only money tracker for Donut SMP. It reads chat
 * messages, the scoreboard and the tab list, and only displays information. It never sends
 * chat messages, commands or packets.
 */
public class DonutMoneyClient implements ClientModInitializer {
    public static final String MOD_ID = "donutmoney";
    public static final Logger LOGGER = LoggerFactory.getLogger("Donut Money Tracker");

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

    private static KeyMapping openSettings;
    private static KeyMapping openTracker;
    private int saveTimer;

    @Override
    public void onInitializeClient() {
        ModConfig.load();
        MessagePatterns.reload();

        openSettings = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.donutmoney.settings", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, CATEGORY));
        openTracker = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.donutmoney.tracker", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), CATEGORY));

        MoneyTracker.register();
        HudRenderer.register();

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> AccountStore.get().saveNow());
        LOGGER.info("Donut Money Tracker loaded (read-only)");
    }

    private void onTick(Minecraft mc) {
        while (openSettings.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new SettingsScreen(null));
        }
        while (openTracker.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new TrackerScreen(null));
        }
        MoneyTracker.tick(mc);
        if (++saveTimer >= 20 * 30) { // flush to disk every 30 seconds if anything changed
            saveTimer = 0;
            AccountStore.get().saveIfDirty();
        }
    }
}
