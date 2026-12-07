package supermarket.demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.allocation.AllocationService;
import supermarket.allocation.FairShareAllocator;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.model.DistributionCentre;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DemoTest {

    private SupermarketNetwork network;
    private RequestManager manager;
    private AllocationService allocations;

    @BeforeEach
    void setUp() {
        network = new DataGenerator(GeneratorConfig.small(42)).generate();
        manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, 42);
        allocations = new AllocationService(network, manager);
    }

    private List<String> problems() {
        return ConsistencyChecker.check(network, manager, allocations);
    }

    private void assertFound(String part) {
        assertTrue(problems().stream().anyMatch(problem -> problem.contains(part)));
    }

    // ==================== SCENARIO ====================

    @Test
    void everyCheckPassesAndTheOutputIsAlwaysTheSame() {
        String first = play();
        assertTrue(first.contains("Finished, every check passed"));
        assertFalse(first.contains("FAILED"));
        assertEquals(first, play());
    }

    private String play() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(new DemoScenario(new PrintStream(bytes)).run());
        return bytes.toString();
    }

    // or a broken demo could still say it passed
    @Test
    void failuresAreReported() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DemoScenario demo = new DemoScenario(new PrintStream(bytes));
        demo.expect("something that isnt true", false);
        demo.expect("something else that isnt", false);
        assertFalse(demo.run());
        assertTrue(bytes.toString().contains("Finished, 2 checks FAILED"));
    }

    // ==================== CONSISTENCY ====================

    @Test
    void goodDataHasNoProblems() {
        assertTrue(problems().isEmpty());
        allocations.apply(new FairShareAllocator().plan(network, manager));
        assertTrue(problems().isEmpty());
    }

    // the rest go behind the networks back, which is exactly what should be noticed

    @Test
    void noticesCentreStockChangedDirectly() {
        DistributionCentre centre = network.getCentres().iterator().next();
        StockRecord record = centre.getStockRecords().iterator().next();
        record.addStock(1);
        assertFound("The centre total is wrong for " + record.getProductId());
    }

    @Test
    void noticesACentreThatIsSecretlyEmpty() {
        DistributionCentre centre = network.getCentres().iterator().next();
        for (StockRecord record : centre.getStockRecords()) {
            if (record.getQuantity() == 0) continue;
            record.removeStock(record.getQuantity());
            assertFound("The centres holding " + record.getProductId() + " are wrong");
            return;
        }
    }

    @Test
    void noticesStoreStockChangedDirectly() {
        for (Store store : network.getStores()) {
            for (StockRecord record : store.getStockRecords()) {
                if (record.isLowStock()) {
                    record.addStock(10_000);
                    assertFound("The low stock lookup is wrong");
                    assertFound("has an old score");
                    return;
                }
            }
        }
    }

    @Test
    void noticesARequestChangedDirectly() {
        ReplenishmentRequest request = manager.getOpenInOrder().get(5);
        request.recordFulfilment(1);
        assertFound(request.getRequestId() + " doesn't match the deliveries");
        assertFound("What is owed is wrong for " + request.getProductId());
    }

    @Test
    void noticesARequestCancelledDirectly() {
        manager.getOpenInOrder().get(5).cancel();
        assertFound("The number of open requests is wrong");
    }

    @Test
    void noticesTheWrongRequestAtTheFront() {
        List<ReplenishmentRequest> order = manager.getOpenInOrder();
        ReplenishmentRequest late = order.get(order.size() - 1);
        // enough to move it to the front if the queue had been told
        for (int i = 0; i < order.size() - 1; i++) order.get(i).setUrgent(false);
        late.setUrgent(true);
        assertFound("The first request in the queue isn't the most important");
    }
}
