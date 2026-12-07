package supermarket.demo;

import supermarket.allocation.AllocationMetrics;
import supermarket.allocation.AllocationPlan;
import supermarket.allocation.AllocationService;
import supermarket.allocation.Allocator;
import supermarket.allocation.FairShareAllocator;
import supermarket.allocation.FirstComeAllocator;
import supermarket.allocation.PriorityAllocator;
import supermarket.allocation.RequestOutcome;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.demand.DemandAnalyzer;
import supermarket.demand.Increase;
import supermarket.demand.ProductDemand;
import supermarket.demand.ShortageRisk;
import supermarket.demand.StoreDemand;
import supermarket.demand.Trend;
import supermarket.events.EventService;
import supermarket.events.NetworkEvent;
import supermarket.model.DistributionCentre;
import supermarket.model.Location;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.Store;
import supermarket.service.PriorityCalculator;
import supermarket.service.ProductSearch;
import supermarket.service.RequestManager;
import supermarket.service.SearchResult;
import supermarket.service.SupermarketNetwork;

import java.io.PrintStream;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// walks through every part of the system in a few seconds, with the same output every time
public class DemoScenario {

    private static final long SEED = 42;

    private final PrintStream out;
    private final SupermarketNetwork network;
    private final RequestManager manager;
    private final AllocationService allocations;
    private final EventService events;
    private final DemandAnalyzer analyzer;
    private int step = 0;
    private int problems = 0;

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT); // so numbers are written the same everywhere
        boolean passed = new DemoScenario(System.out).run();
        if (!passed) System.exit(1);
    }

    public DemoScenario(PrintStream out) {
        this.out = out;
        DataGenerator generator = new DataGenerator(GeneratorConfig.small(SEED));
        network = generator.generate();
        manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, SEED);
        allocations = new AllocationService(network, manager);
        events = new EventService(network, manager, allocations, generator.getDemandModel(), SEED);
        analyzer = new DemandAnalyzer(network, manager);
    }

    // true if every check along the way passed
    public boolean run() {
        showNetwork();
        showSearch();
        showQueue();
        showReprioritising();
        showStrategies();
        showRefusedPlan();
        showWithdrawal();
        showSending();
        showDemand();
        showSpike();
        showEvents();

        out.println();
        out.println(problems == 0 ? "Finished, every check passed" : "Finished, " + problems + " checks FAILED");
        return problems == 0;
    }

    // ==================== STEPS ====================

    private void showNetwork() {
        heading("The network");
        out.printf("%d centres, %d stores, %d products, %,d sales over %d days%n", network.getCentres().size(),
                network.getStores().size(), network.getProducts().size(), network.getSales().size(), network.getCurrentDay());
        out.printf("%d store records are low, and %d requests are open%n",
                network.getLowStock().size(), manager.getOpenCount());
        expect("the low stock lookup matches checking every record",
                network.getLowStock().equals(network.findLowStockByScan()));
        checkData();
    }

    private void showSearch() {
        heading("Search for \"milk\"");
        for (SearchResult result : new ProductSearch(network).search("milk", null)) {
            out.printf("  %-18s %-7s %,d at centres%n", result.product().getName(), result.product().getCategory(),
                    result.centreStock());
        }
    }

    private void showQueue() {
        heading("The most important request, and why");
        ReplenishmentRequest first = manager.getNext();
        out.println("  " + describe(first));
        for (PriorityCalculator.Factor factor : manager.explain(first.getRequestId())) {
            out.printf("    %-12s %5.1f  %s%n", factor.name(), factor.points(), factor.reason());
        }
        out.printf("    %-12s %5.1f%n", "Total", manager.getScore(first.getRequestId()).total());
        expect("the first in the queue is the first when sorted", first == manager.getOpenInOrder().get(0));
    }

    private void showReprioritising() {
        heading("Marking a request urgent, then cancelling it");
        ReplenishmentRequest request = null;
        for (ReplenishmentRequest open : manager.getOpenInOrder()) {
            if (!open.isUrgent()) request = open; // the last one that isnt urgent
        }
        int before = rank(request);
        events.setUrgent(request.getRequestId(), true);
        int after = rank(request);
        out.printf("  %s%n  moved from %d to %d of %d, rescoring %d request%n", describe(request), before, after,
                manager.getOpenCount(), last().rescored());
        expect("it moved up", after < before);
        expect("only that request was rescored", last().rescored() == 1);

        events.cancel(request.getRequestId());
        out.printf("  Cancelled, and %d are left%n", manager.getOpenCount());
        expect("it left the queue", !request.isOpen() && !manager.getOpenInOrder().contains(request));
        checkData();
    }

    private void showStrategies() {
        heading("Three ways of sharing out scarce stock");
        out.printf("  %-11s %9s %8s %8s %8s %8s%n", "", "Units", "In full", "Nothing", "Urgent", "Fairness");
        Set<Long> units = new HashSet<>();
        for (Allocator allocator : List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator())) {
            AllocationPlan plan = allocator.plan(network, manager);
            AllocationMetrics metrics = AllocationMetrics.of(plan, network);
            out.printf("  %-11s %,9d %8d %8d %7.0f%% %8.2f%n", plan.strategy(), metrics.unitsSent(), metrics.full(),
                    metrics.none(), metrics.urgentFilled() * 100, metrics.fairness());
            units.add(metrics.unitsSent());
        }
        expect("they all send the same number of units", units.size() == 1);
    }

    private void showRefusedPlan() {
        heading("A centre loses stock after a plan is made");
        AllocationPlan plan = new FairShareAllocator().plan(network, manager);
        String productId = plan.getTransfers().get(0).productId();
        DistributionCentre centre = network.getCentre(plan.getTransfers().get(0).centreId());
        long owed = manager.getOwed(productId);
        events.stockLoss(centre.getId(), productId);
        out.println("  " + last().description());
        expect("no request had to be rescored", last().rescored() == 0);

        try {
            events.send(plan);
            expect("the old plan is refused", false);
        } catch (IllegalStateException e) {
            out.println("  Refused: " + e.getMessage());
            expect("nothing was sent", allocations.getHistory().isEmpty() && manager.getOwed(productId) == owed);
        }

        events.delivery(centre.getId(), productId, 50);
        out.println("  " + last().description() + ". " + last().effect());
        checkData();
    }

    private void showWithdrawal() {
        heading("A product is withdrawn");
        Product product = network.getProduct(manager.getNext().getProductId());
        events.setAvailable(product.getProductId(), false);
        out.println("  " + last().description() + ". " + last().effect());

        int sent = 0;
        for (RequestOutcome outcome : new FairShareAllocator().plan(network, manager).outcomes()) {
            if (outcome.productId().equals(product.getProductId())) sent += outcome.sent();
        }
        expect("none of it would be sent", sent == 0);

        events.setAvailable(product.getProductId(), true);
        out.println("  " + last().description());
    }

    private void showSending() {
        heading("Sending stock with Fair share");
        long before = allStock();
        events.send(new FairShareAllocator().plan(network, manager));
        out.println("  " + last().description() + ". " + last().effect());
        out.println("  For example: " + allocations.getHistory().get(0).reason());
        expect("stock moved, and none was created or lost", allStock() == before);
        checkData();
    }

    private void showDemand() {
        heading("What sells, and what is running out");
        int rising = 0, falling = 0;
        for (ProductDemand product : analyzer.products()) {
            if (product.trend() == Trend.RISING) rising++;
            if (product.trend() == Trend.FALLING) falling++;
        }
        StoreDemand busiest = analyzer.stores().get(0);
        out.printf("  Best seller %s, busiest store %s, %d products rising and %d falling%n",
                analyzer.highest(1).get(0).getName(), network.getStore(busiest.storeId()).getName(), rising, falling);

        List<ShortageRisk> shortages = analyzer.shortages();
        out.printf("  %d store records have under %.0f days of stock left%n", shortages.size(), DemandAnalyzer.SHORTAGE_DAYS);
        if (!shortages.isEmpty()) {
            ShortageRisk soonest = shortages.get(0);
            out.printf("  Soonest: %s at %s, %d left and selling %.1f a day%n",
                    network.getProduct(soonest.productId()).getName(), network.getStore(soonest.storeId()).getName(),
                    soonest.stock(), soonest.perDay());
        }
    }

    private void showSpike() {
        heading("Demand triples for one product at one store");
        // a fast seller with plenty in stock, an empty shelf would hide the spike
        String storeId = null;
        String productId = analyzer.highest(5).get(4).getProductId();
        int most = -1;
        for (Store store : network.getStores()) {
            if (store.getQuantity(productId) > most) {
                most = store.getQuantity(productId);
                storeId = store.getId();
            }
        }

        events.demandSpike(storeId, productId, 3);
        int start = network.getCurrentDay();
        out.println("  " + last().description());
        for (int day = 0; day < 3; day++) {
            events.nextDay();
            out.println("  " + last().description() + ", " + last().effect());
        }

        boolean found = false;
        for (Increase increase : analyzer.increases()) {
            if (!increase.storeId().equals(storeId) || !increase.productId().equals(productId)
                    || increase.startDay() < start) continue;
            out.printf("  Spotted: days %d to %d sold %.1f times the usual%n", increase.startDay(), increase.endDay(),
                    increase.times());
            found = true;
        }
        expect("the spike was spotted from sales alone", found);
        checkData();
    }

    private void showEvents() {
        heading("Everything that happened");
        for (NetworkEvent event : events.getLog()) {
            out.printf("  Day %d  %-16s %s (%d rescored)%n", event.day(), event.type().getLabel(), event.description(),
                    event.rescored());
        }
    }

    // ==================== HELPERS ====================

    private void heading(String text) {
        out.printf("%n%d. %s%n", ++step, text);
    }

    // not private, so tests can check a failure is reported
    void expect(String what, boolean passed) {
        out.println("  [" + (passed ? "ok" : "FAILED") + "] " + what);
        if (!passed) problems++;
    }

    private void checkData() {
        List<String> found = ConsistencyChecker.check(network, manager, allocations);
        expect("every lookup matches working it out again", found.isEmpty());
        for (String problem : found) out.println("    " + problem);
    }

    private NetworkEvent last() {
        return events.getLog().get(events.getLog().size() - 1);
    }

    private int rank(ReplenishmentRequest request) {
        return manager.getOpenInOrder().indexOf(request) + 1;
    }

    private String describe(ReplenishmentRequest request) {
        return String.format("%s, %d %s for %s", request.getRequestId(), request.getOutstanding(),
                network.getProduct(request.getProductId()).getName(), network.getStore(request.getStoreId()).getName());
    }

    // units of everything, everywhere
    private long allStock() {
        long total = 0;
        for (Product product : network.getProducts()) {
            for (Location store : network.getStores()) total += store.getQuantity(product.getProductId());
            total += network.getCentreTotal(product.getProductId());
        }
        return total;
    }
}
