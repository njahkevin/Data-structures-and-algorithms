package supermarket.benchmark;

import java.util.Arrays;

public class Statistics {

    private Statistics() {}

    public static double mean(double[] values) {
        double total = 0;
        for (double value : values) total += value;
        return values.length == 0 ? 0 : total / values.length;
    }

    // how spread out a sample is, 0 if there are fewer than 2
    public static double standardDeviation(double[] values) {
        if (values.length < 2) return 0;
        double mean = mean(values);
        double total = 0;
        for (double value : values) total += (value - mean) * (value - mean);
        return Math.sqrt(total / (values.length - 1));
    }

    // part is 0 to 1, 0.5 is the median, values in between are worked out in proportion
    public static double percentile(double[] values, double part) {
        if (values.length == 0 || part < 0 || part > 1) {
            throw new IllegalArgumentException("Needs at least one value, and a part from 0 to 1");
        }
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        double position = part * (sorted.length - 1);
        int below = (int) position;
        int above = Math.min(below + 1, sorted.length - 1);
        return sorted[below] + (sorted[above] - sorted[below]) * (position - below);
    }
}
