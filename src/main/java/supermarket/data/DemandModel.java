package supermarket.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// how many customers want, before noise and before running out of stock
// used for the history and for trading, so sales carry on the way they were going
public class DemandModel {

    public static final double SPIKE_FACTOR = 3.0;

    // day 0 is a monday, weekends sell more
    private static final double[] WEEKDAY_FACTOR = {0.90, 0.85, 0.90, 1.00, 1.15, 1.35, 1.20};

    // trends level off, or they would grow forever
    private static final int MAX_TREND_WEEKS = 12;

    private final Map<String, Double> baseDemand = new HashMap<>();
    private final Map<String, Double> weeklyTrend = new HashMap<>();
    private final Map<String, Double> storeSize = new HashMap<>();
    private final Map<String, List<Spike>> spikesByPair = new HashMap<>();

    void addProduct(String productId, double base, double trend) {
        baseDemand.put(productId, base);
        weeklyTrend.put(productId, trend);
    }

    void addStore(String storeId, double size) {
        storeSize.put(storeId, size);
    }

    public void addSpike(Spike spike) {
        spikesByPair.computeIfAbsent(key(spike.storeId(), spike.productId()), k -> new ArrayList<>()).add(spike);
    }

    // an average day, without trends, weekdays or spikes
    double averageDay(String storeId, String productId) {
        return baseDemand.get(productId) * storeSize.get(storeId);
    }

    double getBaseDemand(String productId) { return baseDemand.get(productId); }
    double getStoreSize(String storeId) { return storeSize.get(storeId); }

    public double expected(String storeId, String productId, int day) {
        int weeks = Math.min(day / 7, MAX_TREND_WEEKS);
        double expected = averageDay(storeId, productId) * WEEKDAY_FACTOR[day % 7]
                * Math.pow(weeklyTrend.get(productId), weeks);

        for (Spike spike : spikesByPair.getOrDefault(key(storeId, productId), List.of())) {
            if (day >= spike.startDay() && day <= spike.endDay()) {
                return expected * SPIKE_FACTOR; // overlapping spikes dont stack
            }
        }
        return expected;
    }

    // up to 25% noise either way, random is 0 to 1
    static int withNoise(double expected, double random) {
        return (int) Math.round(expected * (0.75 + 0.5 * random));
    }

    private static String key(String storeId, String productId) {
        return storeId + "|" + productId;
    }
}
