package supermarket.allocation;

import supermarket.algorithms.MergeSort;
import supermarket.model.ReplenishmentRequest;
import supermarket.service.RequestManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// the baseline, oldest request first and priority is ignored
public class FirstComeAllocator extends Allocator {

    @Override
    public String getName() { return "First come"; }

    @Override
    protected List<ReplenishmentRequest> order(List<ReplenishmentRequest> byPriority) {
        List<ReplenishmentRequest> ordered = new ArrayList<>(byPriority);
        MergeSort.sort(ordered, Comparator.comparingInt(ReplenishmentRequest::getCreatedDay)
                .thenComparing(ReplenishmentRequest::getRequestId));
        return ordered;
    }

    @Override
    protected int[] share(List<ReplenishmentRequest> ordered, long supply, RequestManager manager) {
        return takeInTurn(ordered, supply);
    }

    @Override
    protected String explain(int place, int count, int owed, int sent) {
        return explainTurn("Oldest", place, count, owed, sent);
    }
}
