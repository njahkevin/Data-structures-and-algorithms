package supermarket.allocation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.Location;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.RequestStatus;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AllocationServiceTest {

    private SupermarketNetwork network;
    private RequestManager manager;
    private AllocationService service;
    private ReplenishmentRequest first;
    private ReplenishmentRequest second;

    // 50 in the centre, 40 owed to each store
    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addProduct(new Product("P2", "Bagels", "Bakery"));
        network.addCentre(new DistributionCentre("D1", "West", 0, 0));
        network.addStockRecord("D1", "P1", 50, 0);
        network.addStockRecord("D1", "P2", 50, 0);
        for (String store : List.of("S1", "S2")) {
            network.addStore(new Store(store, "Store " + store, 5, 0));
            network.addStockRecord(store, "P1", 3, 5);
            network.addStockRecord(store, "P2", 3, 5);
        }
        manager = new RequestManager(network);
        service = new AllocationService(network, manager);
        first = manager.create("S1", "P1", 40, 2, true);
        second = manager.create("S2", "P1", 40, 2, false);
    }

    private AllocationPlan plan() {
        return new PriorityAllocator().plan(network, manager);
    }

    // a plan with whatever transfers a test wants, to check bad ones are refused
    private AllocationPlan custom(Allocation... transfers) {
        return new AllocationPlan("Test", network.getCurrentDay(), List.of(
                new RequestOutcome("R000001", "S1", "P1", 1, 0, false, 40, 40, 50, 80, "test", List.of(transfers))));
    }

    private Allocation transfer(String request, String centre, String store, String product, int quantity) {
        return new Allocation(request, centre, store, product, quantity, 0, "test");
    }

    private void assertRefused(AllocationPlan plan) {
        assertThrows(IllegalStateException.class, () -> service.apply(plan));
    }

    private void assertNothingMoved() {
        assertEquals(50, network.getCentre("D1").getQuantity("P1"));
        assertEquals(3, network.getStore("S1").getQuantity("P1"));
        assertEquals(3, network.getStore("S2").getQuantity("P1"));
        assertEquals(40, first.getOutstanding());
        assertEquals(40, second.getOutstanding());
        assertTrue(service.getHistory().isEmpty());
    }

    @Test
    void movesStockAndUpdatesRequests() {
        service.apply(plan());
        assertEquals(0, network.getCentre("D1").getQuantity("P1"));
        assertEquals(43, network.getStore("S1").getQuantity("P1"));
        assertEquals(13, network.getStore("S2").getQuantity("P1"));
        assertEquals(RequestStatus.FULFILLED, first.getStatus());
        assertEquals(RequestStatus.PARTIALLY_FULFILLED, second.getStatus());
        assertEquals(30, second.getOutstanding());
        assertEquals(1, manager.getOpenCount());
        assertEquals(2, service.getHistory().size());
    }

    @Test
    void whatsLeftIsSentWhenStockArrives() {
        service.apply(plan());
        network.addStock("D1", "P1", 100);
        service.apply(plan());
        assertEquals(RequestStatus.FULFILLED, second.getStatus());
        assertEquals(70, network.getCentre("D1").getQuantity("P1"));
        assertEquals(0, manager.getOpenCount());
    }

    @Test
    void theSamePlanCannotBeAppliedTwice() {
        AllocationPlan plan = plan();
        service.apply(plan);
        assertRefused(plan);
        assertEquals(2, service.getHistory().size());
        assertEquals(43, network.getStore("S1").getQuantity("P1"));
    }

    @Test
    void refusedIfStockDroppedSincePlanning() {
        AllocationPlan plan = plan();
        network.removeStock("D1", "P1", 1);
        assertRefused(plan);
        // the first transfer would still have fitted, but its all or nothing
        assertEquals(49, network.getCentre("D1").getQuantity("P1"));
        assertEquals(40, first.getOutstanding());
        assertTrue(service.getHistory().isEmpty());
    }

    @Test
    void refusedIfARequestWasCancelledSincePlanning() {
        AllocationPlan plan = plan();
        manager.cancel(second.getRequestId());
        assertRefused(plan);
        assertEquals(50, network.getCentre("D1").getQuantity("P1"));
        assertEquals(40, first.getOutstanding());
    }

    @Test
    void refusedOnALaterDay() {
        AllocationPlan plan = plan();
        network.setCurrentDay(1);
        assertRefused(plan);
        assertNothingMoved();
    }

    @Test
    void refusedIfTransfersOnlyFitOneAtATime() {
        // 30 + 30 is more than the 50 there is
        assertRefused(custom(transfer("R000001", "D1", "S1", "P1", 30), transfer("R000002", "D1", "S2", "P1", 30)));
        // 30 + 15 is more than the 40 owed
        assertRefused(custom(transfer("R000001", "D1", "S1", "P1", 30), transfer("R000001", "D1", "S1", "P1", 15)));
        assertNothingMoved();
    }

    @Test
    void refusedIfThePlanMakesNoSense() {
        assertRefused(custom(transfer("R9", "D1", "S1", "P1", 1)));
        assertRefused(custom(transfer("R000001", "D9", "S1", "P1", 1)));
        assertRefused(custom(transfer("R000001", "S2", "S1", "P1", 1)));
        assertRefused(custom(transfer("R000001", "D1", "S2", "P1", 1)));
        assertRefused(custom(transfer("R000001", "D1", "S1", "P2", 1)));
        assertNothingMoved();
    }

    @Test
    void refusedIfTheStoreCannotHoldIt() {
        network.addStock("S1", "P1", Integer.MAX_VALUE - 3);
        assertRefused(plan());
        assertEquals(50, network.getCentre("D1").getQuantity("P1"));
    }

    @Test
    void emptyPlansDoNothing() {
        manager.cancel(first.getRequestId());
        manager.cancel(second.getRequestId());
        service.apply(plan());
        assertTrue(service.getHistory().isEmpty());
    }

    // stock, requests and the history all have to tell the same story
    @Test
    void nothingIsCreatedOrLost() {
        for (Allocator allocator : List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator())) {
            SupermarketNetwork big = new DataGenerator(GeneratorConfig.small(42)).generate();
            RequestManager bigManager = new RequestManager(big);
            RequestGenerator.generate(big, bigManager, 42);
            AllocationService bigService = new AllocationService(big, bigManager);

            Map<String, Integer> before = quantities(big);
            AllocationPlan plan = allocator.plan(big, bigManager);
            bigService.apply(plan);

            Map<String, Integer> expected = new HashMap<>(before);
            Map<String, Integer> received = new HashMap<>();
            for (Allocation sent : bigService.getHistory()) {
                expected.merge(sent.centreId() + sent.productId(), -sent.quantity(), Integer::sum);
                expected.merge(sent.storeId() + sent.productId(), sent.quantity(), Integer::sum);
                received.merge(sent.requestId(), sent.quantity(), Integer::sum);
            }
            assertEquals(expected, quantities(big));
            for (ReplenishmentRequest request : bigManager.getAll()) {
                assertEquals(received.getOrDefault(request.getRequestId(), 0).intValue(), request.getQuantityFulfilled());
            }

            // everything that could go has gone
            assertEquals(0L, allocator.plan(big, bigManager).getUnitsSent());
            assertEquals(big.findLowStockByScan(), big.getLowStock());
        }
    }

    private Map<String, Integer> quantities(SupermarketNetwork big) {
        List<Location> locations = new ArrayList<>(big.getStores());
        locations.addAll(big.getCentres());
        Map<String, Integer> quantities = new HashMap<>();
        for (Location location : locations) {
            for (StockRecord record : location.getStockRecords()) {
                quantities.put(location.getId() + record.getProductId(), record.getQuantity());
            }
        }
        return quantities;
    }
}
