package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.RequestStatus;
import supermarket.model.SaleRecord;
import supermarket.model.StockRecord;
import supermarket.model.Store;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RequestManagerTest {

    private SupermarketNetwork network;
    private RequestManager manager;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addProduct(new Product("P2", "Bagels", "Bakery"));
        network.addCentre(new DistributionCentre("D1", "North", 0, 0));
        for (String store : List.of("S1", "S2")) {
            network.addStore(new Store(store, "Store " + store, 0, 0));
            network.addStockRecord(store, "P1", 40, 5);
        }
        for (int day = 0; day < 30; day++) {
            network.addSale(new SaleRecord("S1", "P1", day, 10));
            network.addSale(new SaleRecord("S2", "P1", day, 10));
        }
        network.setCurrentDay(30);
        manager = new RequestManager(network);
    }

    private double total(ReplenishmentRequest request) {
        return manager.getScore(request.getRequestId()).total();
    }

    @Test
    void createdRequestsJoinTheQueue() {
        ReplenishmentRequest request = manager.create("S1", "P1", 20, 35, false);
        assertEquals(30, request.getCreatedDay());
        assertEquals(1, manager.getOpenCount());
        assertEquals(request, manager.getNext());
        assertEquals(request, manager.get(request.getRequestId()));
        assertTrue(manager.hasOpenRequest("S1", "P1"));
    }

    @Test
    void badRequestsAreRejectedAndNotStored() {
        assertThrows(IllegalArgumentException.class, () -> manager.create("S9", "P1", 5, 35, false));
        // centres dont ask for stock
        assertThrows(IllegalArgumentException.class, () -> manager.create("D1", "P1", 5, 35, false));
        assertThrows(IllegalArgumentException.class, () -> manager.create("S1", "P2", 5, 35, false));
        assertThrows(IllegalArgumentException.class, () -> manager.create("S1", "P1", 0, 35, false));
        assertThrows(IllegalArgumentException.class, () -> manager.create("S1", "P1", 5, 29, false));
        assertThrows(IllegalArgumentException.class, () -> manager.create("S1", "P1", 5, 31, 35, false));

        assertTrue(manager.getAll().isEmpty());
        assertEquals(0, manager.getOpenCount());
        assertFalse(manager.hasOpenRequest("S1", "P1"));
        assertEquals("R000001", manager.create("S1", "P1", 5, 35, false).getRequestId());
    }

    @Test
    void markingUrgentMovesItUp() {
        ReplenishmentRequest first = manager.create("S1", "P1", 60, 31, false);
        ReplenishmentRequest second = manager.create("S2", "P1", 5, 40, false);
        assertEquals(first, manager.getNext());

        manager.setUrgent(second.getRequestId(), true);
        assertEquals(second, manager.getNext());

        manager.setUrgent(second.getRequestId(), false);
        assertEquals(first, manager.getNext());
    }

    @Test
    void cancelledRequestsLeaveTheQueueButAreKept() {
        ReplenishmentRequest first = manager.create("S1", "P1", 60, 31, false);
        ReplenishmentRequest second = manager.create("S2", "P1", 5, 40, false);
        manager.cancel(first.getRequestId());

        assertEquals(second, manager.getNext());
        assertEquals(1, manager.getOpenCount());
        assertEquals(2, manager.getAll().size());
        assertFalse(manager.hasOpenRequest("S1", "P1"));
        assertThrows(IllegalStateException.class, () -> manager.cancel(first.getRequestId()));
    }

    @Test
    void partlySentStaysFullySentLeaves() {
        ReplenishmentRequest request = manager.create("S1", "P1", 20, 35, false);
        double before = total(request);

        manager.recordFulfilment(request.getRequestId(), 15);
        assertEquals(RequestStatus.PARTIALLY_FULFILLED, request.getStatus());
        assertTrue(total(request) < before); // less is owed now
        assertEquals(1, manager.getOpenCount());

        manager.recordFulfilment(request.getRequestId(), 5);
        assertEquals(0, manager.getOpenCount());
        assertNull(manager.getNext());
        assertThrows(IllegalStateException.class, () -> manager.recordFulfilment(request.getRequestId(), 1));
    }

    @Test
    void sendingTooMuchChangesNothing() {
        ReplenishmentRequest request = manager.create("S1", "P1", 20, 35, false);
        double before = total(request);
        assertThrows(IllegalArgumentException.class, () -> manager.recordFulfilment(request.getRequestId(), 21));
        assertEquals(20, request.getOutstanding());
        assertEquals(before, total(request), 1e-9);
    }

    @Test
    void storeStockChangesReprioritiseOnTheirOwn() {
        ReplenishmentRequest first = manager.create("S1", "P1", 20, 35, false);
        ReplenishmentRequest second = manager.create("S2", "P1", 20, 35, false);
        double firstBefore = total(first);
        assertEquals(first, manager.getNext()); // equal, so lower id

        network.removeStock("S2", "P1", 40);
        assertEquals(second, manager.getNext());
        assertEquals(firstBefore, total(first), 1e-9);

        network.addStock("S2", "P1", 100);
        assertEquals(first, manager.getNext());
    }

    @Test
    void everyRequestForTheSameStockIsUpdated() {
        ReplenishmentRequest a = manager.create("S1", "P1", 20, 35, false);
        ReplenishmentRequest b = manager.create("S1", "P1", 30, 38, false);
        double aBefore = total(a);
        double bBefore = total(b);

        manager.cancel(manager.create("S1", "P1", 40, 38, false).getRequestId());
        network.removeStock("S1", "P1", 40);
        assertTrue(total(a) > aBefore);
        assertTrue(total(b) > bBefore);
    }

    @Test
    void aNewDayRaisesWaitingRequests() {
        ReplenishmentRequest request = manager.create("S1", "P1", 20, 35, false);
        double before = total(request);

        // a normal day of sales, so demand stays the same
        network.addSale(new SaleRecord("S1", "P1", 30, 10));
        network.addSale(new SaleRecord("S2", "P1", 30, 10));
        network.setCurrentDay(31);

        // one day of waiting, and one day closer to the deadline
        assertEquals(before + 5 + 20.0 / 14, total(request), 1e-9);
        assertEquals(4, manager.getDaysLeft(request.getRequestId()));
    }

    @Test
    void theDayCannotGoBackwards() {
        assertThrows(IllegalArgumentException.class, () -> network.setCurrentDay(29));
        assertEquals(30, network.getCurrentDay());
    }

    @Test
    void urgentRequestsCannotBlockAnOldOneForever() {
        ReplenishmentRequest old = manager.create("S1", "P1", 1, 500, false);

        // a new urgent request every day
        int firstDayOnTop = -1;
        for (int day = 31; day <= 60; day++) {
            network.setCurrentDay(day);
            ReplenishmentRequest newest = manager.create("S2", "P1", 1000, day, true);
            if (manager.getNext() == old && firstDayOnTop == -1) firstDayOnTop = day;
            // only the newest competes, as if the one before was sent
            manager.cancel(newest.getRequestId());
        }
        assertTrue(firstDayOnTop != -1 && firstDayOnTop <= 51);
    }

    @Test
    void unknownIdsAreRejected() {
        assertNull(manager.get("R9"));
        assertThrows(IllegalArgumentException.class, () -> manager.cancel("R9"));
        assertThrows(IllegalArgumentException.class, () -> manager.setUrgent("R9", true));
    }

    // scores kept up to date bit by bit have to equal scores worked out from nothing
    @Test
    void scoresNeverGoStale() {
        SupermarketNetwork big = new DataGenerator(new GeneratorConfig(5, 2, 6, 20, 28)).generate();
        RequestManager bigManager = new RequestManager(big);
        RequestGenerator.generate(big, bigManager, 5);
        PriorityCalculator fresh = new PriorityCalculator(big);

        List<StockRecord> records = new ArrayList<>();
        for (Store store : big.getStores()) records.addAll(store.getStockRecords());
        records.sort((a, b) -> (a.getLocationId() + a.getProductId()).compareTo(b.getLocationId() + b.getProductId()));

        Random random = new Random(21);
        for (int i = 0; i < 1500; i++) {
            StockRecord record = records.get(random.nextInt(records.size()));
            List<ReplenishmentRequest> open = bigManager.getOpenInOrder();
            ReplenishmentRequest picked = open.isEmpty() ? null : open.get(random.nextInt(open.size()));
            int choice = random.nextInt(20);

            if (choice < 6) {
                big.addStock(record.getLocationId(), record.getProductId(), 1 + random.nextInt(40));
            } else if (choice < 11 && record.getQuantity() > 0) {
                big.removeStock(record.getLocationId(), record.getProductId(), 1 + random.nextInt(record.getQuantity()));
            } else if (choice < 14) {
                bigManager.create(record.getLocationId(), record.getProductId(), 1 + random.nextInt(90),
                        big.getCurrentDay() + random.nextInt(12), random.nextBoolean());
            } else if (choice < 16 && picked != null) {
                bigManager.setUrgent(picked.getRequestId(), random.nextBoolean());
            } else if (choice < 17 && picked != null) {
                bigManager.cancel(picked.getRequestId());
            } else if (choice < 19 && picked != null) {
                bigManager.recordFulfilment(picked.getRequestId(), 1 + random.nextInt(picked.getOutstanding()));
            } else if (random.nextInt(10) == 0) {
                big.setCurrentDay(big.getCurrentDay() + 1);
            }

            checkQueue(bigManager, fresh);
        }
    }

    private void checkQueue(RequestManager bigManager, PriorityCalculator fresh) {
        int open = 0;
        double best = Double.NEGATIVE_INFINITY;
        for (ReplenishmentRequest request : bigManager.getAll()) {
            if (!request.isOpen()) continue;
            open++;
            PriorityScore expected = fresh.score(request);
            assertEquals(expected, bigManager.getScore(request.getRequestId()));
            best = Math.max(best, expected.total());
        }
        assertEquals(open, bigManager.getOpenCount());
        if (open > 0) {
            assertEquals(best, total(bigManager, bigManager.getNext()), 1e-9);
        }
    }

    private double total(RequestManager from, ReplenishmentRequest request) {
        return from.getScore(request.getRequestId()).total();
    }
}
