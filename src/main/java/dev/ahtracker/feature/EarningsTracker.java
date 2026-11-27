package dev.ahtracker.feature;

import java.util.OptionalDouble;

import dev.ahtracker.config.AhConfig;
import dev.ahtracker.parse.AhParser;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Session balance change, read from incoming chat lines ("You sold X for $Y", "+$Y", ...).
 * Resets when the game restarts or when you press "Reset session" in the flip calculator.
 */
public final class EarningsTracker {
    private EarningsTracker() {}

    private static double earned;
    private static double spent;
    private static int sales;
    private static long sessionStart = System.currentTimeMillis();

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return; // action-bar text repeats every tick; only count real chat lines
            onChatLine(message.getString());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("ahtracker", "earnings"),
                (g, delta) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (!AhConfig.get().hudEnabled || mc.gui.hud.isHidden()) return;
                    if (mc.gui.screen() instanceof dev.ahtracker.gui.HudEditScreen) return; // it draws its own
                    draw(g, mc.font, AhConfig.get().hudX, AhConfig.get().hudY);
                });
    }

    public static void onChatLine(String text) {
        OptionalDouble v = AhParser.parseChatMoney(text);
        if (v.isEmpty()) return;
        double amount = v.getAsDouble();
        if (amount >= 0) {
            earned += amount;
            sales++;
        } else {
            spent += -amount;
        }
    }

    public static void reset() {
        earned = 0;
        spent = 0;
        sales = 0;
        sessionStart = System.currentTimeMillis();
    }

    public static double net() {
        return earned - spent;
    }

    private static String[] lines() {
        long mins = (System.currentTimeMillis() - sessionStart) / 60_000L;
        double net = net();
        return new String[] {
                "AH Session (" + (mins / 60) + "h " + (mins % 60) + "m)",
                "Net: " + (net >= 0 ? "+$" : "-$") + AhParser.formatMoney(Math.abs(net)),
                "Sold: $" + AhParser.formatMoney(earned) + " (" + sales + ")  Spent: $" + AhParser.formatMoney(spent)
        };
    }

    public static int width(Font font) {
        int w = 0;
        for (String s : lines()) w = Math.max(w, font.width(s));
        return w + 6;
    }

    public static int height(Font font) {
        return lines().length * (font.lineHeight + 1) + 5;
    }

    /** Draws the HUD box with its top-left corner at (x, y). */
    public static void draw(GuiGraphicsExtractor g, Font font, int x, int y) {
        String[] lines = lines();
        int w = width(font);
        int h = height(font);
        g.fill(x, y, x + w, y + h, 0x90000000);
        int ty = y + 3;
        for (int i = 0; i < lines.length; i++) {
            int color = i == 0 ? 0xFFFFD700 : (i == 1 ? (net() >= 0 ? 0xFF55FF55 : 0xFFFF5555) : 0xFFCCCCCC);
            g.text(font, lines[i], x + 3, ty, color);
            ty += font.lineHeight + 1;
        }
    }
}
