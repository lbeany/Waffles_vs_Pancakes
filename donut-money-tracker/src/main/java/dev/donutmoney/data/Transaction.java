package dev.donutmoney.data;

/** One payment. Stored as-is in history.json. */
public class Transaction {
    public enum Type { SENT, RECEIVED }

    /** Epoch milliseconds. */
    public long time;
    public Type type;
    /** The other player. */
    public String player;
    public double amount;
    /** Your balance right after the payment, or null if it wasn't known yet. */
    public Double balanceAfter;

    public Transaction() {}

    public Transaction(long time, Type type, String player, double amount, Double balanceAfter) {
        this.time = time;
        this.type = type;
        this.player = player;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
    }

    /** +amount for received, -amount for sent. */
    public double signed() {
        return type == Type.RECEIVED ? amount : -amount;
    }
}
