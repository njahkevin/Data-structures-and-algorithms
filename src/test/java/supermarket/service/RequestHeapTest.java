package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.model.ReplenishmentRequest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RequestHeapTest {

    private RequestHeap heap;

    @BeforeEach
    void setUp() {
        heap = new RequestHeap();
    }

    private ReplenishmentRequest request(String id, int created, int deadline) {
        return new ReplenishmentRequest(id, "S1", "P1", 10, created, deadline, false);
    }

    private PriorityScore score(double total) {
        return new PriorityScore(total, 0, 0, 0, 0, 0);
    }

    private void add(String id, double total) {
        heap.add(request(id, 0, 5), score(total));
    }

    private List<String> pollAll(RequestHeap from) {
        List<String> ids = new ArrayList<>();
        while (!from.isEmpty()) ids.add(from.poll().getRequestId());
        return ids;
    }

    @Test
    void highestScoreComesOutFirst() {
        add("A", 10);
        add("B", 50);
        add("C", 30);
        assertEquals("B", heap.peek().getRequestId());
        assertEquals(List.of("B", "C", "A"), pollAll(heap));
    }

    @Test
    void emptyHeapGivesNull() {
        assertNull(heap.peek());
        assertNull(heap.poll());
        assertTrue(heap.inOrder().isEmpty());
    }

    @Test
    void scoresCanGoUpOrDown() {
        add("A", 10);
        add("B", 50);
        add("C", 30);
        heap.update("A", score(99));
        assertEquals("A", heap.peek().getRequestId());

        heap.update("A", score(1));
        assertEquals(List.of("B", "C", "A"), pollAll(heap));
    }

    @Test
    void removesFromAnywhere() {
        for (int i = 0; i < 7; i++) add("R" + i, i);
        assertTrue(heap.remove("R6")); // top
        assertTrue(heap.remove("R0"));
        assertTrue(heap.remove("R3"));
        assertFalse(heap.remove("R3"));
        assertFalse(heap.contains("R3"));
        assertEquals(List.of("R5", "R4", "R2", "R1"), pollAll(heap));
    }

    @Test
    void canRemoveTheOnlyOne() {
        add("A", 1);
        assertTrue(heap.remove("A"));
        assertEquals(0, heap.size());
    }

    @Test
    void tiesGoToDeadlineThenAgeThenId() {
        heap.add(request("D", 3, 9), score(5));
        heap.add(request("C", 2, 9), score(5));
        heap.add(request("B", 3, 9), score(5));
        heap.add(request("A", 3, 4), score(5));
        assertEquals(List.of("A", "C", "B", "D"), pollAll(heap));
    }

    @Test
    void inOrderLeavesTheHeapAlone() {
        add("A", 10);
        add("B", 50);
        assertEquals("B", heap.inOrder().get(0).getRequestId());
        assertEquals(2, heap.size());
        assertEquals("B", heap.peek().getRequestId());
    }

    @Test
    void rescoringEverythingReordersIt() {
        for (int i = 0; i < 20; i++) add(String.format(Locale.ROOT, "R%02d", i), i);
        // flip the order
        heap.rescoreAll(r -> score(-Integer.parseInt(r.getRequestId().substring(1))));

        List<String> ids = pollAll(heap);
        assertEquals("R00", ids.get(0));
        assertEquals("R19", ids.get(19));
        List<String> sorted = new ArrayList<>(ids);
        sorted.sort(null);
        assertEquals(sorted, ids);
    }

    // every size, so an off by one at the last parent shows up
    @Test
    void rescoringMatchesSortingAtEverySize() {
        Random random = new Random(8);
        for (int size = 0; size <= 40; size++) {
            heap = new RequestHeap();
            Map<String, Double> scores = new HashMap<>();
            for (int i = 0; i < size; i++) {
                String id = String.format(Locale.ROOT, "R%02d", i);
                add(id, i);
                scores.put(id, (double) random.nextInt(50) - i * 2);
            }
            heap.rescoreAll(r -> score(scores.get(r.getRequestId())));
            assertEquals(sortedIds(scores), pollAll(heap));
        }
    }

    @Test
    void rejectsDuplicatesAndUnknownIds() {
        add("A", 1);
        assertThrows(IllegalArgumentException.class, () -> add("A", 2));
        assertThrows(IllegalArgumentException.class, () -> heap.update("Z", score(1)));
        assertThrows(IllegalArgumentException.class, () -> heap.getScore("Z"));
        assertEquals(1, heap.size());
    }

    // whatever happens to it, the heap has to agree with just sorting everything
    @Test
    void matchesSortingAfterManyChanges() {
        Map<String, Double> expected = new HashMap<>();
        Random random = new Random(11);
        int nextId = 0;

        for (int i = 0; i < 5000; i++) {
            List<String> ids = new ArrayList<>(expected.keySet());
            ids.sort(null);
            int choice = random.nextInt(10);
            double total = random.nextInt(30); // small range so there are ties

            if (ids.isEmpty() || (choice < 4 && ids.size() < 60)) {
                String id = String.format(Locale.ROOT, "R%05d", nextId++);
                add(id, total);
                expected.put(id, total);
            } else {
                String id = ids.get(random.nextInt(ids.size()));
                if (choice < 7) {
                    heap.update(id, score(total));
                    expected.put(id, total);
                } else if (choice < 9) {
                    assertTrue(heap.remove(id));
                    expected.remove(id);
                } else {
                    expected.remove(heap.poll().getRequestId());
                }
            }

            List<String> sorted = sortedIds(expected);
            assertEquals(sorted.size(), heap.size());
            if (!sorted.isEmpty()) {
                assertEquals(sorted.get(0), heap.peek().getRequestId());
            }
            for (String id : sorted) {
                assertEquals(expected.get(id), heap.getScore(id).total(), 1e-9);
            }
        }
        assertEquals(sortedIds(expected), pollAll(heap));
    }

    private List<String> sortedIds(Map<String, Double> scores) {
        List<String> ids = new ArrayList<>(scores.keySet());
        ids.sort((a, b) -> {
            int byScore = Double.compare(scores.get(b), scores.get(a));
            return byScore != 0 ? byScore : a.compareTo(b);
        });
        return ids;
    }
}
