package supermarket.benchmark;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StopwatchTest {

    private final List<String> calls = new ArrayList<>();

    private Stopwatch.Variant recorded(String name, boolean repeatable) {
        return new Stopwatch.Variant(name, repeatable, new Stopwatch.Work() {
            @Override
            public void prepare() { calls.add("prepare " + name); }

            @Override
            public long run() {
                calls.add(name);
                return 7;
            }
        });
    }

    // a wrong answer that happens to be fast must never be reported
    @Test
    void differentAnswersAreRefused() {
        Stopwatch stopwatch = new Stopwatch(0, 3);
        assertThrows(IllegalStateException.class, () -> stopwatch.compare("Test", 1, 1, List.of(
                new Stopwatch.Variant("Right", false, () -> 1),
                new Stopwatch.Variant("Wrong", false, () -> 2))));
        assertEquals(0L, stopwatch.getAnswers()); // nothing was timed
    }

    // prepared before every run, and a different one starts each round
    @Test
    void variantsTakeTurns() {
        new Stopwatch(0, 2).compare("Test", 1, 1, List.of(recorded("A", false), recorded("B", false)));
        assertEquals(List.of(
                "prepare A", "A", "prepare B", "B",  // checking the answers
                "prepare A", "A", "prepare B", "B",  // round 1
                "prepare B", "B", "prepare A", "A"), // round 2
                calls);
    }

    @Test
    void workThatChangesThingsRunsOnceARound() {
        Stopwatch stopwatch = new Stopwatch(0, 5);
        stopwatch.compare("Test", 1, 1, List.of(recorded("A", false)));
        assertEquals(35L, stopwatch.getAnswers()); // 7 for each timed round
        assertEquals(6, calls.stream().filter(c -> c.equals("A")).toList().size());
    }

    @Test
    void quickReadingWorkIsRepeated() {
        new Stopwatch(0, 1).compare("Test", 1, 1, List.of(new Stopwatch.Variant("A", true, () -> {
            calls.add("A");
            return 1;
        })));
        assertTrue(calls.size() > 100);
    }

    @Test
    void timesAreForOneOperation() {
        // at least 5 ms for 10 operations
        Stopwatch.Work slow = () -> {
            long end = System.nanoTime() + 5_000_000;
            while (System.nanoTime() < end) Thread.onSpinWait();
            return 1;
        };
        Timing timing = new Stopwatch(0, 3).compare("Test", 50, 10, List.of(new Stopwatch.Variant("A", false, slow))).get(0);
        assertTrue(timing.low() >= 500_000);
        assertTrue(timing.median() < 5_000_000);
        assertTrue(timing.low() <= timing.median() && timing.median() <= timing.high());
        assertEquals(50, timing.size());
        assertEquals(3, timing.rounds());
        assertEquals(10, timing.operations());
    }

    @Test
    void needsARound() {
        assertThrows(IllegalArgumentException.class, () -> new Stopwatch(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Stopwatch(-1, 1));
    }
}
