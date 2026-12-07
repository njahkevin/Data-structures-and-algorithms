package supermarket.demand;

import supermarket.algorithms.MergeSort;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

// the first few of a big list without sorting all of it
public class TopK {

    private TopK() {}

    // O(n log k) time and O(k) memory, sorting everything would be O(n log n)
    // the same answer as sorting by order and taking the first k, as long as order has no ties
    public static <T> List<T> first(Collection<T> items, int k, Comparator<? super T> order) {
        if (k <= 0) return new ArrayList<>();

        // the worst one kept is on top, so its the one to beat
        PriorityQueue<T> kept = new PriorityQueue<>(order.reversed());
        for (T item : items) {
            if (kept.size() < k) {
                kept.add(item);
            } else if (order.compare(item, kept.peek()) < 0) {
                kept.poll();
                kept.add(item);
            }
        }

        List<T> result = new ArrayList<>(kept);
        MergeSort.sort(result, order);
        return result;
    }
}
