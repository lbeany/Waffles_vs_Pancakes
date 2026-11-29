package dev.donutmoney.data;

/** A known balance at a moment in time: the points of the line chart. */
public class BalancePoint {
    public long time;
    public double balance;
    /** Where it came from: "chat" (/bal), "scoreboard", "tab", "payment" or "goal". */
    public String source;

    public BalancePoint() {}

    public BalancePoint(long time, double balance, String source) {
        this.time = time;
        this.balance = balance;
        this.source = source;
    }
}
