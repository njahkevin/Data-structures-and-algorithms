package supermarket.demand;

import supermarket.algorithms.MergeSort;
import supermarket.model.Product;
import supermarket.model.Store;
import supermarket.model.StockRecord;
import supermarket.service.DaySeries;
import supermarket.service.DemandTracker;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// looks for patterns in sales using counting, sorting and simple rules
// reads the daily totals the tracker keeps, never the sales history
// sales arent the same as demand, a store that ran out sold nothing but may have wanted to
// P = products, S = stores
public class DemandAnalyzer {

    // trends
    private static final int MIN_WEEKS = 3;
    private static final int MAX_WEEKS = 6;
    private static final double TREND_THRESHOLD = 0.03; // 3% a week either way

    // unusual increases
    private static final int INCREASE_DAYS = 14;        // how far back to look
    private static final int COMPARE_WEEKS = 4;         // each day is compared to the same weekday before it
    private static final double INCREASE_TIMES = 2.0;
    private static final int INCREASE_UNITS = 5;        // ignores tiny numbers, 1 to 2 isnt news
    private static final int INCREASE_MIN_DAYS = 2;     // one odd day isnt news either

    public static final double SHORTAGE_DAYS = 3;

    private final SupermarketNetwork network;
    private final RequestManager manager;
    private final DemandTracker demand;

    public DemandAnalyzer(SupermarketNetwork network, RequestManager manager) {
        this.network = network;
        this.manager = manager;
        this.demand = network.getDemand();
    }

    // ==================== PRODUCTS ====================

    // best seller first, the top fifth are high and the bottom fifth are low
    // O(P log P)
    public List<ProductDemand> products() {
        List<Product> products = new ArrayList<>(network.getProducts());
        MergeSort.sort(products, Comparator.comparingLong((Product p) -> soldRecently(p)).reversed()
                .thenComparing(Product::getProductId));

        int fifth = products.size() / 5;
        List<ProductDemand> result = new ArrayList<>();
        for (int i = 0; i < products.size(); i++) {
            Product product = products.get(i);
            long units = soldRecently(product);
            Level level = i < fifth ? Level.HIGH : i >= products.size() - fifth ? Level.LOW : Level.NORMAL;

            double change = weeklyChange(demand.getProductSeries(product.getProductId()));
            result.add(new ProductDemand(product.getProductId(), units,
                    (double) units / demand.windowDays(), level, trendFor(change), change));
        }
        return result;
    }

    // O(P log k), for when only a few are wanted
    public List<Product> highest(int k) {
        return TopK.first(network.getProducts(), k,
                Comparator.comparingLong((Product p) -> soldRecently(p)).reversed().thenComparing(Product::getProductId));
    }

    public List<Product> lowest(int k) {
        return TopK.first(network.getProducts(), k,
                Comparator.comparingLong((Product p) -> soldRecently(p)).thenComparing(Product::getProductId));
    }

    private long soldRecently(Product product) {
        return demand.recent(demand.getProductSeries(product.getProductId()));
    }

    // the typical change from week to week, as a fraction of a typical week, NaN if it cant be told
    // whole weeks so weekends cancel out
    // the middle of every pair of weeks slope (theil-sen), so one freak week doesnt look like a trend
    private double weeklyChange(DaySeries series) {
        int today = network.getCurrentDay();
        int weeks = Math.min(MAX_WEEKS, today / 7);
        if (weeks < MIN_WEEKS) return Double.NaN;

        double[] totals = weeklyTotals(series, weeks);
        double typical = median(totals);
        if (typical == 0) return Double.NaN;

        double[] slopes = new double[weeks * (weeks - 1) / 2];
        int count = 0;
        for (int i = 0; i < weeks; i++) {
            for (int j = i + 1; j < weeks; j++) {
                slopes[count++] = (totals[j] - totals[i]) / (j - i);
            }
        }
        return median(slopes) / typical;
    }

    private Trend trendFor(double change) {
        if (Double.isNaN(change)) return Trend.UNKNOWN;
        if (change >= TREND_THRESHOLD) return Trend.RISING;
        if (change <= -TREND_THRESHOLD) return Trend.FALLING;
        return Trend.STEADY;
    }

    // oldest first, ending yesterday
    public double[] weeklyTotals(DaySeries series, int weeks) {
        int today = network.getCurrentDay();
        double[] totals = new double[weeks];
        for (int i = 0; i < weeks; i++) {
            int start = today - 7 * (weeks - i);
            totals[i] = series.sum(start, start + 7);
        }
        return totals;
    }

    // ==================== STORES AND WEEKDAYS ====================

