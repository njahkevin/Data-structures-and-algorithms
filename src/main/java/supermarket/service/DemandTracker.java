package supermarket.service;

import supermarket.model.SaleRecord;

import java.util.HashMap;
import java.util.Map;

// sales grouped by day for each product, each store, and each product at each store
// kept up to date one sale at a time, so nothing has to go back through the history
// today never counts, its not finished
public class DemandTracker {

    public static final int WINDOW_DAYS = 28;

    private static final DaySeries NO_SALES = new DaySeries();

    private final Map<StoreProduct, DaySeries> byStoreProduct = new HashMap<>();
    private final Map<String, DaySeries> byProduct = new HashMap<>();
    private final Map<String, DaySeries> byStore = new HashMap<>();
    private final DaySeries total = new DaySeries();
    private int today = 0;

    // only the network changes these, so they cant get out of step with it
    // O(1) average
    void add(SaleRecord sale) {
        byStoreProduct.computeIfAbsent(new StoreProduct(sale.storeId(), sale.productId()), k -> new DaySeries())
                .add(sale.day(), sale.quantity());
        byProduct.computeIfAbsent(sale.productId(), k -> new DaySeries()).add(sale.day(), sale.quantity());
        byStore.computeIfAbsent(sale.storeId(), k -> new DaySeries()).add(sale.day(), sale.quantity());
        total.add(sale.day(), sale.quantity());
    }

    void setToday(int day) {
        today = day;
    }

    // average over the last 28 days, or all of them if there are fewer
    // adds up at most 28 numbers however long the history is
    public double dailyDemand(String storeId, String productId) {
        return (double) recent(getSeries(storeId, productId)) / windowDays();
    }

    public double totalDailyDemand() {
        return (double) recent(total) / windowDays();
    }

    public DaySeries getSeries(String storeId, String productId) {
        return byStoreProduct.getOrDefault(new StoreProduct(storeId, productId), NO_SALES);
    }

    public DaySeries getProductSeries(String productId) { return byProduct.getOrDefault(productId, NO_SALES); }
    public DaySeries getStoreSeries(String storeId) { return byStore.getOrDefault(storeId, NO_SALES); }
    public DaySeries getTotalSeries() { return total; }

    // units sold in the window
    public long recent(DaySeries series) {
        return series.sum(today - WINDOW_DAYS, today);
    }

    // at least 1 so its safe to divide by
    public int windowDays() {
        return Math.max(1, Math.min(WINDOW_DAYS, today));
    }
}
