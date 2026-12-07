package supermarket.allocation;

import supermarket.algorithms.MergeSort;
import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// the steps every strategy shares, planning never changes the network
// requests only compete for the same product, so each product is worked out on its own
// n = open requests, C = centres holding a product
// O(n log n + n C log C)
public abstract class Allocator {

    public abstract String getName();

    // who picks first, given highest priority first
    protected abstract List<ReplenishmentRequest> order(List<ReplenishmentRequest> byPriority);

    // units for each request, only used when there is some stock but not enough
    protected abstract int[] share(List<ReplenishmentRequest> ordered, long supply, RequestManager manager);

    // why a request got what it did, place starts at 1
    protected abstract String explain(int place, int count, int owed, int sent);

    public AllocationPlan plan(SupermarketNetwork network, RequestManager manager) {
        Map<String, Integer> ranks = new HashMap<>();
        Map<String, List<ReplenishmentRequest>> byProduct = new LinkedHashMap<>();
        for (ReplenishmentRequest request : manager.getOpenInOrder()) {
            ranks.put(request.getRequestId(), ranks.size() + 1);
            byProduct.computeIfAbsent(request.getProductId(), p -> new ArrayList<>()).add(request);
        }

        List<RequestOutcome> outcomes = new ArrayList<>();
        for (List<ReplenishmentRequest> requests : byProduct.values()) {
            planProduct(network, manager, order(requests), ranks, outcomes);
        }

        MergeSort.sort(outcomes, Comparator.comparingInt(RequestOutcome::rank));
        return new AllocationPlan(getName(), network.getCurrentDay(), outcomes);
    }

    private void planProduct(SupermarketNetwork network, RequestManager manager, List<ReplenishmentRequest> ordered,
                             Map<String, Integer> ranks, List<RequestOutcome> outcomes) {
        String productId = ordered.get(0).getProductId();
        boolean available = network.getProduct(productId).isAvailable();
        long supply = available ? network.getCentreTotal(productId) : 0;
        long demand = 0;
        for (ReplenishmentRequest request : ordered) {
            demand += request.getOutstanding();
        }

        // enough for everyone or nothing at all, so theres nothing to decide
        int[] amounts = new int[ordered.size()];
        if (supply >= demand) {
            for (int i = 0; i < amounts.length; i++) {
                amounts[i] = ordered.get(i).getOutstanding();
            }
        } else if (supply > 0) {
            amounts = share(ordered, supply, manager);
        }

        List<DistributionCentre> centres = network.getCentresWithStock(productId);
        int[] left = new int[centres.size()];
        for (int c = 0; c < left.length; c++) {
            left[c] = centres.get(c).getQuantity(productId);
        }

        for (int i = 0; i < ordered.size(); i++) {
            ReplenishmentRequest request = ordered.get(i);
            int owed = request.getOutstanding();

            String reason;
            if (supply >= demand) {
                reason = "Enough stock for everyone";
            } else if (!available) {
                reason = "This product is unavailable right now";
            } else if (supply == 0) {
                reason = "No centre has any in stock";
            } else {
                reason = explain(i + 1, ordered.size(), owed, amounts[i]);
            }

            List<Allocation> transfers = pickCentres(request, network.getStore(request.getStoreId()),
                    amounts[i], centres, left, network.getCurrentDay(), reason);

            outcomes.add(new RequestOutcome(request.getRequestId(), request.getStoreId(), productId,
                    ranks.get(request.getRequestId()), manager.getScore(request.getRequestId()).total(),
                    request.isUrgent(), owed, amounts[i], supply, demand, reason, transfers));
        }
    }

    // nearest centre first, moving to the next nearest when one runs out
    // left is whats still free at each centre, and is lowered as stock is taken
    private List<Allocation> pickCentres(ReplenishmentRequest request, Store store, int amount,
                                         List<DistributionCentre> centres, int[] left, int day, String reason) {
        List<Allocation> transfers = new ArrayList<>();
        if (amount == 0) return transfers;

        List<Integer> nearest = new ArrayList<>();
        for (int c = 0; c < centres.size(); c++) {
            nearest.add(c);
        }
        MergeSort.sort(nearest, Comparator.comparingDouble((Integer c) -> store.distanceTo(centres.get(c)))
                .thenComparing(c -> centres.get(c).getId()));

        int needed = amount;
        for (int c : nearest) {
            int taken = Math.min(needed, left[c]);
            if (taken == 0) continue;

            DistributionCentre centre = centres.get(c);
            String source = c == nearest.get(0) ? "nearest centre" : "next nearest with stock left";
            transfers.add(new Allocation(request.getRequestId(), centre.getId(), store.getId(),
                    request.getProductId(), taken, day,
                    String.format("%s. From the %s, %.1f away", reason, source, store.distanceTo(centre))));

            left[c] -= taken;
            needed -= taken;
            if (needed == 0) break;
        }
        return transfers;
    }

    // each request takes all it can before the next one gets anything
    protected static int[] takeInTurn(List<ReplenishmentRequest> ordered, long supply) {
        int[] amounts = new int[ordered.size()];
        for (int i = 0; i < amounts.length; i++) {
            amounts[i] = (int) Math.min(supply, ordered.get(i).getOutstanding());
            supply -= amounts[i];
        }
        return amounts;
    }

    // how it went, for the in turn strategies
    protected static String explainTurn(String turn, int place, int count, int owed, int sent) {
        String text = String.format("%s %d of %d for this product", turn, place, count);
        if (sent == owed) return text + ", filled in full";
        if (sent > 0) return text + ", took the last of the stock";
        return text + ", stock ran out before its turn";
    }
}
