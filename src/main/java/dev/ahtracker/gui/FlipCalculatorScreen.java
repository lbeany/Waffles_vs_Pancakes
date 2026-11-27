package dev.ahtracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

import dev.ahtracker.config.AhConfig;
import dev.ahtracker.config.ConfigScreens;
import dev.ahtracker.data.PriceDatabase;
import dev.ahtracker.data.PriceStats;
import dev.ahtracker.feature.EarningsTracker;
import dev.ahtracker.parse.AhParser;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Search an item to see its 24h / 7d stats, a 7-day trend chart, and the estimated profit of
 * buying at one price and relisting at another after AH tax. Display only.
 */
public class FlipCalculatorScreen extends Screen {
    private static final int PANEL_W = 340;
    private static final int MAX_RESULTS = 8;
    private static final int CHART_Y = 76;
    private static final int CHART_H = 34;
    private static final int CALC_Y = CHART_Y + CHART_H + 6;

    private final Screen parent;
    private EditBox search;
    private EditBox buyBox;
    private EditBox sellBox;
    private EditBox qtyBox;
    private final List<Button> resultButtons = new ArrayList<>();
    private List<String> results = List.of();
    private String selected;
    private String lastQuery = "";

    public FlipCalculatorScreen(Screen parent) {
        super(Component.translatable("ahtracker.flip.title"));
        this.parent = parent;
    }

    private int left() {
        return (width - PANEL_W) / 2;
    }

    @Override
    protected void init() {
        int x = left();
        int y = 28;
        String prevQuery = search != null ? search.getValue() : lastQuery;
        String prevBuy = buyBox != null ? buyBox.getValue() : "";
        String prevSell = sellBox != null ? sellBox.getValue() : "";
        String prevQty = qtyBox != null ? qtyBox.getValue() : "1";

        search = new EditBox(font, x, y, 130, 18, Component.literal("Search"));
        search.setHint(Component.literal("Search item..."));
        search.setValue(prevQuery);
        search.setResponder(q -> refreshResults());
        addRenderableWidget(search);
        setInitialFocus(search);

        resultButtons.clear();
        int fit = Math.max(1, (height - 30 - (y + 22)) / 20);
        for (int i = 0; i < Math.min(MAX_RESULTS, fit); i++) {
            final int idx = i;
            Button b = Button.builder(Component.empty(), btn -> select(idx))
                    .bounds(x, y + 22 + i * 20, 130, 18).build();
            resultButtons.add(addRenderableWidget(b));
        }

        int rx = x + 140;
        int by = CALC_Y;
        buyBox = new EditBox(font, rx + 34, by, 60, 16, Component.literal("Buy"));
        buyBox.setHint(Component.literal("24h low"));
        buyBox.setValue(prevBuy);
        sellBox = new EditBox(font, rx + 134, by, 60, 16, Component.literal("Sell"));
        sellBox.setHint(Component.literal("median"));
        sellBox.setValue(prevSell);
        qtyBox = new EditBox(font, rx + 34, by + 20, 40, 16, Component.literal("Qty"));
        qtyBox.setValue(prevQty);
        addRenderableWidget(buyBox);
        addRenderableWidget(sellBox);
        addRenderableWidget(qtyBox);

        int bottom = height - 26;
        int bw = 80;
        int bx = width / 2 - (bw * 4 + 12) / 2;
        addRenderableWidget(Button.builder(hudLabel(), b -> {
            AhConfig.get().hudEnabled = !AhConfig.get().hudEnabled;
            AhConfig.save();
            b.setMessage(hudLabel());
        }).bounds(bx, bottom, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Move HUD"),
                b -> minecraft.gui.setScreen(new HudEditScreen(this))).bounds(bx + bw + 4, bottom, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Reset session"),
                b -> EarningsTracker.reset()).bounds(bx + 2 * (bw + 4), bottom, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Settings"),
                b -> minecraft.gui.setScreen(ConfigScreens.create(this))).bounds(bx + 3 * (bw + 4), bottom, bw, 20).build());

        refreshResults();
    }

    private static Component hudLabel() {
        return Component.literal("HUD: " + (AhConfig.get().hudEnabled ? "ON" : "OFF"));
    }

    private void refreshResults() {
        lastQuery = search.getValue();
        results = PriceDatabase.get().search(lastQuery, resultButtons.size());
        for (int i = 0; i < resultButtons.size(); i++) {
            Button b = resultButtons.get(i);
            if (i < results.size()) {
                String name = PriceDatabase.get().nameOf(results.get(i));
                b.setMessage(Component.literal(font.plainSubstrByWidth(name, 120)));
                b.visible = true;
            } else {
                b.visible = false;
            }
        }
        if (selected == null && !results.isEmpty()) selected = results.getFirst();
    }

