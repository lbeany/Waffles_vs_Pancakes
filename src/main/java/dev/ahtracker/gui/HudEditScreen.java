package dev.ahtracker.gui;

import dev.ahtracker.config.AhConfig;
import dev.ahtracker.feature.EarningsTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag the earnings HUD with the left mouse button; Esc saves and closes. */
public class HudEditScreen extends Screen {
    private final Screen parent;
    private boolean dragging;
    private double grabDx;
    private double grabDy;

    public HudEditScreen(Screen parent) {
        super(Component.translatable("ahtracker.hudedit.title"));
        this.parent = parent;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        AhConfig cfg = AhConfig.get();
        int w = EarningsTracker.width(font);
        int h = EarningsTracker.height(font);
        EarningsTracker.draw(g, font, cfg.hudX, cfg.hudY);
        g.outline(cfg.hudX - 1, cfg.hudY - 1, w + 2, h + 2, dragging ? 0xFFFFFF00 : 0xFFFFFFFF);
        g.centeredText(font, title.getString(), width / 2, height - 20, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        AhConfig cfg = AhConfig.get();
        int w = EarningsTracker.width(font);
        int h = EarningsTracker.height(font);
        if (event.button() == 0 && event.x() >= cfg.hudX && event.x() <= cfg.hudX + w
                && event.y() >= cfg.hudY && event.y() <= cfg.hudY + h) {
            dragging = true;
            grabDx = event.x() - cfg.hudX;
            grabDy = event.y() - cfg.hudY;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            AhConfig cfg = AhConfig.get();
            cfg.hudX = (int) Math.clamp(event.x() - grabDx, 0, Math.max(0, width - EarningsTracker.width(font)));
            cfg.hudY = (int) Math.clamp(event.y() - grabDy, 0, Math.max(0, height - EarningsTracker.height(font)));
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        AhConfig.save();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
