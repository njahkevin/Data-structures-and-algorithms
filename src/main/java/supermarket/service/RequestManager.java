package supermarket.service;

import supermarket.model.ReplenishmentRequest;
import supermarket.model.Store;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// every request, and the queue of open ones
// requests must be changed through here so the queue stays right
// listens to the network, so stock and day changes update scores on their own
// n = open requests, k = open requests for one product at one store
public class RequestManager implements NetworkListener {

    private final SupermarketNetwork network;
    private final PriorityCalculator calculator;

    // id -> request, open and closed, oldest first
    private final Map<String, ReplenishmentRequest> requests = new LinkedHashMap<>();

    private final RequestHeap heap = new RequestHeap();

    // which open requests a stock change affects
    private final Map<StoreProduct, Set<String>> openByStoreProduct = new HashMap<>();

    // open requests and units owed for each product, kept as running totals
    private final Map<String, Set<String>> openByProduct = new HashMap<>();
    private final Map<String, Long> owedByProduct = new HashMap<>();

    // how many scores have been worked out again, to show what each change really affected
    private long rescoreCount = 0;

    public RequestManager(SupermarketNetwork network) {
        this.network = network;
        this.calculator = new PriorityCalculator(network);
        network.addListener(this);
    }

    // ==================== CHANGES ====================

    // a request made today
    public ReplenishmentRequest create(String storeId, String productId, int quantity, int deadlineDay, boolean urgent) {
        return create(storeId, productId, quantity, network.getCurrentDay(), deadlineDay, urgent);
    }

    // O(log n), everything is checked before anything is stored
    public ReplenishmentRequest create(String storeId, String productId, int quantity,
                                       int createdDay, int deadlineDay, boolean urgent) {
        Store store = network.getStore(storeId);
        if (store == null) {
            throw new IllegalArgumentException("Unknown store: " + storeId);
        }
        if (store.getStockRecord(productId) == null) {
            throw new IllegalArgumentException(storeId + " does not stock " + productId);
        }
        if (!network.getProduct(productId).isAvailable()) {
            throw new IllegalArgumentException(network.getProduct(productId).getName() + " is unavailable right now");
        }
        if (createdDay > network.getCurrentDay()) {
            throw new IllegalArgumentException("A request cannot be made in the future");
        }

        String id = String.format(Locale.ROOT, "R%06d", requests.size() + 1);
        ReplenishmentRequest request = new ReplenishmentRequest(id, storeId, productId, quantity,
                createdDay, deadlineDay, urgent);

        requests.put(id, request);
        openByStoreProduct.computeIfAbsent(keyOf(request), k -> new LinkedHashSet<>()).add(id);
        openByProduct.computeIfAbsent(productId, k -> new LinkedHashSet<>()).add(id);
        owedByProduct.merge(productId, (long) quantity, Long::sum);
        heap.add(request, calculator.score(request));
        return request;
    }

    // O(log n)
    public void setUrgent(String requestId, boolean urgent) {
        ReplenishmentRequest request = require(requestId);
        request.setUrgent(urgent);
        rescore(request);
    }

    // O(log n), leaves the queue straight away so there are no stale entries to skip later
    public void cancel(String requestId) {
        ReplenishmentRequest request = require(requestId);
        request.cancel();
        owedByProduct.merge(request.getProductId(), (long) -request.getOutstanding(), Long::sum);
        removeFromQueue(request);
    }

    // O(log n), only records it, moving the stock is the allocators job
    public void recordFulfilment(String requestId, int amount) {
        ReplenishmentRequest request = require(requestId);
        request.recordFulfilment(amount);
        owedByProduct.merge(request.getProductId(), (long) -amount, Long::sum);
        if (request.isOpen()) {
            rescore(request);
        } else {
            removeFromQueue(request);
        }
    }

    private void removeFromQueue(ReplenishmentRequest request) {
        heap.remove(request.getRequestId());

        Set<String> ids = openByStoreProduct.get(keyOf(request));
        ids.remove(request.getRequestId());
        if (ids.isEmpty()) {
            openByStoreProduct.remove(keyOf(request));
        }
        openByProduct.get(request.getProductId()).remove(request.getRequestId());
    }

    private void rescore(ReplenishmentRequest request) {
        heap.update(request.getRequestId(), calculator.score(request));
        rescoreCount++;
    }

    // ==================== NETWORK CHANGES ====================

    // O(k log n), other requests arent touched
    @Override
    public void stockChanged(String locationId, String productId) {
        for (String id : openByStoreProduct.getOrDefault(new StoreProduct(locationId, productId), Set.of())) {
            rescore(requests.get(id));
        }
    }

    // O(n), waiting and deadlines change for every request
    @Override
    public void dayChanged(int day) {
        heap.rescoreAll(calculator::score);
        rescoreCount += heap.size();
    }

    // ==================== LOOKUPS ====================

    public ReplenishmentRequest get(String requestId) { return requests.get(requestId); }
    public Collection<ReplenishmentRequest> getAll() { return Collections.unmodifiableCollection(requests.values()); }
    public int getOpenCount() { return heap.size(); }

    // O(1), null if nothing is open
    public ReplenishmentRequest getNext() { return heap.peek(); }

    // O(n log n)
    public List<ReplenishmentRequest> getOpenInOrder() { return heap.inOrder(); }

    // only open requests have a score
    public PriorityScore getScore(String requestId) { return heap.getScore(requestId); }

    public List<PriorityCalculator.Factor> explain(String requestId) {
        return calculator.explain(require(requestId));
    }

    // can be negative if its late
    public int getDaysLeft(String requestId) { return calculator.daysLeft(require(requestId)); }

    public boolean hasOpenRequest(String storeId, String productId) {
        return openByStoreProduct.containsKey(new StoreProduct(storeId, productId));
    }

    // O(1)
    public int getOpenCount(String productId) { return openByProduct.getOrDefault(productId, Set.of()).size(); }
    public long getOwed(String productId) { return owedByProduct.getOrDefault(productId, 0L); }
    public long getRescoreCount() { return rescoreCount; }

    // owed for one product at one store
    public long getOwed(String storeId, String productId) {
        long owed = 0;
        for (String id : openByStoreProduct.getOrDefault(new StoreProduct(storeId, productId), Set.of())) {
            owed += requests.get(id).getOutstanding();
        }
        return owed;
    }

    private StoreProduct keyOf(ReplenishmentRequest request) {
        return new StoreProduct(request.getStoreId(), request.getProductId());
    }

    private ReplenishmentRequest require(String requestId) {
        ReplenishmentRequest request = requests.get(requestId);
        if (request == null) {
            throw new IllegalArgumentException("Unknown request: " + requestId);
        }
        return request;
    }
}
