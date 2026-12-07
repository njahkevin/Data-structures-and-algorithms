package supermarket.allocation;

import supermarket.model.Allocation;

import java.util.ArrayList;
import java.util.List;

// what a strategy would send, nothing moves until the plan is applied
public record AllocationPlan(String strategy, int day, List<RequestOutcome> outcomes) {

    public AllocationPlan {
        outcomes = List.copyOf(outcomes);
    }

    public List<Allocation> getTransfers() {
        List<Allocation> transfers = new ArrayList<>();
        for (RequestOutcome outcome : outcomes) {
            transfers.addAll(outcome.transfers());
        }
        return transfers;
    }

    public long getUnitsSent() {
        long units = 0;
        for (RequestOutcome outcome : outcomes) {
            units += outcome.sent();
        }
        return units;
    }
}
