package dev.redstonefps.config;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Config screen built with Cloth Config. Only class-loaded when Cloth Config is installed
 * (see {@code compat.ModMenuIntegration}). One category per feature: an on/off toggle plus a
 * slider for each limit. Changes take effect immediately on Save; no restart needed.
 */
public final class ClothConfigScreen {
    private ClothConfigScreen() {
    }

    public static Screen create(Screen parent) {
        RfConfig cfg = RfConfig.get();
        RfConfig defaults = new RfConfig();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(t("title"))
                .setSavingRunnable(RfConfig::save);
        ConfigEntryBuilder e = builder.entryBuilder();

        // ---- General ----
        ConfigCategory general = builder.getOrCreateCategory(t("category.general"));
        general.addEntry(e.startBooleanToggle(t("enabled"), cfg.enabled)
                .setDefaultValue(defaults.enabled).setTooltip(t("enabled.tooltip"))
                .setSaveConsumer(v -> cfg.enabled = v).build());
        general.addEntry(e.startBooleanToggle(t("debugOverlay"), cfg.debugOverlay)
                .setDefaultValue(defaults.debugOverlay).setTooltip(t("debugOverlay.tooltip"))
                .setSaveConsumer(v -> cfg.debugOverlay = v).build());

        // ---- #1 Chunk rebuild throttling ----
        ConfigCategory chunk = builder.getOrCreateCategory(t("category.chunk"));
        chunk.addEntry(e.startBooleanToggle(t("chunk.enabled"), cfg.chunk.enabled)
                .setDefaultValue(defaults.chunk.enabled).setTooltip(t("chunk.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.chunk.enabled = v).build());
        chunk.addEntry(e.startIntSlider(t("chunk.minIntervalMs"), cfg.chunk.minIntervalMs, 0, 500)
                .setDefaultValue(defaults.chunk.minIntervalMs).setTooltip(t("chunk.minIntervalMs.tooltip"))
                .setTextGetter(v -> Component.literal(v + " ms"))
                .setSaveConsumer(v -> cfg.chunk.minIntervalMs = v).build());
        chunk.addEntry(e.startIntSlider(t("chunk.offscreenMultiplier"), cfg.chunk.offscreenMultiplier, 1, 10)
                .setDefaultValue(defaults.chunk.offscreenMultiplier).setTooltip(t("chunk.offscreenMultiplier.tooltip"))
                .setTextGetter(v -> Component.literal("x" + v))
                .setSaveConsumer(v -> cfg.chunk.offscreenMultiplier = v).build());
        chunk.addEntry(e.startIntSlider(t("chunk.maxFlushPerFrame"), cfg.chunk.maxFlushPerFrame, 1, 512)
                .setDefaultValue(defaults.chunk.maxFlushPerFrame).setTooltip(t("chunk.maxFlushPerFrame.tooltip"))
                .setSaveConsumer(v -> cfg.chunk.maxFlushPerFrame = v).build());
        chunk.addEntry(e.startIntSlider(t("chunk.nearRadiusSections"), cfg.chunk.nearRadiusSections, 0, 4)
                .setDefaultValue(defaults.chunk.nearRadiusSections).setTooltip(t("chunk.nearRadiusSections.tooltip"))
                .setSaveConsumer(v -> cfg.chunk.nearRadiusSections = v).build());

        // ---- #2 Light update batching ----
        ConfigCategory light = builder.getOrCreateCategory(t("category.light"));
        light.addEntry(e.startBooleanToggle(t("light.enabled"), cfg.light.enabled)
                .setDefaultValue(defaults.light.enabled).setTooltip(t("light.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.light.enabled = v).build());
        light.addEntry(e.startIntSlider(t("light.delayMs"), cfg.light.delayMs, 0, 1000)
                .setDefaultValue(defaults.light.delayMs).setTooltip(t("light.delayMs.tooltip"))
                .setTextGetter(v -> Component.literal(v + " ms"))
                .setSaveConsumer(v -> cfg.light.delayMs = v).build());
        light.addEntry(e.startIntSlider(t("light.offscreenMultiplier"), cfg.light.offscreenMultiplier, 1, 10)
                .setDefaultValue(defaults.light.offscreenMultiplier).setTooltip(t("light.offscreenMultiplier.tooltip"))
                .setTextGetter(v -> Component.literal("x" + v))
                .setSaveConsumer(v -> cfg.light.offscreenMultiplier = v).build());
        light.addEntry(e.startIntSlider(t("light.maxChecksPerPass"), cfg.light.maxChecksPerPass, 1, 2048)
                .setDefaultValue(defaults.light.maxChecksPerPass).setTooltip(t("light.maxChecksPerPass.tooltip"))
                .setSaveConsumer(v -> cfg.light.maxChecksPerPass = v).build());
        light.addEntry(e.startBooleanToggle(t("light.throttleLightRebuilds"), cfg.light.throttleLightRebuilds)
                .setDefaultValue(defaults.light.throttleLightRebuilds).setTooltip(t("light.throttleLightRebuilds.tooltip"))
                .setSaveConsumer(v -> cfg.light.throttleLightRebuilds = v).build());

        // ---- #3 Piston / moving blocks ----
        ConfigCategory piston = builder.getOrCreateCategory(t("category.piston"));
        piston.addEntry(e.startBooleanToggle(t("piston.enabled"), cfg.piston.enabled)
                .setDefaultValue(defaults.piston.enabled).setTooltip(t("piston.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.piston.enabled = v).build());
        piston.addEntry(e.startIntSlider(t("piston.maxRendered"), cfg.piston.maxRendered, 0, 2048)
                .setDefaultValue(defaults.piston.maxRendered).setTooltip(t("piston.maxRendered.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.piston.maxRendered = v).build());
        piston.addEntry(e.startIntSlider(t("piston.cullDistance"), cfg.piston.cullDistance, 8, 64)
                .setDefaultValue(defaults.piston.cullDistance).setTooltip(t("piston.cullDistance.tooltip"))
                .setTextGetter(v -> Component.literal(v + " blocks"))
                .setSaveConsumer(v -> cfg.piston.cullDistance = v).build());
        piston.addEntry(e.startIntSlider(t("piston.simplifyDistance"), cfg.piston.simplifyDistance, 0, 64)
                .setDefaultValue(defaults.piston.simplifyDistance).setTooltip(t("piston.simplifyDistance.tooltip"))
                .setTextGetter(v -> v == 0 ? t("never") : Component.literal(v + " blocks"))
                .setSaveConsumer(v -> cfg.piston.simplifyDistance = v).build());
        piston.addEntry(e.startBooleanToggle(t("piston.snapAnimation"), cfg.piston.snapAnimation)
                .setDefaultValue(defaults.piston.snapAnimation).setTooltip(t("piston.snapAnimation.tooltip"))
                .setSaveConsumer(v -> cfg.piston.snapAnimation = v).build());

        // ---- #5 Rapid-toggle sounds and particles ----
        ConfigCategory sound = builder.getOrCreateCategory(t("category.sound"));
        sound.addEntry(e.startBooleanToggle(t("sound.enabled"), cfg.sound.enabled)
                .setDefaultValue(defaults.sound.enabled).setTooltip(t("sound.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.sound.enabled = v).build());
        sound.addEntry(e.startIntSlider(t("sound.minIntervalMs"), cfg.sound.minIntervalMs, 0, 1000)
                .setDefaultValue(defaults.sound.minIntervalMs).setTooltip(t("sound.minIntervalMs.tooltip"))
                .setTextGetter(v -> Component.literal(v + " ms"))
                .setSaveConsumer(v -> cfg.sound.minIntervalMs = v).build());
        sound.addEntry(e.startIntSlider(t("sound.maxSoundsPerTick"), cfg.sound.maxSoundsPerTick, 0, 128)
                .setDefaultValue(defaults.sound.maxSoundsPerTick).setTooltip(t("sound.maxSoundsPerTick.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.sound.maxSoundsPerTick = v).build());
        sound.addEntry(e.startBooleanToggle(t("sound.limitParticles"), cfg.sound.limitParticles)
                .setDefaultValue(defaults.sound.limitParticles).setTooltip(t("sound.limitParticles.tooltip"))
                .setSaveConsumer(v -> cfg.sound.limitParticles = v).build());
        sound.addEntry(e.startIntSlider(t("sound.particleMinIntervalMs"), cfg.sound.particleMinIntervalMs, 0, 1000)
                .setDefaultValue(defaults.sound.particleMinIntervalMs).setTooltip(t("sound.particleMinIntervalMs.tooltip"))
                .setTextGetter(v -> Component.literal(v + " ms"))
                .setSaveConsumer(v -> cfg.sound.particleMinIntervalMs = v).build());

        // ---- #6 Item entities ----
        ConfigCategory item = builder.getOrCreateCategory(t("category.item"));
        item.addEntry(e.startBooleanToggle(t("item.enabled"), cfg.item.enabled)
                .setDefaultValue(defaults.item.enabled).setTooltip(t("item.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.item.enabled = v).build());
        item.addEntry(e.startBooleanToggle(t("item.hideAll"), cfg.item.hideAll)
                .setDefaultValue(defaults.item.hideAll).setTooltip(t("item.hideAll.tooltip"))
                .setSaveConsumer(v -> cfg.item.hideAll = v).build());
        item.addEntry(e.startIntSlider(t("item.renderDistance"), cfg.item.renderDistance, 4, 128)
                .setDefaultValue(defaults.item.renderDistance).setTooltip(t("item.renderDistance.tooltip"))
                .setTextGetter(v -> Component.literal(v + " blocks"))
                .setSaveConsumer(v -> cfg.item.renderDistance = v).build());
        item.addEntry(e.startIntSlider(t("item.maxRendered"), cfg.item.maxRendered, 0, 2048)
                .setDefaultValue(defaults.item.maxRendered).setTooltip(t("item.maxRendered.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.item.maxRendered = v).build());
        item.addEntry(e.startBooleanToggle(t("item.groupItems"), cfg.item.groupItems)
                .setDefaultValue(defaults.item.groupItems).setTooltip(t("item.groupItems.tooltip"))
                .setSaveConsumer(v -> cfg.item.groupItems = v).build());
        item.addEntry(e.startIntSlider(t("item.groupDistance"), cfg.item.groupDistance, 1, 4)
                .setDefaultValue(defaults.item.groupDistance).setTooltip(t("item.groupDistance.tooltip"))
                .setTextGetter(v -> Component.literal(v + " blocks"))
                .setSaveConsumer(v -> cfg.item.groupDistance = v).build());
        item.addEntry(e.startBooleanToggle(t("item.showCountLabel"), cfg.item.showCountLabel)
                .setDefaultValue(defaults.item.showCountLabel).setTooltip(t("item.showCountLabel.tooltip"))
                .setSaveConsumer(v -> cfg.item.showCountLabel = v).build());
        item.addEntry(e.startBooleanToggle(t("item.disableBobbing"), cfg.item.disableBobbing)
                .setDefaultValue(defaults.item.disableBobbing).setTooltip(t("item.disableBobbing.tooltip"))
                .setSaveConsumer(v -> cfg.item.disableBobbing = v).build());

        // ---- #7 TNT and slime contraptions ----
        ConfigCategory tnt = builder.getOrCreateCategory(t("category.tnt"));
        tnt.addEntry(e.startBooleanToggle(t("tnt.enabled"), cfg.tnt.enabled)
                .setDefaultValue(defaults.tnt.enabled).setTooltip(t("tnt.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.tnt.enabled = v).build());
        tnt.addEntry(e.startIntSlider(t("tnt.maxExplosionParticlesPerTick"), cfg.tnt.maxExplosionParticlesPerTick, 0, 512)
                .setDefaultValue(defaults.tnt.maxExplosionParticlesPerTick).setTooltip(t("tnt.maxExplosionParticlesPerTick.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.tnt.maxExplosionParticlesPerTick = v).build());
        tnt.addEntry(e.startIntSlider(t("tnt.maxPrimedTnt"), cfg.tnt.maxPrimedTnt, 0, 1024)
                .setDefaultValue(defaults.tnt.maxPrimedTnt).setTooltip(t("tnt.maxPrimedTnt.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.tnt.maxPrimedTnt = v).build());
        tnt.addEntry(e.startIntSlider(t("tnt.maxFallingBlocks"), cfg.tnt.maxFallingBlocks, 0, 2048)
                .setDefaultValue(defaults.tnt.maxFallingBlocks).setTooltip(t("tnt.maxFallingBlocks.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.tnt.maxFallingBlocks = v).build());

        // ---- #4 Redstone dust particles ----
        ConfigCategory dust = builder.getOrCreateCategory(t("category.dust"));
        dust.addEntry(e.startBooleanToggle(t("dust.enabled"), cfg.dust.enabled)
                .setDefaultValue(defaults.dust.enabled).setTooltip(t("dust.enabled.tooltip"))
                .setSaveConsumer(v -> cfg.dust.enabled = v).build());
        dust.addEntry(e.startBooleanToggle(t("dust.disableCompletely"), cfg.dust.disableCompletely)
                .setDefaultValue(defaults.dust.disableCompletely).setTooltip(t("dust.disableCompletely.tooltip"))
                .setSaveConsumer(v -> cfg.dust.disableCompletely = v).build());
        dust.addEntry(e.startIntSlider(t("dust.spawnChancePercent"), cfg.dust.spawnChancePercent, 0, 100)
                .setDefaultValue(defaults.dust.spawnChancePercent).setTooltip(t("dust.spawnChancePercent.tooltip"))
                .setTextGetter(v -> Component.literal(v + " %"))
                .setSaveConsumer(v -> cfg.dust.spawnChancePercent = v).build());
        dust.addEntry(e.startIntSlider(t("dust.maxPerTick"), cfg.dust.maxPerTick, 0, 1000)
                .setDefaultValue(defaults.dust.maxPerTick).setTooltip(t("dust.maxPerTick.tooltip"))
                .setTextGetter(v -> v == 0 ? t("unlimited") : Component.literal(String.valueOf(v)))
                .setSaveConsumer(v -> cfg.dust.maxPerTick = v).build());

        return builder.build();
    }

    private static Component t(String key) {
        return Component.translatable("redstonefps.config." + key);
    }
}
