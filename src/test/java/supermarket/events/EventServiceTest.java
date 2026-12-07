package supermarket.events;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.allocation.AllocationPlan;
import supermarket.allocation.AllocationService;
import supermarket.allocation.FairShareAllocator;
import supermarket.allocation.RequestOutcome;
import supermarket.data.DataGenerator;
import supermarket.data.DemandModel;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.data.SalesSimulator;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.SaleRecord;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.PriorityCalculator;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class EventServiceTest {

    private SupermarketNetwork network;
    private RequestManager manager;
    private AllocationService allocations;
    private DemandModel model;
    private EventService events;

    @BeforeEach
    void setUp() {
        load(new GeneratorConfig(42, 3, 6, 20, 28));
    }

    private void load(GeneratorConfig config) {
        DataGenerator generator = new DataGenerator(config);
        network = generator.generate();
        model = generator.getDemandModel();
        manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, config.seed());
        allocations = new AllocationService(network, manager);
        events = new EventService(network, manager, allocations, model, config.seed());
    }

    private NetworkEvent last() {
        return events.getLog().get(events.getLog().size() - 1);
    }

    // a request whose product some centre holds
    private ReplenishmentRequest stockedRequest() {
        for (ReplenishmentRequest request : manager.getOpenInOrder()) {
            if (network.getCentreTotal(request.getProductId()) > 0) return request;
        }
        return null;
    }

    private DistributionCentre holder(String productId) {
        return network.getCentresWithStock(productId).get(0);
    }

    // ==================== CENTRES ====================

    @Test
    void deliveriesAddStock() {
        String product = stockedRequest().getProductId();
        long before = network.getCentreTotal(product);
        events.delivery(holder(product).getId(), product, 25);
        assertEquals(before + 25, network.getCentreTotal(product));
        assertEquals(EventType.DELIVERY, last().type());
        assertTrue(last().effect().contains(String.format("Centres hold %,d", before + 25)));
    }

    // no score depends on centre stock, so none should be worked out again
    @Test
    void centreChangesRescoreNothing() {
        String product = stockedRequest().getProductId();
        events.delivery(holder(product).getId(), product, 25);
        assertEquals(0L, last().rescored());
        events.stockLoss(holder(product).getId(), product);
        assertEquals(0L, last().rescored());
        events.setAvailable(product, false);
        assertEquals(0L, last().rescored());
    }

    @Test
    void centresCanStartCarryingAProduct() {
        for (Product product : network.getProducts()) {
            for (DistributionCentre centre : network.getCentres()) {
                if (centre.getStockRecord(product.getProductId()) == null) {
                    events.delivery(centre.getId(), product.getProductId(), 9);
                    assertEquals(9, centre.getQuantity(product.getProductId()));
                    return;
                }
            }
        }
        fail("The network should have at least one gap to fill");
    }

    @Test
    void anEmptyDeliveryDoesntStartCarryingAProduct() {
        for (Product product : network.getProducts()) {
            for (DistributionCentre centre : network.getCentres()) {
                if (centre.getStockRecord(product.getProductId()) != null) continue;
                assertThrows(IllegalArgumentException.class,
                        () -> events.delivery(centre.getId(), product.getProductId(), 0));
                assertNull(centre.getStockRecord(product.getProductId()));
            }
        }
    }

    @Test
    void aDeliveryTooBigToHoldChangesNothing() {
        String product = stockedRequest().getProductId();
        DistributionCentre centre = holder(product);
        int before = centre.getQuantity(product);
        assertThrows(IllegalArgumentException.class,
                () -> events.delivery(centre.getId(), product, Integer.MAX_VALUE - before + 1));
        assertEquals(before, centre.getQuantity(product));
        assertTrue(events.getLog().isEmpty());

        events.delivery(centre.getId(), product, Integer.MAX_VALUE - before); // exactly full is fine
        assertEquals(Integer.MAX_VALUE, centre.getQuantity(product));
    }

    @Test
    void stockLossEmptiesTheCentre() {
        String product = stockedRequest().getProductId();
        DistributionCentre centre = holder(product);
        long before = network.getCentreTotal(product);
        int held = centre.getQuantity(product);

        events.stockLoss(centre.getId(), product);
        assertEquals(0, centre.getQuantity(product));
        assertEquals(before - held, network.getCentreTotal(product));
        assertFalse(network.getCentresWithStock(product).contains(centre));
        // theres nothing left to lose
        assertThrows(IllegalArgumentException.class, () -> events.stockLoss(centre.getId(), product));
    }

    @Test
    void shortfallIsWorkedOutFromWhatIsOwed() {
        String product = stockedRequest().getProductId();
        for (DistributionCentre centre : network.getCentresWithStock(product)) events.stockLoss(centre.getId(), product);
        assertTrue(last().effect().endsWith(String.format("short by %,d", manager.getOwed(product))));
        events.delivery("DC01", product, (int) manager.getOwed(product));
        assertFalse(last().effect().contains("short"));
    }

    // ==================== AVAILABILITY ====================

    @Test
    void withdrawnProductsAreNotSentOrRequested() {
        ReplenishmentRequest request = stockedRequest();
        String product = request.getProductId();
        AllocationPlan before = new FairShareAllocator().plan(network, manager);
        events.setAvailable(product, false);

        // a plan made before is refused
        assertThrows(IllegalStateException.class, () -> events.send(before));

        for (RequestOutcome outcome : new FairShareAllocator().plan(network, manager).outcomes()) {
            if (!outcome.productId().equals(product)) continue;
            assertEquals(0, outcome.sent());
            assertFalse(outcome.isContested());
            assertEquals("This product is unavailable right now", outcome.reason());
        }
        assertThrows(IllegalArgumentException.class,
                () -> events.createRequest(request.getStoreId(), product, 5, network.getCurrentDay(), false));
        assertTrue(request.isOpen());
    }

    @Test
    void makingItAvailableAgainPutsThingsBack() {
        AllocationPlan before = new FairShareAllocator().plan(network, manager);
        String product = stockedRequest().getProductId();
        events.setAvailable(product, false);
        events.setAvailable(product, true);
        assertEquals(before, new FairShareAllocator().plan(network, manager));
        assertThrows(IllegalArgumentException.class, () -> events.setAvailable(product, true));
    }

    @Test
    void withdrawnProductsAreNotReorderedOrDelivered() {
        String product = stockedRequest().getProductId();
        events.setAvailable(product, false);
        long stock = network.getCentreTotal(product);
        int open = manager.getOpenCount(product);
        for (int i = 0; i < 14; i++) events.nextDay();
        assertEquals(stock, network.getCentreTotal(product));
        assertEquals(open, manager.getOpenCount(product));
    }

    // ==================== REQUESTS ====================

    @Test
    void requestChangesAreLoggedAndOnlyRescoreThemselves() {
        ReplenishmentRequest created = events.createRequest("S001", "P0001", 30, network.getCurrentDay() + 3, false);
        assertEquals(EventType.REQUEST, last().type());
        assertEquals(0L, last().rescored()); // a first score isnt a rescore

        events.setUrgent(created.getRequestId(), true);
        assertEquals(EventType.URGENCY, last().type());
        assertEquals(1L, last().rescored());

        events.cancel(created.getRequestId());
        assertEquals(EventType.CANCELLED, last().type());
        assertEquals(String.format("%,d units are no longer owed", 30), last().effect());
        assertEquals(0L, last().rescored());
    }

    @Test
    void sendingIsLogged() {
        int before = manager.getOpenCount();
        AllocationPlan plan = new FairShareAllocator().plan(network, manager);
        events.send(plan);
        assertEquals(EventType.SENT, last().type());
        assertEquals(String.format("Open requests went from %,d to %,d", before, manager.getOpenCount()), last().effect());
        assertEquals(manager.getOpenCount(), last().open());
    }

    @Test
    void nothingIsLoggedWhenAChangeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> events.delivery("DC99", "P0001", 5));
        assertThrows(IllegalArgumentException.class, () -> events.delivery("S001", "P0001", 5));
        assertThrows(IllegalArgumentException.class, () -> events.delivery("DC01", "P9999", 5));
        assertThrows(IllegalArgumentException.class, () -> events.delivery("DC01", "P0001", 0));
        assertThrows(IllegalArgumentException.class, () -> events.createRequest("S001", "P0001", 0, 99, false));
        assertThrows(IllegalArgumentException.class, () -> events.cancel("R9"));
        assertThrows(IllegalArgumentException.class, () -> events.setUrgent("R9", true));
        assertThrows(IllegalArgumentException.class, () -> events.setAvailable("P0001", true));
        assertThrows(IllegalArgumentException.class, () -> events.demandSpike("S99", "P0001", 5));
        assertThrows(IllegalArgumentException.class, () -> events.demandSpike("S001", "P0001", 0));
        assertThrows(IllegalArgumentException.class, () -> events.demandSpike("S001", "P0001", 61));
        assertTrue(events.getLog().isEmpty());
    }

    // ==================== DEMAND AND DAYS ====================

    @Test
    void spikesTripleDemandForTheirDaysOnly() {
        int today = network.getCurrentDay();
        double usual = model.expected("S001", "P0001", today);
        double usualLater = model.expected("S001", "P0001", today + 2);
        events.demandSpike("S001", "P0001", 2);
        assertEquals(usual * 3, model.expected("S001", "P0001", today), 1e-9);
        assertEquals(usualLater, model.expected("S001", "P0001", today + 2), 1e-9);
        assertTrue(model.expected("S002", "P0001", today) > 0);
        assertEquals(EventType.SPIKE, last().type());
    }

    @Test
    void spikesOnlyHappenWhereAProductIsSold() {
        network.addStore(new Store("S099", "Empty", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> events.demandSpike("S099", "P0001", 5));
    }

    @Test
    void overlappingSpikesDontStack() {
        double usual = model.expected("S001", "P0001", network.getCurrentDay());
        events.demandSpike("S001", "P0001", 5);
        events.demandSpike("S001", "P0001", 5);
        assertEquals(usual * 3, model.expected("S001", "P0001", network.getCurrentDay()), 1e-9);
    }

    @Test
    void trendsLevelOff() {
        for (Product product : network.getProducts()) {
            String id = product.getProductId();
            assertEquals(model.expected("S001", id, 12 * 7), model.expected("S001", id, 30 * 7), 1e-9);
        }
    }

    @Test
    void lostSalesAreWhatTheShelvesCouldNotCover() {
        SalesSimulator simulator = new SalesSimulator(network, model, 1);
        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) network.addStock(store.getId(), product.getProductId(), 100_000);
        }
        SalesSimulator.DayResult full = simulator.simulateDay();
        assertTrue(full.sold() > 0);
        assertEquals(0L, full.lost());

        for (Store store : network.getStores()) {
            for (StockRecord record : store.getStockRecords()) {
                network.removeStock(store.getId(), record.getProductId(), record.getQuantity());
            }
        }
        SalesSimulator.DayResult empty = new SalesSimulator(network, model, 1).simulateDay();
        assertEquals(0L, empty.sold());
        assertEquals(full.sold(), empty.lost()); // the same customers, and nothing for them to buy

        // one left on every shelf, so exactly one fewer is lost for each
        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) network.addStock(store.getId(), product.getProductId(), 1);
        }
        SalesSimulator.DayResult one = new SalesSimulator(network, model, 1).simulateDay();
        assertEquals(full.sold(), one.sold() + one.lost());
        assertTrue(one.sold() > 0);
    }

    // the whole network gets 0.6 to 1.3 of a normal week, however many centres share it
    @Test
    void deliveriesAreAboutAWeekOfDemand() {
        Map<String, Long> before = new HashMap<>();
        for (Product product : network.getProducts()) before.put(product.getProductId(), network.getCentreTotal(product.getProductId()));
        for (int i = 0; i < 7; i++) events.nextDay();

        for (Product product : network.getProducts()) {
            String id = product.getProductId();
            double week = 0;
            // early weeks have no trend yet, so this is close to a normal week
            for (int day = 0; day < 7; day++) {
                for (Store store : network.getStores()) week += model.expected(store.getId(), id, day);
            }
            double delivered = network.getCentreTotal(id) - before.get(id);
            assertTrue(delivered >= week * 0.5 && delivered <= week * 1.4);
        }
    }

    @Test
    void lostSalesAreKeptForEachStore() {
        long lost = 0;
        for (int i = 0; i < 10; i++) lost += events.nextDay().lost();
        long byStore = 0;
        for (Store store : network.getStores()) byStore += events.getLostSales(store.getId());
        assertTrue(lost > 0);
        assertEquals(lost, byStore);
        assertEquals(0L, events.getLostSales("S99"));
    }

    @Test
    void aNewDayRescoresEveryOpenRequest() {
        int open = manager.getOpenCount();
        events.nextDay();
        assertTrue(last().rescored() >= open);
    }

    @Test
    void aDaySellsDeliversAndReorders() {
        int day = network.getCurrentDay();
        long salesBefore = network.getSales().size();
        Map<String, Integer> before = storeStock();
        events.nextDay();

        assertEquals(day + 1, network.getCurrentDay());
        assertTrue(network.getSales().size() > salesBefore);
        assertEquals(EventType.DAY, last().type());
        assertEquals(day, last().day());

        // what left the shelves is exactly what was sold
        Map<String, Integer> sold = new HashMap<>();
        for (SaleRecord sale : network.getSales()) {
            if (sale.day() == day) sold.merge(sale.storeId() + sale.productId(), sale.quantity(), Integer::sum);
        }
        Map<String, Integer> after = storeStock();
        for (String key : before.keySet()) {
            assertEquals(before.get(key) - sold.getOrDefault(key, 0), after.get(key).intValue());
        }

        // everything low has been asked for
        for (StockRecord record : network.getLowStock()) {
            assertTrue(manager.hasOpenRequest(record.getLocationId(), record.getProductId()));
        }
    }

    private Map<String, Integer> storeStock() {
        Map<String, Integer> stock = new HashMap<>();
        for (Store store : network.getStores()) {
            for (StockRecord record : store.getStockRecords()) {
                stock.put(store.getId() + record.getProductId(), record.getQuantity());
            }
        }
        return stock;
    }

    @Test
    void lowStockIsOnlyRequestedOnce() {
        for (int i = 0; i < 10; i++) events.nextDay();
        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) {
                int open = 0;
                for (ReplenishmentRequest request : manager.getAll()) {
                    if (request.isOpen() && request.getStoreId().equals(store.getId())
                            && request.getProductId().equals(product.getProductId())) open++;
                }
                assertTrue(open <= 1);
            }
        }
    }

    @Test
    void suppliersVisitEachProductOnceAWeek() {
        Map<String, Integer> visits = new HashMap<>();
        for (int i = 0; i < 7; i++) {
            Map<String, Long> before = new HashMap<>();
            for (Product product : network.getProducts()) {
                before.put(product.getProductId(), network.getCentreTotal(product.getProductId()));
            }
            events.nextDay();
            for (Product product : network.getProducts()) {
                if (network.getCentreTotal(product.getProductId()) > before.get(product.getProductId())) {
                    visits.merge(product.getProductId(), 1, Integer::sum);
                }
            }
        }
        assertEquals(20, visits.size());
        for (int count : visits.values()) assertEquals(1, count);
    }

    @Test
    void theSameSeedPlaysOutTheSame() {
        for (int i = 0; i < 10; i++) events.nextDay();
        List<NetworkEvent> first = List.copyOf(events.getLog());
        String requests = manager.getAll().toString(); // the order they were made in matters too
        setUp();
        for (int i = 0; i < 10; i++) events.nextDay();
        assertEquals(first, events.getLog());
        assertEquals(requests, manager.getAll().toString());
    }

    @Test
    void worksFromDayZero() {
        load(new GeneratorConfig(3, 2, 3, 10, 0));
        for (int i = 0; i < 10; i++) events.nextDay();
        assertEquals(10, network.getCurrentDay());
    }

    // everything at once, for weeks, and every lookup still has to match working it out from nothing
    @Test
    void lookupsStayRightThroughEverything() {
        Random random = new Random(17);
        PriorityCalculator fresh = new PriorityCalculator(network);

        for (int i = 0; i < 400; i++) {
            List<ReplenishmentRequest> open = manager.getOpenInOrder();
            ReplenishmentRequest picked = open.isEmpty() ? null : open.get(random.nextInt(open.size()));
            String product = String.format(Locale.ROOT, "P%04d", 1 + random.nextInt(20));
            String centre = String.format(Locale.ROOT, "DC%02d", 1 + random.nextInt(3));
            String store = String.format(Locale.ROOT, "S%03d", 1 + random.nextInt(6));
            try {
                switch (random.nextInt(9)) {
                    case 0 -> events.delivery(centre, product, 1 + random.nextInt(300));
                    case 1 -> events.stockLoss(centre, product);
                    case 2 -> events.setAvailable(product, random.nextInt(4) > 0);
                    case 3 -> events.createRequest(store, product, 1 + random.nextInt(80), network.getCurrentDay() + 2, random.nextBoolean());
                    case 4 -> { if (picked != null) events.setUrgent(picked.getRequestId(), random.nextBoolean()); }
                    case 5 -> { if (picked != null) events.cancel(picked.getRequestId()); }
                    case 6 -> events.demandSpike(store, product, 1 + random.nextInt(6));
                    case 7 -> events.nextDay();
                    default -> events.send(new FairShareAllocator().plan(network, manager));
                }
            } catch (IllegalArgumentException e) {
                // refused, like withdrawing something twice, so nothing should have changed
            }
            checkEverything(fresh);
        }
    }

    private void checkEverything(PriorityCalculator fresh) {
        Map<String, Long> owed = new HashMap<>();
        Map<String, Integer> count = new HashMap<>();
        for (ReplenishmentRequest request : manager.getAll()) {
            if (!request.isOpen()) continue;
            assertEquals(fresh.score(request), manager.getScore(request.getRequestId()));
            owed.merge(request.getProductId(), (long) request.getOutstanding(), Long::sum);
            count.merge(request.getProductId(), 1, Integer::sum);
        }

        assertEquals(network.findLowStockByScan(), network.getLowStock());
        for (Product product : network.getProducts()) {
            String id = product.getProductId();
            long total = 0;
            for (DistributionCentre centre : network.getCentres()) total += centre.getQuantity(id);
            assertEquals(total, network.getCentreTotal(id));
            assertEquals(owed.getOrDefault(id, 0L).longValue(), manager.getOwed(id));
            assertEquals(count.getOrDefault(id, 0).intValue(), manager.getOpenCount(id));
        }
    }
}
