package supermarket.allocation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.model.Allocation;
import supermarket.model.DistributionCentre;
import supermarket.model.Store;
import supermarket.service.SupermarketNetwork;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AllocationMetricsTest {

    private SupermarketNetwork network;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addCentre(new DistributionCentre("D1", "West", 0, 0));
        network.addStore(new Store("S1", "Near", 3, 4));
        network.addStore(new Store("S2", "Far", 6, 8));
    }

    // supply 50 of 100 is contested, anything else isnt
    private RequestOutcome outcome(String id, String store, double score, boolean urgent, int owed, int sent, long supply) {
        List<Allocation> transfers = sent == 0 ? List.of()
                : List.of(new Allocation(id, "D1", store, "P1", sent, 0, "test"));
        return new RequestOutcome(id, store, "P1", 1, score, urgent, owed, sent, supply, 100, "test", transfers);
    }

    private AllocationMetrics metrics(RequestOutcome... outcomes) {
        return AllocationMetrics.of(new AllocationPlan("Test", 0, List.of(outcomes)), network);
    }

    // every number here was worked out by hand
    @Test
    void knownPlanGetsTheExpectedNumbers() {
        AllocationMetrics metrics = metrics(
                outcome("R1", "S1", 80, true, 40, 40, 50),
                outcome("R2", "S2", 20, false, 40, 10, 50),
                outcome("R3", "S2", 10, true, 20, 0, 50));

        assertEquals(100L, metrics.unitsOwed());
        assertEquals(50L, metrics.unitsSent());
        assertEquals(1, metrics.full());
        assertEquals(1, metrics.partial());
        assertEquals(1, metrics.none());
        assertEquals(3, metrics.contested());
        assertEquals(40.0 / 60, metrics.urgentFilled(), 1e-9);
        assertEquals(3400.0 / 4200, metrics.priorityFilled(), 1e-9);
        assertEquals(1.25 * 1.25 / (3 * 1.0625), metrics.fairness(), 1e-9); // percentages 100, 25 and 0
        assertEquals(10.0 / 60, metrics.worstStore(), 1e-9);
        assertEquals((40 * 5 + 10 * 10) / 50.0, metrics.averageDistance(), 1e-9);
    }

    @Test
    void onlyContestedProductsCountTowardsFairness() {
        AllocationMetrics metrics = metrics(
                outcome("R1", "S1", 50, true, 100, 100, 100), // enough for everyone
                outcome("R2", "S2", 50, true, 100, 0, 0));    // none anywhere
        assertEquals(0, metrics.contested());
        assertEquals(1.0, metrics.urgentFilled(), 1e-9);
        assertEquals(1.0, metrics.fairness(), 1e-9);
        assertEquals(1.0, metrics.worstStore(), 1e-9);
        assertEquals(200L, metrics.unitsOwed());
        assertEquals(1, metrics.none());
    }

    @Test
    void equalPercentagesArePerfectlyFair() {
        AllocationMetrics metrics = metrics(
                outcome("R1", "S1", 50, false, 60, 30, 50),
                outcome("R2", "S2", 10, false, 40, 20, 50));
        assertEquals(1.0, metrics.fairness(), 1e-9);
        assertEquals(0.5, metrics.worstStore(), 1e-9);
    }

    @Test
    void oneWinnerIsAsUnfairAsItGets() {
        AllocationMetrics metrics = metrics(
                outcome("R1", "S1", 50, false, 50, 50, 50),
                outcome("R2", "S2", 10, false, 50, 0, 50));
        assertEquals(0.5, metrics.fairness(), 1e-9);
        assertEquals(0.0, metrics.worstStore(), 1e-9);
    }

    @Test
    void emptyPlanDoesntDivideByZero() {
        AllocationMetrics metrics = metrics();
        assertEquals(0L, metrics.unitsSent());
        assertEquals(1.0, metrics.fairness(), 1e-9);
        assertEquals(0.0, metrics.averageDistance(), 1e-9);
    }
}
