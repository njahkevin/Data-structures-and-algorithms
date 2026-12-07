package supermarket.allocation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AllocatorTest {

    private SupermarketNetwork network;
    private RequestManager manager;

    // stores at 0, 10 and 20, centres at 1 and 19
    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addCentre(new DistributionCentre("D1", "West", 1, 0));
        network.addCentre(new DistributionCentre("D2", "East", 19, 0));
        for (int i = 1; i <= 3; i++) {
            network.addStore(new Store("S" + i, "Store " + i, (i - 1) * 10, 0));
            network.addStockRecord("S" + i, "P1", 0, 5);
        }
        network.setCurrentDay(10);
        manager = new RequestManager(network);
    }

    private void stock(int west, int east) {
        network.addStockRecord("D1", "P1", west, 0);
        network.addStockRecord("D2", "P1", east, 0);
    }

    // no sales, so a score is 35 if urgent, 25 for being empty, 20 for being due, and 5 a day
    private ReplenishmentRequest request(String store, int quantity, int created, boolean urgent) {
        return manager.create(store, "P1", quantity, created, 10, urgent);
    }

    private RequestOutcome outcome(AllocationPlan plan, ReplenishmentRequest request) {
        for (RequestOutcome outcome : plan.outcomes()) {
            if (outcome.requestId().equals(request.getRequestId())) return outcome;
        }
        return null;
    }

    private int sent(Allocator allocator, ReplenishmentRequest request) {
        return outcome(allocator.plan(network, manager), request).sent();
    }

    private List<Allocator> all() {
        return List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator());
    }

    @Test
    void enoughStockFillsEveryone() {
        stock(50, 50);
        ReplenishmentRequest a = request("S1", 60, 9, false);
        ReplenishmentRequest b = request("S2", 40, 8, true);
        for (Allocator allocator : all()) {
            assertEquals(60, sent(allocator, a));
            assertEquals(40, sent(allocator, b));
            assertFalse(outcome(allocator.plan(network, manager), a).isContested());
        }
    }

    @Test
    void exactlyEnoughIsNotAShortage() {
        stock(60, 40);
        ReplenishmentRequest a = request("S1", 60, 9, false);
        ReplenishmentRequest b = request("S2", 40, 9, false);
        for (Allocator allocator : all()) {
            AllocationPlan plan = allocator.plan(network, manager);
            assertEquals("Enough stock for everyone", outcome(plan, a).reason());
            assertEquals(60, outcome(plan, a).sent());
            assertEquals(40, outcome(plan, b).sent());
        }
    }

    @Test
    void onlyWhatIsStillOwedCounts() {
        stock(50, 0);
        ReplenishmentRequest a = request("S1", 100, 9, false);
        ReplenishmentRequest b = request("S2", 30, 9, false);
        manager.recordFulfilment(a.getRequestId(), 80);

        // 20 + 30 owed and 50 in stock, so nothing is scarce even though 130 was asked for
        for (Allocator allocator : all()) {
            AllocationPlan plan = allocator.plan(network, manager);
            assertEquals(20, outcome(plan, a).owed());
            assertEquals(20, outcome(plan, a).sent());
            assertEquals(30, outcome(plan, b).sent());
            assertFalse(outcome(plan, a).isContested());
        }
    }

    @Test
    void noStockSendsNothing() {
        stock(0, 0);
        ReplenishmentRequest a = request("S1", 60, 9, true);
        for (Allocator allocator : all()) {
            AllocationPlan plan = allocator.plan(network, manager);
            assertEquals(0L, plan.getUnitsSent());
            assertTrue(plan.getTransfers().isEmpty());
            assertEquals("No centre has any in stock", outcome(plan, a).reason());
        }
    }

    @Test
    void noRequestsGivesAnEmptyPlan() {
        stock(5, 5);
        for (Allocator allocator : all()) {
            assertTrue(allocator.plan(network, manager).outcomes().isEmpty());
        }
    }

    @Test
    void firstComeIgnoresPriority() {
        stock(50, 0);
        ReplenishmentRequest newer = request("S1", 40, 9, true);
        ReplenishmentRequest older = request("S2", 40, 8, false);
        assertEquals(40, sent(new FirstComeAllocator(), older));
        assertEquals(10, sent(new FirstComeAllocator(), newer));
    }

    @Test
    void priorityServesTheHighestScoreFirst() {
        stock(50, 0);
        ReplenishmentRequest newer = request("S1", 40, 9, true);
        ReplenishmentRequest older = request("S2", 40, 8, false);
        assertEquals(40, sent(new PriorityAllocator(), newer));
        assertEquals(10, sent(new PriorityAllocator(), older));
    }

    @Test
    void firstComeTiesGoToTheLowerId() {
        stock(50, 0);
        ReplenishmentRequest a = request("S1", 40, 9, false);
        ReplenishmentRequest b = request("S2", 40, 9, true);
        assertEquals(40, sent(new FirstComeAllocator(), a));
        assertEquals(10, sent(new FirstComeAllocator(), b));
    }

    // worked out by hand, scores are 80 and 45 so the percentages are in that ratio
    // 100 owed each and 50 in stock, 50 * 80 / 125 = 32
    @Test
    void fairShareSplitsByScore() {
        stock(50, 0);
        ReplenishmentRequest urgent = request("S1", 100, 10, true);
        ReplenishmentRequest normal = request("S2", 100, 10, false);
        assertEquals(80.0, manager.getScore(urgent.getRequestId()).total(), 1e-9);
        assertEquals(45.0, manager.getScore(normal.getRequestId()).total(), 1e-9);
        assertEquals(32, sent(new FairShareAllocator(), urgent));
        assertEquals(18, sent(new FairShareAllocator(), normal));
    }

    // 150 in stock would give the urgent one 96%, 170 would give it over 100% so the extra goes to the other
    @Test
    void fairShareNeverGoesOver100Percent() {
        stock(170, 0);
        ReplenishmentRequest urgent = request("S1", 100, 10, true);
        ReplenishmentRequest normal = request("S2", 100, 10, false);
        assertEquals(100, sent(new FairShareAllocator(), urgent));
        assertEquals(70, sent(new FairShareAllocator(), normal));
    }

    @Test
    void equalScoresGetEqualPercentages() {
        stock(60, 0);
        ReplenishmentRequest a = request("S1", 100, 10, false);
        ReplenishmentRequest b = request("S2", 20, 10, false);
        assertEquals(50, sent(new FairShareAllocator(), a));
        assertEquals(10, sent(new FairShareAllocator(), b));
    }

    // 3 equal requests and 10 units, 3.33 each so one of them gets the spare
    @Test
    void roundingLosesNothing() {
        stock(10, 0);
        ReplenishmentRequest a = request("S1", 30, 10, false);
        ReplenishmentRequest b = request("S2", 30, 10, false);
        ReplenishmentRequest c = request("S3", 30, 10, false);
        FairShareAllocator fair = new FairShareAllocator();
        assertEquals(4, sent(fair, a)); // tied, so the lower id
        assertEquals(3, sent(fair, b));
        assertEquals(3, sent(fair, c));
    }

    @Test
    void splittingARequestGainsNothing() {
        stock(50, 0);
        ReplenishmentRequest whole = request("S1", 100, 10, false);
        ReplenishmentRequest half = request("S2", 50, 10, false);
        ReplenishmentRequest otherHalf = request("S2", 50, 10, false);
        FairShareAllocator fair = new FairShareAllocator();
        assertEquals(sent(fair, whole), sent(fair, half) + sent(fair, otherHalf));
    }

    @Test
    void zeroScoresStillGetAShare() {
        network.addStock("S1", "P1", 500);
        network.addStock("S2", "P1", 500);
        stock(50, 0);
        ReplenishmentRequest a = manager.create("S1", "P1", 100, 500, false);
        ReplenishmentRequest b = manager.create("S2", "P1", 100, 500, false);
        assertEquals(0.0, manager.getScore(a.getRequestId()).total(), 1e-9);
        assertEquals(25, sent(new FairShareAllocator(), a));
        assertEquals(25, sent(new FairShareAllocator(), b));
    }

    @Test
    void usesTheNearestCentre() {
        stock(100, 100);
        ReplenishmentRequest west = request("S1", 10, 10, false);
        ReplenishmentRequest east = request("S3", 10, 10, false);
        for (Allocator allocator : all()) {
            AllocationPlan plan = allocator.plan(network, manager);
            assertEquals("D1", outcome(plan, west).transfers().get(0).centreId());
            assertEquals("D2", outcome(plan, east).transfers().get(0).centreId());
        }
    }

    @Test
    void splitsAcrossCentresWhenTheNearestRunsOut() {
        stock(6, 100);
        ReplenishmentRequest west = request("S1", 10, 10, false);
        List<Allocation> transfers = outcome(new PriorityAllocator().plan(network, manager), west).transfers();
        assertEquals(2, transfers.size());
        assertEquals("D1", transfers.get(0).centreId());
        assertEquals(6, transfers.get(0).quantity());
        assertEquals(4, transfers.get(1).quantity());
        assertTrue(transfers.get(0).reason().contains("nearest centre"));
        assertTrue(transfers.get(1).reason().contains("next nearest"));
    }

    // a known weakness, kept so its on record: nearest first isnt always the shortest overall
    // the middle store goes first and takes the west centre, so the west store has to go all the way east
    @Test
    void nearestFirstIsNotAlwaysTheShortestOverall() {
        network.addStore(new Store("S4", "Middle", 9.9, 0));
        network.addStockRecord("S4", "P1", 0, 5);
        stock(10, 10);
        request("S4", 10, 10, true);
        request("S1", 10, 10, false);

        // 8.9 + 19 against 9.1 + 1 the other way round
        AllocationMetrics metrics = AllocationMetrics.of(new PriorityAllocator().plan(network, manager), network);
        assertEquals((8.9 + 19) / 2, metrics.averageDistance(), 1e-9);
        assertTrue(metrics.averageDistance() > (9.1 + 1) / 2);
    }

    @Test
    void worksPastTheIntLimit() {
        stock(Integer.MAX_VALUE, Integer.MAX_VALUE);
        ReplenishmentRequest a = request("S1", Integer.MAX_VALUE, 10, true);
        ReplenishmentRequest b = request("S2", Integer.MAX_VALUE, 10, false);
        ReplenishmentRequest c = request("S3", Integer.MAX_VALUE, 10, false);
        for (Allocator allocator : all()) {
            long total = (long) sent(allocator, a) + sent(allocator, b) + sent(allocator, c);
            assertEquals(2L * Integer.MAX_VALUE, total);
        }
    }

    @Test
    void planningChangesNothing() {
        stock(30, 10);
        ReplenishmentRequest a = request("S1", 60, 10, true);
        for (Allocator allocator : all()) {
            allocator.plan(network, manager);
        }
        assertEquals(40L, network.getCentreTotal("P1"));
        assertEquals(0, network.getStore("S1").getQuantity("P1"));
        assertEquals(60, a.getOutstanding());
        assertEquals(1, manager.getOpenCount());
    }

    // rules every plan has to follow, on many generated networks
    @Test
    void everyPlanFollowsTheRules() {
        for (long seed = 1; seed <= 15; seed++) {
            SupermarketNetwork big = new DataGenerator(new GeneratorConfig(seed, 3, 15, 30, 14)).generate();
            RequestManager bigManager = new RequestManager(big);
            RequestGenerator.generate(big, bigManager, seed);

            for (Allocator allocator : all()) {
                checkPlan(allocator.plan(big, bigManager), big, bigManager);
            }
            checkFairShares(new FairShareAllocator().plan(big, bigManager));
        }
    }

    private void checkPlan(AllocationPlan plan, SupermarketNetwork big, RequestManager bigManager) {
        assertEquals(bigManager.getOpenCount(), plan.outcomes().size());
        Map<String, Long> sentByProduct = new HashMap<>();
        Map<String, Integer> takenByCentre = new HashMap<>();
        int rank = 1;

        for (RequestOutcome outcome : plan.outcomes()) {
            assertEquals(rank++, outcome.rank());
            assertTrue(outcome.sent() >= 0 && outcome.sent() <= outcome.owed());
            assertFalse(outcome.reason().isEmpty());
            sentByProduct.merge(outcome.productId(), (long) outcome.sent(), Long::sum);

            int moved = 0;
            for (Allocation transfer : outcome.transfers()) {
                assertEquals(outcome.requestId(), transfer.requestId());
                moved += transfer.quantity();
                int taken = takenByCentre.merge(transfer.centreId() + transfer.productId(), transfer.quantity(), Integer::sum);
                assertTrue(taken <= big.getCentre(transfer.centreId()).getQuantity(transfer.productId()));
            }
            assertEquals(outcome.sent(), moved);
        }

        // nothing is held back while someone is still owed some
        for (RequestOutcome outcome : plan.outcomes()) {
            long expected = Math.min(outcome.supply(), outcome.demand());
            assertEquals(expected, sentByProduct.get(outcome.productId()).longValue());
        }
    }

    // percentage filled goes up with the score, or is already 100%, give or take the rounding
    private void checkFairShares(AllocationPlan plan) {
        List<RequestOutcome> contested = new ArrayList<>();
        for (RequestOutcome outcome : plan.outcomes()) {
            if (outcome.isContested()) contested.add(outcome);
        }
        for (RequestOutcome a : contested) {
            for (RequestOutcome b : contested) {
                if (!a.productId().equals(b.productId()) || a.isFull()) continue;
                double perPointA = a.sent() / (a.owed() * Math.max(1, a.score()));
                double perPointB = b.sent() / (b.owed() * Math.max(1, b.score()));
                double rounding = 1 / (a.owed() * Math.max(1, a.score())) + 1 / (b.owed() * Math.max(1, b.score()));
                assertTrue(perPointA >= perPointB - rounding - 1e-9);
            }
        }
    }
}
