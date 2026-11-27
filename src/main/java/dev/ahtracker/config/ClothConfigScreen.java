package dev.ahtracker.config;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Cloth Config settings screen. Only loaded when Cloth Config is installed. */
final class ClothConfigScreen {
    private ClothConfigScreen() {}

    static Screen create(Screen parent) {
        AhConfig c = AhConfig.get();
        AhConfig d = new AhConfig(); // defaults
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("ahtracker.config.title"))
                .setSavingRunnable(AhConfig::save);
        ConfigEntryBuilder e = builder.entryBuilder();

        ConfigCategory logging = builder.getOrCreateCategory(Component.literal("Logging"));
        logging.addEntry(e.startBooleanToggle(Component.literal("Log AH prices"), c.loggingEnabled)
                .setDefaultValue(d.loggingEnabled).setSaveConsumer(v -> c.loggingEnabled = v).build());
        logging.addEntry(e.startIntField(Component.literal("Ignore repeat listings for (minutes)"), c.dedupeMinutes)
                .setDefaultValue(d.dedupeMinutes).setMin(0).setMax(1440)
                .setTooltip(Component.literal("The same item+qty+price+seller seen again within this time is not counted twice."))
                .setSaveConsumer(v -> c.dedupeMinutes = v).build());
        logging.addEntry(e.startIntField(Component.literal("Keep history for (days)"), c.retentionDays)
                .setDefaultValue(d.retentionDays).setMin(7).setMax(365)
                .setSaveConsumer(v -> c.retentionDays = v).build());

        ConfigCategory deals = builder.getOrCreateCategory(Component.literal("Deals"));
        deals.addEntry(e.startBooleanToggle(Component.literal("Green outline on deals"), c.highlightDeals)
                .setDefaultValue(d.highlightDeals).setSaveConsumer(v -> c.highlightDeals = v).build());
        deals.addEntry(e.startDoubleField(Component.literal("Deal threshold (% below 24h median)"), c.dealThresholdPercent)
                .setDefaultValue(d.dealThresholdPercent).setMin(0).setMax(100)
                .setSaveConsumer(v -> c.dealThresholdPercent = v).build());
        deals.addEntry(e.startBooleanToggle(Component.literal("Red outline on overpriced"), c.highlightOverpriced)
                .setDefaultValue(d.highlightOverpriced).setSaveConsumer(v -> c.highlightOverpriced = v).build());
        deals.addEntry(e.startDoubleField(Component.literal("Overpriced threshold (% above 24h median)"), c.overpricedThresholdPercent)
                .setDefaultValue(d.overpricedThresholdPercent).setMin(0).setMax(1000)
                .setSaveConsumer(v -> c.overpricedThresholdPercent = v).build());
        deals.addEntry(e.startIntField(Component.literal("Minimum 24h samples before highlighting"), c.minSamplesForHighlight)
                .setDefaultValue(d.minSamplesForHighlight).setMin(1).setMax(1000)
                .setSaveConsumer(v -> c.minSamplesForHighlight = v).build());
        deals.addEntry(e.startColorField(Component.literal("Deal colour"), c.dealColor & 0xFFFFFF)
                .setDefaultValue(d.dealColor & 0xFFFFFF).setSaveConsumer(v -> c.dealColor = 0xFF000000 | v).build());
        deals.addEntry(e.startColorField(Component.literal("Overpriced colour"), c.overpricedColor & 0xFFFFFF)
                .setDefaultValue(d.overpricedColor & 0xFFFFFF).setSaveConsumer(v -> c.overpricedColor = 0xFF000000 | v).build());

        ConfigCategory tooltip = builder.getOrCreateCategory(Component.literal("Tooltip & Flip"));
        tooltip.addEntry(e.startBooleanToggle(Component.literal("Show price info in tooltips"), c.tooltipEnabled)
                .setDefaultValue(d.tooltipEnabled).setSaveConsumer(v -> c.tooltipEnabled = v).build());
        tooltip.addEntry(e.startBooleanToggle(Component.literal("Shift shows 7-day stats"), c.tooltipShowWeekOnShift)
                .setDefaultValue(d.tooltipShowWeekOnShift).setSaveConsumer(v -> c.tooltipShowWeekOnShift = v).build());
        tooltip.addEntry(e.startDoubleField(Component.literal("AH tax (%)"), c.ahTaxPercent)
                .setDefaultValue(d.ahTaxPercent).setMin(0).setMax(100)
                .setTooltip(Component.literal("Taken from the sale price in the flip calculator. Check the server's current rate."))
                .setSaveConsumer(v -> c.ahTaxPercent = v).build());

        ConfigCategory hud = builder.getOrCreateCategory(Component.literal("Earnings HUD"));
        hud.addEntry(e.startBooleanToggle(Component.literal("Show earnings HUD"), c.hudEnabled)
                .setDefaultValue(d.hudEnabled).setSaveConsumer(v -> c.hudEnabled = v).build());
        hud.addEntry(e.startIntField(Component.literal("HUD X"), c.hudX).setDefaultValue(d.hudX).setMin(0)
                .setTooltip(Component.literal("Easier: use the 'Move HUD' key or button and drag it."))
                .setSaveConsumer(v -> c.hudX = v).build());
        hud.addEntry(e.startIntField(Component.literal("HUD Y"), c.hudY).setDefaultValue(d.hudY).setMin(0)
                .setSaveConsumer(v -> c.hudY = v).build());

        return builder.build();
    }
}
