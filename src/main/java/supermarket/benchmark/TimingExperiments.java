package supermarket.benchmark;

import supermarket.allocation.Allocator;
import supermarket.allocation.FairShareAllocator;
import supermarket.allocation.FirstComeAllocator;
import supermarket.allocation.PriorityAllocator;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.demand.TopK;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.SaleRecord;
import supermarket.model.StockRecord;
import supermarket.model.Store;
import supermarket.service.PriorityScore;
import supermarket.service.ProductSearch;
import supermarket.service.RequestHeap;
import supermarket.service.RequestManager;
import supermarket.service.SearchResult;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

// each data structure against the simpler way of doing the same job
public class TimingExperiments {

    private static final long SEED = 42;
    private static final int OPERATIONS = 100;

    private final Stopwatch stopwatch;

    public TimingExperiments(Stopwatch stopwatch) {
        this.stopwatch = stopwatch;
    }

    private static Stopwatch.Variant reading(String name, Stopwatch.Work work) {
        return new Stopwatch.Variant(name, true, work);
    }

    private static Stopwatch.Variant changing(String name, Stopwatch.Work work) {
        return new Stopwatch.Variant(name, false, work);
    }

    // ==================== LOW STOCK ====================

    // size is the number of store stock records
    // rare means 10 low records however big the network is
    public List<Timing> lowStock(int stores, int products, boolean rare) {
        SupermarketNetwork network = new DataGenerator(new GeneratorConfig(SEED, 3, stores, products, 0)).generate();
        if (rare) {
            int kept = 0;
            for (Store store : network.getStores()) {
                for (StockRecord record : store.getStockRecords()) {
                    // reorder at 0 is only low when empty, so make sure it isnt
                    network.addStock(store.getId(), record.getProductId(), 1);
                    network.setReorderLevel(store.getId(), record.getProductId(), kept < 10 ? record.getQuantity() : 0);
                    kept++;
                }
            }
        }
        return stopwatch.compare(rare ? "Find low stock, 10 low" : "Find low stock, typical", stores * products, 1, List.of(
                reading("Lookup", () -> total(network.getLowStock())),
                reading("Scan", () -> total(network.findLowStockByScan()))));
    }

    private static long total(Collection<StockRecord> records) {
        long total = records.size();
        for (StockRecord record : records) total += record.getQuantity();
        return total;
    }

    // ==================== SEARCH ====================

    // size is the number of products
    public List<Timing> search(int products, boolean common) {
        SupermarketNetwork network = new DataGenerator(new GeneratorConfig(SEED, 3, 1, products, 0)).generate();
        ProductSearch search = new ProductSearch(network);

        // common words match a share of every network, specific ones match a handful
        String[] queries = common ? new String[]{"milk", "bread", "fro", "apple", "salted"}
                : new String[]{"gala apples", "P0007", "semi skimmed milk", "tea ba", "zzz"};
        // the plain name matches every variant of itself, so ask for one variant
        if (!common && products > 400) queries[0] = "gala apples value";

        return stopwatch.compare(common ? "Search, common words" : "Search, specific", products, queries.length, List.of(
                reading("Word index", () -> {
                    long answer = 0;
                    for (String query : queries) answer = combine(answer, search.search(query, null));
                    return answer;
                }),
                reading("Scan", () -> {
                    long answer = 0;
                    for (String query : queries) answer = combine(answer, search.searchByScan(query, null));
                    return answer;
                })));
    }

    private static long combine(long answer, List<SearchResult> results) {
        for (SearchResult result : results) {
            answer = answer * 31 + result.product().getProductId().hashCode();
        }
        return answer * 31 + results.size();
    }

    // ==================== REQUEST QUEUE ====================

    // a request and its score, compared by identity so a queue can find this exact one
    private static final class Item {
        private final ReplenishmentRequest request;
        private final PriorityScore score;

        private Item(ReplenishmentRequest request, PriorityScore score) {
            this.request = request;
            this.score = score;
        }
    }

    // the same order as the heap
    private static final Comparator<Item> MOST_IMPORTANT_FIRST =
            Comparator.comparingDouble((Item i) -> i.score.total()).reversed()
                    .thenComparingInt(i -> i.request.getDeadlineDay())
                    .thenComparingInt(i -> i.request.getCreatedDay())
                    .thenComparing(i -> i.request.getRequestId());

