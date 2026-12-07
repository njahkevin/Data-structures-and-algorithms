package supermarket.service;

import supermarket.algorithms.MergeSort;
import supermarket.model.ReplenishmentRequest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

// max heap of open requests that remembers where each one is
// javas PriorityQueue has to look through everything to change or remove an item, O(n)
// keeping positions makes that O(log n), for the cost of one map entry per request
// n = requests in the heap
public class RequestHeap {

    private record Entry(ReplenishmentRequest request, PriorityScore score) {}

    // highest score, then earliest deadline, then oldest, then id so there are never ties
    private static final Comparator<Entry> MOST_IMPORTANT_FIRST =
            Comparator.comparingDouble((Entry e) -> e.score().total()).reversed()
                    .thenComparingInt(e -> e.request().getDeadlineDay())
                    .thenComparingInt(e -> e.request().getCreatedDay())
                    .thenComparing(e -> e.request().getRequestId());

    // parent of i is (i - 1) / 2, children are 2i + 1 and 2i + 2
    private final List<Entry> heap = new ArrayList<>();

    // request id -> index in the heap
    private final Map<String, Integer> positions = new HashMap<>();

    // O(log n)
    public void add(ReplenishmentRequest request, PriorityScore score) {
        if (contains(request.getRequestId())) {
            throw new IllegalArgumentException(request.getRequestId() + " is already in the heap");
        }
        heap.add(new Entry(request, score));
        positions.put(request.getRequestId(), heap.size() - 1);
        moveUp(heap.size() - 1);
    }

    // O(log n), the score can go either way
    public void update(String requestId, PriorityScore score) {
        int index = requirePosition(requestId);
        heap.set(index, new Entry(heap.get(index).request(), score));
        moveUp(index);
        moveDown(positions.get(requestId));
    }

    // O(log n), false if it wasnt there
    public boolean remove(String requestId) {
        Integer index = positions.get(requestId);
        if (index == null) return false;

        // fill the gap with the last entry, then put that one in the right place
        int last = heap.size() - 1;
        swap(index, last);
        heap.remove(last);
        positions.remove(requestId);

        if (index < last) {
            String moved = heap.get(index).request().getRequestId();
            moveUp(index);
            moveDown(positions.get(moved));
        }
        return true;
    }

    // O(1), null if empty
    public ReplenishmentRequest peek() {
        return heap.isEmpty() ? null : heap.get(0).request();
    }

    // O(log n), null if empty
    public ReplenishmentRequest poll() {
        ReplenishmentRequest first = peek();
        if (first != null) remove(first.getRequestId());
        return first;
    }

    // O(n), for when every score changes at once
    // adding them back one at a time would be O(n log n)
    public void rescoreAll(Function<ReplenishmentRequest, PriorityScore> scorer) {
        for (int i = 0; i < heap.size(); i++) {
            ReplenishmentRequest request = heap.get(i).request();
            heap.set(i, new Entry(request, scorer.apply(request)));
        }
        for (int i = heap.size() / 2 - 1; i >= 0; i--) {
            moveDown(i);
        }
    }

    // O(n log n), sorts a copy so the heap isnt changed
    public List<ReplenishmentRequest> inOrder() {
        List<Entry> sorted = new ArrayList<>(heap);
        MergeSort.sort(sorted, MOST_IMPORTANT_FIRST);

        List<ReplenishmentRequest> result = new ArrayList<>();
        for (Entry entry : sorted) {
            result.add(entry.request());
        }
        return result;
    }

    // O(1)
    public PriorityScore getScore(String requestId) {
        return heap.get(requirePosition(requestId)).score();
    }

    public boolean contains(String requestId) { return positions.containsKey(requestId); }
    public int size() { return heap.size(); }
    public boolean isEmpty() { return heap.isEmpty(); }

    private void moveUp(int index) {
        while (index > 0) {
            int parent = (index - 1) / 2;
            if (!before(index, parent)) return;
            swap(index, parent);
            index = parent;
        }
    }

    private void moveDown(int index) {
        while (true) {
            int left = 2 * index + 1;
            int right = left + 1;
            int best = index;

            if (left < heap.size() && before(left, best)) best = left;
            if (right < heap.size() && before(right, best)) best = right;
            if (best == index) return;

            swap(index, best);
            index = best;
        }
    }

    private boolean before(int a, int b) {
        return MOST_IMPORTANT_FIRST.compare(heap.get(a), heap.get(b)) < 0;
    }

    private void swap(int a, int b) {
        Entry first = heap.get(a);
        Entry second = heap.get(b);
        heap.set(a, second);
        heap.set(b, first);
        positions.put(second.request().getRequestId(), a);
        positions.put(first.request().getRequestId(), b);
    }

    private int requirePosition(String requestId) {
        Integer index = positions.get(requestId);
        if (index == null) {
            throw new IllegalArgumentException(requestId + " is not in the heap");
        }
        return index;
    }
}
