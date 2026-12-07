package supermarket.allocation;

import supermarket.model.ReplenishmentRequest;
import supermarket.service.RequestManager;

import java.util.List;

// highest score first, each takes all it can
// sends the most to whoever matters most, but the rest can be left with nothing
public class PriorityAllocator extends Allocator {

    @Override
    public String getName() { return "Priority"; }

    @Override
    protected List<ReplenishmentRequest> order(List<ReplenishmentRequest> byPriority) {
        return byPriority;
    }

    @Override
    protected int[] share(List<ReplenishmentRequest> ordered, long supply, RequestManager manager) {
        return takeInTurn(ordered, supply);
    }

    @Override
    protected String explain(int place, int count, int owed, int sent) {
        return explainTurn("Priority", place, count, owed, sent);
    }
}
