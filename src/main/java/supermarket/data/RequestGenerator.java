package supermarket.data;

import supermarket.algorithms.MergeSort;
import supermarket.model.StockRecord;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

// fills a new network with a realistic backlog, one request for each low stock record
// the same network and seed always give the same requests
public class RequestGenerator {

    private static final int MAX_AGE_DAYS = 10;
    private static final double URGENT_IF_OUT = 0.6;
    private static final double URGENT_IF_LOW = 0.08;

    private RequestGenerator() {}

    public static void generate(SupermarketNetwork network, RequestManager manager, long seed) {
        Random random = new Random(seed * 31 + 4);
        int today = network.getCurrentDay();

        // sorted first, the order out of a hash set can change between runs
        List<StockRecord> low = new ArrayList<>(network.getLowStock());
        MergeSort.sort(low, Comparator.comparing(StockRecord::getLocationId).thenComparing(StockRecord::getProductId));

        for (StockRecord record : low) {
            int quantity = quantityFor(record);
            int created = Math.max(0, today - random.nextInt(MAX_AGE_DAYS + 1));
            int deadline = created + 2 + random.nextInt(10); // some of these are already late
            boolean urgent = random.nextDouble() < (record.isOutOfStock() ? URGENT_IF_OUT : URGENT_IF_LOW);

            manager.create(record.getLocationId(), record.getProductId(), quantity, created, deadline, urgent);
        }
    }

    // enough to get back to three times the reorder level
    public static int quantityFor(StockRecord record) {
        return Math.max(1, record.getReorderLevel() * 3 - record.getQuantity());
    }
}
