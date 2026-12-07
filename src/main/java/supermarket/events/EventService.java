package supermarket.events;

import supermarket.algorithms.MergeSort;
import supermarket.allocation.AllocationPlan;
import supermarket.allocation.AllocationService;
import supermarket.data.DemandModel;
import supermarket.data.RequestGenerator;
import supermarket.data.SalesSimulator;
import supermarket.data.Spike;
import supermarket.data.SupplierSimulator;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

// everything that can happen while the app is running goes through here, so it all gets logged
// the lookups update themselves, this only makes the change and writes down what it affected
public class EventService {

    // a store that runs low asks for stock within this many days
    private static final int REORDER_DAYS = 3;
    private static final int MAX_SPIKE_DAYS = 60;

    private final SupermarketNetwork network;
    private final RequestManager manager;
    private final AllocationService allocations;
    private final DemandModel model;
    private final SalesSimulator sales;
    private final SupplierSimulator suppliers;
    private final List<NetworkEvent> log = new ArrayList<>();

    public EventService(SupermarketNetwork network, RequestManager manager, AllocationService allocations,
                        DemandModel model, long seed) {
        this.network = network;
        this.manager = manager;
        this.allocations = allocations;
        this.model = model;
        this.sales = new SalesSimulator(network, model, seed);
        this.suppliers = new SupplierSimulator(network, model, seed);
    }

    // oldest first
    public List<NetworkEvent> getLog() {
        return Collections.unmodifiableList(log);
    }

    // ==================== CENTRES ====================

    // O(1) average, no scores depend on centre stock
    public void delivery(String centreId, String productId, int units) {
        DistributionCentre centre = requireCentre(centreId);
        Product product = requireProduct(productId);
        if (units <= 0) {
            throw new IllegalArgumentException("A delivery needs at least 1 unit");
        }
        if ((long) centre.getQuantity(productId) + units > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(centre.getName() + " cannot hold that much");
        }

        long rescored = manager.getRescoreCount();
        if (centre.getStockRecord(productId) == null) {
            network.addStockRecord(centreId, productId, units, 0);
        } else {
            network.addStock(centreId, productId, units);
        }
        log(EventType.DELIVERY, String.format("%,d %s arrived at %s", units, product.getName(), centre.getName()),
                supplyAgainstOwed(product), rescored);
    }

    // everything a centre had of a product is gone
    public void stockLoss(String centreId, String productId) {
        DistributionCentre centre = requireCentre(centreId);
        Product product = requireProduct(productId);
        int lost = centre.getQuantity(productId);
        if (lost == 0) {
            throw new IllegalArgumentException(centre.getName() + " has no " + product.getName() + " to lose");
        }

        long rescored = manager.getRescoreCount();
        network.removeStock(centreId, productId, lost);
        log(EventType.STOCK_LOSS, String.format("%s lost all %,d of its %s", centre.getName(), lost, product.getName()),
                supplyAgainstOwed(product), rescored);
    }

    public void setAvailable(String productId, boolean available) {
        Product product = requireProduct(productId);
        if (product.isAvailable() == available) {
            throw new IllegalArgumentException(product.getName() + " is already "
                    + (available ? "available" : "unavailable"));
        }

        long rescored = manager.getRescoreCount();
        network.setProductAvailable(productId, available);
        log(available ? EventType.AVAILABLE : EventType.UNAVAILABLE,
                product.getName() + (available ? " can be sent out again" : " has been withdrawn"),
                available ? supplyAgainstOwed(product)
                        : waiting(manager.getOpenCount(productId)),
                rescored);
    }

    private static String waiting(int requests) {
        return requests == 1 ? "1 open request for it has to wait"
                : String.format("%,d open requests for it have to wait", requests);
    }

    // O(1), from running totals
    private String supplyAgainstOwed(Product product) {
        long supply = network.getCentreTotal(product.getProductId());
        long owed = manager.getOwed(product.getProductId());
        String text = String.format("Centres hold %,d, stores are owed %,d", supply, owed);
        return supply < owed ? text + String.format(", short by %,d", owed - supply) : text;
    }

    // ==================== REQUESTS ====================

    public ReplenishmentRequest createRequest(String storeId, String productId, int quantity,
                                              int deadlineDay, boolean urgent) {
        long rescored = manager.getRescoreCount();
        ReplenishmentRequest request = manager.create(storeId, productId, quantity, deadlineDay, urgent);
        log(EventType.REQUEST, String.format("%s asked for %,d %s%s", storeName(request), quantity,
                productName(request), urgent ? ", urgent" : ""), joined(request), rescored);
        return request;
    }

    public void setUrgent(String requestId, boolean urgent) {
        ReplenishmentRequest request = requireRequest(requestId);
        long rescored = manager.getRescoreCount();
        manager.setUrgent(requestId, urgent);
        log(EventType.URGENCY, String.format("%s for %s at %s is %s urgent", requestId, productName(request),
                storeName(request), urgent ? "now" : "no longer"), joined(request), rescored);
    }

