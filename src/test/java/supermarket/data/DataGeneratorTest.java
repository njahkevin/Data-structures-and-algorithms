package supermarket.data;

import org.junit.jupiter.api.Test;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.SaleRecord;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DataGeneratorTest {

    // everything that matters about a network as one piece of text
    private String describe(SupermarketNetwork network) {
        StringBuilder text = new StringBuilder();
        for (Product product : network.getProducts()) {
            text.append(product).append('\n');
            for (DistributionCentre centre : network.getCentres()) {
                text.append(centre).append(centre.getStockRecord(product.getProductId())).append('\n');
            }
            for (Store store : network.getStores()) {
                text.append(store).append(store.getStockRecord(product.getProductId())).append('\n');
            }
        }
        for (SaleRecord sale : network.getSales()) {
            text.append(sale).append('\n');
        }
        return text.toString();
    }

    private SupermarketNetwork generate(long seed) {
        return new DataGenerator(new GeneratorConfig(seed, 2, 4, 20, 28)).generate();
    }

    @Test
    void sameSeedGivesTheSameNetwork() {
        assertEquals(describe(generate(42)), describe(generate(42)));
    }

    // ids have numbers in them, and some countries write those with other digits
    @Test
    void sameSeedGivesTheSameNetworkInAnyLanguage() {
        Locale normal = Locale.getDefault();
        try {
            Locale.setDefault(Locale.UK);
            String english = ids(generate(42));
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"));
            assertEquals(english, ids(generate(42)));
            assertTrue(english.contains("P0001") && english.contains("R000001"));
        } finally {
            Locale.setDefault(normal);
        }
    }

    private String ids(SupermarketNetwork network) {
        RequestManager manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, 42);
        StringBuilder text = new StringBuilder();
        for (Product product : network.getProducts()) text.append(product.getProductId()).append(' ');
        for (DistributionCentre centre : network.getCentres()) text.append(centre.getId()).append(' ');
        for (Store store : network.getStores()) text.append(store.getId()).append(' ');
        for (ReplenishmentRequest request : manager.getOpenInOrder()) text.append(request.getRequestId()).append(' ');
        return text.toString();
    }

    @Test
    void differentSeedGivesADifferentNetwork() {
        assertNotEquals(describe(generate(42)), describe(generate(43)));
    }

    @Test
    void sizesMatchTheConfig() {
        SupermarketNetwork network = generate(1);
        assertEquals(2, network.getCentres().size());
        assertEquals(4, network.getStores().size());
        assertEquals(20, network.getProducts().size());
        assertEquals(28, network.getCurrentDay());
    }

    @Test
    void everyStoreTracksEveryProduct() {
        SupermarketNetwork network = generate(1);
        for (Store store : network.getStores()) {
            assertEquals(20, store.getStockRecords().size());
        }
    }

    @Test
    void salesAreInsideTheHistory() {
        SupermarketNetwork network = generate(1);
        assertFalse(network.getSales().isEmpty());
        for (SaleRecord sale : network.getSales()) {
            assertTrue(sale.day() >= 0 && sale.day() < 28);
            assertTrue(sale.quantity() > 0);
        }
    }

    @Test
    void namesStayUniqueWhenTheyRunOut() {
        // 1000 products is far more than the base item list
        SupermarketNetwork network = new DataGenerator(new GeneratorConfig(5, 10, 30, 1000, 0)).generate();
        Set<String> names = new HashSet<>();
        for (Product product : network.getProducts()) names.add(product.getName());
        assertEquals(1000, names.size());

        Set<String> locations = new HashSet<>();
        for (Store store : network.getStores()) locations.add(store.getName());
        for (DistributionCentre centre : network.getCentres()) locations.add(centre.getName());
        assertEquals(40, locations.size());
    }

    @Test
    void plantedSpikesRaiseSales() {
        DataGenerator generator = new DataGenerator(GeneratorConfig.small(42));
        SupermarketNetwork network = generator.generate();
        assertFalse(generator.getSpikes().isEmpty());

        // compare spike days with the same weekdays two to four weeks earlier, all spikes together
        long during = 0;
        double before = 0;
        for (Spike spike : generator.getSpikes()) {
            assertTrue(spike.startDay() >= 42 && spike.endDay() < 56);
            for (SaleRecord sale : network.getSales()) {
                if (!sale.storeId().equals(spike.storeId()) || !sale.productId().equals(spike.productId())) continue;
                if (sale.day() >= spike.startDay() && sale.day() <= spike.endDay()) during += sale.quantity();
                for (int weeks = 2; weeks <= 4; weeks++) {
                    int day = sale.day() + weeks * 7;
                    if (day >= spike.startDay() && day <= spike.endDay()) before += sale.quantity() / 3.0;
                }
            }
        }
        assertTrue(during > before * 2);
    }

    @Test
    void noHistoryMeansNoSalesOrSpikes() {
        DataGenerator generator = new DataGenerator(new GeneratorConfig(1, 1, 1, 1, 0));
        assertTrue(generator.generate().getSales().isEmpty());
        assertTrue(generator.getSpikes().isEmpty());
    }

    @Test
    void aGeneratorCanOnlyBeUsedOnce() {
        DataGenerator generator = new DataGenerator(new GeneratorConfig(1, 1, 1, 1, 0));
        generator.generate();
        assertThrows(IllegalStateException.class, generator::generate);
    }

    @Test
    void invalidConfigsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new GeneratorConfig(1, 0, 1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new GeneratorConfig(1, 1, 1, 1, -1));
    }
}
