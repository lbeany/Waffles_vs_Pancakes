package dev.donutmoney.gui;

import java.util.Locale;

import dev.donutmoney.config.HudWidget;
import dev.donutmoney.config.ModConfig;
import dev.donutmoney.hud.HudRenderer;
import dev.donutmoney.hud.HudRenderer.Kind;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * HUD edit mode. Drag a widget to move it, drag its bottom-right corner to resize, and use the
 * panel to change size, colour (hue strip, swatches or hex) and opacity. Esc / Done saves.
 */
public class HudEditScreen extends Screen {
    private static final int[] SWATCHES = {
            0x1E3A5F, 0x2E7D32, 0x8E24AA, 0xC62828, 0xEF6C00, 0xF9A825, 0x00838F, 0x37474F, 0x000000, 0xFFFFFF};
    private static final int HANDLE = 6;
    private static final int PANEL_W = 250;
    private static final int PANEL_H = 134;

    private final Screen parent;
    private Kind selected = Kind.TRACKER;
    private Kind dragging;
    private boolean resizing;
    private double grabDx;
    private double grabDy;
    private boolean panelOnTop;
    private EditBox hexBox;
    private int panelX;
    private int panelY;

    public HudEditScreen(Screen parent) {
        super(Component.literal("Edit HUD"));
        this.parent = parent;
    }

    private HudWidget sel() {
        return HudRenderer.widget(selected);
    }

