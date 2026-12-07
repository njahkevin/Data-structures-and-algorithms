package supermarket.allocation;

import supermarket.model.Allocation;
import supermarket.service.SupermarketNetwork;

import java.util.HashMap;
import java.util.Map;

// numbers for comparing plans
// everything from urgentFilled to worstStore only looks at contested products, everywhere else the plans are the same
// those are all between 0 and 1
public record AllocationMetrics(long unitsOwed, long unitsSent, int full, int partial, int none, int contested,
                                double urgentFilled, double priorityFilled, double fairness, double worstStore,
                                double averageDistance) {

    public static AllocationMetrics of(AllocationPlan plan, SupermarketNetwork network) {
        long owed = 0;
        int full = 0, partial = 0, none = 0, contested = 0;
        long urgentOwed = 0, urgentSent = 0;
        double scoreOwed = 0, scoreSent = 0;
        double sum = 0, sumOfSquares = 0;
        Map<String, long[]> stores = new HashMap<>(); // sent, owed

        for (RequestOutcome outcome : plan.outcomes()) {
            owed += outcome.owed();
            if (outcome.isFull()) full++;
            else if (outcome.isPartial()) partial++;
            else none++;

            if (!outcome.isContested()) continue;
            contested++;

            if (outcome.urgent()) {
                urgentOwed += outcome.owed();
                urgentSent += outcome.sent();
            }
            scoreOwed += outcome.score() * outcome.owed();
            scoreSent += outcome.score() * outcome.sent();

            double filled = (double) outcome.sent() / outcome.owed();
            sum += filled;
            sumOfSquares += filled * filled;

            long[] store = stores.computeIfAbsent(outcome.storeId(), s -> new long[2]);
            store[0] += outcome.sent();
            store[1] += outcome.owed();
        }

        double worst = 1;
        for (long[] store : stores.values()) {
            worst = Math.min(worst, (double) store[0] / store[1]);
        }

        // jains fairness index, 1 when everyone got the same percentage
        // close to 1 / count when one request got everything
        double fairness = sumOfSquares == 0 ? 1 : sum * sum / (contested * sumOfSquares);

        return new AllocationMetrics(owed, plan.getUnitsSent(), full, partial, none, contested,
                ratio(urgentSent, urgentOwed), ratio(scoreSent, scoreOwed), fairness, worst,
                averageDistance(plan, network));
    }

    // per unit, so a big delivery counts for more than a small one
    private static double averageDistance(AllocationPlan plan, SupermarketNetwork network) {
        double total = 0;
        long units = 0;
        for (Allocation transfer : plan.getTransfers()) {
            total += transfer.quantity()
                    * network.getStore(transfer.storeId()).distanceTo(network.getCentre(transfer.centreId()));
            units += transfer.quantity();
        }
        return units == 0 ? 0 : total / units;
    }

    // nothing owed counts as fully served
    private static double ratio(double part, double whole) {
        return whole == 0 ? 1 : part / whole;
    }
}
