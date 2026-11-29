package dev.donutmoney.track;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.donutmoney.DonutMoneyClient;
import dev.donutmoney.config.ModConfig;
import dev.donutmoney.data.AccountStore;
import dev.donutmoney.data.BalancePoint;
import dev.donutmoney.data.Goal;
import dev.donutmoney.data.Stats;
import dev.donutmoney.data.Transaction;
import dev.donutmoney.mixin.PlayerTabOverlayAccessor;
import dev.donutmoney.util.Money;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Reads incoming system chat messages, the sidebar scoreboard and the tab list, and records
 * payments and balances. Strictly read-only: it never sends chat, commands or packets.
 */
public final class MoneyTracker {
    private MoneyTracker() {}

    private static final SystemToast.SystemToastId PAYMENT_TOAST = new SystemToast.SystemToastId(4000L);
    private static final SystemToast.SystemToastId GOAL_TOAST = new SystemToast.SystemToastId(8000L);

    private static boolean onDonut;
    private static int pollTimer;
    private static String lastScoreboardText = "";

    public static void register() {
        // Only GAME (system) messages: payment confirmations come from the server, and this keeps
        // other players from faking a payment by typing it in normal (signed) player chat.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return; // action bar
            onSystemMessage(message.getString());
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
            onDonut = isDonutServer(mc.getCurrentServer());
            lastScoreboardText = "";
            if (onDonut) {
                AccountStore.get().ensureAccount(mc.getUser().getProfileId(), mc.getUser().getName());
                DonutMoneyClient.LOGGER.info("Connected to Donut SMP: money tracking active");
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            onDonut = false;
            AccountStore.get().saveNow();
        });
    }

    /** True while connected to a server whose address matches the config list. */
    public static boolean isOnDonut() {
        return onDonut;
    }

    /** Re-checks the address (e.g. after the server list in the config was edited). */
    public static void recheckServer() {
        Minecraft mc = Minecraft.getInstance();
        onDonut = mc.level != null && isDonutServer(mc.getCurrentServer());
        if (onDonut) AccountStore.get().ensureAccount(mc.getUser().getProfileId(), mc.getUser().getName());
    }

    public static boolean isDonutServer(ServerData data) {
        if (data == null || data.ip == null) return false;
        String ip = data.ip.toLowerCase(Locale.ROOT).trim();
        for (String s : ModConfig.get().serverAddresses) {
            if (s != null && !s.isBlank() && ip.contains(s.toLowerCase(Locale.ROOT).trim())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ chat

    private static void onSystemMessage(String text) {
        if (!onDonut) return;
        MessagePatterns.Match m = MessagePatterns.matchChat(text);
        if (m == null) return;
        ModConfig cfg = ModConfig.get();
        AccountStore store = AccountStore.get();
        long now = System.currentTimeMillis();
        switch (m.kind()) {
            case SENT, RECEIVED -> {
                boolean sent = m.kind() == MessagePatterns.Kind.SENT;
                if (sent ? !cfg.trackSent : !cfg.trackReceived) return;
                Double before = store.lastBalance();
                Double after = before == null ? null : before + (sent ? -m.amount() : m.amount());
                if (after != null && after < 0) after = 0.0;
                Transaction t = new Transaction(now, sent ? Transaction.Type.SENT : Transaction.Type.RECEIVED,
                        m.player(), m.amount(), after);
                store.addTransaction(t);
                if (cfg.notifications) {
                    toast(PAYMENT_TOAST,
                            Component.literal(sent ? "§cSent $" + Money.format(m.amount()) : "§aReceived $" + Money.format(m.amount())),
                            Component.literal((sent ? "to " : "from ") + m.player()
                                    + (after != null ? " · Balance $" + Money.format(after) : "")));
                }
                checkGoal();
            }
            case BALANCE -> {
                if (cfg.trackBalance) recordBalance(m.amount(), Money.precision(m.amountText()), "chat");
            }
            default -> { }
        }
    }

    /**
     * Records a balance reading unless it agrees with what we already know. Displays like
     * "1.23M" are rounded, so a reading within half of its last digit doesn't overwrite a more
     * exact tracked value.
     */
    public static void recordBalance(double value, double precision, String source) {
        AccountStore store = AccountStore.get();
        Double last = store.lastBalance();
        if (last != null && Math.abs(last - value) <= precision / 2 + 1e-6) return;
        store.addBalance(new BalancePoint(System.currentTimeMillis(), value, source));
        Goal g = store.activeGoal();
        if (g != null && g.mode == Goal.Mode.EARNED && g.startBalance == null) {
            g.startBalance = value;
            store.goalsChanged();
        }
        checkGoal();
    }

    // ------------------------------------------------------------------ scoreboard / tab list

    /** Called every client tick. Polls the sidebar and tab list once per second. */
    public static void tick(Minecraft mc) {
        if (!onDonut || mc.level == null || ++pollTimer < 20) return;
        pollTimer = 0;
        ModConfig cfg = ModConfig.get();
        if (!cfg.trackBalance) return;
        List<String> lines = new ArrayList<>();
        if (cfg.readScoreboard) lines.addAll(sidebarLines(mc.level.getScoreboard()));
        if (cfg.readTabList) {
            PlayerTabOverlayAccessor tab = (PlayerTabOverlayAccessor) mc.gui.hud.getTabList();
            addLines(lines, tab.donutmoney$getHeader());
            addLines(lines, tab.donutmoney$getFooter());
        }
        for (String line : lines) {
            MessagePatterns.Match m = MessagePatterns.matchScoreboard(line);
            if (m == null) continue;
            String key = line.trim();
            if (!key.equals(lastScoreboardText)) {
                lastScoreboardText = key;
                recordBalance(m.amount(), Money.precision(m.amountText()), "scoreboard");
            }
            return; // first matching line wins
        }
    }

    private static void addLines(List<String> out, Component c) {
        if (c == null) return;
        for (String s : c.getString().split("\n")) if (!s.isBlank()) out.add(s);
    }

    /** The text of every visible sidebar line, as the player sees it. */
    private static List<String> sidebarLines(Scoreboard sb) {
        List<String> out = new ArrayList<>();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return out;
        for (PlayerScoreEntry e : sb.listPlayerScores(obj)) {
            if (e.isHidden()) continue;
            Component text;
            if (e.display() != null) {
                text = e.display();
            } else {
                PlayerTeam team = sb.getPlayersTeam(e.owner());
                text = PlayerTeam.formatNameForTeam(team, Component.literal(e.owner()));
            }
            out.add(text.getString());
        }
        return out;
    }

    // ------------------------------------------------------------------ goals

    /** Completes the active goal if its target has been reached. */
    public static void checkGoal() {
        AccountStore store = AccountStore.get();
        Goal g = store.activeGoal();
        if (g == null || g.target <= 0) return;
        Double progress = Stats.goalProgress(store, g);
        if (progress == null || progress < g.target) return;
        store.completeActiveGoal(System.currentTimeMillis());
        toast(GOAL_TOAST, Component.literal("§6Goal reached!"),
                Component.literal(g.displayName() + " · $" + Money.format(g.target)));
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f));
    }

    private static void toast(SystemToast.SystemToastId id, Component title, Component body) {
        Minecraft mc = Minecraft.getInstance();
        SystemToast.addOrUpdate(mc.gui.toastManager(), id, title, body);
    }
}
