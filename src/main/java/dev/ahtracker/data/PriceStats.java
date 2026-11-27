package dev.ahtracker.data;

import java.util.Arrays;
import java.util.List;

/** Average / lowest / median unit price over a time window. */
public record PriceStats(int count, double average, double lowest, double median) {
    public static final PriceStats EMPTY = new PriceStats(0, 0, 0, 0);

    public boolean isEmpty() {
        return count == 0;
    }

    public static PriceStats of(List<PriceEntry> entries) {
        if (entries.isEmpty()) return EMPTY;
        double[] v = new double[entries.size()];
        double sum = 0;
        for (int i = 0; i < v.length; i++) {
            v[i] = entries.get(i).unitPrice();
            sum += v[i];
        }
        Arrays.sort(v);
        int n = v.length;
        double median = (n % 2 == 1) ? v[n / 2] : (v[n / 2 - 1] + v[n / 2]) / 2.0;
        return new PriceStats(n, sum / n, v[0], median);
    }
}
