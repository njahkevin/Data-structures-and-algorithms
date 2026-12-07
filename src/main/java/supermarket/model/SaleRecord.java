package supermarket.model;

// one day of sales of one product at one store
// a record because a sale never changes once it happened
public record SaleRecord(String storeId, String productId, int day, int quantity) {

    public SaleRecord {
        if (day < 0) {
            throw new IllegalArgumentException("Day cannot be negative");
        }
        if (quantity < 0) {
            throw new IllegalArgumentException("Sold quantity cannot be negative");
        }
    }
}
