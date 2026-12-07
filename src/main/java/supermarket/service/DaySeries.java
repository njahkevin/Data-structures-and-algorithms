package supermarket.service;

import java.util.Arrays;

// units sold on each day, the array index is the day
public class DaySeries {

    private long[] units = new long[32];

    // O(1) on average, the array doubles when it runs out
    void add(int day, long amount) {
        if (day >= units.length) {
            units = Arrays.copyOf(units, Math.max(day + 1, units.length * 2));
        }
        units[day] += amount;
    }

    // 0 for days with no sales
    public long get(int day) {
        return day < 0 || day >= units.length ? 0 : units[day];
    }

    // from is included, to isnt
    public long sum(int from, int to) {
        long total = 0;
        for (int day = Math.max(0, from); day < Math.min(to, units.length); day++) {
            total += units[day];
        }
        return total;
    }
}
