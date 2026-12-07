package supermarket.algorithms;

import java.util.List;

// binary search, written out instead of using a TreeMap or javas own search
// the list has to be sorted, then each step halves what is left to look through
// O(log n)
public final class BinarySearch {

    private BinarySearch() {}

    // the first position holding something not smaller than key
    // that is where key is if its there, and where it would go if it isnt
    // size() if everything is smaller
    public static int firstAtLeast(List<String> sorted, String key) {
        int low = 0;
        int high = sorted.size(); // the answer is always somewhere from low to high

        while (low < high) {
            int middle = (low + high) >>> 1; // >>> so a huge list cant overflow into a negative
            if (sorted.get(middle).compareTo(key) < 0) {
                low = middle + 1; // middle and everything before it is too small
            } else {
                high = middle;    // middle could be the answer, so keep it
            }
        }
        return low;
    }

    // where key is, or -1 if it isnt there
    public static int indexOf(List<String> sorted, String key) {
        int position = firstAtLeast(sorted, key);
        return position < sorted.size() && sorted.get(position).equals(key) ? position : -1;
    }
}
