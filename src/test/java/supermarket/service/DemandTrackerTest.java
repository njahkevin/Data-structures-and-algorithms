package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.SalesSimulator;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.SaleRecord;
import supermarket.model.Store;

import static org.junit.jupiter.api.Assertions.*;

class DemandTrackerTest {

    private SupermarketNetwork network;
    private DemandTracker demand;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addCentre(new DistributionCentre("D1", "West", 0, 0));
        network.addStore(new Store("S1", "Ashbourne", 0, 0));
        network.addStockRecord("S1", "P1", 10, 2);
        demand = network.getDemand();
    }

    @Test
    void seriesGrowsAndAddsUp() {
        DaySeries series = new DaySeries();
        series.add(0, 5);
        series.add(200, 7);
        series.add(200, 1);
        assertEquals(5L, series.get(0));
        assertEquals(8L, series.get(200));
        assertEquals(0L, series.get(100));
        assertEquals(0L, series.get(-1));
        assertEquals(0L, series.get(5000));
        assertEquals(13L, series.sum(-10, 5000));
        assertEquals(5L, series.sum(0, 200)); // the end isnt included
    }

    @Test
    void theWindowMovesWithTheDay() {
        network.addSale(new SaleRecord("S1", "P1", 0, 28));
        network.setCurrentDay(28);
        assertEquals(1.0, demand.dailyDemand("S1", "P1"), 1e-9);

        // day 0 has dropped out of the last 28 days
        network.setCurrentDay(29);
        assertEquals(0.0, demand.dailyDemand("S1", "P1"), 1e-9);
    }

    @Test
    void todayOnlyCountsOnceItsFinished() {
        network.setCurrentDay(10);
        network.addSale(new SaleRecord("S1", "P1", 10, 11));
        assertEquals(0.0, demand.dailyDemand("S1", "P1"), 1e-9);
        network.setCurrentDay(11);
        assertEquals(1.0, demand.dailyDemand("S1", "P1"), 1e-9);
    }

    @Test
    void finishedDaysCannotChange() {
        network.setCurrentDay(10);
        assertThrows(IllegalArgumentException.class, () -> network.addSale(new SaleRecord("S1", "P1", 9, 5)));
        assertTrue(network.getSales().isEmpty());
        assertEquals(0L, demand.getTotalSeries().get(9));
    }

    @Test
    void dayZeroDoesntDivideByZero() {
        assertEquals(0.0, demand.dailyDemand("S1", "P1"), 1e-9);
        assertEquals(1, demand.windowDays());
    }

    @Test
    void sellingMovesStockAndRecordsTheSale() {
        assertEquals(4, network.sell("S1", "P1", 4));
        assertEquals(6, network.getStore("S1").getQuantity("P1"));
        assertEquals(4L, demand.getSeries("S1", "P1").get(0));
        assertEquals(1, network.getSales().size());
    }

    @Test
    void cannotSellMoreThanThereIs() {
        assertEquals(10, network.sell("S1", "P1", 50));
        assertEquals(0, network.sell("S1", "P1", 5));
        assertEquals(0, network.getStore("S1").getQuantity("P1"));
        assertEquals(10L, demand.getSeries("S1", "P1").get(0));
        // an empty shelf isnt a sale of 0
        assertEquals(1, network.getSales().size());
    }

    @Test
    void onlyStoresSell() {
        assertThrows(IllegalArgumentException.class, () -> network.sell("D1", "P1", 1));
        assertThrows(IllegalArgumentException.class, () -> network.sell("S1", "P9", 1));
        assertThrows(IllegalArgumentException.class, () -> network.sell("S1", "P1", -1));
    }

    // totals kept one sale at a time have to match adding up the whole history
    @Test
    void matchesTheFullHistory() {
        DataGenerator generator = new DataGenerator(new GeneratorConfig(4, 2, 5, 12, 40));
        SupermarketNetwork big = generator.generate();
        SalesSimulator simulator = new SalesSimulator(big, generator.getDemandModel(), 4);

        for (int i = 0; i < 12; i++) {
            simulator.simulateDay();
            big.setCurrentDay(big.getCurrentDay() + 1);
            int today = big.getCurrentDay();

            long total = 0;
            for (Store store : big.getStores()) {
                long storeTotal = 0;
                for (Product product : big.getProducts()) {
                    long expected = 0;
                    for (SaleRecord sale : big.getSales()) {
                        if (sale.storeId().equals(store.getId()) && sale.productId().equals(product.getProductId())
                                && sale.day() >= today - 28 && sale.day() < today) {
                            expected += sale.quantity();
                        }
                    }
                    assertEquals(expected / 28.0, big.getDemand().dailyDemand(store.getId(), product.getProductId()), 1e-9);
                    storeTotal += expected;
                }
                assertEquals(storeTotal, big.getDemand().recent(big.getDemand().getStoreSeries(store.getId())));
                total += storeTotal;
            }
            assertEquals(total / 28.0, big.getDemand().totalDailyDemand(), 1e-9);

            long byProduct = 0;
            for (Product product : big.getProducts()) {
                byProduct += big.getDemand().recent(big.getDemand().getProductSeries(product.getProductId()));
            }
            assertEquals(total, byProduct);
        }
    }
}
