package supermarket.benchmark;

import java.util.ArrayList;
import java.util.List;

// times different ways of doing the same thing
// every way has to give the same answer before any of them are timed
public class Stopwatch {

    // one way of doing it, run returns its answer so java cant skip the work
    public interface Work {
        long run();

        // puts things back how they were, not timed
        default void prepare() {}
    }

    // repeatable work changes nothing, so it can be run many times to fill a round
    public record Variant(String name, boolean repeatable, Work work) {}

    // quick rounds are too short to time well, so repeatable work is repeated for at least this long
    private static final long MIN_ROUND_NANOS = 2_000_000;
    private static final int MAX_REPEATS = 1 << 20;

    private final long warmUpNanos;
    private final int rounds;
    private long answers = 0; // used, so java cant tell the answers arent needed

    public Stopwatch(int warmUpMillis, int rounds) {
        if (warmUpMillis < 0 || rounds < 1) {
            throw new IllegalArgumentException("Needs at least one round");
        }
        this.warmUpNanos = warmUpMillis * 1_000_000L;
        this.rounds = rounds;
    }

    // operations is how many each run does, so times can be given for one
    public List<Timing> compare(String experiment, int size, int operations, List<Variant> variants) {
        checkAnswersMatch(experiment, size, variants);

        // java speeds code up as it runs, so the first part isnt counted
        int[] repeats = new int[variants.size()];
        for (int v = 0; v < variants.size(); v++) {
            repeats[v] = repeatsFor(variants.get(v));
            long start = System.nanoTime();
            while (System.nanoTime() - start < warmUpNanos) {
                time(variants.get(v), repeats[v]);
            }
        }

        // take turns, and a different one starts each round, so a slow moment doesnt only hit one of them
        double[][] times = new double[variants.size()][rounds];
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < variants.size(); i++) {
                int v = (round + i) % variants.size();
                times[v][round] = (double) time(variants.get(v), repeats[v]) / repeats[v] / operations;
            }
        }

        List<Timing> results = new ArrayList<>();
        for (int v = 0; v < variants.size(); v++) {
            results.add(new Timing(experiment, variants.get(v).name(), size,
                    Statistics.percentile(times[v], 0.5), Statistics.percentile(times[v], 0.1),
                    Statistics.percentile(times[v], 0.9), rounds, operations));
        }
        return results;
    }

    private void checkAnswersMatch(String experiment, int size, List<Variant> variants) {
        long expected = 0;
        for (int v = 0; v < variants.size(); v++) {
            variants.get(v).work().prepare();
            long answer = variants.get(v).work().run();
            if (v == 0) {
                expected = answer;
            } else if (answer != expected) {
                throw new IllegalStateException(String.format("%s at size %d: %s and %s gave different answers",
                        experiment, size, variants.get(0).name(), variants.get(v).name()));
            }
        }
    }

    private int repeatsFor(Variant variant) {
        int repeats = 1;
        if (variant.repeatable()) {
            while (repeats < MAX_REPEATS && time(variant, repeats) < MIN_ROUND_NANOS) {
                repeats *= 2;
            }
        }
        return repeats;
    }

    private long time(Variant variant, int repeats) {
        variant.work().prepare();
        long start = System.nanoTime();
        for (int i = 0; i < repeats; i++) {
            answers += variant.work().run();
        }
        return System.nanoTime() - start;
    }

    public long getAnswers() { return answers; }
}