    private static List<Item> items(int count) {
        Random random = new Random(SEED);
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int created = random.nextInt(20);
            items.add(new Item(new ReplenishmentRequest(String.format(Locale.ROOT, "R%06d", i + 1), "S001", "P0001",
                    1 + random.nextInt(100), created, created + random.nextInt(14), false), score(random)));
        }
        return items;
    }

    private static PriorityScore score(Random random) {
        return new PriorityScore(0, 0, 0, 0, 0, random.nextDouble() * 150);
    }

    private static long number(ReplenishmentRequest request) {
        return request == null ? 0 : Integer.parseInt(request.getRequestId().substring(1));
    }

    // the four ways of keeping a queue, all able to change, remove and look at the first
    private interface Queue {
        void update(Item before, Item after);
        void remove(Item item);
        ReplenishmentRequest first();
    }

    private static Queue heap(List<Item> items) {
        RequestHeap heap = new RequestHeap();
        for (Item item : items) heap.add(item.request, item.score);
        return new Queue() {
            public void update(Item before, Item after) { heap.update(after.request.getRequestId(), after.score); }
            public void remove(Item item) { heap.remove(item.request.getRequestId()); }
            public ReplenishmentRequest first() { return heap.peek(); }
        };
    }

    // has to search for the one to change
    private static Queue priorityQueue(List<Item> items) {
        PriorityQueue<Item> queue = new PriorityQueue<>(MOST_IMPORTANT_FIRST);
        queue.addAll(items);
        return new Queue() {
            public void update(Item before, Item after) {
                queue.remove(before);
                queue.add(after);
            }
            public void remove(Item item) { queue.remove(item); }
            public ReplenishmentRequest first() { return queue.isEmpty() ? null : queue.peek().request; }
        };
    }

    // leaves old entries behind and skips them when they reach the top
    private static Queue staleEntries(List<Item> items) {
        PriorityQueue<Item> queue = new PriorityQueue<>(MOST_IMPORTANT_FIRST);
        queue.addAll(items);
        Map<String, Item> current = new HashMap<>();
        for (Item item : items) current.put(item.request.getRequestId(), item);
        return new Queue() {
            public void update(Item before, Item after) {
                current.put(after.request.getRequestId(), after);
                queue.add(after);
            }
            public void remove(Item item) { current.remove(item.request.getRequestId()); }
            public ReplenishmentRequest first() {
                while (!queue.isEmpty() && current.get(queue.peek().request.getRequestId()) != queue.peek()) queue.poll();
                return queue.isEmpty() ? null : queue.peek().request;
            }
        };
    }

    // a sorted list, sorted again after every change
    private static Queue sortedList(List<Item> items) {
        List<Item> list = new ArrayList<>(items);
        list.sort(MOST_IMPORTANT_FIRST);
        return new Queue() {
            public void update(Item before, Item after) {
                list.set(list.indexOf(before), after);
                list.sort(MOST_IMPORTANT_FIRST);
            }
            public void remove(Item item) { list.remove(item); }
            public ReplenishmentRequest first() { return list.isEmpty() ? null : list.get(0).request; }
        };
    }

    private interface QueueMaker {
        Queue make(List<Item> items);
    }

    // changes a queue, with a new one built before each round
    private static Stopwatch.Variant onQueue(String name, List<Item> items, QueueMaker maker, boolean cancel) {
        return changing(name, new Stopwatch.Work() {
            private Queue queue;
            private Item[] current;
            private int[] picked;
            private PriorityScore[] scores;

            @Override
            public void prepare() {
                Random random = new Random(SEED + 1);
                queue = maker.make(items);
                current = items.toArray(new Item[0]);
                picked = new int[OPERATIONS];
                scores = new PriorityScore[OPERATIONS];
                for (int i = 0; i < OPERATIONS; i++) {
                    // spread out, size is always at least twice the operations
                    picked[i] = cancel ? i * (items.size() / OPERATIONS) : random.nextInt(items.size());
                    scores[i] = score(random);
                }
            }

            @Override
            public long run() {
                long answer = 0;
                for (int i = 0; i < OPERATIONS; i++) {
                    // every fourth one is whatever is first, or a queue that kept old entries could look right
                    int index = i % 4 == 0 ? (int) number(queue.first()) - 1 : picked[i];
                    Item before = current[index];
                    if (cancel) {
                        queue.remove(before);
                    } else {
                        Item after = new Item(before.request, scores[i]);
                        queue.update(before, after);
                        current[index] = after;
                    }
                    answer = answer * 31 + number(queue.first());
                }
                return answer;
            }
        });
    }

    private List<Timing> queue(String experiment, int size, boolean cancel) {
        List<Item> items = items(size);
        return stopwatch.compare(experiment, size, OPERATIONS, List.of(
                onQueue("Heap with positions", items, TimingExperiments::heap, cancel),
                onQueue("PriorityQueue", items, TimingExperiments::priorityQueue, cancel),
                onQueue("PriorityQueue, stale entries", items, TimingExperiments::staleEntries, cancel),
                onQueue("Sorted list", items, TimingExperiments::sortedList, cancel)));
    }

    // size is the number of open requests, each operation changes one score then looks at the first
    public List<Timing> reprioritise(int size) {
        return queue("Change a score", size, false);
    }

    public List<Timing> cancel(int size) {
        return queue("Cancel a request", size, true);
    }

    // take every request out in order, one operation is one request
    public List<Timing> serveAll(int size) {
        List<Item> items = items(size);
        return stopwatch.compare("Serve everything in order", size, size, List.of(
                changing("Heap with positions", new Stopwatch.Work() {
                    private RequestHeap heap;

                    @Override
                    public void prepare() {
                        heap = new RequestHeap();
                        for (Item item : items) heap.add(item.request, item.score);
                    }

                    @Override
                    public long run() {
                        long answer = 0;
                        while (!heap.isEmpty()) answer = answer * 31 + number(heap.poll());
                        return answer;
                    }
                }),
                changing("Sort once", () -> {
                    List<Item> list = new ArrayList<>(items);
                    list.sort(MOST_IMPORTANT_FIRST);
                    long answer = 0;
                    for (Item item : list) answer = answer * 31 + number(item.request);
                    return answer;
                })));
    }

    // every score changes at once, one operation is one request
    public List<Timing> newDay(int size) {
        List<Item> items = items(size);
        Random random = new Random(SEED + 2);
        Map<String, PriorityScore> scores = new HashMap<>();
        for (Item item : items) scores.put(item.request.getRequestId(), score(random));

        return stopwatch.compare("Rescore everything", size, size, List.of(
                changing("Rebuild bottom up", new Stopwatch.Work() {
                    private RequestHeap heap;

                    @Override
                    public void prepare() {
                        heap = new RequestHeap();
                        for (Item item : items) heap.add(item.request, item.score);
                    }

                    @Override
                    public long run() {
                        heap.rescoreAll(request -> scores.get(request.getRequestId()));
                        return number(heap.peek());
                    }
                }),
                changing("Update one at a time", new Stopwatch.Work() {
                    private RequestHeap heap;

                    @Override
                    public void prepare() {
                        heap = new RequestHeap();
                        for (Item item : items) heap.add(item.request, item.score);
                    }

                    @Override
                    public long run() {
                        for (Item item : items) {
                            heap.update(item.request.getRequestId(), scores.get(item.request.getRequestId()));
                        }
                        return number(heap.peek());
                    }
                })));
    }

    // ==================== LIVE UPDATES ====================

    // store stock changes, rescoring the requests it affects or every request
    // size is the number of store stock records, about a fifth of them have an open request
    public List<Timing> stockChange(int stores, int products) {
        return stopwatch.compare("Change store stock", stores * products, OPERATIONS, List.of(
                changing("Rescore affected", new StockChanges(stores, products, false)),
                changing("Rescore everything", new StockChanges(stores, products, true))));
    }

    private static class StockChanges implements Stopwatch.Work {
        private final SupermarketNetwork network;
        private final RequestManager manager;
        private final List<StockRecord> records = new ArrayList<>();
        private final boolean everything;

        private StockChanges(int stores, int products, boolean everything) {
            this.everything = everything;
            network = new DataGenerator(new GeneratorConfig(SEED, 3, stores, products, 28)).generate();
            manager = new RequestManager(network);
            RequestGenerator.generate(network, manager, SEED);
            for (Store store : network.getStores()) records.addAll(store.getStockRecords());
            records.sort(Comparator.comparing(StockRecord::getLocationId).thenComparing(StockRecord::getProductId));
        }

        // stock is added then taken away again, so every round starts the same
        @Override
        public long run() {
            long answer = 0;
            Random random = new Random(SEED);
            for (int i = 0; i < OPERATIONS / 2; i++) {
                StockRecord record = records.get(random.nextInt(records.size()));
                int amount = 1 + random.nextInt(50);

                network.addStock(record.getLocationId(), record.getProductId(), amount);
                if (everything) manager.dayChanged(network.getCurrentDay());
                answer = answer * 31 + number(manager.getNext());

                network.removeStock(record.getLocationId(), record.getProductId(), amount);
                if (everything) manager.dayChanged(network.getCurrentDay());
                answer = answer * 31 + number(manager.getNext());
            }
            return answer;
        }
    }

    // ==================== DEMAND ====================

    // size is the number of sales, each operation finds the daily demand for one product at one store
    public List<Timing> demand(int stores, int products) {
        SupermarketNetwork network = new DataGenerator(new GeneratorConfig(SEED, 3, stores, products, 56)).generate();
        int operations = 5;
        return stopwatch.compare("Daily demand", network.getSales().size(), operations, List.of(
                reading("Daily totals", () -> {
                    long answer = 0;
                    for (int i = 0; i < operations; i++) {
                        String store = String.format(Locale.ROOT, "S%03d", 1 + i % stores);
                        String product = String.format(Locale.ROOT, "P%04d", 1 + i * 7 % products);
                        answer = answer * 31 + network.getDemand().recent(network.getDemand().getSeries(store, product));
                    }
                    return answer;
                }),
                reading("Scan the history", () -> {
                    long answer = 0;
                    for (int i = 0; i < operations; i++) {
                        String store = String.format(Locale.ROOT, "S%03d", 1 + i % stores);
                        String product = String.format(Locale.ROOT, "P%04d", 1 + i * 7 % products);
                        long total = 0;
                        for (SaleRecord sale : network.getSales()) {
                            if (sale.day() >= network.getCurrentDay() - 28 && sale.productId().equals(product)
                                    && sale.storeId().equals(store)) {
                                total += sale.quantity();
                            }
                        }
                        answer = answer * 31 + total;
                    }
                    return answer;
                })));
    }

    // the 10 highest of size numbers
    public List<Timing> topTen(int size) {
        Random random = new Random(SEED);
        List<Long> numbers = new ArrayList<>();
        for (int i = 0; i < size; i++) numbers.add(random.nextLong());

        return stopwatch.compare("Highest 10", size, 1, List.of(
                reading("Heap of 10", () -> sum(TopK.first(numbers, 10, Comparator.reverseOrder()))),
                reading("Sort everything", () -> {
                    List<Long> sorted = new ArrayList<>(numbers);
                    sorted.sort(Comparator.reverseOrder());
                    return sum(sorted.subList(0, Math.min(10, sorted.size())));
                })));
    }

    private static long sum(List<Long> numbers) {
        long answer = 0;
        for (long number : numbers) answer = answer * 31 + number;
        return answer;
    }

    // ==================== ALLOCATION ====================

    // size is the number of open requests, one operation is a whole plan
    // the plans differ but the units sent never do, so thats the answer that has to match
    public List<Timing> planning(GeneratorConfig config) {
        SupermarketNetwork network = new DataGenerator(config).generate();
        RequestManager manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, config.seed());

        List<Stopwatch.Variant> variants = new ArrayList<>();
        for (Allocator allocator : List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator())) {
            variants.add(reading(allocator.getName(), () -> allocator.plan(network, manager).getUnitsSent()));
        }
        return stopwatch.compare("Plan an allocation", manager.getOpenCount(), 1, variants);
    }
}
