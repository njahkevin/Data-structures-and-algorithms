package supermarket.demand;

// a store likely to run out of a product soon
// centreStock is what could be sent, so 0 if the product is unavailable
public record ShortageRisk(String storeId, String productId, int stock, double perDay,
                           double daysLeft, long onOrder, long centreStock) {
}
