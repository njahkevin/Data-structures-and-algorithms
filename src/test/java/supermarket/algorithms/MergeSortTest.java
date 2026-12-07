package supermarket.algorithms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class MergeSortTest {

    private List<Integer> sorted(Integer... values) {
        List<Integer> list = new ArrayList<>(List.of(values));
        MergeSort.sort(list, Comparator.naturalOrder());
        return list;
    }

    @Test
    void sortsSmallestFirst() {
        assertEquals(List.of(1, 2, 3, 4, 5), sorted(4, 1, 5, 2, 3));
    }

    @Test
    void awkwardInputs() {
        assertEquals(List.of(), sorted());
        assertEquals(List.of(7), sorted(7));
        assertEquals(List.of(1, 2), sorted(2, 1));
        assertEquals(List.of(1, 2, 3), sorted(1, 2, 3));     // already sorted
        assertEquals(List.of(1, 2, 3), sorted(3, 2, 1));     // backwards
        assertEquals(List.of(5, 5, 5), sorted(5, 5, 5));     // all the same
        assertEquals(List.of(1, 1, 2, 2), sorted(2, 1, 2, 1)); // repeats
    }

    @Test
    void anyOrderCanBeUsed() {
        List<Integer> list = new ArrayList<>(List.of(3, 1, 2));
        MergeSort.sort(list, Comparator.reverseOrder());
        assertEquals(List.of(3, 2, 1), list);
    }

    // equal things keep their order, the fair share rounding relies on it
    @Test
    void isStable() {
        List<String> words = new ArrayList<>(List.of("bb", "a2", "cc", "a1", "dd", "a3"));
        MergeSort.sort(words, Comparator.comparingInt(String::length).thenComparing(w -> w.charAt(0)));
        assertEquals(List.of("a2", "a1", "a3", "bb", "cc", "dd"), words);
    }

    // javas own sort is stable too, so the two must agree exactly, ties included
    @Test
    void matchesJavasOwnSort() {
        Random random = new Random(3);
        for (int size = 0; size <= 300; size += 7) {
            List<int[]> items = new ArrayList<>();
            for (int i = 0; i < size; i++) items.add(new int[]{random.nextInt(10), i}); // few values, lots of ties
            Comparator<int[]> byFirst = Comparator.comparingInt(item -> item[0]);

            List<int[]> mine = new ArrayList<>(items);
            List<int[]> javas = new ArrayList<>(items);
            MergeSort.sort(mine, byFirst);
            javas.sort(byFirst);
            for (int i = 0; i < size; i++) assertSame(javas.get(i), mine.get(i));
        }
    }

    @Test
    void sortsNumbers() {
        Random random = new Random(4);
        for (int size = 0; size <= 200; size += 9) {
            double[] values = new double[size];
            for (int i = 0; i < size; i++) values[i] = random.nextInt(20) - 10.5;
            double[] expected = values.clone();
            Arrays.sort(expected);
            MergeSort.sort(values);
            assertArrayEquals(expected, values);
        }
    }

    // stays fast on big input, a wrong split would make this take far longer or never finish
    @Test
    void handlesALotOfItems() {
        List<Integer> list = new ArrayList<>();
        for (int i = 200_000; i > 0; i--) list.add(i);
        MergeSort.sort(list, Comparator.naturalOrder());
        assertEquals(1, list.get(0));
        assertEquals(200_000, list.get(199_999));
    }
}