    private void select(int idx) {
        if (idx < results.size()) {
            selected = results.get(idx);
            buyBox.setValue("");
            sellBox.setValue("");
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int x = left();
        int rx = x + 140;
        g.centeredText(font, title.getString(), width / 2, 10, 0xFFFFFFFF);

        PriceDatabase db = PriceDatabase.get();
        if (results.isEmpty()) {
            g.text(font, db.size() == 0 ? "No prices logged yet - open /ah and browse a few pages."
                    : "No items match.", x, 52, 0xFFAAAAAA);
        }
        if (selected == null) return;

        PriceStats day = db.stats24h(selected);
        PriceStats week = db.stats7d(selected);
        int y = 28;
        g.text(font, font.plainSubstrByWidth(db.nameOf(selected), PANEL_W - 140), rx, y, 0xFFFFD700);
        y += 12;
        y = statLine(g, rx, y, "24h", day);
        y = statLine(g, rx, y, "7d ", week);

        // Trend: 24h median vs 7-day median
        if (!day.isEmpty() && !week.isEmpty() && week.median() > 0) {
            double pct = (day.median() - week.median()) / week.median() * 100.0;
            String arrow = pct > 2 ? "↑ rising" : pct < -2 ? "↓ falling" : "→ flat";
            int color = pct > 2 ? 0xFF55FF55 : pct < -2 ? 0xFFFF5555 : 0xFFAAAAAA;
            g.text(font, String.format(Locale.ROOT, "Trend: %s (%+.1f%% vs 7d)", arrow, pct), rx, y, color);
        } else {
            g.text(font, "Trend: not enough data", rx, y, 0xFFAAAAAA);
        }
        y += 14;

        drawChart(g, rx, CHART_Y, PANEL_W - 140, CHART_H, db.dailyMedians(selected, 7));

        // Profit calculator
        int by = CALC_Y;
        g.text(font, "Buy", rx, by + 4, 0xFFFFFFFF);
        g.text(font, "Sell", rx + 104, by + 4, 0xFFFFFFFF);
        g.text(font, "Qty", rx, by + 24, 0xFFFFFFFF);

        PriceStats ref = day.isEmpty() ? week : day;
        double buy = parseOr(buyBox.getValue(), ref.lowest());
        double sell = parseOr(sellBox.getValue(), ref.median());
        int qty = 1;
        try { qty = Math.max(1, Integer.parseInt(qtyBox.getValue().trim())); } catch (NumberFormatException ignored) { }
        double tax = AhConfig.get().ahTaxPercent / 100.0;
        double netSell = sell * (1 - tax);
        double profitEach = netSell - buy;
        double roi = buy > 0 ? profitEach / buy * 100.0 : 0;

        int py = by + 44;
        g.text(font, "Buy $" + AhParser.formatMoney(buy) + "  ->  sell $" + AhParser.formatMoney(sell)
                + "  (tax " + trimPct(AhConfig.get().ahTaxPercent) + "%)", rx, py, 0xFFCCCCCC);
        py += 11;
        int pc = profitEach >= 0 ? 0xFF55FF55 : 0xFFFF5555;
        g.text(font, String.format(Locale.ROOT, "Profit: %s$%s each (%+.1f%%)", profitEach >= 0 ? "+" : "-",
                AhParser.formatMoney(Math.abs(profitEach)), roi), rx, py, pc);
        py += 11;
        if (qty > 1) {
            double total = profitEach * qty;
            g.text(font, "x" + qty + ": " + (total >= 0 ? "+$" : "-$") + AhParser.formatMoney(Math.abs(total)), rx, py, pc);
        }
    }

    private int statLine(GuiGraphicsExtractor g, int x, int y, String label, PriceStats s) {
        String text = s.isEmpty() ? label + ": no data"
                : label + ": avg $" + AhParser.formatMoney(s.average()) + "  low $" + AhParser.formatMoney(s.lowest())
                + "  med $" + AhParser.formatMoney(s.median()) + "  (" + s.count() + ")";
        g.text(font, text, x, y, 0xFFFFFFFF);
        return y + 11;
    }

    /** Simple bar chart of daily medians, oldest on the left. */
    private void drawChart(GuiGraphicsExtractor g, int x, int y, int w, int h, double[] values) {
        g.fill(x, y, x + w, y + h, 0x60000000);
        double max = 0;
        for (double v : values) if (!Double.isNaN(v)) max = Math.max(max, v);
        int n = values.length;
        int barW = (w - 4) / n;
        for (int i = 0; i < n; i++) {
            int bx = x + 2 + i * barW;
            if (Double.isNaN(values[i]) || max <= 0) {
                g.fill(bx + 1, y + h - 3, bx + barW - 1, y + h - 2, 0xFF555555);
                continue;
            }
            int bh = (int) Math.max(2, (h - 13) * values[i] / max);
            g.fill(bx + 1, y + h - 2 - bh, bx + barW - 1, y + h - 2, 0xFF3FA9F5);
        }
        g.text(font, "7-day median (max $" + AhParser.formatMoney(max) + ")", x + 3, y + 2, 0xFFAAAAAA);
    }

    private static double parseOr(String text, double fallback) {
        if (text == null || text.isBlank()) return fallback;
        OptionalDouble v = AhParser.parseMoney(text);
        return v.isPresent() ? v.getAsDouble() : fallback;
    }

    private static String trimPct(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
