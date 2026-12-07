package supermarket.data;

import org.junit.jupiter.api.Test;
import supermarket.model.ReplenishmentRequest;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import static org.junit.jupiter.api.Assertions.*;

class RequestGeneratorTest {

    private RequestManager generate(SupermarketNetwork network, long seed) {
        RequestManager manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, seed);
        return manager;
    }

    private String describe(long seed) {
        RequestManager manager = generate(new DataGenerator(GeneratorConfig.small(42)).generate(), seed);
        StringBuilder text = new StringBuilder();
        for (ReplenishmentRequest request : manager.getOpenInOrder()) text.append(request).append('\n');
        return text.toString();
    }

    @Test
    void sameSeedGivesTheSameRequests() {
        assertEquals(describe(1), describe(1));
        assertNotEquals(describe(1), describe(2));
    }

    @Test
    void oneRequestForEachLowStockRecord() {
        SupermarketNetwork network = new DataGenerator(GeneratorConfig.small(42)).generate();
        RequestManager manager = generate(network, 42);
        assertEquals(network.getLowStock().size(), manager.getOpenCount());

        for (ReplenishmentRequest request : manager.getAll()) {
            assertTrue(network.getStore(request.getStoreId()).getStockRecord(request.getProductId()).isLowStock());
            assertTrue(request.getCreatedDay() >= network.getCurrentDay() - 10);
        }
    }

    @Test
    void worksOnDayZero() {
        SupermarketNetwork network = new DataGenerator(new GeneratorConfig(3, 2, 8, 40, 0)).generate();
        RequestManager manager = generate(network, 3);
        assertTrue(manager.getOpenCount() > 0);
        for (ReplenishmentRequest request : manager.getAll()) {
            assertEquals(0, request.getCreatedDay());
        }
    }
}