    @Override
    protected void init() {
        panelX = width / 2 - PANEL_W / 2;
        panelY = panelOnTop ? 4 : height - PANEL_H - 4;
        int x = panelX + 6;
        int y = panelY + 18;
        int half = (PANEL_W - 16) / 2;

        addRenderableWidget(Button.builder(Component.literal("Tracker button"), b -> select(Kind.TRACKER))
                .bounds(x, y, half, 16).build()).active = selected != Kind.TRACKER;
        addRenderableWidget(Button.builder(Component.literal("Goal bar"), b -> select(Kind.GOAL))
                .bounds(x + half + 4, y, half, 16).build()).active = selected != Kind.GOAL;
        y += 19;
        HudWidget w = sel();
        addRenderableWidget(new Slider(x, y, half, 16, 0.5, 3.0, w.scale,
                v -> String.format(Locale.ROOT, "Size: %.0f%%", v * 100), v -> sel().scale = (float) v));
        addRenderableWidget(new Slider(x + half + 4, y, half, 16, 0.0, 1.0, w.opacity,
                v -> String.format(Locale.ROOT, "Opacity: %.0f%%", v * 100), v -> sel().opacity = (float) v));
        y += 19;
        hexBox = new EditBox(font, x + 30, y, 60, 16, Component.literal("Hex colour"));
        hexBox.setMaxLength(7);
        hexBox.setValue(String.format(Locale.ROOT, "#%06X", w.color & 0xFFFFFF));
        hexBox.setResponder(s -> {
            String hex = s.trim().replace("#", "");
            if (hex.matches("[0-9a-fA-F]{6}")) sel().color = Integer.parseInt(hex, 16);
        });
        addRenderableWidget(hexBox);
        // hue strip is drawn to the right of the hex box (x + 96 .. panel end), swatches on the next row
        y += 38;
        ModConfig c = ModConfig.get();
        addRenderableWidget(Button.builder(Component.literal("Balance: " + (c.hudShowBalance ? "ON" : "OFF")), b -> {
            c.hudShowBalance = !c.hudShowBalance;
            rebuildWidgets();
        }).bounds(x, y, 78, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Today: " + (c.hudShowToday ? "ON" : "OFF")), b -> {
            c.hudShowToday = !c.hudShowToday;
            rebuildWidgets();
        }).bounds(x + 82, y, 78, 16).build());
        addRenderableWidget(Button.builder(Component.literal(panelOnTop ? "Panel ▼" : "Panel ▲"), b -> {
            panelOnTop = !panelOnTop;
            rebuildWidgets();
        }).bounds(x + 164, y, PANEL_W - 12 - 164, 16).build());
        y += 19;
        addRenderableWidget(Button.builder(Component.literal("Reset widget"), b -> {
            HudWidget def = selected == Kind.TRACKER ? new HudWidget(4, 40, 0x1E3A5F) : new HudWidget(4, 80, 0x2E7D32);
            HudWidget cur = sel();
            cur.x = def.x;
            cur.y = def.y;
            cur.scale = def.scale;
            cur.color = def.color;
            cur.opacity = def.opacity;
            rebuildWidgets();
        }).bounds(x, y, half, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + half + 4, y, half, 16).build());
    }

    private void select(Kind k) {
        selected = k;
        rebuildWidgets();
    }

    private int hueX() {
        return panelX + 6 + 96;
    }

    private int hueY() {
        return panelY + 18 + 38;
    }

    private int hueW() {
        return PANEL_W - 6 - 96 - 6;
    }

    private int swatchY() {
        return hueY() + 20;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Widgets first so the panel draws over them.
        HudRenderer.drawAll(g, font, true);
        for (Kind k : Kind.values()) {
            int[] r = HudRenderer.bounds(k, font, width, height);
            int col = k == selected ? 0xFFFFFF55 : 0xFFFFFFFF;
            g.outline(r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2, col);
            g.fill(r[0] + r[2] - HANDLE, r[1] + r[3] - HANDLE, r[0] + r[2] + 1, r[1] + r[3] + 1, col);
        }

        g.fill(panelX, panelY, panelX + PANEL_W, panelY + PANEL_H, 0xE0101018);
        g.outline(panelX, panelY, PANEL_W, PANEL_H, 0xFF505060);
        g.centeredText(font, "Drag to move · drag the corner to resize", width / 2, panelY + 5, 0xFFFFFFFF);
        super.extractRenderState(g, mouseX, mouseY, delta);

        g.text(font, "Hex", panelX + 8, hueY() + 4, 0xFFDDDDDD, false);
        // Hue strip
        int hx = hueX();
        int hy = hueY();
        int hw = hueW();
        for (int i = 0; i < hw; i++) g.fill(hx + i, hy, hx + i + 1, hy + 16, 0xFF000000 | hsv((float) i / hw, 0.75f, 0.8f));
        g.outline(hx - 1, hy - 1, hw + 2, 18, 0xFF000000);
        // Swatches + current colour preview
        int sx = panelX + 8;
        int sy = swatchY();
        g.fill(sx, sy, sx + 16, sy + 14, 0xFF000000 | sel().color);
        g.outline(sx, sy, 16, 14, 0xFFFFFFFF);
        for (int i = 0; i < SWATCHES.length; i++) {
            int x = sx + 26 + i * 20;
            g.fill(x, sy, x + 16, sy + 14, 0xFF000000 | SWATCHES[i]);
            g.outline(x, sy, 16, 14, 0xFF808080);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // No blur/darkening: you should see the HUD as it will look in game.
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (event.button() == 0) {
            // Hue strip
            if (mx >= hueX() && mx < hueX() + hueW() && my >= hueY() && my < hueY() + 16) {
                setColor(hsv((float) ((mx - hueX()) / hueW()), 0.75f, 0.8f));
                return true;
            }
            // Swatches
            int sy = swatchY();
            if (my >= sy && my < sy + 14) {
                for (int i = 0; i < SWATCHES.length; i++) {
                    int x = panelX + 8 + 26 + i * 20;
                    if (mx >= x && mx < x + 16) {
                        setColor(SWATCHES[i]);
                        return true;
                    }
                }
            }
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        if (mx >= panelX && mx < panelX + PANEL_W && my >= panelY && my < panelY + PANEL_H) return true;
        if (event.button() != 0) return false;
        // Selected widget gets priority when the two overlap.
        Kind[] order = selected == Kind.TRACKER ? new Kind[] {Kind.TRACKER, Kind.GOAL} : new Kind[] {Kind.GOAL, Kind.TRACKER};
        for (Kind k : order) {
            int[] r = HudRenderer.bounds(k, font, width, height);
            boolean onHandle = mx >= r[0] + r[2] - HANDLE - 1 && mx <= r[0] + r[2] + 2
                    && my >= r[1] + r[3] - HANDLE - 1 && my <= r[1] + r[3] + 2;
            boolean inside = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
            if (onHandle || inside) {
                if (selected != k) {
                    selected = k;
                    rebuildWidgets();
                }
                dragging = k;
                resizing = onHandle;
                grabDx = mx - r[0];
                grabDy = my - r[1];
                return true;
            }
        }
        return false;
    }

    private void setColor(int rgb) {
        sel().color = rgb & 0xFFFFFF;
        hexBox.setValue(String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(event, dx, dy);
        HudWidget w = HudRenderer.widget(dragging);
        int[] r = HudRenderer.bounds(dragging, font, width, height);
        if (resizing) {
            double baseW = r[2] / w.scale;
            w.scale = (float) Math.clamp((event.x() - r[0]) / baseW, 0.5, 3.0);
            w.x = r[0];
            w.y = r[1];
        } else {
            w.x = (int) Math.clamp(event.x() - grabDx, 0, Math.max(0, width - r[2]));
            w.y = (int) Math.clamp(event.y() - grabDy, 0, Math.max(0, height - r[3]));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null && resizing) rebuildWidgets(); // refresh the size slider
        dragging = null;
        resizing = false;
        return super.mouseReleased(event);
    }

    /** HSV (0..1) to 0xRRGGBB. */
    private static int hsv(float h, float s, float v) {
        int i = (int) Math.floor(h * 6) % 6;
        float f = h * 6 - (float) Math.floor(h * 6);
        float p = v * (1 - s);
        float q = v * (1 - f * s);
        float t = v * (1 - (1 - f) * s);
        float r;
        float g;
        float b;
        switch (i) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }

    @Override
    public void onClose() {
        ModConfig.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
