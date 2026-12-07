package supermarket.service;

import supermarket.model.ReplenishmentRequest;

import java.util.List;

// scores requests, and explains the score
// every factor is first turned into 0 to 1, then multiplied by its weight
// the first five add up to 100 at most, waiting is added on top and has no limit
public class PriorityCalculator {

    // one line of the explanation
    public record Factor(String name, String reason, double points) {}

    public static final double URGENCY_WEIGHT = 35;
    public static final double STOCK_WEIGHT = 25;
    public static final double DEADLINE_WEIGHT = 20;
    public static final double QUANTITY_WEIGHT = 10;
    public static final double DEMAND_WEIGHT = 10;

    // not capped, so nothing can be outranked forever
    // the rest is worth 100, so over 100 / 5 = 20 days older always comes first
    public static final double POINTS_PER_DAY_WAITED = 5;

    private static final double DEADLINE_DAYS = 14; // a deadline further away than this gets 0
    private static final double COVER_DAYS = 7;     // a store with this much cover or more gets 0

    private final SupermarketNetwork network;

    public PriorityCalculator(SupermarketNetwork network) {
        this.network = network;
    }

    // O(1) average
    public PriorityScore score(ReplenishmentRequest request) {
        double daily = dailyDemand(request);

        double urgency = request.isUrgent() ? 1 : 0;

        // due today or late is 1
        double deadline = limit(1 - daysLeft(request) / DEADLINE_DAYS);

        // how close the store is to running out
        double stock;
        if (daily > 0) {
            stock = limit(1 - stockHeld(request) / daily / COVER_DAYS);
        } else {
            stock = stockHeld(request) == 0 ? 1 : 0;
        }

        // compared to what this store sells, so big stores dont win just for being big
        double quantity = daily > 0 ? limit(request.getOutstanding() / (daily * COVER_DAYS)) : 0;

        // a typical product gets 0.5 and fast sellers get closer to 1
        double demand = daily > 0 ? daily / (daily + meanDailyDemand()) : 0;

        return new PriorityScore(
                urgency * URGENCY_WEIGHT,
                deadline * DEADLINE_WEIGHT,
                stock * STOCK_WEIGHT,
                quantity * QUANTITY_WEIGHT,
                demand * DEMAND_WEIGHT,
                daysWaited(request) * POINTS_PER_DAY_WAITED);
    }

    // only called for the request being looked at, so text isnt built for all of them
    public List<Factor> explain(ReplenishmentRequest request) {
        PriorityScore score = score(request);
        double daily = dailyDemand(request);

        String cover = daily > 0
                ? String.format("%,d left, %.1f days of sales", stockHeld(request), stockHeld(request) / daily)
                : String.format("%,d left, no recent sales", stockHeld(request));

        return List.of(
                new Factor("Urgent", request.isUrgent() ? "Marked urgent" : "Not urgent", score.urgency()),
                new Factor("Store stock", cover, score.stock()),
                new Factor("Deadline", describeDaysLeft(daysLeft(request)), score.deadline()),
                new Factor("Quantity", String.format("%,d still owed", request.getOutstanding()), score.quantity()),
                new Factor("Demand", String.format("%.1f sold per day", daily), score.demand()),
                new Factor("Waiting", days(daysWaited(request)), score.waiting()));
    }

    public int daysLeft(ReplenishmentRequest request) {
        return request.getDeadlineDay() - network.getCurrentDay();
    }

    public static String describeDaysLeft(int daysLeft) {
        if (daysLeft < 0) return days(-daysLeft) + " late";
        if (daysLeft == 0) return "Due today";
        return "Due in " + days(daysLeft);
    }

    private int daysWaited(ReplenishmentRequest request) {
        return network.getCurrentDay() - request.getCreatedDay();
    }

    private int stockHeld(ReplenishmentRequest request) {
        return network.getStore(request.getStoreId()).getQuantity(request.getProductId());
    }

    private double dailyDemand(ReplenishmentRequest request) {
        return network.getDemand().dailyDemand(request.getStoreId(), request.getProductId());
    }

    // what a typical product sells per day at a typical store
    private double meanDailyDemand() {
        long pairs = (long) network.getStores().size() * network.getProducts().size();
        return network.getDemand().totalDailyDemand() / pairs;
    }

    private static String days(int days) {
        return days == 1 ? "1 day" : days + " days";
    }

    // keep between 0 and 1
    private static double limit(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
