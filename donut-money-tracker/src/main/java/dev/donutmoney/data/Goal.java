package dev.donutmoney.data;

/** A money goal. The active one lives in goals.json, completed ones are moved to its history. */
public class Goal {
    public enum Mode {
        /** Progress = your current balance. */
        BALANCE,
        /** Progress = money gained since the goal was set. */
        EARNED
    }

    public String name = "";
    public double target;
    public Mode mode = Mode.BALANCE;
    public long createdAt;
    /** Balance when the goal was set (EARNED mode); filled in by the first known balance if unknown. */
    public Double startBalance;
    /** Set once the goal is reached. */
    public Long completedAt;

    public Goal() {}

    public Goal(String name, double target, Mode mode, long createdAt, Double startBalance) {
        this.name = name == null ? "" : name;
        this.target = target;
        this.mode = mode;
        this.createdAt = createdAt;
        this.startBalance = startBalance;
    }

    public String displayName() {
        return name == null || name.isBlank() ? "Goal" : name;
    }
}
