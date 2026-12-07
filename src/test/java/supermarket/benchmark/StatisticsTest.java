package supermarket.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsTest {

    private final double[] values = {4, 1, 3, 2, 5};

    @Test
    void meanAndSpread() {
        assertEquals(3.0, Statistics.mean(values), 1e-9);
        assertEquals(Math.sqrt(2.5), Statistics.standardDeviation(values), 1e-9);
    }

    @Test
    void percentiles() {
        assertEquals(1.0, Statistics.percentile(values, 0), 1e-9);
        assertEquals(3.0, Statistics.percentile(values, 0.5), 1e-9);
        assertEquals(5.0, Statistics.percentile(values, 1), 1e-9);
        assertEquals(1.4, Statistics.percentile(values, 0.1), 1e-9);
        assertEquals(2.5, Statistics.percentile(new double[]{2, 3}, 0.5), 1e-9);
    }

    @Test
    void percentileLeavesTheValuesAlone() {
        Statistics.percentile(values, 0.5);
        assertEquals(4.0, values[0], 1e-9);
    }

    @Test
    void awkwardInputs() {
        assertEquals(0.0, Statistics.mean(new double[0]), 1e-9);
        assertEquals(0.0, Statistics.standardDeviation(new double[]{7}), 1e-9);
        assertEquals(7.0, Statistics.percentile(new double[]{7}, 0.9), 1e-9);
        assertThrows(IllegalArgumentException.class, () -> Statistics.percentile(new double[0], 0.5));
        assertThrows(IllegalArgumentException.class, () -> Statistics.percentile(values, 1.1));
        assertThrows(IllegalArgumentException.class, () -> Statistics.percentile(values, -0.1));
    }
}
