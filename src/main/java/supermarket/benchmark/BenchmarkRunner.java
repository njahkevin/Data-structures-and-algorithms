package supermarket.benchmark;

import supermarket.data.GeneratorConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;

// runs every experiment and saves the results
// add "quick" for a short run that only prints, to check everything works
public class BenchmarkRunner {

    private static final Path FOLDER = Path.of("benchmark-results");

    private BenchmarkRunner() {}

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.ROOT); // so numbers are written the same everywhere
        boolean quick = args.length == 1 && args[0].equals("quick");
        if (args.length > 0 && !quick) {
            // a typo mustnt start a full run, that replaces the saved results
            System.err.println("Unknown option. Use \"quick\" for a short run, or nothing for the full run.");
            System.exit(2);
        }
        int warmUpMillis = quick ? 5 : 500;
        int rounds = quick ? 3 : 31;
        int seeds = quick ? 3 : 30;
        int days = quick ? 7 : 28;

        long start = System.nanoTime();
        System.out.println(quick ? "Quick run, nothing is saved" : "Full run, this takes a few minutes");

        List<Timing> timings = timings(new Stopwatch(warmUpMillis, rounds), quick);
        System.out.println("Comparing plans on " + seeds + " networks");
        List<AllocationExperiment.Outcome> plans = AllocationExperiment.run(seeds);
        System.out.println("Trading for " + days + " days on " + seeds + " networks");
        List<TradingExperiment.Outcome> trading = TradingExperiment.run(seeds, days);

        String summary = environment(warmUpMillis, rounds, seeds, days) + summarise(timings)
                + summarisePlans(plans) + summariseTrading(trading);
        System.out.println(summary);

        if (!quick) {
            Files.createDirectories(FOLDER);
            Files.writeString(FOLDER.resolve("timings.csv"), timingsCsv(timings));
            Files.writeString(FOLDER.resolve("plans.csv"), plansCsv(plans));
            Files.writeString(FOLDER.resolve("trading.csv"), tradingCsv(trading));
            Files.writeString(FOLDER.resolve("summary.txt"), summary);
            System.out.println("Saved to " + FOLDER.toAbsolutePath());
        }
        System.out.printf("Took %.0f seconds%n", (System.nanoTime() - start) / 1e9);
    }

    // ==================== EXPERIMENTS ====================

    static List<Timing> timings(Stopwatch stopwatch, boolean quick) {
        TimingExperiments experiments = new TimingExperiments(stopwatch);
        List<Timing> results = new ArrayList<>();

        int[][] networks = quick ? new int[][]{{20, 50}, {40, 100}} : new int[][]{{20, 50}, {40, 100}, {80, 200}, {160, 400}};
        for (boolean rare : new boolean[]{false, true}) {
            for (int[] size : networks) run(results, experiments.lowStock(size[0], size[1], rare));
        }
        for (boolean common : new boolean[]{true, false}) {
            for (int size : quick ? new int[]{100, 1000} : new int[]{100, 1000, 10_000, 50_000}) {
                run(results, experiments.search(size, common));
            }
        }

        int[] queues = quick ? new int[]{200, 1000} : new int[]{200, 1000, 10_000, 50_000};
        for (int size : queues) run(results, experiments.reprioritise(size));
        for (int size : queues) run(results, experiments.cancel(size));
        for (int size : queues) run(results, experiments.serveAll(size));
        for (int size : queues) run(results, experiments.newDay(size));

        for (int[] size : quick ? new int[][]{{20, 50}} : new int[][]{{20, 50}, {40, 100}, {80, 200}}) {
            run(results, experiments.stockChange(size[0], size[1]));
        }
        for (int[] size : quick ? new int[][]{{5, 20}} : new int[][]{{5, 36}, {18, 100}, {60, 300}}) {
            run(results, experiments.demand(size[0], size[1]));
        }
        for (int size : quick ? new int[]{100, 1000} : new int[]{100, 1000, 10_000, 100_000}) {
            run(results, experiments.topTen(size));
        }

        List<GeneratorConfig> plans = quick ? List.of(GeneratorConfig.small(42))
                : List.of(GeneratorConfig.small(42), GeneratorConfig.medium(42), GeneratorConfig.large(42));
        for (GeneratorConfig config : plans) run(results, experiments.planning(config));
        return results;
    }

    private static void run(List<Timing> results, List<Timing> timings) {
        results.addAll(timings);
        System.out.printf("Timed: %s, size %,d%n", timings.get(0).experiment(), timings.get(0).size());
    }

    // ==================== SUMMARY ====================

    // what somebody would need to run it again and compare
    private static String environment(int warmUpMillis, int rounds, int seeds, int days) {
        return String.format("Java %s, %s%nSystem %s %s %s, %d processors, %,d MB maximum memory%n"
                        + "%d ms of warm up and %d timed rounds for each, seed 42 for timings%n"
                        + "Seeds 1 to %d of the medium network for plans and trading, %d days of trading%n",
                System.getProperty("java.version"), System.getProperty("java.vm.name"),
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / 1024 / 1024,
                warmUpMillis, rounds, seeds, days);
    }

    static String summarise(List<Timing> timings) {
        StringBuilder text = new StringBuilder();
        String heading = "";
        for (Timing timing : timings) {
            String current = timing.experiment();
            if (!current.equals(heading)) {
                text.append(String.format("%n%s (median, then 10th to 90th percentile, then times the fastest)%n", current));
                heading = current;
            }

            double fastest = Double.MAX_VALUE;
            for (Timing other : timings) {
                if (other.experiment().equals(current) && other.size() == timing.size()) {
                    fastest = Math.min(fastest, other.median());
                }
            }
            text.append(String.format("  %,9d  %-29s %12s  (%s to %s)  %.1fx%n", timing.size(), timing.variant(),
                    time(timing.median()), time(timing.low()), time(timing.high()), timing.median() / fastest));
        }
        return text.toString();
    }

    static String time(double nanos) {
        if (nanos < 1_000) return String.format("%.0f ns", nanos);
        if (nanos < 1_000_000) return String.format("%.1f us", nanos / 1_000);
        return String.format("%.1f ms", nanos / 1_000_000);
    }

    private static String summarisePlans(List<AllocationExperiment.Outcome> outcomes) {
        StringBuilder text = new StringBuilder(String.format("%nOne plan (mean, standard deviation, then the difference from First come)%n"));
        planLine(text, outcomes, "Units sent", o -> o.metrics().unitsSent());
        planLine(text, outcomes, "Filled in full", o -> o.metrics().full());
        planLine(text, outcomes, "Got nothing", o -> o.metrics().none());
        planLine(text, outcomes, "Scarce: urgent filled", o -> o.metrics().urgentFilled());
        planLine(text, outcomes, "Scarce: by priority", o -> o.metrics().priorityFilled());
        planLine(text, outcomes, "Scarce: fairness", o -> o.metrics().fairness());
        planLine(text, outcomes, "Scarce: worst store", o -> o.metrics().worstStore());
        planLine(text, outcomes, "Average distance", o -> o.metrics().averageDistance());
        return text.toString();
    }

    private static void planLine(StringBuilder text, List<AllocationExperiment.Outcome> outcomes, String name,
                                 ToDoubleFunction<AllocationExperiment.Outcome> value) {
        Map<String, double[]> values = new LinkedHashMap<>();
        for (String strategy : outcomes.stream().map(AllocationExperiment.Outcome::strategy).distinct().toList()) {
            values.put(strategy, outcomes.stream().filter(o -> o.strategy().equals(strategy)).mapToDouble(value).toArray());
        }
        lines(text, name, values);
    }

    private static String summariseTrading(List<TradingExperiment.Outcome> outcomes) {
        StringBuilder text = new StringBuilder(String.format("%nWeeks of trading (mean, standard deviation, then the difference from First come)%n"));
        tradingLine(text, outcomes, "Customers served", TradingExperiment.Outcome::served);
        tradingLine(text, outcomes, "Worst store served", TradingExperiment.Outcome::worstStore);
        tradingLine(text, outcomes, "Requests on time", TradingExperiment.Outcome::onTime);
        tradingLine(text, outcomes, "Days to fill", TradingExperiment.Outcome::daysToFill);
        tradingLine(text, outcomes, "Open at the end", TradingExperiment.Outcome::openAtEnd);
        return text.toString();
    }

    private static void tradingLine(StringBuilder text, List<TradingExperiment.Outcome> outcomes, String name,
                                    ToDoubleFunction<TradingExperiment.Outcome> value) {
        Map<String, double[]> values = new LinkedHashMap<>();
        for (String strategy : outcomes.stream().map(TradingExperiment.Outcome::strategy).distinct().toList()) {
            values.put(strategy, outcomes.stream().filter(o -> o.strategy().equals(strategy)).mapToDouble(value).toArray());
        }
        lines(text, name, values);
    }

    // every strategy ran on the same networks, so each one is compared with the baseline network by network
    // that says more than the averages, because networks differ much more than strategies do
    static void lines(StringBuilder text, String name, Map<String, double[]> byStrategy) {
        double[] baseline = byStrategy.values().iterator().next();

        for (Map.Entry<String, double[]> entry : byStrategy.entrySet()) {
            double[] values = entry.getValue();
            text.append(String.format("  %-22s %-11s %,12.3f  %,10.3f", name, entry.getKey(),
                    Statistics.mean(values), Statistics.standardDeviation(values)));

            if (values != baseline) {
                double[] differences = new double[values.length];
                int higher = 0, lower = 0;
                for (int i = 0; i < values.length; i++) {
                    differences[i] = values[i] - baseline[i];
                    if (differences[i] > 0) higher++;
                    if (differences[i] < 0) lower++;
                }
                text.append(String.format("   %+,.4f, higher on %d and lower on %d", Statistics.mean(differences), higher, lower));
            }
            text.append(System.lineSeparator());
        }
    }

    // ==================== FILES ====================
    // always the same way of writing numbers, a comma in one would add a column

    static String timingsCsv(List<Timing> timings) {
        StringBuilder csv = new StringBuilder("experiment,variant,size,median_ns,p10_ns,p90_ns,rounds,operations\n");
        for (Timing t : timings) {
            csv.append(String.format(Locale.ROOT, "\"%s\",\"%s\",%d,%.2f,%.2f,%.2f,%d,%d\n", t.experiment(), t.variant(), t.size(),
                    t.median(), t.low(), t.high(), t.rounds(), t.operations()));
        }
        return csv.toString();
    }

    static String plansCsv(List<AllocationExperiment.Outcome> outcomes) {
        StringBuilder csv = new StringBuilder("seed,strategy,units_owed,units_sent,full,partial,none,contested,"
                + "urgent_filled,priority_filled,fairness,worst_store,average_distance\n");
        for (AllocationExperiment.Outcome o : outcomes) {
            csv.append(String.format(Locale.ROOT, "%d,%s,%d,%d,%d,%d,%d,%d,%.6f,%.6f,%.6f,%.6f,%.4f\n", o.seed(), o.strategy(),
                    o.metrics().unitsOwed(), o.metrics().unitsSent(), o.metrics().full(), o.metrics().partial(),
                    o.metrics().none(), o.metrics().contested(), o.metrics().urgentFilled(), o.metrics().priorityFilled(),
                    o.metrics().fairness(), o.metrics().worstStore(), o.metrics().averageDistance()));
        }
        return csv.toString();
    }

    static String tradingCsv(List<TradingExperiment.Outcome> outcomes) {
        StringBuilder csv = new StringBuilder("seed,strategy,wanted,sold,served,worst_store,on_time,days_to_fill,open_at_end\n");
        for (TradingExperiment.Outcome o : outcomes) {
            csv.append(String.format(Locale.ROOT, "%d,%s,%d,%d,%.6f,%.6f,%.6f,%.4f,%d\n", o.seed(), o.strategy(), o.wanted(), o.sold(),
                    o.served(), o.worstStore(), o.onTime(), o.daysToFill(), o.openAtEnd()));
        }
        return csv.toString();
    }
}
