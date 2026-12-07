package supermarket.data;

import supermarket.model.Product;
import supermarket.model.Store;
import supermarket.service.SupermarketNetwork;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

// one day of customers at every store
public class SalesSimulator {

    // lost is what customers wanted but the store had run out of
    public record DayResult(long sold, long lost) {}

    private final SupermarketNetwork network;
    private final DemandModel model;
    private final Random random;

    // store id -> sales it has lost so far
    private final Map<String, Long> lostByStore = new HashMap<>();

    public SalesSimulator(SupermarketNetwork network, DemandModel model, long seed) {
        this.network = network;
        this.model = model;
        this.random = new Random(seed * 31 + 5);
    }

    // O(S * P), every product can sell at every store so theres nothing to skip
    public DayResult simulateDay() {
        long sold = 0;
        long lost = 0;
        int today = network.getCurrentDay();

        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) {
                int wanted = DemandModel.withNoise(
                        model.expected(store.getId(), product.getProductId(), today), random.nextDouble());
                int got = network.sell(store.getId(), product.getProductId(), wanted);
                sold += got;
                lost += wanted - got;
                lostByStore.merge(store.getId(), (long) wanted - got, Long::sum);
            }
        }
        return new DayResult(sold, lost);
    }

    public long getLost(String storeId) {
        return lostByStore.getOrDefault(storeId, 0L);
    }
}