    public void cancel(String requestId) {
        ReplenishmentRequest request = requireRequest(requestId);
        long rescored = manager.getRescoreCount();
        manager.cancel(requestId);
        log(EventType.CANCELLED, String.format("%s for %s at %s", requestId, productName(request), storeName(request)),
                String.format("%,d units are no longer owed", request.getOutstanding()), rescored);
    }

    private String joined(ReplenishmentRequest request) {
        return String.format("Priority score %.1f", manager.getScore(request.getRequestId()).total());
    }

    // refused plans throw before anything is logged
    public void send(AllocationPlan plan) {
        long rescored = manager.getRescoreCount();
        int before = manager.getOpenCount();
        allocations.apply(plan);
        log(EventType.SENT, String.format("%s sent %,d units in %,d deliveries", plan.strategy(),
                        plan.getUnitsSent(), plan.getTransfers().size()),
                String.format("Open requests went from %,d to %,d", before, manager.getOpenCount()), rescored);
    }

    // ==================== DEMAND ====================

    // customers want three times as much from today, nothing else changes until they buy it
    public void demandSpike(String storeId, String productId, int days) {
        Store store = network.getStore(storeId);
        if (store == null) {
            throw new IllegalArgumentException("Unknown store: " + storeId);
        }
        Product product = requireProduct(productId);
        if (store.getStockRecord(productId) == null) {
            throw new IllegalArgumentException(store.getName() + " does not stock " + product.getName());
        }
        if (days < 1 || days > MAX_SPIKE_DAYS) {
            throw new IllegalArgumentException("A spike has to last 1 to " + MAX_SPIKE_DAYS + " days");
        }

        int today = network.getCurrentDay();
        model.addSpike(new Spike(storeId, productId, today, today + days - 1));
        log(EventType.SPIKE, String.format("Demand for %s at %s triples for %d day%s", product.getName(),
                        store.getName(), days, days == 1 ? "" : "s"),
                "Shows in sales as each day finishes", manager.getRescoreCount());
    }

    // ==================== DAYS ====================

    // stores sell all day, then the next morning suppliers deliver and stores that ran low ask for more
    public SalesSimulator.DayResult nextDay() {
        long rescored = manager.getRescoreCount();
        int day = network.getCurrentDay();

        SalesSimulator.DayResult result = sales.simulateDay();
        network.setCurrentDay(day + 1);
        long delivered = suppliers.deliver();
        int created = reorderLowStock();

        log.add(new NetworkEvent(day, EventType.DAY,
                String.format("Day %d finished, %,d units sold", day, result.sold()),
                String.format("%,d sales lost, %,d units delivered, %,d new requests",
                        result.lost(), delivered, created),
                manager.getRescoreCount() - rescored, manager.getOpenCount()));
        return result;
    }

    // sales a store has lost since the start because it had run out
    public long getLostSales(String storeId) {
        return sales.getLost(storeId);
    }

    // O(L log L), only looks at stock that is low
    private int reorderLowStock() {
        // sorted, the order out of a hash set can change between runs
        List<StockRecord> low = new ArrayList<>(network.getLowStock());
        MergeSort.sort(low, Comparator.comparing(StockRecord::getLocationId).thenComparing(StockRecord::getProductId));

        int created = 0;
        for (StockRecord record : low) {
            if (manager.hasOpenRequest(record.getLocationId(), record.getProductId())) continue;
            if (!network.getProduct(record.getProductId()).isAvailable()) continue;

            manager.create(record.getLocationId(), record.getProductId(), RequestGenerator.quantityFor(record),
                    network.getCurrentDay() + REORDER_DAYS, record.isOutOfStock());
            created++;
        }
        return created;
    }

    // ==================== HELPERS ====================

    private void log(EventType type, String description, String effect, long rescoredBefore) {
        log.add(new NetworkEvent(network.getCurrentDay(), type, description, effect,
                manager.getRescoreCount() - rescoredBefore, manager.getOpenCount()));
    }

    private String storeName(ReplenishmentRequest request) {
        return network.getStore(request.getStoreId()).getName();
    }

    private String productName(ReplenishmentRequest request) {
        return network.getProduct(request.getProductId()).getName();
    }

    private DistributionCentre requireCentre(String centreId) {
        DistributionCentre centre = network.getCentre(centreId);
        if (centre == null) {
            throw new IllegalArgumentException("Unknown centre: " + centreId);
        }
        return centre;
    }

    private Product requireProduct(String productId) {
        Product product = network.getProduct(productId);
        if (product == null) {
            throw new IllegalArgumentException("Unknown product: " + productId);
        }
        return product;
    }

    private ReplenishmentRequest requireRequest(String requestId) {
        ReplenishmentRequest request = manager.get(requestId);
        if (request == null) {
            throw new IllegalArgumentException("Unknown request: " + requestId);
        }
        return request;
    }
}
