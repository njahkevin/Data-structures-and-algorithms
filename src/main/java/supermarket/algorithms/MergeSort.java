package supermarket.algorithms;

import java.util.Comparator;
import java.util.List;
import java.util.ListIterator;

// merge sort, written out instead of using javas own sort
// split in half, sort each half, then merge the two sorted halves
// O(n log n) every time, even when the input is already sorted or reversed
// stable, so things that compare equal keep their order, some of the program relies on that
public final class MergeSort {

    private MergeSort() {}

    // sorts the list in place
    // O(n) extra memory for the spare array the halves are merged through
    public static <T> void sort(List<T> list, Comparator<? super T> order) {
        if (list.size() < 2) return;

        Object[] items = list.toArray();
        sort(items, new Object[items.length], 0, items.length, order);

        // put them back in their new order
        ListIterator<T> back = list.listIterator();
        for (Object item : items) {
            back.next();
            back.set(cast(item));
        }
    }

    // from is included, to isnt
    private static <T> void sort(Object[] items, Object[] spare, int from, int to, Comparator<? super T> order) {
        if (to - from < 2) return; // nothing or one item is already sorted

        int middle = (from + to) >>> 1; // >>> so a huge array cant overflow into a negative
        sort(items, spare, from, middle, order);
        sort(items, spare, middle, to, order);

        // already in order, which saves the merge on sorted input
        if (order.compare(cast(items[middle - 1]), cast(items[middle])) <= 0) return;
        merge(items, spare, from, middle, to, order);
    }

    private static <T> void merge(Object[] items, Object[] spare, int from, int middle, int to, Comparator<? super T> order) {
        System.arraycopy(items, from, spare, from, to - from);

        int left = from;
        int right = middle;
        for (int i = from; i < to; i++) {
            // <= takes from the left on a tie, which is what keeps it stable
            if (right == to || (left < middle && order.compare(cast(spare[left]), cast(spare[right])) <= 0)) {
                items[i] = spare[left++];
            } else {
                items[i] = spare[right++];
            }
        }
    }

    // the same for plain numbers, smallest first
    public static void sort(double[] values) {
        if (values.length < 2) return;
        sort(values, new double[values.length], 0, values.length);
    }

    private static void sort(double[] values, double[] spare, int from, int to) {
        if (to - from < 2) return;

        int middle = (from + to) >>> 1;
        sort(values, spare, from, middle);
        sort(values, spare, middle, to);
        if (values[middle - 1] <= values[middle]) return;

        System.arraycopy(values, from, spare, from, to - from);
        int left = from;
        int right = middle;
        for (int i = from; i < to; i++) {
            if (right == to || (left < middle && spare[left] <= spare[right])) {
                values[i] = spare[left++];
            } else {
                values[i] = spare[right++];
            }
        }
    }

    // safe, everything in the array came out of the list being sorted
    @SuppressWarnings("unchecked")
    private static <T> T cast(Object item) {
        return (T) item;
    }
}
