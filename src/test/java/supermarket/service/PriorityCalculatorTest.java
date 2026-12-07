package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.SaleRecord;
import supermarket.model.Store;

import static org.junit.jupiter.api.Assertions.*;

class PriorityCalculatorTest {

    private SupermarketNetwork network;
    private PriorityCalculator calculator;

    // S1 sells 10 a day and S2 sells 30 a day, so the mean is 20
    // day 50, S1 holds 35 which is 3.5 days of sales
    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addStore(new Store("S1", "Ashbourne", 0, 0));
        network.addStore(new Store("S2", "Bramley", 5, 5));
        network.addStockRecord("S1", "P1", 35, 5);
        network.addStockRecord("S2", "P1", 35, 5);
        for (int day = 0; day < 50; day++) {
            network.addSale(new SaleRecord("S1", "P1", day, 10));
            network.addSale(new SaleRecord("S2", "P1", day, 30));
        }
        network.setCurrentDay(50);
        calculator = new PriorityCalculator(network);
    }

    private PriorityScore score(String store, int quantity, int created, int deadline, boolean urgent) {
        return calculator.score(new ReplenishmentRequest("R1", store, "P1", quantity, created, deadline, urgent));
    }

    // every number here was worked out by hand
    @Test
    void knownRequestGetsTheExpectedPoints() {
        PriorityScore score = score("S1", 35, 47, 57, true);
        assertEquals(35.0, score.urgency(), 1e-9);
        assertEquals(10.0, score.deadline(), 1e-9);        // 7 of 14 days left
        assertEquals(12.5, score.stock(), 1e-9);           // 3.5 of 7 days cover
        assertEquals(5.0, score.quantity(), 1e-9);         // 35 of 70
        assertEquals(10.0 * 10 / 30, score.demand(), 1e-9);
        assertEquals(15.0, score.waiting(), 1e-9);         // 3 days
        assertEquals(77.5 + 10.0 / 3, score.total(), 1e-9);
    }

    @Test
    void lateIsTheSameAsDueToday() {
        assertEquals(20.0, score("S1", 10, 40, 50, false).deadline(), 1e-9);
        assertEquals(20.0, score("S1", 10, 40, 45, false).deadline(), 1e-9);
    }

    @Test
    void farDeadlinesGetNothing() {
        assertEquals(0.0, score("S1", 10, 50, 64, false).deadline(), 1e-9);
        assertEquals(0.0, score("S1", 10, 50, 500, false).deadline(), 1e-9);
    }

    @Test
    void emptyStoresGetFullStockPoints() {
        network.removeStock("S1", "P1", 35);
        assertEquals(25.0, score("S1", 10, 50, 60, false).stock(), 1e-9);
    }

    @Test
    void plentyOfStockGetsNothing() {
        network.addStock("S1", "P1", 1000);
        assertEquals(0.0, score("S1", 10, 50, 60, false).stock(), 1e-9);
    }

    @Test
    void sameStockIsWorseAtABusierStore() {
        assertTrue(score("S2", 10, 50, 60, false).stock() > score("S1", 10, 50, 60, false).stock());
    }

    @Test
    void hugeQuantitiesAreCapped() {
        assertEquals(10.0, score("S1", 1_000_000, 50, 60, false).quantity(), 1e-9);
    }

    @Test
    void noSalesDoesntDivideByZero() {
        network.addProduct(new Product("P2", "Bagels", "Bakery"));
        network.addStockRecord("S1", "P2", 0, 5);
        PriorityScore score = calculator.score(new ReplenishmentRequest("R1", "S1", "P2", 10, 50, 60, false));
        assertEquals(25.0, score.stock(), 1e-9);
        assertEquals(0.0, score.quantity(), 1e-9);
        assertEquals(0.0, score.demand(), 1e-9);
    }

    // the fairness promise, the worst possible old request still beats the best possible new one
    @Test
    void over20DaysOlderAlwaysWins() {
        network.addStock("S1", "P1", 100_000);
        network.removeStock("S2", "P1", 35);
        PriorityScore old = score("S1", 1, 29, 5000, false);
        PriorityScore newest = score("S2", 1_000_000, 50, 50, true);
        assertTrue(old.total() > newest.total());

        // and before that, importance still counts
        assertTrue(score("S1", 1, 40, 5000, false).total() < newest.total());
    }

    @Test
    void explanationAddsUpToTheScore() {
        ReplenishmentRequest request = new ReplenishmentRequest("R1", "S1", "P1", 35, 47, 57, true);
        double sum = 0;
        for (PriorityCalculator.Factor factor : calculator.explain(request)) {
            sum += factor.points();
        }
        assertEquals(calculator.score(request).total(), sum, 1e-9);
    }

    @Test
    void describesDeadlinesInWords() {
        assertEquals("Due in 3 days", PriorityCalculator.describeDaysLeft(3));
        assertEquals("Due in 1 day", PriorityCalculator.describeDaysLeft(1));
        assertEquals("Due today", PriorityCalculator.describeDaysLeft(0));
        assertEquals("1 day late", PriorityCalculator.describeDaysLeft(-1));
    }

    @Test
    void averagesOnlyUseTheLast28Days() {
        SupermarketNetwork other = new SupermarketNetwork();
        other.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        other.addStore(new Store("S1", "Ashbourne", 0, 0));
        other.addSale(new SaleRecord("S1", "P1", 21, 9999)); // a day too old
        other.addSale(new SaleRecord("S1", "P1", 22, 28));   // first day that counts
        other.addSale(new SaleRecord("S1", "P1", 49, 28));   // yesterday
        other.addSale(new SaleRecord("S1", "P1", 50, 9999)); // today isnt finished
        other.setCurrentDay(50);

        assertEquals(2.0, other.getDemand().dailyDemand("S1", "P1"), 1e-9);
        assertEquals(2.0, other.getDemand().totalDailyDemand(), 1e-9);
        assertEquals(0.0, other.getDemand().dailyDemand("S1", "P9"), 1e-9);
    }

    @Test
    void shortHistoryDividesByTheDaysThereAre() {
        SupermarketNetwork other = new SupermarketNetwork();
        other.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        other.addStore(new Store("S1", "Ashbourne", 0, 0));
        for (int day = 0; day < 4; day++) other.addSale(new SaleRecord("S1", "P1", day, 6));
        other.setCurrentDay(4);
        assertEquals(6.0, other.getDemand().dailyDemand("S1", "P1"), 1e-9);
    }
}
