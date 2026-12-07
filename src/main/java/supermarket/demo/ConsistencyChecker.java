package supermarket.demo;

import supermarket.allocation.AllocationService;
import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.PriorityCalculator;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// works everything out again from nothing and compares it with what the lookups say
public class ConsistencyChecker {

    private ConsistencyChecker() {}

    // every problem found, empty if there are none
    public static List<String> check(SupermarketNetwork network, RequestManager manager, AllocationService allocations) {
        List<String> problems = new ArrayList<>();
        checkStock(network, problems);
        checkRequests(network, manager, allocations, problems);
        return problems;
    }

    private static void checkStock(SupermarketNetwork network, List<String> problems) {
        Set<StockRecord> low = new HashSet<>();
        for (Store store : network.getStores()) {
            for (StockRecord record : store.getStockRecords()) {
                if (record.getQuantity() < 0) problems.add("Negative stock: " + record);
                if (record.isLowStock()) low.add(record);
            }
        }
        if (!low.equals(network.getLowStock())) problems.add("The low stock lookup is wrong");

        for (Product product : network.getProducts()) {
            String id = product.getProductId();
            long total = 0;
            Set<DistributionCentre> holders = new HashSet<>();
            for (DistributionCentre centre : network.getCentres()) {
                if (centre.getQuantity(id) < 0) problems.add("Negative stock of " + id + " at " + centre.getId());
                total += centre.getQuantity(id);
                if (centre.getQuantity(id) > 0) holders.add(centre);
            }
            if (total != network.getCentreTotal(id)) problems.add("The centre total is wrong for " + id);
            if (!holders.equals(new HashSet<>(network.getCentresWithStock(id)))) {
                problems.add("The centres holding " + id + " are wrong");
            }
        }
    }

    private static void checkRequests(SupermarketNetwork network, RequestManager manager,
                                      AllocationService allocations, List<String> problems) {
        Map<String, Integer> sent = new HashMap<>();
        for (Allocation allocation : allocations.getHistory()) {
            sent.merge(allocation.requestId(), allocation.quantity(), Integer::sum);
        }

        PriorityCalculator calculator = new PriorityCalculator(network);
        Map<String, Long> owed = new HashMap<>();
        double best = Double.NEGATIVE_INFINITY;
        int open = 0;

        for (ReplenishmentRequest request : manager.getAll()) {
            String id = request.getRequestId();
            if (request.getQuantityFulfilled() != sent.getOrDefault(id, 0)) {
                problems.add(id + " doesn't match the deliveries made for it");
            }
            if (request.getOutstanding() < 0) problems.add(id + " was sent too much");
            if (!request.isOpen()) continue;

            open++;
            owed.merge(request.getProductId(), (long) request.getOutstanding(), Long::sum);
            if (!calculator.score(request).equals(manager.getScore(id))) problems.add(id + " has an old score");
            best = Math.max(best, calculator.score(request).total());
        }

        if (open != manager.getOpenCount()) problems.add("The number of open requests is wrong");
        if (open > 0 && manager.getScore(manager.getNext().getRequestId()).total() != best) {
            problems.add("The first request in the queue isn't the most important");
        }
        for (Product product : network.getProducts()) {
            if (owed.getOrDefault(product.getProductId(), 0L) != manager.getOwed(product.getProductId())) {
                problems.add("What is owed is wrong for " + product.getProductId());
            }
        }
    }
}
