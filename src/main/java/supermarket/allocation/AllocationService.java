package supermarket.allocation;

import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// carries out plans and keeps a record of everything sent
// stock is treated as arriving the same day
public class AllocationService {

    private final SupermarketNetwork network;
    private final RequestManager manager;
    private final List<Allocation> history = new ArrayList<>();

    public AllocationService(SupermarketNetwork network, RequestManager manager) {
        this.network = network;
        this.manager = manager;
    }

    // all or nothing, the whole plan is checked before anything moves
    public void apply(AllocationPlan plan) {
        List<Allocation> transfers = plan.getTransfers();
        check(plan, transfers);

        for (Allocation transfer : transfers) {
            network.removeStock(transfer.centreId(), transfer.productId(), transfer.quantity());
            network.addStock(transfer.storeId(), transfer.productId(), transfer.quantity());
            manager.recordFulfilment(transfer.requestId(), transfer.quantity());
            history.add(transfer);
        }
    }

    // oldest first
    public List<Allocation> getHistory() {
        return Collections.unmodifiableList(history);
    }

    // a plan goes out of date if stock or requests changed after it was made
    private void check(AllocationPlan plan, List<Allocation> transfers) {
        if (plan.day() != network.getCurrentDay()) {
            throw new IllegalStateException("This plan is for day " + plan.day()
                    + " but it is day " + network.getCurrentDay());
        }

        // totals matter, two transfers can each fit but not both
        Map<String, Long> perRequest = new HashMap<>();
        Map<String, Long> perSource = new HashMap<>();
        Map<String, Long> perDestination = new HashMap<>();

        for (Allocation transfer : transfers) {
            ReplenishmentRequest request = manager.get(transfer.requestId());
            if (request == null || !request.isOpen()) {
                throw new IllegalStateException(transfer.requestId() + " is no longer open");
            }
            if (!request.getStoreId().equals(transfer.storeId())
                    || !request.getProductId().equals(transfer.productId())) {
                throw new IllegalStateException("The plan does not match " + transfer.requestId());
            }

            if (!network.getProduct(transfer.productId()).isAvailable()) {
                throw new IllegalStateException(network.getProduct(transfer.productId()).getName() + " is unavailable");
            }

            DistributionCentre centre = network.getCentre(transfer.centreId());
            if (centre == null) {
                throw new IllegalStateException("Unknown centre: " + transfer.centreId());
            }

            String product = "|" + transfer.productId();
            long sent = perRequest.merge(transfer.requestId(), (long) transfer.quantity(), Long::sum);
            long taken = perSource.merge(centre.getId() + product, (long) transfer.quantity(), Long::sum);
            long added = perDestination.merge(transfer.storeId() + product, (long) transfer.quantity(), Long::sum);

            if (sent > request.getOutstanding()) {
                throw new IllegalStateException("The plan sends more than " + transfer.requestId() + " is owed");
            }
            if (taken > centre.getQuantity(transfer.productId())) {
                throw new IllegalStateException(centre.getName() + " no longer has enough stock for this plan");
            }
            Store store = network.getStore(transfer.storeId());
            if (store.getQuantity(transfer.productId()) + added > Integer.MAX_VALUE) {
                throw new IllegalStateException(store.getName() + " cannot hold that much stock");
            }
        }
    }
}
