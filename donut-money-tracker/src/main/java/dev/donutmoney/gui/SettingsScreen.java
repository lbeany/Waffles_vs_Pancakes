package dev.donutmoney.gui;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dev.donutmoney.config.ModConfig;
import dev.donutmoney.data.AccountStore;
import dev.donutmoney.data.Goal;
import dev.donutmoney.data.Stats;
import dev.donutmoney.track.MessagePatterns;
import dev.donutmoney.track.MoneyTracker;
import dev.donutmoney.util.Money;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Settings: feature toggles, goal, regex patterns (with a test box) and data management. */
public class SettingsScreen extends Screen {
    private enum Tab { GENERAL, GOAL, PATTERNS, DATA }

    private static final int SLOTS = 5;
    private static Tab tab = Tab.GENERAL;
    private static MessagePatterns.Kind patternKind = MessagePatterns.Kind.SENT;

    private final Screen parent;

    // Goal tab state (kept across rebuilds)
    private String goalName = "";
    private String goalAmount = "";
    private Goal.Mode goalMode = Goal.Mode.BALANCE;
    private String goalMessage = "";

    // Patterns tab state
    private final List<EditBox> patternBoxes = new ArrayList<>();
    private String testText = "";

    // Data tab state
    private String dataMessage = "";
    private String serversText = String.join(", ", ModConfig.get().serverAddresses);

