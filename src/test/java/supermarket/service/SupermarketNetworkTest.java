package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.model.DistributionCentre;
import supermarket.model.Location;
import supermarket.model.Product;
import supermarket.model.StockRecord;
import supermarket.model.Store;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SupermarketNetworkTest {

    private SupermarketNetwork network;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addProduct(new Product("P1", "Whole Milk", "Dairy"));
        network.addProduct(new Product("P2", "Bagels", "Bakery"));
        network.addCentre(new DistributionCentre("D1", "North", 0, 0));
        network.addCentre(new DistributionCentre("D2", "South", 10, 0));
        network.addStore(new Store("S1", "Ashbourne", 5, 5));
        network.addStockRecord("D1", "P1", 20, 0);
        network.addStockRecord("D2", "P1", 50, 0);
        network.addStockRecord("S1", "P1", 10, 4);
    }

    @Test
    void findsThingsById() {
        assertEquals("Whole Milk", network.getProduct("P1").getName());
        assertEquals("Ashbourne", network.getLocation("S1").getName());
        assertEquals("North", network.getLocation("D1").getName());
        assertNull(network.getProduct("P9"));
        assertNull(network.getLocation("X"));
    }

    @Test
    void groupsProductsByCategory() {
        assertEquals(List.of("Bakery", "Dairy"), new ArrayList<>(network.getCategories()));
        assertEquals("P1", network.getProductsInCategory("Dairy").get(0).getProductId());
        assertTrue(network.getProductsInCategory("Toys").isEmpty());
    }

    @Test
    void centresComeBackLargestFirst() {
        List<DistributionCentre> centres = network.getCentresWithStock("P1");
        assertEquals(2, centres.size());
        assertEquals("D2", centres.get(0).getId());
        assertEquals(70, network.getCentreTotal("P1"));
    }

    @Test
    void emptyCentreLeavesAndRejoins() {
        network.removeStock("D2", "P1", 50);
        assertEquals(1, network.getCentresWithStock("P1").size());
        assertEquals(20, network.getCentreTotal("P1"));

        network.addStock("D2", "P1", 5);
        assertEquals(2, network.getCentresWithStock("P1").size());
        assertEquals(25, network.getCentreTotal("P1"));
    }

    @Test
    void centreStartingEmptyIsNotListed() {
        network.addStockRecord("D1", "P2", 0, 0);
        assertTrue(network.getCentresWithStock("P2").isEmpty());
        assertEquals(0, network.getCentreTotal("P2"));
    }

    @Test
    void lowStockFollowsTheReorderLevel() {
        network.removeStock("S1", "P1", 5);
        assertTrue(network.getLowStock().isEmpty());

        // 4 left and the reorder level is 4, so this is the boundary
        network.removeStock("S1", "P1", 1);
        assertEquals(1, network.getLowStock().size());

        network.addStock("S1", "P1", 1);
        assertTrue(network.getLowStock().isEmpty());

        network.setReorderLevel("S1", "P1", 8);
        assertEquals(1, network.getLowStock().size());
    }

    @Test
    void failedRemoveChangesNothing() {
        assertThrows(IllegalStateException.class, () -> network.removeStock("D1", "P1", 21));
        assertEquals(20, network.getCentre("D1").getQuantity("P1"));
        assertEquals(70, network.getCentreTotal("P1"));
    }

    @Test
    void centreTotalGoesPastTheIntLimit() {
        network.addStockRecord("D1", "P2", Integer.MAX_VALUE, 0);
        network.addStockRecord("D2", "P2", Integer.MAX_VALUE, 0);
        assertEquals(2L * Integer.MAX_VALUE, network.getCentreTotal("P2"));
    }

    @Test
    void rejectsDuplicatesAndUnknownIds() {
        assertThrows(IllegalArgumentException.class, () -> network.addProduct(new Product("P1", "Other", "Dairy")));
        // a store cant share an id with a centre either
        assertThrows(IllegalArgumentException.class, () -> network.addStore(new Store("D1", "Other", 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> network.addStock("X", "P1", 1));
        assertThrows(IllegalArgumentException.class, () -> network.addStock("S1", "P2", 1));
        assertThrows(IllegalArgumentException.class, () -> network.addStockRecord("S1", "P9", 1, 1));
    }

    @Test
    void locationsMustStartEmpty() {
        Store store = new Store("S2", "Bramley", 0, 0);
        store.addStockRecord(new StockRecord("S2", "P1", 5, 1));
        assertThrows(IllegalArgumentException.class, () -> network.addStore(store));
    }

    // the lookups must always agree with checking everything the slow way
    @Test
    void lookupsMatchAFullScanAfterManyChanges() {
        SupermarketNetwork big = new DataGenerator(new GeneratorConfig(7, 3, 5, 20, 0)).generate();
        assertLookupsMatchScan(big);

        List<StockRecord> records = new ArrayList<>();
        for (DistributionCentre centre : big.getCentres()) records.addAll(centre.getStockRecords());
        for (Store store : big.getStores()) records.addAll(store.getStockRecords());

        // sorted because the order out of a hash map isnt guaranteed
        records.sort((a, b) -> (a.getLocationId() + a.getProductId()).compareTo(b.getLocationId() + b.getProductId()));

        Random random = new Random(99);
        for (int i = 0; i < 3000; i++) {
            StockRecord record = records.get(random.nextInt(records.size()));
            String location = record.getLocationId();
            String product = record.getProductId();
            int choice = random.nextInt(4);

            if (choice == 0) {
                big.addStock(location, product, 1 + random.nextInt(50));
            } else if (choice == 1 && record.getQuantity() > 0) {
                big.removeStock(location, product, 1 + random.nextInt(record.getQuantity()));
            } else if (choice == 2 && record.getQuantity() > 0) {
                big.removeStock(location, product, record.getQuantity()); // empty it
            } else if (choice == 3) {
                big.setReorderLevel(location, product, random.nextInt(60));
            }
            if (i % 50 == 0) assertLookupsMatchScan(big);
        }
        assertLookupsMatchScan(big);
    }

    private void assertLookupsMatchScan(SupermarketNetwork big) {
        assertEquals(big.findLowStockByScan(), big.getLowStock());

        for (Product product : big.getProducts()) {
            String id = product.getProductId();
            long total = 0;
            Set<String> holders = new HashSet<>();
            for (Location centre : big.getCentres()) {
                total += centre.getQuantity(id);
                if (centre.getQuantity(id) > 0) holders.add(centre.getId());
            }

            Set<String> indexed = new HashSet<>();
            for (DistributionCentre centre : big.getCentresWithStock(id)) indexed.add(centre.getId());
            assertEquals(total, big.getCentreTotal(id));
            assertEquals(holders, indexed);
        }
    }
}