    // busiest first
    // O(S log S)
    public List<StoreDemand> stores() {
        int count = network.getStores().size();
        double average = count == 0 ? 0 : demand.totalDailyDemand() / count;

        List<StoreDemand> result = new ArrayList<>();
        for (Store store : network.getStores()) {
            long units = demand.recent(demand.getStoreSeries(store.getId()));
            double perDay = (double) units / demand.windowDays();
            result.add(new StoreDemand(store.getId(), units, perDay, average == 0 ? 0 : perDay / average - 1));
        }
        MergeSort.sort(result, Comparator.comparingLong(StoreDemand::units).reversed().thenComparing(StoreDemand::storeId));
        return result;
    }

    // monday first, empty until theres a full week
    // only whole weeks, or some weekdays would be counted more often
    public List<WeekdayDemand> weekdays() {
        int today = network.getCurrentDay();
        int weeks = demand.windowDays() / 7;
        List<WeekdayDemand> result = new ArrayList<>();
        if (weeks == 0) return result;

        long[] totals = new long[7];
        long sum = 0;
        for (int day = today - 7 * weeks; day < today; day++) {
            totals[day % 7] += demand.getTotalSeries().get(day);
            sum += demand.getTotalSeries().get(day);
        }

        double average = (double) sum / (7 * weeks);
        for (int weekday = 0; weekday < 7; weekday++) {
            double perDay = (double) totals[weekday] / weeks;
            result.add(new WeekdayDemand(weekday, perDay, average == 0 ? 0 : perDay / average - 1));
        }
        return result;
    }

    // ==================== UNUSUAL INCREASES ====================

    // biggest first
    // O(S * P), checks every product at every store because any of them could have jumped
    public List<Increase> increases() {
        List<Increase> result = new ArrayList<>();
        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) {
                findIncreases(store.getId(), product.getProductId(), result);
            }
        }
        MergeSort.sort(result, Comparator.comparingDouble(Increase::times).reversed()
                .thenComparing(Increase::storeId).thenComparing(Increase::productId)
                .thenComparingInt(Increase::startDay));
        return result;
    }

    private void findIncreases(String storeId, String productId, List<Increase> result) {
        DaySeries series = demand.getSeries(storeId, productId);
        int today = network.getCurrentDay();
        int start = -1;
        long sold = 0;
        double usual = 0;

        // one past the end, so a run still going yesterday is closed off too
        for (int day = Math.max(0, today - INCREASE_DAYS); day <= today; day++) {
            double normal = day < today ? usualFor(series, day) : 0;
            boolean high = normal > 0 && series.get(day) >= normal * INCREASE_TIMES
                    && series.get(day) - normal >= INCREASE_UNITS;

            if (high) {
                if (start == -1) start = day;
                sold += series.get(day);
                usual += normal;
            } else if (start != -1) {
                if (day - start >= INCREASE_MIN_DAYS) {
                    result.add(new Increase(storeId, productId, start, day - 1, sold, usual));
                }
                start = -1;
                sold = 0;
                usual = 0;
            }
        }
    }

    // the middle of the same weekday in the weeks before, 0 if there are fewer than 2 to go on
    private double usualFor(DaySeries series, int day) {
        int weeks = Math.min(COMPARE_WEEKS, day / 7);
        if (weeks < 2) return 0;

        double[] before = new double[weeks];
        for (int i = 0; i < weeks; i++) {
            before[i] = series.get(day - 7 * (i + 1));
        }
        return median(before);
    }

    // ==================== SHORTAGES ====================

    // soonest first
    // O(S * P), the low stock lookup cant be used because reorder levels are fixed and demand isnt
    public List<ShortageRisk> shortages() {
        List<ShortageRisk> result = new ArrayList<>();
        for (Store store : network.getStores()) {
            for (StockRecord record : store.getStockRecords()) {
                String productId = record.getProductId();
                double perDay = expectedPerDay(store.getId(), productId);
                if (perDay == 0) continue;

                double daysLeft = record.getQuantity() / perDay;
                if (daysLeft >= SHORTAGE_DAYS) continue;

                long centreStock = network.getProduct(productId).isAvailable() ? network.getCentreTotal(productId) : 0;
                result.add(new ShortageRisk(store.getId(), productId, record.getQuantity(), perDay, daysLeft,
                        manager.getOwed(store.getId(), productId), centreStock));
            }
        }
        MergeSort.sort(result, Comparator.comparingDouble(ShortageRisk::daysLeft)
                .thenComparing(Comparator.comparingDouble(ShortageRisk::perDay).reversed())
                .thenComparing(ShortageRisk::storeId).thenComparing(ShortageRisk::productId));
        return result;
    }

    // the faster of the last week and the last 28 days
    // the week notices a jump, and the 28 days covers for a week spent out of stock
    private double expectedPerDay(String storeId, String productId) {
        int today = network.getCurrentDay();
        int days = Math.max(1, Math.min(7, today));
        double week = (double) demand.getSeries(storeId, productId).sum(today - days, today) / days;
        return Math.max(week, demand.dailyDemand(storeId, productId));
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        MergeSort.sort(sorted);
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }
}
