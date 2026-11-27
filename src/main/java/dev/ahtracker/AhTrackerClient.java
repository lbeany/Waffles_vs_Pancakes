package dev.ahtracker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.platform.InputConstants;

import dev.ahtracker.config.AhConfig;
import dev.ahtracker.data.PriceDatabase;
import dev.ahtracker.feature.AuctionScanner;
import dev.ahtracker.feature.EarningsTracker;
import dev.ahtracker.feature.TooltipHandler;
import dev.ahtracker.gui.FlipCalculatorScreen;
import dev.ahtracker.gui.HudEditScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Entry point. AH Tracker is strictly read-only: it reads chest screens you open yourself and
 * chat lines you receive, then draws information. It never clicks slots, sends commands,
 * or sends any packets.
 */
public class AhTrackerClient implements ClientModInitializer {
    public static final String MOD_ID = "ahtracker";
    public static final Logger LOGGER = LoggerFactory.getLogger("AH Tracker");

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

    private static KeyMapping openFlip;
    private static KeyMapping toggleHud;
    private static KeyMapping moveHud;
    private int saveTimer;

    @Override
    public void onInitializeClient() {
        AhConfig.load();
        PriceDatabase.get().load();

        openFlip = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.ahtracker.flip_calculator", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, CATEGORY));
        toggleHud = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.ahtracker.toggle_hud", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), CATEGORY));
        moveHud = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.ahtracker.move_hud", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), CATEGORY));

        AuctionScanner.register();
        TooltipHandler.register();
        EarningsTracker.register();

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PriceDatabase.get().shutdown());
        LOGGER.info("AH Tracker loaded (read-only mode)");
    }

    private void onTick(Minecraft mc) {
        while (openFlip.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new FlipCalculatorScreen(null));
        }
        while (toggleHud.consumeClick()) {
            AhConfig.get().hudEnabled = !AhConfig.get().hudEnabled;
            AhConfig.save();
        }
        while (moveHud.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new HudEditScreen(null));
        }
        if (++saveTimer >= 20 * 30) { // flush new prices to disk every 30 seconds
            saveTimer = 0;
            PriceDatabase.get().saveIfDirty();
        }
    }
}