    public SettingsScreen(Screen parent) {
        super(Component.literal("Donut Money Tracker — Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        patternBoxes.clear();
        int x = width / 2 - 160;
        for (Tab t : Tab.values()) {
            String label = switch (t) {
                case GENERAL -> "General";
                case GOAL -> "Goal";
                case PATTERNS -> "Patterns";
                case DATA -> "Data";
            };
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                tab = t;
                rebuildWidgets();
            }).bounds(x, 20, 78, 18).build()).active = tab != t;
            x += 80;
        }
        switch (tab) {
            case GENERAL -> initGeneral();
            case GOAL -> initGoal();
            case PATTERNS -> initPatterns();
            case DATA -> initData();
        }
        addRenderableWidget(Button.builder(Component.literal("Open tracker"),
                b -> minecraft.gui.setScreen(new TrackerScreen(this))).bounds(width / 2 - 154, height - 24, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Edit HUD"),
                b -> minecraft.gui.setScreen(new HudEditScreen(this))).bounds(width / 2 - 50, height - 24, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 + 54, height - 24, 100, 20).build());
    }

    // ------------------------------------------------------------------ general

    private void initGeneral() {
        ModConfig c = ModConfig.get();
        int colW = 170;
        int x1 = width / 2 - colW - 4;
        int x2 = width / 2 + 4;
        int y = 46;
        int row = 22;
        toggle(x1, y, colW, "Track sent payments", () -> c.trackSent, v -> c.trackSent = v);
        toggle(x1, y + row, colW, "Track received payments", () -> c.trackReceived, v -> c.trackReceived = v);
        toggle(x1, y + 2 * row, colW, "Balance tracking", () -> c.trackBalance, v -> c.trackBalance = v);
        toggle(x1, y + 3 * row, colW, "  Read scoreboard", () -> c.readScoreboard, v -> c.readScoreboard = v);
        toggle(x1, y + 4 * row, colW, "  Read tab list", () -> c.readTabList, v -> c.readTabList = v);
        toggle(x1, y + 5 * row, colW, "Chart markers", () -> c.chartMarkers, v -> c.chartMarkers = v);

        toggle(x2, y, colW, "On-screen HUD", () -> c.hudEnabled, v -> c.hudEnabled = v);
        toggle(x2, y + row, colW, "Goal progress bar", () -> c.goalBarEnabled, v -> c.goalBarEnabled = v);
        toggle(x2, y + 2 * row, colW, "Notifications", () -> c.notifications, v -> c.notifications = v);
        toggle(x2, y + 3 * row, colW, "  HUD: show balance", () -> c.hudShowBalance, v -> c.hudShowBalance = v);
        toggle(x2, y + 4 * row, colW, "  HUD: show today", () -> c.hudShowToday, v -> c.hudShowToday = v);
        toggle(x2, y + 5 * row, colW, "  HUD only on Donut", () -> c.hudOnlyOnDonut, v -> c.hudOnlyOnDonut = v);
    }

    private void toggle(int x, int y, int w, String name, Supplier<Boolean> get, Consumer<Boolean> set) {
        addRenderableWidget(Button.builder(toggleText(name, get.get()), b -> {
            set.accept(!get.get());
            b.setMessage(toggleText(name, get.get()));
            ModConfig.save();
        }).bounds(x, y, w, 20).build());
    }

    private static Component toggleText(String name, boolean on) {
        return Component.literal(name + ": " + (on ? "§aON" : "§cOFF"));
    }

    // ------------------------------------------------------------------ goal

    private void initGoal() {
        AccountStore store = AccountStore.get();
        int x = width / 2 - 160;
        int y = 74;
        if (store.activeGoal() != null) {
            addRenderableWidget(Button.builder(Component.literal("Remove goal"), b -> {
                store.setGoal(null);
                goalMessage = "§7Goal removed.";
                rebuildWidgets();
            }).bounds(x + 240, 46, 80, 18).build());
        }
        EditBox name = new EditBox(font, x + 60, y, 260, 18, Component.literal("Goal name"));
        name.setMaxLength(40);
        name.setHint(Component.literal("optional, e.g. Elytra fund"));
        name.setValue(goalName);
        name.setResponder(s -> goalName = s);
        addRenderableWidget(name);
        EditBox amount = new EditBox(font, x + 60, y + 22, 100, 18, Component.literal("Goal amount"));
        amount.setMaxLength(24);
        amount.setHint(Component.literal("e.g. 50M"));
        amount.setValue(goalAmount);
        amount.setResponder(s -> goalAmount = s);
        addRenderableWidget(amount);
        Button mode = Button.builder(modeText(), b -> {
            goalMode = goalMode == Goal.Mode.BALANCE ? Goal.Mode.EARNED : Goal.Mode.BALANCE;
            b.setMessage(modeText());
        }).bounds(x + 164, y + 22, 156, 18).build();
        mode.setTooltip(Tooltip.create(Component.literal(
                "Total balance: progress is your whole balance. Earned since set: only money gained after you set the goal.")));
        addRenderableWidget(mode);
        addRenderableWidget(Button.builder(Component.literal("Set goal"), b -> setGoal())
                .bounds(x + 60, y + 44, 100, 18).build());
        if (!store.completedGoals().isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("Clear list"), b -> {
                store.clearCompletedGoals();
                rebuildWidgets();
            }).bounds(x + 240, y + 70, 80, 16).build());
        }
    }

    private Component modeText() {
        return Component.literal("Track: " + (goalMode == Goal.Mode.BALANCE ? "Total balance" : "Earned since set"));
    }

    private void setGoal() {
        AccountStore store = AccountStore.get();
        if (!store.hasAccount()) {
            goalMessage = "§cJoin Donut SMP once first so your account is known.";
            return;
        }
        OptionalDouble v = Money.parse(goalAmount);
        if (v.isEmpty() || v.getAsDouble() <= 0) {
            goalMessage = "§cEnter an amount like 50M, 2.5B or 750,000.";
            return;
        }
        Goal g = new Goal(goalName.trim(), v.getAsDouble(), goalMode, System.currentTimeMillis(), store.lastBalance());
        store.setGoal(g);
        goalMessage = "§aGoal set: " + g.displayName() + " — $" + Money.format(g.target);
        goalName = "";
        goalAmount = "";
        MoneyTracker.checkGoal();
        rebuildWidgets();
    }

    // ------------------------------------------------------------------ patterns

    private List<String> patternList(MessagePatterns.Kind k) {
        ModConfig c = ModConfig.get();
        return switch (k) {
            case SENT -> c.sentPatterns;
            case RECEIVED -> c.receivedPatterns;
            case BALANCE -> c.balancePatterns;
            case SCOREBOARD -> c.scoreboardPatterns;
        };
    }

    private static List<String> defaults(MessagePatterns.Kind k) {
        return switch (k) {
            case SENT -> ModConfig.Defaults.SENT;
            case RECEIVED -> ModConfig.Defaults.RECEIVED;
            case BALANCE -> ModConfig.Defaults.BALANCE;
            case SCOREBOARD -> ModConfig.Defaults.SCOREBOARD;
        };
    }

    private static boolean needsPlayer(MessagePatterns.Kind k) {
        return k == MessagePatterns.Kind.SENT || k == MessagePatterns.Kind.RECEIVED;
    }

    private void initPatterns() {
        int left = Math.max(8, width / 2 - 200);
        int right = Math.min(width - 8, width / 2 + 200);
        int x = left;
        for (MessagePatterns.Kind k : MessagePatterns.Kind.values()) {
            String label = switch (k) {
                case SENT -> "Sent";
                case RECEIVED -> "Received";
                case BALANCE -> "Balance (chat)";
                case SCOREBOARD -> "Scoreboard/Tab";
            };
            int w = font.width(label) + 12;
            addRenderableWidget(Button.builder(Component.literal(label), b -> {
                patternKind = k;
                rebuildWidgets();
            }).bounds(x, 44, w, 16).build()).active = patternKind != k;
            x += w + 2;
        }
        addRenderableWidget(Button.builder(Component.literal("Reset to defaults"), b -> {
            List<String> list = patternList(patternKind);
            list.clear();
            list.addAll(defaults(patternKind));
            applyPatterns();
            rebuildWidgets();
        }).bounds(right - 100, 44, 100, 16).build());

        List<String> list = patternList(patternKind);
        for (int i = 0; i < SLOTS; i++) {
            EditBox box = new EditBox(font, left, 64 + i * 20, right - left - 14, 17, Component.literal("Pattern " + (i + 1)));
            box.setMaxLength(1000);
            box.setHint(Component.literal("(empty)"));
            box.setValue(i < list.size() ? list.get(i) : "");
            box.moveCursorToStart(false);
            final int slot = i;
            box.setResponder(s -> onPatternEdited(slot, s));
            patternBoxes.add(box);
            addRenderableWidget(box);
        }
        EditBox test = new EditBox(font, left, 180, right - left, 17, Component.literal("Test"));
        test.setMaxLength(1000);
        test.setHint(Component.literal("Paste a chat or scoreboard line here to test all patterns"));
        test.setValue(testText);
        test.setResponder(s -> testText = s);
        addRenderableWidget(test);
    }

    private void onPatternEdited(int slot, String value) {
        List<String> list = patternList(patternKind);
        while (list.size() <= slot) list.add("");
        list.set(slot, value);
        applyPatterns();
    }

    /** Saves the edited patterns (empty slots dropped from the end) and recompiles them. */
    private void applyPatterns() {
        List<String> list = patternList(patternKind);
        while (!list.isEmpty() && list.get(list.size() - 1).isBlank()) list.remove(list.size() - 1);
        MessagePatterns.reload();
        ModConfig.save();
    }

    // ------------------------------------------------------------------ data

    private void initData() {
        int x = width / 2 - 160;
        EditBox servers = new EditBox(font, x + 110, 46, 210, 18, Component.literal("Server addresses"));
        servers.setMaxLength(300);
        servers.setValue(serversText);
        servers.setResponder(s -> {
            serversText = s;
            ModConfig.get().serverAddresses = new ArrayList<>(Arrays.stream(s.split(","))
                    .map(String::trim).filter(v -> !v.isEmpty()).toList());
            ModConfig.save();
            MoneyTracker.recheckServer();
        });
        addRenderableWidget(servers);
        AccountStore store = AccountStore.get();
        Button export = addRenderableWidget(Button.builder(Component.literal("Export history to CSV"), b -> {
            try {
                Path out = store.exportCsv();
                dataMessage = "§aSaved: config/donutmoney/exports/" + out.getFileName();
            } catch (Exception e) {
                dataMessage = "§cExport failed: " + e.getMessage();
            }
        }).bounds(x, 120, 158, 20).build());
        Button clear = addRenderableWidget(Button.builder(Component.literal("§cClear history..."), b ->
                minecraft.gui.setScreen(new ConfirmScreen(yes -> {
                    if (yes) {
                        store.clearHistory();
                        dataMessage = "§aHistory cleared.";
                    }
                    minecraft.gui.setScreen(this);
                }, Component.literal("Clear all payment and balance history?"),
                        Component.literal("This deletes every saved payment and balance point for this account. "
                                + "Goals are kept. This cannot be undone (export to CSV first if you want a copy).")))
        ).bounds(x + 162, 120, 158, 20).build());
        export.active = store.hasAccount();
        clear.active = store.hasAccount();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.centeredText(font, title.getString(), width / 2, 6, 0xFFFFFFFF);
        switch (tab) {
            case GENERAL -> g.centeredText(font, "§7Open this screen with M (change it in Options → Controls).",
                    width / 2, 46 + 6 * 22 + 4, 0xFFFFFFFF);
            case GOAL -> drawGoal(g);
            case PATTERNS -> drawPatterns(g);
            case DATA -> drawData(g);
        }
    }

    private void drawGoal(GuiGraphicsExtractor g) {
        AccountStore store = AccountStore.get();
        int x = width / 2 - 160;
        Goal goal = store.activeGoal();
        if (goal != null) {
            Double p = Stats.goalProgress(store, goal);
            String prog = p == null ? "balance unknown (use /bal)"
                    : Money.format(Math.max(0, p)) + " / " + Money.format(goal.target) + " — "
                    + (int) Math.floor(Math.min(1, Math.max(0, p) / goal.target) * 100) + "%";
            g.text(font, "§eActive: §f" + goal.displayName() + " §7(" + (goal.mode == Goal.Mode.BALANCE ? "balance" : "earned") + ")",
                    x, 46, 0xFFFFFFFF, true);
            g.text(font, "§7" + prog, x, 57, 0xFFFFFFFF, true);
        } else {
            g.text(font, "§7No active goal. Set one below.", x, 50, 0xFFFFFFFF, true);
        }
        g.text(font, "Name", x, 74 + 5, 0xFFDDDDDD, false);
        g.text(font, "Amount", x, 96 + 5, 0xFFDDDDDD, false);
        g.text(font, goalMessage, x + 166, 118 + 5, 0xFFFFFFFF, true);

        int y = 74 + 72;
        g.text(font, "§lCompleted goals", x, y, 0xFFFFFFFF, true);
        y += 12;
        List<Goal> done = store.completedGoals();
        if (done.isEmpty()) g.text(font, "§7None yet", x, y, 0xFFFFFFFF, false);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
        int maxRows = Math.max(1, (height - 30 - y) / 10);
        for (int i = 0; i < done.size() && i < maxRows; i++) {
            Goal d = done.get(i);
            String date = d.completedAt == null ? "?" : LocalDateTime.ofInstant(Instant.ofEpochMilli(d.completedAt), ZoneId.systemDefault()).format(fmt);
            g.text(font, "§a✔ §f" + d.displayName() + " §7$" + Money.format(d.target) + " · " + date, x, y, 0xFFFFFFFF, false);
            y += 10;
        }
    }

    private void drawPatterns(GuiGraphicsExtractor g) {
        int left = Math.max(8, width / 2 - 200);
        int right = Math.min(width - 8, width / 2 + 200);
        String firstError = null;
        for (int i = 0; i < patternBoxes.size(); i++) {
            String v = patternBoxes.get(i).getValue();
            String err = MessagePatterns.validate(v, needsPlayer(patternKind));
            int y = 64 + i * 20 + 4;
            if (v.isBlank()) continue;
            g.text(font, err == null ? "§a✔" : "§c✘", right - 9, y, 0xFFFFFFFF, true);
            if (err != null && firstError == null) firstError = "Pattern " + (i + 1) + ": " + err;
        }
        String help = firstError != null ? "§c" + firstError
                : "§7Groups: (?<amount>...)" + (needsPlayer(patternKind) ? " and (?<player>...)" : "")
                + " · ignores case, colours, small caps";
        g.text(font, font.plainSubstrByWidth(help, right - left), left, 166, 0xFFFFFFFF, false);

        if (!testText.isBlank()) {
            MessagePatterns.Match m = MessagePatterns.matchAny(testText);
            String result;
            if (m == null) {
                result = "§c✘ No pattern matched §7(tested: \"" + Money.normalize(testText) + "\")";
            } else {
                result = "§a✔ " + switch (m.kind()) {
                    case SENT -> "Sent";
                    case RECEIVED -> "Received";
                    case BALANCE -> "Balance (chat)";
                    case SCOREBOARD -> "Balance (scoreboard/tab)";
                } + (m.player() != null ? " §7player=§f" + m.player() : "")
                        + " §7amount=§f" + m.amountText() + " §7= §f" + Money.formatFull(m.amount());
            }
            g.text(font, font.plainSubstrByWidth(result, right - left), left, 200, 0xFFFFFFFF, true);
        }
    }

    private void drawData(GuiGraphicsExtractor g) {
        AccountStore store = AccountStore.get();
        int x = width / 2 - 160;
        g.text(font, "Server addresses", x, 51, 0xFFDDDDDD, false);
        g.text(font, "§7Tracking runs only when the address contains one of these.", x, 68, 0xFFFFFFFF, false);
        g.text(font, MoneyTracker.isOnDonut() ? "§aConnected to a tracked server" : "§7Not on a tracked server right now",
                x, 80, 0xFFFFFFFF, false);
        if (store.hasAccount()) {
            g.text(font, "§7Payments: §f" + store.transactions().size() + "  §7Balance points: §f" + store.balances().size()
                    + "  §7Goals done: §f" + store.completedGoals().size(), x, 96, 0xFFFFFFFF, false);
            g.text(font, "§7Files: config/donutmoney/accounts/<your uuid>/", x, 107, 0xFFFFFFFF, false);
        } else {
            g.text(font, "§7No account loaded yet: join Donut SMP once.", x, 96, 0xFFFFFFFF, false);
        }
        g.text(font, dataMessage, x, 146, 0xFFFFFFFF, true);
    }

    @Override
    public void onClose() {
        ModConfig.save();
        MessagePatterns.reload();
        AccountStore.get().saveIfDirty();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
