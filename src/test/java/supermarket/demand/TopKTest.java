package supermarket.demand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TopKTest {

    @Test
    void firstFewInOrder() {
        assertEquals(List.of(1, 2, 3), TopK.first(List.of(5, 3, 1, 4, 2), 3, Comparator.naturalOrder()));
        assertEquals(List.of(5, 4), TopK.first(List.of(5, 3, 1, 4, 2), 2, Comparator.reverseOrder()));
    }

    @Test
    void awkwardSizes() {
        assertTrue(TopK.first(List.of(1, 2), 0, Comparator.<Integer>naturalOrder()).isEmpty());
        assertTrue(TopK.first(List.of(1, 2), -1, Comparator.<Integer>naturalOrder()).isEmpty());
        assertTrue(TopK.first(new ArrayList<Integer>(), 3, Comparator.naturalOrder()).isEmpty());
        assertEquals(List.of(1, 2), TopK.first(List.of(2, 1), 5, Comparator.naturalOrder()));
    }

    @Test
    void matchesSorting() {
        Random random = new Random(2);
        for (int size = 0; size < 60; size++) {
            List<Integer> items = new ArrayList<>();
            for (int i = 0; i < size; i++) items.add(random.nextInt(40));
            List<Integer> sorted = new ArrayList<>(items);
            sorted.sort(null);
            for (int k = 0; k <= size; k += 3) {
                assertEquals(sorted.subList(0, k), TopK.first(items, k, Comparator.naturalOrder()));
            }
        }
    }
}
