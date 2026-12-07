package supermarket.benchmark;

import supermarket.allocation.AllocationMetrics;
import supermarket.allocation.Allocator;
import supermarket.allocation.FairShareAllocator;
import supermarket.allocation.FirstComeAllocator;
import supermarket.allocation.PriorityAllocator;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.List;

// what one plan from each strategy would do, on the same networks
public class AllocationExperiment {

    public record Outcome(long seed, String strategy, AllocationMetrics metrics) {}

    private AllocationExperiment() {}

    public static List<Allocator> strategies() {
        return List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator());
    }

    public static List<Outcome> run(int seeds) {
        List<Outcome> outcomes = new ArrayList<>();
        for (long seed = 1; seed <= seeds; seed++) {
            SupermarketNetwork network = new DataGenerator(GeneratorConfig.medium(seed)).generate();
            RequestManager manager = new RequestManager(network);
            RequestGenerator.generate(network, manager, seed);

            // planning changes nothing, so they all see exactly the same network
            for (Allocator allocator : strategies()) {
                outcomes.add(new Outcome(seed, allocator.getName(),
                        AllocationMetrics.of(allocator.plan(network, manager), network)));
            }
        }
        return outcomes;
    }
}
