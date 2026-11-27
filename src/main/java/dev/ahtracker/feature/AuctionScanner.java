package dev.ahtracker.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import dev.ahtracker.AhTrackerClient;
import dev.ahtracker.config.AhConfig;
import dev.ahtracker.data.PriceDatabase;
import dev.ahtracker.data.PriceStats;
import dev.ahtracker.mixin.AbstractContainerScreenAccessor;
import dev.ahtracker.parse.AhParser;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Watches auction-house chest screens that YOU open. Every few ticks it checks whether the
 * slot contents changed (new page, refresh); if so it parses each listing, logs it, and works
 * out which slots to outline. Purely passive: it reads slots and draws outlines, nothing else.
 */
public final class AuctionScanner {
    private AuctionScanner() {}

    private record Highlight(Slot slot, int color) {}

    private static List<Highlight> highlights = List.of();
    private static int lastSignature;
    private static int tickCounter;

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
            if (!AhParser.isAuctionTitle(screen.getTitle())) return;
            highlights = List.of();
            lastSignature = 0;
            ScreenEvents.afterTick(screen).register(s -> onTick(acs));
            // After the chest texture, before items and tooltips, so outlines never cover a tooltip.
            ScreenEvents.afterBackground(screen).register(AuctionScanner::onBackground);
            ScreenEvents.remove(screen).register(s -> highlights = List.of());
        });
    }

    /** Container (non-player-inventory) slots of the open chest. */
    private static List<Slot> auctionSlots(AbstractContainerScreen<?> screen) {
        List<Slot> out = new ArrayList<>();
        for (Slot slot : screen.getMenu().slots) {
            if (!(slot.container instanceof Inventory)) out.add(slot);
        }
        return out;
    }

    private static void onTick(AbstractContainerScreen<?> screen) {
        if (++tickCounter % 5 != 0) return; // 4x per second is plenty

        List<Slot> slots = auctionSlots(screen);
        int sig = 1;
        for (Slot slot : slots) {
            ItemStack st = slot.getItem();
            sig = 31 * sig + (st.isEmpty() ? 0 : Objects.hash(st.getItem(), st.getCount(),
                    st.getHoverName().getString(), AhParser.loreLines(st)));
        }
        if (sig == lastSignature) return;
        lastSignature = sig;

        AhConfig cfg = AhConfig.get();
        PriceDatabase db = PriceDatabase.get();
        long now = System.currentTimeMillis();
        List<Highlight> newHighlights = new ArrayList<>();
        List<AhParser.Listing> parsed = new ArrayList<>();
        for (Slot slot : slots) {
            AhParser.Listing l = AhParser.parseListing(slot.getItem());
            if (l == null) continue;
            parsed.add(l);
            // Compare against history BEFORE adding this page, so a page can't skew its own median.
            Integer color = classify(l, db.stats24h(l.key()), cfg);
            if (color != null) newHighlights.add(new Highlight(slot, color));
        }
        int logged = 0;
        if (cfg.loggingEnabled) {
            for (AhParser.Listing l : parsed) if (db.record(l, now)) logged++;
        }
        highlights = newHighlights;
        if (logged > 0) AhTrackerClient.LOGGER.debug("Logged {} new AH listings", logged);
    }

    /** Returns the outline colour for a listing, or null for "normal price / not enough data". */
    public static Integer classify(AhParser.Listing l, PriceStats day, AhConfig cfg) {
        if (day.count() < cfg.minSamplesForHighlight || day.median() <= 0) return null;
        double diff = (l.unitPrice() - day.median()) / day.median() * 100.0;
        if (cfg.highlightDeals && diff <= -cfg.dealThresholdPercent) return cfg.dealColor;
        if (cfg.highlightOverpriced && diff >= cfg.overpricedThresholdPercent) return cfg.overpricedColor;
        return null;
    }

    private static void onBackground(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (highlights.isEmpty()) return;
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
        int left = acc.ahtracker$getLeftPos();
        int top = acc.ahtracker$getTopPos();
        for (Highlight h : highlights) {
            int x = left + h.slot().x - 1;
            int y = top + h.slot().y - 1;
            g.outline(x, y, 18, 18, h.color());
            g.outline(x + 1, y + 1, 16, 16, h.color());
        }
    }

    /** For the tooltip: is the screen currently open an AH page? */
    public static boolean isAuctionOpen() {
        Screen s = Minecraft.getInstance().gui.screen();
        return s instanceof AbstractContainerScreen<?> && AhParser.isAuctionTitle(s.getTitle());
    }
}
