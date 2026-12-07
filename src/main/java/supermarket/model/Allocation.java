package supermarket.model;

// stock sent from a centre to a store for a request
// reason says why it was chosen, so the decision can be explained
public record Allocation(String requestId, String centreId, String storeId, String productId,
                         int quantity, int day, String reason) {

    public Allocation {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Allocated quantity must be positive");
        }
        if (day < 0) {
            throw new IllegalArgumentException("Day cannot be negative");
        }
    }
}
