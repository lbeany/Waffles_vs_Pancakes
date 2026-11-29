package dev.donutmoney.data;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Numbers derived from the history: totals, top players, balance at a time, goal progress. */
public final class Stats {
    private Stats() {}

    public record Totals(double sent, double received, int sentCount, int receivedCount) {
        public double net() {
            return received - sent;
        }
    }

    public record PlayerTotal(String player, double amount, int count) {}

    public static List<Transaction> between(List<Transaction> all, long from, long to) {
        List<Transaction> out = new ArrayList<>();
        for (Transaction t : all) if (t.time >= from && t.time <= to) out.add(t);
        return out;
    }

    public static Totals totals(List<Transaction> list) {
        double sent = 0;
        double recv = 0;
        int sc = 0;
        int rc = 0;
        for (Transaction t : list) {
            if (t.type == Transaction.Type.SENT) {
                sent += t.amount;
                sc++;
            } else {
                recv += t.amount;
                rc++;
            }
        }
        return new Totals(sent, recv, sc, rc);
    }

    /** Top players by total amount for one payment direction, biggest first. */
    public static List<PlayerTotal> top(List<Transaction> list, Transaction.Type type, int limit) {
        Map<String, double[]> sums = new HashMap<>();
        Map<String, String> displayNames = new HashMap<>();
        for (Transaction t : list) {
            if (t.type != type || t.player == null) continue;
            String key = t.player.toLowerCase(Locale.ROOT);
            displayNames.putIfAbsent(key, t.player);
            double[] s = sums.computeIfAbsent(key, k -> new double[2]);
            s[0] += t.amount;
            s[1]++;
        }
        return sums.entrySet().stream()
                .map(e -> new PlayerTotal(displayNames.get(e.getKey()), e.getValue()[0], (int) e.getValue()[1]))
                .sorted(Comparator.comparingDouble(PlayerTotal::amount).reversed())
                .limit(limit)
                .toList();
    }

    /** Last known balance at or before {@code time}, or null. */
    public static Double balanceAt(List<BalancePoint> points, long time) {
        Double result = null;
        for (BalancePoint p : points) {
            if (p.time > time) break;
            result = p.balance;
        }
        return result;
    }

    /** Start of today (local time) in epoch ms. */
    public static long startOfToday() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /**
     * Today's change: current balance minus the balance at midnight when both are known,
     * otherwise received minus sent payments since midnight.
     */
    public static double todayNet(AccountStore store) {
        long midnight = startOfToday();
        Double before = balanceAt(store.balances(), midnight);
        Double now = store.lastBalance();
        if (before != null && now != null) return now - before;
        return totals(between(store.transactions(), midnight, Long.MAX_VALUE)).net();
    }

    /** Progress towards a goal, or null if it can't be worked out yet (balance never seen). */
    public static Double goalProgress(AccountStore store, Goal g) {
        if (g == null) return null;
        Double bal = store.lastBalance();
        if (g.mode == Goal.Mode.BALANCE) return bal;
        if (bal != null && g.startBalance != null) return bal - g.startBalance;
        // No balance known: count payments since the goal was set.
        return totals(between(store.transactions(), g.createdAt, Long.MAX_VALUE)).net();
    }
}
