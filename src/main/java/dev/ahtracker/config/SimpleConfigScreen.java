package dev.ahtracker.config;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dev.ahtracker.gui.HudEditScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Fallback settings screen used when Cloth Config is not installed. Edits the same
 * {@link AhConfig} and writes config.json on "Done".
 */
public class SimpleConfigScreen extends Screen {
    private final Screen parent;
    private final List<Label> labels = new ArrayList<>();
    private final List<Runnable> appliers = new ArrayList<>();

    private record Label(String text, int x, int y) {}

    public SimpleConfigScreen(Screen parent) {
        super(Component.translatable("ahtracker.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        labels.clear();
        appliers.clear();
        AhConfig c = AhConfig.get();
        int colW = 190;
        int x1 = width / 2 - colW - 5;
        int x2 = width / 2 + 5;
        int y0 = 32;
        int row = 22;

        // Left column
        toggle(x1, y0, colW, "Log AH prices", () -> c.loggingEnabled, v -> c.loggingEnabled = v);
        toggle(x1, y0 + row, colW, "Green outline on deals", () -> c.highlightDeals, v -> c.highlightDeals = v);
        toggle(x1, y0 + 2 * row, colW, "Red outline on overpriced", () -> c.highlightOverpriced, v -> c.highlightOverpriced = v);
        toggle(x1, y0 + 3 * row, colW, "Tooltip price info", () -> c.tooltipEnabled, v -> c.tooltipEnabled = v);
        toggle(x1, y0 + 4 * row, colW, "Shift = 7-day tooltip", () -> c.tooltipShowWeekOnShift, v -> c.tooltipShowWeekOnShift = v);
        toggle(x1, y0 + 5 * row, colW, "Earnings HUD", () -> c.hudEnabled, v -> c.hudEnabled = v);
        addRenderableWidget(Button.builder(Component.literal("Move HUD..."), b -> {
            applyAll();
            minecraft.gui.setScreen(new HudEditScreen(this));
        }).bounds(x1, y0 + 6 * row, colW, 20).build());

        // Right column
        number(x2, y0, colW, "Deal threshold %", () -> c.dealThresholdPercent, v -> c.dealThresholdPercent = v);
        number(x2, y0 + row, colW, "Overpriced threshold %", () -> c.overpricedThresholdPercent, v -> c.overpricedThresholdPercent = v);
        number(x2, y0 + 2 * row, colW, "Min samples to highlight", () -> c.minSamplesForHighlight, v -> c.minSamplesForHighlight = v.intValue());
        number(x2, y0 + 3 * row, colW, "AH tax %", () -> c.ahTaxPercent, v -> c.ahTaxPercent = v);
        number(x2, y0 + 4 * row, colW, "Repeat-ignore minutes", () -> c.dedupeMinutes, v -> c.dedupeMinutes = v.intValue());
        number(x2, y0 + 5 * row, colW, "Keep history (days)", () -> c.retentionDays, v -> c.retentionDays = v.intValue());

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 - 100, height - 28, 200, 20).build());
    }

    private void toggle(int x, int y, int w, String name, Supplier<Boolean> get, Consumer<Boolean> set) {
        addRenderableWidget(Button.builder(toggleText(name, get.get()), b -> {
            set.accept(!get.get());
            b.setMessage(toggleText(name, get.get()));
        }).bounds(x, y, w, 20).build());
    }

    private static Component toggleText(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "ON" : "OFF"));
    }

    private void number(int x, int y, int w, String name, Supplier<Number> get, Consumer<Double> set) {
        int boxW = 60;
        labels.add(new Label(name, x, y + 6));
        EditBox box = new EditBox(font, x + w - boxW, y + 1, boxW, 18, Component.literal(name));
        double v = get.get().doubleValue();
        box.setValue(v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v));
        addRenderableWidget(box);
        appliers.add(() -> {
            try {
                set.accept(Double.parseDouble(box.getValue().trim()));
            } catch (NumberFormatException ignored) {
                // keep the old value
            }
        });
    }

    private void applyAll() {
        appliers.forEach(Runnable::run);
        AhConfig.save();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.centeredText(font, title.getString(), width / 2, 12, 0xFFFFFFFF);
        for (Label l : labels) g.text(font, l.text(), l.x(), l.y(), 0xFFE0E0E0);
    }

    @Override
    public void onClose() {
        applyAll();
        minecraft.gui.setScreen(parent);
    }
}
