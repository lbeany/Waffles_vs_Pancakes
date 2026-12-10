package dev.donutmoney.gui;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.donutmoney.config.ModConfig;
import dev.donutmoney.data.AccountStore;
import dev.donutmoney.data.BalancePoint;
import dev.donutmoney.data.Goal;
import dev.donutmoney.data.Stats;
import dev.donutmoney.data.TimeRange;
import dev.donutmoney.data.Transaction;
import dev.donutmoney.track.MoneyTracker;
import dev.donutmoney.util.Money;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The main tracker: balance chart with payment markers, stats, history and top players. */
public class TrackerScreen extends Screen {
    private enum Tab { OVERVIEW, HISTORY, PLAYERS }

    private static final int GREEN = 0xFF55DD55;
    private static final int RED = 0xFFFF5555;
    private static final int GOLD = 0xFFFFCC33;
    private static final int GRID = 0x30FFFFFF;
    private static final int ROW_H = 11;

    private static Tab tab = Tab.OVERVIEW;

    private final Screen parent;
    private TimeRange range;
    private String search = "";
    private int scroll;

    public TrackerScreen(Screen parent) {
        super(Component.literal("Donut Money Tracker"));
        this.parent = parent;
        this.range = TimeRange.parse(ModConfig.get().chartRange);
    }

    // ------------------------------------------------------------------ widgets

    // ------------------------------------------------------------------ window geometry

    private static final int TITLE_H = 14;
    private static final int MIN_W = 330;
    private static final int MIN_H = 190;
    private static final int HANDLE = 7;

    /** Window position/size on screen; loaded from and saved to the config. */
    private int wx;
    private int wy;
    private int ww;
    private int wh;

    private boolean moving;
    private boolean resizing;
    private double grabDx;
    private double grabDy;

    /** Reads the saved window box (or picks a centred default) and keeps it on screen. */
    private void loadWindow() {
        ModConfig.WindowBox b = ModConfig.get().trackerWindow;
        if (b.w <= 0 || b.h <= 0) {
            ww = Math.min(width - 16, 560);
            wh = Math.min(height - 16, 320);
            wx = (width - ww) / 2;
            wy = (height - wh) / 2;
        } else {
            ww = b.w;
            wh = b.h;
            wx = b.x;
            wy = b.y;
        }
        clampWindow();
    }

    private void clampWindow() {
        ww = Math.clamp(ww, Math.min(MIN_W, width), width);
        wh = Math.clamp(wh, Math.min(MIN_H, height), height);
        wx = Math.clamp(wx, 0, width - ww);
        wy = Math.clamp(wy, 0, height - wh);
    }

    private void saveWindow() {
        ModConfig.WindowBox b = ModConfig.get().trackerWindow;
        b.x = wx;
        b.y = wy;
        b.w = ww;
        b.h = wh;
        ModConfig.save();
    }

    // ------------------------------------------------------------------ widgets

