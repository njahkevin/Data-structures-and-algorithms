package supermarket.allocation;

import supermarket.algorithms.MergeSort;
import supermarket.model.ReplenishmentRequest;
import supermarket.service.RequestManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// splits scarce stock between everyone, the percentage filled goes up with the score
// twice the score means twice the percentage, up to 100%, and anything over 100% goes back to the rest
// asking in one request or several makes no difference, but asking for more than is needed does
public class FairShareAllocator extends Allocator {

    // so a request scoring 0 isnt left out completely
    private static final double MIN_WEIGHT = 1;

    @Override
    public String getName() { return "Fair share"; }

    @Override
    protected List<ReplenishmentRequest> order(List<ReplenishmentRequest> byPriority) {
        return byPriority;
    }

    // O(k) for k requests because they already come sorted by score
    @Override
    protected int[] share(List<ReplenishmentRequest> ordered, long supply, RequestManager manager) {
        int count = ordered.size();
        double[] weights = new double[count];
        for (int i = 0; i < count; i++) {
            weights[i] = Math.max(MIN_WEIGHT, manager.getScore(ordered.get(i).getRequestId()).total());
        }

        // weighted units owed from i onwards, added from the back
        double[] weightedFrom = new double[count + 1];
        for (int i = count - 1; i >= 0; i--) {
            weightedFrom[i] = weightedFrom[i + 1] + ordered.get(i).getOutstanding() * weights[i];
        }

        // highest scores hit 100% first, so fill them until the next one wouldnt
        int[] amounts = new int[count];
        long left = supply;
        int next = 0;
        while (next < count && left * weights[next] >= weightedFrom[next]) {
            amounts[next] = ordered.get(next).getOutstanding();
            left -= amounts[next];
            next++;
        }

        // the rest get their percentage, rounded down
        double perWeight = left / weightedFrom[next];
        List<Integer> roundedDown = new ArrayList<>();
        double[] fractions = new double[count];
        long unused = left;
        for (int i = next; i < count; i++) {
            double exact = ordered.get(i).getOutstanding() * weights[i] * perWeight;
            amounts[i] = (int) exact;
            fractions[i] = exact - amounts[i];
            unused -= amounts[i];
            roundedDown.add(i);
        }

        // units lost to rounding go to whoever lost the most, sort is stable so ties go to the higher score
        MergeSort.sort(roundedDown, Comparator.comparingDouble((Integer i) -> fractions[i]).reversed());
        for (int i : roundedDown) {
            if (unused == 0) break;
            if (amounts[i] < ordered.get(i).getOutstanding()) {
                amounts[i]++;
                unused--;
            }
        }
        return amounts;
    }

    @Override
    protected String explain(int place, int count, int owed, int sent) {
        if (count == 1) {
            return String.format("Only request for this product, took all there was (%.0f%%)", 100.0 * sent / owed);
        }
        if (sent == 0) {
            return String.format("Shared between %d requests, its share was under one unit", count);
        }
        return String.format("Shared between %d requests by score, got %.0f%% of what it was owed",
                count, 100.0 * sent / owed);
    }
}
