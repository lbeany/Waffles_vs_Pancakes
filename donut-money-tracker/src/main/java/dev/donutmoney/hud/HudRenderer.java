package dev.donutmoney.hud;

import java.util.ArrayList;
import java.util.List;

import dev.donutmoney.config.HudWidget;
import dev.donutmoney.config.ModConfig;
import dev.donutmoney.data.AccountStore;
import dev.donutmoney.data.Goal;
import dev.donutmoney.data.Stats;
import dev.donutmoney.gui.HudEditScreen;
import dev.donutmoney.gui.TrackerScreen;
import dev.donutmoney.track.MoneyTracker;
import dev.donutmoney.util.Money;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;

/**
 * Draws the two movable HUD widgets: the tracker button (click it while chat is open) and the
 * goal progress bar. Sizes are computed in unscaled units and multiplied by the widget's scale.
 */
public final class HudRenderer {
    private HudRenderer() {}

    public enum Kind { TRACKER, GOAL }

    public static final int GOAL_BAR_WIDTH = 150;
    private static final int PAD = 4;

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("donutmoney", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.hud.isHidden() || mc.gui.screen() instanceof HudEditScreen) return;
            if (ModConfig.get().hudOnlyOnDonut && !MoneyTracker.isOnDonut()) return;
            if (!AccountStore.get().hasAccount()) return;
            drawAll(g, mc.font, false);
        });

        // While the chat screen is open the mouse is free: clicking the tracker widget opens the tracker.
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                if (event.button() != 0 || !isVisible(Kind.TRACKER)) return true;
                int[] r = bounds(Kind.TRACKER, mc.font, s.width, s.height);
                if (event.x() >= r[0] && event.x() < r[0] + r[2] && event.y() >= r[1] && event.y() < r[1] + r[3]) {
                    mc.gui.setScreen(new TrackerScreen(null));
                    return false;
                }
                return true;
            });
        });
    }

    /** Whether a widget is switched on and has something to show (outside edit mode). */
    public static boolean isVisible(Kind kind) {
        ModConfig c = ModConfig.get();
        if (ModConfig.get().hudOnlyOnDonut && !MoneyTracker.isOnDonut()) return false;
        return kind == Kind.TRACKER ? c.hudEnabled : c.goalBarEnabled && AccountStore.get().activeGoal() != null;
    }

    public static HudWidget widget(Kind kind) {
        return kind == Kind.TRACKER ? ModConfig.get().trackerWidget : ModConfig.get().goalWidget;
    }

    public static void drawAll(GuiGraphicsExtractor g, Font font, boolean editMode) {
        ModConfig c = ModConfig.get();
        if (editMode || c.hudEnabled) draw(g, font, Kind.TRACKER, editMode);
        if (editMode || (c.goalBarEnabled && AccountStore.get().activeGoal() != null)) draw(g, font, Kind.GOAL, editMode);
    }

    // ------------------------------------------------------------------ layout

    private static List<String> trackerLines() {
        ModConfig c = ModConfig.get();
        AccountStore store = AccountStore.get();
        List<String> lines = new ArrayList<>();
        lines.add("§e$ §fMoney Tracker");
        if (c.hudShowBalance) {
            Double bal = store.lastBalance();
            lines.add("§7Balance: §f" + (bal == null ? "? (/bal)" : "$" + Money.format(bal)));
        }
        if (c.hudShowToday) {
            double today = Stats.todayNet(store);
            lines.add("§7Today: " + (today >= 0 ? "§a" : "§c") + Money.formatSigned(today));
        }
        return lines;
    }

    /** Unscaled width/height of a widget. */
    private static int[] baseSize(Kind kind, Font font) {
        if (kind == Kind.TRACKER) {
            int w = 0;
            List<String> lines = trackerLines();
            for (String s : lines) w = Math.max(w, font.width(s));
            return new int[] {w + PAD * 2, lines.size() * (font.lineHeight + 1) - 1 + PAD * 2};
        }
        return new int[] {GOAL_BAR_WIDTH + PAD * 2, (font.lineHeight + 1) * 2 + 12 + PAD * 2};
    }

    /** {x, y, width, height} on screen, clamped so the widget stays visible. */
    public static int[] bounds(Kind kind, Font font, int screenW, int screenH) {
        HudWidget wd = widget(kind);
        int[] base = baseSize(kind, font);
        int w = Math.round(base[0] * wd.scale);
        int h = Math.round(base[1] * wd.scale);
        int x = Math.clamp(wd.x, 0, Math.max(0, screenW - w));
        int y = Math.clamp(wd.y, 0, Math.max(0, screenH - h));
        return new int[] {x, y, w, h};
    }

    // ------------------------------------------------------------------ drawing

    public static void draw(GuiGraphicsExtractor g, Font font, Kind kind, boolean editMode) {
        HudWidget wd = widget(kind);
        int[] r = bounds(kind, font, g.guiWidth(), g.guiHeight());
        int[] base = baseSize(kind, font);
        g.pose().pushMatrix();
        g.pose().translate(r[0], r[1]);
        g.pose().scale(wd.scale, wd.scale);
        g.fill(0, 0, base[0], base[1], wd.argb());
        if (kind == Kind.TRACKER) {
            int y = PAD;
            for (String s : trackerLines()) {
                g.text(font, s, PAD, y, 0xFFFFFFFF, true);
                y += font.lineHeight + 1;
            }
        } else {
            drawGoal(g, font, wd, editMode);
        }
        g.pose().popMatrix();
    }

    private static void drawGoal(GuiGraphicsExtractor g, Font font, HudWidget wd, boolean editMode) {
        AccountStore store = AccountStore.get();
        Goal goal = store.activeGoal();
        if (goal == null) {
            g.text(font, "§7No goal set", PAD, PAD, 0xFFFFFFFF, true);
            g.text(font, editMode ? "§8(preview: set one in settings)" : "", PAD, PAD + font.lineHeight + 1, 0xFFFFFFFF, true);
            drawBar(g, font, wd, 0.4, "20M / 50M — 40%");
            return;
        }
        Double progress = Stats.goalProgress(store, goal);
        double p = progress == null ? 0 : Math.max(0, progress);
        double frac = goal.target <= 0 ? 0 : Math.min(1, p / goal.target);
        String title = "§e" + goal.displayName() + (goal.mode == Goal.Mode.EARNED ? " §7(earned)" : "");
        g.text(font, title, PAD, PAD, 0xFFFFFFFF, true);
        String barText = progress == null
                ? "balance unknown — use /bal"
                : Money.format(p) + " / " + Money.format(goal.target) + " — " + (int) Math.floor(frac * 100) + "%";
        drawBar(g, font, wd, frac, barText);
        if (progress != null) {
            double left = Math.max(0, goal.target - p);
            g.text(font, "§7$" + Money.format(left) + " to go", PAD, PAD + font.lineHeight + 1 + 12 + 2, 0xFFFFFFFF, true);
        }
    }

    private static void drawBar(GuiGraphicsExtractor g, Font font, HudWidget wd, double frac, String text) {
        int x = PAD;
        int y = PAD + font.lineHeight + 1;
        int w = GOAL_BAR_WIDTH;
        int h = 11;
        g.fill(x, y, x + w, y + h, 0xC0101010);
        int fillW = (int) Math.round(w * frac);
        int c = wd.color & 0xFFFFFF;
        g.fill(x, y, x + fillW, y + h, 0xFF000000 | brighten(c));
        g.outline(x, y, w, h, 0xFF000000);
        g.centeredText(font, text, x + w / 2, y + 2, 0xFFFFFFFF);
    }

    /** Lighter version of a colour so the bar stands out from the widget background. */
    private static int brighten(int rgb) {
        int r = Math.min(255, ((rgb >> 16) & 0xFF) + 70);
        int gr = Math.min(255, ((rgb >> 8) & 0xFF) + 70);
        int b = Math.min(255, (rgb & 0xFF) + 70);
        return (r << 16) | (gr << 8) | b;
    }
}
