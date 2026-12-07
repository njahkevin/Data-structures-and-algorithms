package supermarket.demand;

// weeklyChange is a fraction, 0.05 is 5% more each week
public record ProductDemand(String productId, long units, double perDay, Level level,
                            Trend trend, double weeklyChange) {
}
