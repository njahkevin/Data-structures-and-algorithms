package supermarket.benchmark;

import supermarket.allocation.AllocationService;
import supermarket.allocation.Allocator;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.data.SalesSimulator;
import supermarket.events.EventService;
import supermarket.model.Allocation;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.RequestStatus;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// weeks of trading with one strategy sending stock every morning
// the same seed gives every strategy the same customers and the same supplier deliveries
public class TradingExperiment {

    // served and worstStore are the part of what customers wanted that they got, 0 to 1
    // onTime is the part of requests due by the end that were filled in full by their deadline
    // daysToFill is the average days from asking to being filled, for requests that were filled
    public record Outcome(long seed, String strategy, long wanted, long sold, double served, double worstStore,
                          double onTime, double daysToFill, int openAtEnd) {}

    record RequestService(double onTime, double daysToFill) {}

    private TradingExperiment() {}

    public static List<Outcome> run(int seeds, int days) {
        List<Outcome> outcomes = new ArrayList<>();
        for (long seed = 1; seed <= seeds; seed++) {
            for (Allocator allocator : AllocationExperiment.strategies()) {
                outcomes.add(trade(GeneratorConfig.medium(seed), allocator, days));
            }
        }
        return outcomes;
    }

    public static Outcome trade(GeneratorConfig config, Allocator allocator, int days) {
        DataGenerator generator = new DataGenerator(config);
        SupermarketNetwork network = generator.generate();
        RequestManager manager = new RequestManager(network);
        RequestGenerator.generate(network, manager, config.seed());
        AllocationService allocations = new AllocationService(network, manager);
        EventService events = new EventService(network, manager, allocations, generator.getDemandModel(), config.seed());

        int start = network.getCurrentDay();
        long sold = 0;
        long lost = 0;
        for (int i = 0; i < days; i++) {
            events.send(allocator.plan(network, manager));
            SalesSimulator.DayResult day = events.nextDay();
            sold += day.sold();
            lost += day.lost();
        }

        double worst = 1;
        for (Store store : network.getStores()) {
            long storeSold = network.getDemand().getStoreSeries(store.getId()).sum(start, network.getCurrentDay());
            long storeWanted = storeSold + events.getLostSales(store.getId());
            if (storeWanted > 0) worst = Math.min(worst, (double) storeSold / storeWanted);
        }

        RequestService service = requestService(manager.getAll(), allocations.getHistory(), start, network.getCurrentDay());
        return new Outcome(config.seed(), allocator.getName(), sold + lost, sold,
                sold + lost == 0 ? 1 : (double) sold / (sold + lost), worst,
                service.onTime(), service.daysToFill(), manager.getOpenCount());
    }

    // start is the first day of trading, and end is the first day after it
    static RequestService requestService(Collection<ReplenishmentRequest> requests, List<Allocation> history,
                                         int start, int end) {
        // the day each request got its last delivery
        Map<String, Integer> lastDelivery = new HashMap<>();
        for (Allocation sent : history) {
            lastDelivery.merge(sent.requestId(), sent.day(), Math::max);
        }

        int due = 0, onTime = 0, filled = 0;
        long waited = 0;
        for (ReplenishmentRequest request : requests) {
            boolean isFilled = request.getStatus() == RequestStatus.FULFILLED;
            int filledDay = isFilled ? lastDelivery.get(request.getRequestId()) : Integer.MAX_VALUE;
            if (isFilled) {
                filled++;
                waited += filledDay - request.getCreatedDay();
            }
            // ones already late at the start couldnt be saved by any strategy
            if (request.getDeadlineDay() >= start && request.getDeadlineDay() < end) {
                due++;
                if (filledDay <= request.getDeadlineDay()) onTime++;
            }
        }

        return new RequestService(due == 0 ? 1 : (double) onTime / due, filled == 0 ? 0 : (double) waited / filled);
    }
}
