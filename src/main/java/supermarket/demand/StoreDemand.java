package supermarket.demand;

// againstAverage is a fraction, 0.2 is 20% above the average store
public record StoreDemand(String storeId, long units, double perDay, double againstAverage) {
}
