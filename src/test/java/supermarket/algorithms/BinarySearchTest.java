package supermarket.algorithms;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BinarySearchTest {

    private final List<String> words = List.of("apple", "bagel", "bread", "butter", "milk", "oat");

    @Test
    void findsWhatIsThere() {
        for (int i = 0; i < words.size(); i++) {
            assertEquals(i, BinarySearch.firstAtLeast(words, words.get(i)));
            assertEquals(i, BinarySearch.indexOf(words, words.get(i)));
        }
    }

    @Test
    void givesWhereSomethingMissingWouldGo() {
        assertEquals(0, BinarySearch.firstAtLeast(words, "aardvark")); // before everything
        assertEquals(2, BinarySearch.firstAtLeast(words, "bc"));       // in the middle
        assertEquals(6, BinarySearch.firstAtLeast(words, "zebra"));    // after everything
        assertEquals(-1, BinarySearch.indexOf(words, "bc"));
        assertEquals(-1, BinarySearch.indexOf(words, "zebra"));
    }

    // what product search uses it for
    @Test
    void findsTheFirstWordWithAPrefix() {
        assertEquals("bagel", words.get(BinarySearch.firstAtLeast(words, "b")));
        assertEquals("bread", words.get(BinarySearch.firstAtLeast(words, "br")));
        assertEquals("milk", words.get(BinarySearch.firstAtLeast(words, "mil")));
    }

    @Test
    void emptyListAndOneItem() {
        assertEquals(0, BinarySearch.firstAtLeast(List.of(), "milk"));
        assertEquals(-1, BinarySearch.indexOf(List.of(), "milk"));
        assertEquals(0, BinarySearch.firstAtLeast(List.of("milk"), "milk"));
        assertEquals(1, BinarySearch.firstAtLeast(List.of("milk"), "oat"));
    }

    @Test
    void repeatsGiveTheFirstOne() {
        assertEquals(1, BinarySearch.firstAtLeast(List.of("a", "b", "b", "b", "c"), "b"));
    }

    // has to agree with just reading from the start, for every key and every size
    @Test
    void matchesCheckingEveryItem() {
        Random random = new Random(5);
        for (int size = 0; size <= 60; size++) {
            List<String> sorted = new ArrayList<>();
            for (int i = 0; i < size; i++) sorted.add(String.valueOf((char) ('a' + random.nextInt(12))));
            sorted.sort(null);

            for (char c = 'a' - 1; c <= 'a' + 13; c++) {
                String key = String.valueOf(c);
                int expected = 0;
                while (expected < size && sorted.get(expected).compareTo(key) < 0) expected++;
                assertEquals(expected, BinarySearch.firstAtLeast(sorted, key));
            }
        }
    }
}
