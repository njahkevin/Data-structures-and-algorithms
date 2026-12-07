package supermarket.data;

import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.Store;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

// suppliers restock centres, each product once a week
// amounts follow normal demand, they dont know about trends or spikes, so some products fall behind
public class SupplierSimulator {

    private static final double LEAST = 0.6; // of a normal week
    private static final double MOST = 1.3;

    private final SupermarketNetwork network;
    private final DemandModel model;
    private final Random random;

    public SupplierSimulator(SupermarketNetwork network, DemandModel model, long seed) {
        this.network = network;
        this.model = model;
        this.random = new Random(seed * 31 + 6);
    }

    // todays deliveries, returns the units delivered
    // O(P * C), products take turns by weekday so they dont all arrive together
    public long deliver() {
        double totalSize = 0;
        for (Store store : network.getStores()) {
            totalSize += model.getStoreSize(store.getId());
        }

        long delivered = 0;
        int index = 0;
        for (Product product : network.getProducts()) {
            boolean theirDay = index++ % 7 == network.getCurrentDay() % 7;
            if (!theirDay || !product.isAvailable()) continue;

            List<DistributionCentre> centres = new ArrayList<>();
            for (DistributionCentre centre : network.getCentres()) {
                if (centre.getStockRecord(product.getProductId()) != null) centres.add(centre);
            }

            for (DistributionCentre centre : centres) {
                double week = model.getBaseDemand(product.getProductId()) * totalSize * 7;
                double part = LEAST + (MOST - LEAST) * random.nextDouble();
                int units = (int) Math.round(week * part / centres.size());
                if (units > 0) {
                    network.addStock(centre.getId(), product.getProductId(), units);
                    delivered += units;
                }
            }
        }
        return delivered;
    }
}
