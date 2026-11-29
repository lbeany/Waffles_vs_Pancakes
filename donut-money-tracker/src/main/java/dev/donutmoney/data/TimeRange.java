package dev.donutmoney.data;

/** The range buttons of the tracker screen. */
public enum TimeRange {
    HOUR("1h", 3_600_000L),
    DAY("24h", 86_400_000L),
    WEEK("7d", 7 * 86_400_000L),
    MONTH("30d", 30 * 86_400_000L),
    ALL("All", Long.MAX_VALUE);

    public final String label;
    public final long millis;

    TimeRange(String label, long millis) {
        this.label = label;
        this.millis = millis;
    }

    /** Start of the range, ending now. */
    public long start(long now) {
        return this == ALL ? Long.MIN_VALUE : now - millis;
    }

    public static TimeRange parse(String s) {
        try {
            return valueOf(s);
        } catch (Exception e) {
            return DAY;
        }
    }
}
