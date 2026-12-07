package supermarket.benchmark;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.allocation.Allocator;
import supermarket.data.GeneratorConfig;
import supermarket.allocation.FairShareAllocator;
import supermarket.model.Allocation;
import supermarket.model.ReplenishmentRequest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ExperimentsTest {

    private Locale normal;

    // some of these check how numbers are written, which depends on the computer unless its set
    @BeforeEach
    void useEnglishNumbers() {
        normal = Locale.getDefault();
        Locale.setDefault(Locale.UK);
    }

    @AfterEach
    void putItBack() {
        Locale.setDefault(normal);
    }

    // the stopwatch refuses different answers, so this checks every alternative is right
    @Test
    void everyAlternativeGivesTheSameAnswer() {
        TimingExperiments experiments = new TimingExperiments(new Stopwatch(0, 1));
        for (int size : new int[]{200, 1000}) {
            assertEquals(4, experiments.reprioritise(size).size());
            assertEquals(4, experiments.cancel(size).size());
            assertEquals(2, experiments.serveAll(size).size());
            assertEquals(2, experiments.newDay(size).size());
            assertEquals(2, experiments.topTen(size).size());
            assertEquals(2, experiments.search(size, true).size());
            assertEquals(2, experiments.search(size, false).size());
        }
        assertEquals(2, experiments.lowStock(5, 20, false).size());
        assertEquals(2, experiments.lowStock(5, 20, true).size());
        assertEquals(2, experiments.stockChange(5, 20).size());
        assertEquals(2, experiments.demand(5, 20).size());
        assertEquals(3, experiments.planning(GeneratorConfig.small(1)).size());
    }

    @Test
    void plansAreComparedOnTheSameNetworks() {
        List<AllocationExperiment.Outcome> outcomes = AllocationExperiment.run(3);
        assertEquals(9, outcomes.size());
        assertEquals(outcomes, AllocationExperiment.run(3));

        Map<Long, Set<Long>> sentBySeed = new HashMap<>();
        for (AllocationExperiment.Outcome outcome : outcomes) {
            sentBySeed.computeIfAbsent(outcome.seed(), s -> new HashSet<>()).add(outcome.metrics().unitsSent());
        }
        assertEquals(3, sentBySeed.size());
        for (Set<Long> sent : sentBySeed.values()) assertEquals(1, sent.size());
    }

    // or a strategy could look better just by having easier customers
    @Test
    void everyStrategyFacesTheSameCustomers() {
        Set<Long> wanted = new HashSet<>();
        for (Allocator allocator : AllocationExperiment.strategies()) {
            TradingExperiment.Outcome outcome = TradingExperiment.trade(GeneratorConfig.small(4), allocator, 14);
            wanted.add(outcome.wanted());
            assertTrue(outcome.sold() <= outcome.wanted());
            assertEquals((double) outcome.sold() / outcome.wanted(), outcome.served(), 1e-9);
            assertTrue(outcome.worstStore() > 0 && outcome.worstStore() <= outcome.served());
            assertTrue(outcome.onTime() > 0 && outcome.onTime() <= 1);
            assertTrue(outcome.daysToFill() >= 0);
        }
        assertEquals(1, wanted.size());
    }

    @Test
    void tradingIsRepeatable() {
        TradingExperiment.Outcome first = TradingExperiment.trade(GeneratorConfig.small(4), new FairShareAllocator(), 10);
        assertEquals(first, TradingExperiment.trade(GeneratorConfig.small(4), new FairShareAllocator(), 10));
        assertEquals(6, TradingExperiment.run(2, 2).size());
    }

    private ReplenishmentRequest request(String id, int created, int deadline, int sent) {
        ReplenishmentRequest request = new ReplenishmentRequest(id, "S1", "P1", 10, created, deadline, false);
        if (sent > 0) request.recordFulfilment(sent);
        return request;
    }

    private Allocation delivery(String id, int day, int units) {
        return new Allocation(id, "D1", "S1", "P1", units, day, "test");
    }

    // worked out by hand, trading from day 10 up to but not including day 20
    @Test
    void requestServiceIsCountedCorrectly() {
        ReplenishmentRequest cancelled = request("R6", 11, 15, 4);
        cancelled.cancel();
        TradingExperiment.RequestService service = TradingExperiment.requestService(List.of(
                        request("R1", 8, 12, 10),   // filled on its deadline, so on time
                        request("R2", 11, 14, 10),  // in two parts, the second a day late
                        request("R3", 12, 19, 5),   // only part of it, never filled
                        request("R4", 2, 9, 10),    // already late at the start, doesnt count
                        request("R5", 18, 20, 10),  // not due until after the end, doesnt count
                        cancelled),                 // due, and never filled
                List.of(delivery("R1", 12, 10), delivery("R2", 12, 6), delivery("R2", 15, 4), delivery("R3", 13, 5),
                        delivery("R4", 10, 10), delivery("R5", 19, 10), delivery("R6", 12, 4)), 10, 20);

        assertEquals(1.0 / 4, service.onTime(), 1e-9);                       // R1 out of R1, R2, R3 and R6
        assertEquals((4 + 4 + 8 + 1) / 4.0, service.daysToFill(), 1e-9);     // R1, R2, R4 and R5
    }

    @Test
    void noRequestsIsNotAnError() {
        TradingExperiment.RequestService service = TradingExperiment.requestService(List.of(), List.of(), 0, 5);
        assertEquals(1.0, service.onTime(), 1e-9);
        assertEquals(0.0, service.daysToFill(), 1e-9);
    }

    @Test
    void noTradingStillGivesAnAnswer() {
        TradingExperiment.Outcome outcome = TradingExperiment.trade(GeneratorConfig.small(4), new FairShareAllocator(), 0);
        assertEquals(0L, outcome.wanted());
        assertEquals(1.0, outcome.served(), 1e-9);
        assertEquals(1.0, outcome.worstStore(), 1e-9);
    }

    @Test
    void resultsAreWrittenOneToARow() {
        Timing timing = new Timing("Find, quickly", "Lookup", 1000, 12.5, 10, 20, 31, 100);
        assertEquals("experiment,variant,size,median_ns,p10_ns,p90_ns,rounds,operations\n"
                + "\"Find, quickly\",\"Lookup\",1000,12.50,10.00,20.00,31,100\n", BenchmarkRunner.timingsCsv(List.of(timing)));
        assertEquals(7, BenchmarkRunner.plansCsv(AllocationExperiment.run(2)).split("\n").length);
        assertEquals(7, BenchmarkRunner.tradingCsv(TradingExperiment.run(2, 1)).split("\n").length);
    }

    // german writes 12,50 for 12.50, which would be two columns
    @Test
    void filesAreWrittenTheSameEverywhere() {
        List<Timing> timings = List.of(new Timing("Find", "Lookup", 1000, 12.5, 10, 20, 31, 100));
        List<AllocationExperiment.Outcome> plans = AllocationExperiment.run(1);
        List<TradingExperiment.Outcome> trading = TradingExperiment.run(1, 2);
        String english = BenchmarkRunner.timingsCsv(timings) + BenchmarkRunner.plansCsv(plans)
                + BenchmarkRunner.tradingCsv(trading);

        Locale.setDefault(Locale.GERMANY);
        assertEquals(english, BenchmarkRunner.timingsCsv(timings) + BenchmarkRunner.plansCsv(plans)
                + BenchmarkRunner.tradingCsv(trading));
    }

    // network by network, not just the averages
    @Test
    void strategiesAreComparedWithTheBaseline() {
        Map<String, double[]> values = new LinkedHashMap<>();
        values.put("First come", new double[]{10, 20, 30, 40});
        values.put("Priority", new double[]{11, 19, 32, 40});
        StringBuilder text = new StringBuilder();
        BenchmarkRunner.lines(text, "Test", values);

        String[] lines = text.toString().split("\\R");
        assertEquals(2, lines.length);
        assertFalse(lines[0].contains("higher")); // the baseline isnt compared with itself
        assertTrue(lines[1].endsWith("+0.5000, higher on 2 and lower on 1"));
    }

    @Test
    void summaryComparesEachOneToTheFastest() {
        String text = BenchmarkRunner.summarise(List.of(
                new Timing("Find", "Lookup", 10, 100, 90, 110, 3, 1),
                new Timing("Find", "Scan", 10, 250, 200, 300, 3, 1),
                new Timing("Find", "Lookup", 99, 1_500, 90, 110, 3, 1)));
        assertTrue(text.contains("2.5x"));
        // a different size isnt compared with them
        assertTrue(text.split("1\\.0x", -1).length == 3);
        assertEquals("100 ns", BenchmarkRunner.time(100));
        assertEquals("1.5 us", BenchmarkRunner.time(1_500));
        assertEquals("2.0 ms", BenchmarkRunner.time(2_000_000));
    }
}
