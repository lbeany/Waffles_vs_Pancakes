package dev.ahtracker.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import dev.ahtracker.AhTrackerClient;
import net.fabricmc.loader.api.FabricLoader;

/** All user settings. Stored as JSON in {@code .minecraft/config/ahtracker/config.json}. */
public final class AhConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static AhConfig instance = new AhConfig();

    // --- Price logging ---
    public boolean loggingEnabled = true;
    /** The same listing (item + qty + price + seller) seen again within this window is not re-logged. */
    public int dedupeMinutes = 30;
    /** Entries older than this are deleted from prices.json. Must be >= 7 for the 7-day stats. */
    public int retentionDays = 14;

    // --- Deal highlighting ---
    public boolean highlightDeals = true;
    public boolean highlightOverpriced = true;
    /** Green outline when the unit price is at least this % below the 24h median. */
    public double dealThresholdPercent = 20.0;
    /** Red outline when the unit price is at least this % above the 24h median. */
    public double overpricedThresholdPercent = 20.0;
    /** Need at least this many 24h samples before highlighting an item. */
    public int minSamplesForHighlight = 3;
    public int dealColor = 0xFF33DD33;
    public int overpricedColor = 0xFFDD3333;

    // --- Tooltip ---
    public boolean tooltipEnabled = true;
    /** Hold Shift to also show 7-day stats. */
    public boolean tooltipShowWeekOnShift = true;

    // --- Flip calculator ---
    /** Auction house tax taken from the sale price, in percent. Check the server's current value. */
    public double ahTaxPercent = 5.0;

    // --- Earnings HUD ---
    public boolean hudEnabled = true;
    public int hudX = 4;
    public int hudY = 4;

    public static AhConfig get() {
        return instance;
    }

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("ahtracker");
    }

    private static Path file() {
        return dir().resolve("config.json");
    }

    public static void load() {
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f)) {
                AhConfig loaded = GSON.fromJson(r, AhConfig.class);
                if (loaded != null) instance = loaded;
            } catch (Exception e) {
                AhTrackerClient.LOGGER.error("Could not read {}, using defaults", f, e);
            }
        }
        instance.clamp();
        save();
    }

    public static void save() {
        instance.clamp();
        try {
            Files.createDirectories(dir());
            try (Writer w = Files.newBufferedWriter(file())) {
                GSON.toJson(instance, w);
            }
        } catch (IOException e) {
            AhTrackerClient.LOGGER.error("Could not save config", e);
        }
    }

    private void clamp() {
        dedupeMinutes = Math.max(0, dedupeMinutes);
        retentionDays = Math.max(7, retentionDays);
        dealThresholdPercent = Math.clamp(dealThresholdPercent, 0.0, 100.0);
        overpricedThresholdPercent = Math.clamp(overpricedThresholdPercent, 0.0, 1000.0);
        minSamplesForHighlight = Math.max(1, minSamplesForHighlight);
        ahTaxPercent = Math.clamp(ahTaxPercent, 0.0, 100.0);
    }
}
