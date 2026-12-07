package supermarket.model;

// how much of one product one location holds
// rule: quantity can never go below 0
public class StockRecord {

    private final String locationId;
    private final String productId;
    private int quantity;
    private int reorderLevel; // at or below this counts as low stock

    public StockRecord(String locationId, String productId, int quantity, int reorderLevel) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Quantity cannot be negative");
        }
        if (reorderLevel < 0) {
            throw new IllegalArgumentException("Reorder level cannot be negative");
        }
        this.locationId = locationId;
        this.productId = productId;
        this.quantity = quantity;
        this.reorderLevel = reorderLevel;
    }

    // Getters
    public String getLocationId() { return locationId; }
    public String getProductId() { return productId; }
    public int getQuantity() { return quantity; }
    public int getReorderLevel() { return reorderLevel; }

    // deliveries, returns etc
    public void addStock(int amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount to add must be positive");
        }
        // addExact throws instead of silently wrapping round to a negative number
        quantity = Math.addExact(quantity, amount);
    }

    // sales, allocations sent out etc
    public void removeStock(int amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount to remove must be positive");
        }
        if (amount > quantity) {
            throw new IllegalStateException("Not enough stock of " + productId + " at " + locationId
                    + ": has " + quantity + ", tried to remove " + amount);
        }
        quantity -= amount;
    }

    public void setReorderLevel(int reorderLevel) {
        if (reorderLevel < 0) {
            throw new IllegalArgumentException("Reorder level cannot be negative");
        }
        this.reorderLevel = reorderLevel;
    }

    public boolean isOutOfStock() {
        return quantity == 0;
    }

    public boolean isLowStock() {
        return quantity <= reorderLevel;
    }

    public StockStatus getStatus() {
        if (isOutOfStock()) return StockStatus.OUT_OF_STOCK;
        if (isLowStock()) return StockStatus.LOW;
        return StockStatus.IN_STOCK;
    }

    @Override
    public String toString() {
        return String.format("StockRecord[Location=%s, Product=%s, Qty=%d, Reorder=%d, Status=%s]",
                locationId, productId, quantity, reorderLevel, getStatus());
    }
}
