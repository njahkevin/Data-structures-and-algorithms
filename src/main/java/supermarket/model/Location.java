package supermarket.model;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

// shared parts of stores and distribution centres
// each location keeps its own stock, keyed by product id for O(1) lookup
public abstract class Location {

    private final String id;
    private final String name;
    private final double x;
    private final double y;

    // productId -> stock record
    private final Map<String, StockRecord> stock = new HashMap<>();

    protected Location(String id, String name, double x, double y) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Location id is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Location name is required");
        }
        this.id = id;
        this.name = name;
        this.x = x;
        this.y = y;
    }

    // "Store" or "Distribution centre", used in the ui
    public abstract String getType();

    // Getters
    public String getId() { return id; }
    public String getName() { return name; }
    public double getX() { return x; }
    public double getY() { return y; }

    // straight line distance, used to pick the closest centre
    public double distanceTo(Location other) {
        double dx = x - other.x;
        double dy = y - other.y;
        return Math.sqrt(dx * dx + dy * dy);
    }

    // add a stock record, one per product
    public void addStockRecord(StockRecord record) {
        if (!record.getLocationId().equals(id)) {
            throw new IllegalArgumentException("Stock record belongs to " + record.getLocationId() + ", not " + id);
        }
        if (stock.containsKey(record.getProductId())) {
            throw new IllegalArgumentException(id + " already has a stock record for " + record.getProductId());
        }
        stock.put(record.getProductId(), record);
    }

    // returns null if this location doesnt hold the product
    public StockRecord getStockRecord(String productId) {
        return stock.get(productId);
    }

    // returns 0 if this location doesnt hold the product
    public int getQuantity(String productId) {
        StockRecord record = stock.get(productId);
        return record == null ? 0 : record.getQuantity();
    }

    // read only view so stock can only change through the records
    public Collection<StockRecord> getStockRecords() {
        return Collections.unmodifiableCollection(stock.values());
    }

    @Override
    public String toString() {
        return String.format("%s[ID=%s, Name=%s, X=%.1f, Y=%.1f, Products=%d]",
                getType(), id, name, x, y, stock.size());
    }
}