    @Override
    protected void init() {
        if (!moving && !resizing) loadWindow();
        int left = wx + 6;
        int right = wx + ww - 6;
        int row1 = wy + TITLE_H + 4;
        int row2 = row1 + 21;

        addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose())
                .bounds(wx + ww - 14, wy + 2, 12, 11).build());

        int x = left;
        for (Tab t : Tab.values()) {
            String label = switch (t) {
                case OVERVIEW -> "Chart";
                case HISTORY -> "History";
                case PLAYERS -> "Top players";
            };
            int w = font.width(label) + 14;
            Button b = addRenderableWidget(Button.builder(Component.literal(label), btn -> {
                tab = t;
                scroll = 0;
                rebuildWidgets();
            }).bounds(x, row1, w, 18).build());
            b.active = tab != t;
            x += w + 2;
        }
        addRenderableWidget(Button.builder(Component.literal("Settings"),
                b -> minecraft.gui.setScreen(new SettingsScreen(this))).bounds(right - 120, row1, 58, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Edit HUD"),
                b -> minecraft.gui.setScreen(new HudEditScreen(this))).bounds(right - 58, row1, 58, 18).build());

        int rx = left;
        for (TimeRange r : TimeRange.values()) {
            Button b = addRenderableWidget(Button.builder(Component.literal(r.label), btn -> {
                range = r;
                ModConfig.get().chartRange = r.name();
                ModConfig.save();
                scroll = 0;
                rebuildWidgets();
            }).bounds(rx, row2, 32, 16).build());
            b.active = range != r;
            rx += 34;
        }

        if (tab == Tab.HISTORY) {
            EditBox box = new EditBox(font, rx + 6, row2, Math.max(40, Math.min(160, right - rx - 6)), 16, Component.literal("Search"));
            box.setHint(Component.literal("Search player..."));
            box.setValue(search);
            box.setResponder(s -> {
                search = s;
                scroll = 0;
            });
            addRenderableWidget(box);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // In game: no full-screen blur, the tracker floats over the world.
        // Without a world (e.g. opened from Mod Menu) use the normal menu background.
        if (minecraft.level == null) super.extractBackground(g, mouseX, mouseY, delta);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // Window frame + title bar (drawn first so the buttons sit on top)
        g.fill(wx, wy, wx + ww, wy + wh, 0xE8101018);
        g.fill(wx, wy, wx + ww, wy + TITLE_H, moving ? 0xFF2A3F66 : 0xFF1E2A44);
        g.outline(wx, wy, ww, wh, 0xFF505A70);
        String status = MoneyTracker.isOnDonut() ? "§a● tracking" : "§7○ not on Donut";
        g.text(font, "§lDonut Money Tracker", wx + 5, wy + 3, 0xFFFFFFFF, true);
        g.text(font, status, wx + ww - 18 - font.width(status), wy + 3, 0xFFFFFFFF, true);
        super.extractRenderState(g, mouseX, mouseY, delta);
        // Resize grip
        int gx = wx + ww;
        int gy = wy + wh;
        for (int i = 0; i < 3; i++) g.fill(gx - 3 - i * 2, gy - 2, gx - 2 - i * 2, gy - 1 - 0, 0xFFAAAAAA);
        for (int i = 0; i < 3; i++) g.fill(gx - 2, gy - 3 - i * 2, gx - 1, gy - 2 - i * 2, 0xFFAAAAAA);

        AccountStore store = AccountStore.get();
        int left = wx + 6;
        int top = wy + TITLE_H + 46;
        int innerW = ww - 12;
        int innerH = wh - (top - wy) - 6;
        if (!store.hasAccount()) {
            g.centeredText(font, "No data yet. Join Donut SMP to start tracking.", wx + ww / 2, top + innerH / 2, 0xFFAAAAAA);
            return;
        }
        long now = System.currentTimeMillis();
        List<Transaction> inRange = Stats.between(store.transactions(), range.start(now), now);
        switch (tab) {
            case OVERVIEW -> {
                int statsW = 150;
                drawChart(g, store, inRange, now, left, top, innerW - statsW - 6, innerH, mouseX, mouseY);
                drawStats(g, store, inRange, now, left + innerW - statsW, top, statsW);
            }
            case HISTORY -> drawHistory(g, inRange, left, top, innerW, innerH);
            case PLAYERS -> drawPlayers(g, inRange, left, top, innerW);
        }
    }

    // ------------------------------------------------------------------ moving / resizing

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != 0) return false;
        double mx = event.x();
        double my = event.y();
        if (mx >= wx + ww - HANDLE && mx <= wx + ww && my >= wy + wh - HANDLE && my <= wy + wh) {
            resizing = true;
            grabDx = wx + ww - mx;
            grabDy = wy + wh - my;
            return true;
        }
        if (mx >= wx && mx < wx + ww && my >= wy && my < wy + TITLE_H) {
            if (doubleClick) { // double-click the title bar: back to the default size, centred
                ModConfig.get().trackerWindow = new ModConfig.WindowBox();
                loadWindow();
                saveWindow();
                rebuildWidgets();
                return true;
            }
            moving = true;
            grabDx = mx - wx;
            grabDy = my - wy;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (moving) {
            wx = (int) Math.round(event.x() - grabDx);
            wy = (int) Math.round(event.y() - grabDy);
        } else if (resizing) {
            ww = (int) Math.round(event.x() + grabDx) - wx;
            wh = (int) Math.round(event.y() + grabDy) - wy;
        } else {
            return super.mouseDragged(event, dx, dy);
        }
        clampWindow();
        rebuildWidgets();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (moving || resizing) {
            moving = false;
            resizing = false;
            saveWindow();
            rebuildWidgets();
            return true;
        }
        return super.mouseReleased(event);
    }


    // ------------------------------------------------------------------ chart

    private void drawChart(GuiGraphicsExtractor g, AccountStore store, List<Transaction> txs, long now,
                           int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, 0xA0000000);
        g.outline(x, y, w, h, 0x60FFFFFF);
        int left = x + 42; // room for y-axis labels
        int top = y + 6;
        int right = x + w - 6;
        int bottom = y + h - 14; // room for x-axis labels
        if (right - left < 20 || bottom - top < 20) return;

        // Points to plot: balance readings in range, plus the last one before the range so the
        // line starts at the left edge.
        long from = range.start(now);
        List<long[]> pts = new ArrayList<>(); // {time, value as double bits}
        boolean usingBalance = !store.balances().isEmpty();
        if (usingBalance) {
            Double before = Stats.balanceAt(store.balances(), from);
            for (BalancePoint p : store.balances()) {
                if (p.time >= from && p.time <= now) pts.add(new long[] {p.time, Double.doubleToLongBits(p.balance)});
            }
            if (before != null && range != TimeRange.ALL) pts.add(0, new long[] {from, Double.doubleToLongBits(before)});
        } else {
            // No balance seen yet: plot cumulative net of payments instead.
            double run = 0;
            if (!txs.isEmpty()) pts.add(new long[] {range == TimeRange.ALL ? txs.get(0).time : from, 0L});
            for (Transaction t : txs) {
                run += t.signed();
                pts.add(new long[] {t.time, Double.doubleToLongBits(run)});
            }
        }
        long t0 = range == TimeRange.ALL ? (pts.isEmpty() ? now - 3_600_000L : pts.get(0)[0]) : from;
        if (range == TimeRange.ALL && !txs.isEmpty()) t0 = Math.min(t0, txs.get(0).time);
        long t1 = now;
        if (t1 - t0 < 60_000L) t0 = t1 - 60_000L;

        double vmin = Double.MAX_VALUE;
        double vmax = -Double.MAX_VALUE;
        for (long[] p : pts) {
            double v = Double.longBitsToDouble(p[1]);
            vmin = Math.min(vmin, v);
            vmax = Math.max(vmax, v);
        }
        Goal goal = store.activeGoal();
        Double goalLine = null;
        if (goal != null) {
            if (goal.mode == Goal.Mode.BALANCE) goalLine = goal.target;
            else if (goal.startBalance != null && usingBalance) goalLine = goal.startBalance + goal.target;
            else if (!usingBalance) goalLine = goal.target; // cumulative-net view ~ earned
        }
        if (goalLine != null) {
            vmin = Math.min(vmin, goalLine);
            vmax = Math.max(vmax, goalLine);
        }
        if (pts.isEmpty()) {
            g.centeredText(font, "No balance data in this range. Run /bal or check your scoreboard.",
                    (left + right) / 2, (top + bottom) / 2, 0xFFAAAAAA);
            if (vmin == Double.MAX_VALUE) return;
        }
        if (vmax - vmin < 1) {
            vmax += Math.max(1, Math.abs(vmax) * 0.05);
            vmin -= Math.max(1, Math.abs(vmin) * 0.05);
        } else {
            double pad = (vmax - vmin) * 0.08;
            vmax += pad;
            vmin -= pad;
        }
        if (usingBalance && vmin < 0) vmin = 0;

        // Grid + y labels
        for (int i = 0; i <= 4; i++) {
            int gy = bottom - (bottom - top) * i / 4;
            g.fill(left, gy, right, gy + 1, GRID);
            String label = Money.format(vmin + (vmax - vmin) * i / 4);
            g.text(font, label, left - 3 - font.width(label), gy - 4, 0xFFAAAAAA, false);
        }
        // x labels
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(t1 - t0 <= 86_400_000L ? "HH:mm" : "MMM d", Locale.ROOT);
        for (int i = 0; i <= 2; i++) {
            long t = t0 + (t1 - t0) * i / 2;
            String label = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneId.systemDefault()).format(fmt);
            int lx = left + (right - left) * i / 2 - font.width(label) / 2;
            lx = Math.clamp(lx, left, right - font.width(label));
            g.text(font, label, lx, bottom + 4, 0xFFAAAAAA, false);
        }

        // Goal: dashed horizontal line
        if (goalLine != null) {
            int gy = toY(goalLine, vmin, vmax, top, bottom);
            for (int dx = left; dx < right; dx += 6) g.fill(dx, gy, Math.min(dx + 3, right), gy + 1, GOLD);
            String label = goal.displayName() + " $" + Money.format(goal.target);
            g.text(font, label, right - font.width(label) - 2, gy - 9, GOLD, true);
        }

        // Balance line
        int lineColor = usingBalance ? 0xFF4FC3F7 : 0xFFB39DDB;
        int prevX = Integer.MIN_VALUE;
        int prevY = 0;
        for (long[] p : pts) {
            int px = toX(p[0], t0, t1, left, right);
            int py = toY(Double.longBitsToDouble(p[1]), vmin, vmax, top, bottom);
            if (prevX != Integer.MIN_VALUE) line(g, prevX, prevY, px, py, lineColor);
            prevX = px;
            prevY = py;
        }
        if (prevX != Integer.MIN_VALUE) line(g, prevX, prevY, right, prevY, lineColor); // up to now
        if (!usingBalance) g.text(font, "§7(net payments — no balance seen yet)", left + 4, top + 2, 0xFFFFFFFF, false);

        // Payment markers + hover tooltip
        if (!ModConfig.get().chartMarkers) return;
        Transaction hovered = null;
        int hx = 0;
        int hy = 0;
        double run = 0;
        for (Transaction t : txs) {
            run += t.signed();
            double v;
            if (!usingBalance) v = run;
            else if (t.balanceAfter != null) v = t.balanceAfter;
            else {
                Double b = Stats.balanceAt(store.balances(), t.time);
                if (b == null) continue;
                v = b;
            }
            int px = toX(t.time, t0, t1, left, right);
            int py = toY(v, vmin, vmax, top, bottom);
            int c = t.type == Transaction.Type.RECEIVED ? GREEN : RED;
            g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
            g.fill(px - 2, py - 2, px + 2, py + 2, c);
            if (Math.abs(mx - px) <= 3 && Math.abs(my - py) <= 3) {
                hovered = t;
                hx = px;
                hy = py;
            }
        }
        if (hovered != null) {
            g.outline(hx - 4, hy - 4, 8, 8, 0xFFFFFFFF);
            g.setComponentTooltipForNextFrame(font, tooltip(hovered), mx, my);
        }
    }

    private static List<Component> tooltip(Transaction t) {
        boolean recv = t.type == Transaction.Type.RECEIVED;
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal((recv ? "§aReceived from §f" : "§cSent to §f") + t.player));
        lines.add(Component.literal((recv ? "§a+" : "§c-") + "$" + Money.format(t.amount) + " §7(" + Money.formatFull(t.amount) + ")"));
        lines.add(Component.literal("§7" + formatTime(t.time, "yyyy-MM-dd HH:mm:ss")));
        if (t.balanceAfter != null) lines.add(Component.literal("§7Balance after: §f$" + Money.format(t.balanceAfter)));
        return lines;
    }

    private static int toX(long t, long t0, long t1, int left, int right) {
        return left + (int) Math.round((double) (t - t0) / (t1 - t0) * (right - left));
    }

    private static int toY(double v, double vmin, double vmax, int top, int bottom) {
        return bottom - (int) Math.round((v - vmin) / (vmax - vmin) * (bottom - top));
    }

    /** Draws a 1px line using small filled rectangles (the GUI only has axis-aligned fills). */
    private static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        if (x1 < x0) {
            int tx = x0; x0 = x1; x1 = tx;
            int ty = y0; y0 = y1; y1 = ty;
        }
        if (x0 == x1) {
            g.fill(x0, Math.min(y0, y1), x0 + 1, Math.max(y0, y1) + 1, color);
            return;
        }
        int prev = y0;
        for (int x = x0; x <= x1; x++) {
            int y = y0 + (int) Math.round((double) (y1 - y0) * (x - x0) / (x1 - x0));
            g.fill(x, Math.min(prev, y), x + 1, Math.max(prev, y) + 1, color);
            prev = y;
        }
    }

    // ------------------------------------------------------------------ stats panel

    private void drawStats(GuiGraphicsExtractor g, AccountStore store, List<Transaction> txs, long now, int x, int y, int w) {
        Stats.Totals tot = Stats.totals(txs);
        g.fill(x, y, x + w, y + 128, 0xA0000000);
        int ty = y + 5;
        g.text(font, "§lStats (" + range.label + ")", x + 5, ty, 0xFFFFFFFF, true);
        ty += 14;
        ty = stat(g, x, ty, w, "Received", "§a+$" + Money.format(tot.received()) + " §7(" + tot.receivedCount() + ")");
        ty = stat(g, x, ty, w, "Sent", "§c-$" + Money.format(tot.sent()) + " §7(" + tot.sentCount() + ")");
        double net = tot.net();
        ty = stat(g, x, ty, w, "Net", (net >= 0 ? "§a" : "§c") + Money.formatSigned(net));
        ty += 4;
        Double bal = store.lastBalance();
        ty = stat(g, x, ty, w, "Balance", bal == null ? "§7unknown" : "§f$" + Money.format(bal));
        Double start = range == TimeRange.ALL
                ? (store.balances().isEmpty() ? null : store.balances().get(0).balance)
                : Stats.balanceAt(store.balances(), range.start(now));
        if (bal != null && start != null) {
            double ch = bal - start;
            ty = stat(g, x, ty, w, "Change", (ch >= 0 ? "§a" : "§c") + Money.formatSigned(ch));
        }
        ty = stat(g, x, ty, w, "Today", colored(Stats.todayNet(store)));
        ty += 4;
        Goal goal = store.activeGoal();
        if (goal != null) {
            Double p = Stats.goalProgress(store, goal);
            g.text(font, "§e" + font.plainSubstrByWidth(goal.displayName(), w - 10), x + 5, ty, 0xFFFFFFFF, true);
            ty += 10;
            String txt = p == null ? "§7needs /bal" : "§f" + Money.format(Math.max(0, p)) + " / " + Money.format(goal.target)
                    + " §7(" + (int) Math.floor(Math.min(1, Math.max(0, p) / goal.target) * 100) + "%)";
            g.text(font, txt, x + 5, ty, 0xFFFFFFFF, true);
        } else {
            g.text(font, "§7No goal (set one in Settings)", x + 5, ty, 0xFFFFFFFF, true);
        }
    }

    private static String colored(double v) {
        return (v >= 0 ? "§a" : "§c") + Money.formatSigned(v);
    }

    private int stat(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.text(font, "§7" + label, x + 5, y, 0xFFFFFFFF, true);
        g.text(font, value, x + w - 5 - font.width(value), y, 0xFFFFFFFF, true);
        return y + 11;
    }

    // ------------------------------------------------------------------ history

    private List<Transaction> filtered(List<Transaction> inRange) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<Transaction> out = new ArrayList<>();
        for (int i = inRange.size() - 1; i >= 0; i--) { // newest first
            Transaction t = inRange.get(i);
            if (q.isEmpty() || (t.player != null && t.player.toLowerCase(Locale.ROOT).contains(q))) out.add(t);
        }
        return out;
    }

    private void drawHistory(GuiGraphicsExtractor g, List<Transaction> inRange, int x, int y, int w, int h) {
        List<Transaction> rows = filtered(inRange);
        g.fill(x, y, x + w, y + h, 0xA0000000);
        int cTime = x + 5;
        int cType = x + 92;
        int cPlayer = x + 150;
        boolean showBal = w >= 420; // narrow window: drop the balance column
        int cBal = x + w - 5;
        int cAmount = showBal ? x + Math.max(270, w / 2 + 40) : cBal;
        g.text(font, "§7Time", cTime, y + 4, 0xFFFFFFFF, false);
        g.text(font, "§7Type", cType, y + 4, 0xFFFFFFFF, false);
        g.text(font, "§7Player", cPlayer, y + 4, 0xFFFFFFFF, false);
        g.text(font, "§7Amount", cAmount - font.width("Amount"), y + 4, 0xFFFFFFFF, false);
        if (showBal) g.text(font, "§7Balance after", cBal - font.width("Balance after"), y + 4, 0xFFFFFFFF, false);
        g.fill(x + 3, y + 14, x + w - 3, y + 15, GRID);
        int visible = Math.max(1, (h - 32) / ROW_H);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));
        int ry = y + 18;
        for (int i = scroll; i < rows.size() && i < scroll + visible; i++) {
            Transaction t = rows.get(i);
            boolean recv = t.type == Transaction.Type.RECEIVED;
            if ((i & 1) == 0) g.fill(x + 2, ry - 1, x + w - 2, ry + ROW_H - 1, 0x18FFFFFF);
            g.text(font, formatTime(t.time, "MM-dd HH:mm"), cTime, ry, 0xFFDDDDDD, false);
            g.text(font, recv ? "Received" : "Sent", cType, ry, recv ? GREEN : RED, false);
            g.text(font, t.player, cPlayer, ry, 0xFFFFFFFF, false);
            String amt = (recv ? "+$" : "-$") + Money.format(t.amount);
            g.text(font, amt, cAmount - font.width(amt), ry, recv ? GREEN : RED, false);
            String bal = t.balanceAfter == null ? "—" : "$" + Money.format(t.balanceAfter);
            if (showBal) g.text(font, bal, cBal - font.width(bal), ry, 0xFFAAAAAA, false);
            ry += ROW_H;
        }
        String footer = rows.isEmpty() ? "No payments" + (search.isBlank() ? " in this range" : " match \"" + search + "\"")
                : rows.size() + " payments · scroll for more";
        if (rows.isEmpty()) g.centeredText(font, footer, x + w / 2, y + h / 2, 0xFFAAAAAA);
        else g.text(font, "§8" + footer, x + 5, y + h - 10, 0xFFFFFFFF, false);
    }

    // ------------------------------------------------------------------ top players

    private void drawPlayers(GuiGraphicsExtractor g, List<Transaction> inRange, int x, int y, int w) {
        int colW = (w - 8) / 2;
        drawTop(g, "Top players you paid", Stats.top(inRange, Transaction.Type.SENT, 10), RED, x, y, colW);
        drawTop(g, "Top players who paid you", Stats.top(inRange, Transaction.Type.RECEIVED, 10), GREEN, x + colW + 8, y, colW);
    }

    private void drawTop(GuiGraphicsExtractor g, String title, List<Stats.PlayerTotal> list, int color, int x, int y, int w) {
        g.fill(x, y, x + w, y + 20 + Math.max(1, list.size()) * ROW_H + 4, 0xA0000000);
        g.text(font, "§l" + title + " (" + range.label + ")", x + 5, y + 5, 0xFFFFFFFF, true);
        int ry = y + 20;
        if (list.isEmpty()) g.text(font, "§7Nobody yet", x + 5, ry, 0xFFFFFFFF, false);
        int i = 1;
        for (Stats.PlayerTotal p : list) {
            g.text(font, "§7" + i + ". §f" + p.player(), x + 5, ry, 0xFFFFFFFF, false);
            String amt = "$" + Money.format(p.amount()) + " §7(" + p.count() + "x)";
            g.text(font, amt, x + w - 5 - font.width(amt), ry, color, false);
            ry += ROW_H;
            i++;
        }
    }

    // ------------------------------------------------------------------ misc

    private static String formatTime(long t, String pattern) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern(pattern, Locale.ROOT));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == Tab.HISTORY) {
            scroll -= (int) Math.signum(sy) * 3;
            if (scroll < 0) scroll = 0;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public void onClose() {
        AccountStore.get().saveIfDirty();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
