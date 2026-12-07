package supermarket.allocation;

import supermarket.model.Allocation;

import java.util.List;

// what a plan does for one request
// supply is what the centres held of the product, demand is what every open request was owed
// urgent, score and owed are copied so a plan can still be read after things change
public record RequestOutcome(String requestId, String storeId, String productId, int rank, double score,
                             boolean urgent, int owed, int sent, long supply, long demand,
                             String reason, List<Allocation> transfers) {

    public RequestOutcome {
        transfers = List.copyOf(transfers);
    }

    // some stock but not enough for everyone, the only time strategies can disagree
    public boolean isContested() {
        return supply > 0 && supply < demand;
    }

    public boolean isFull() {
        return sent == owed;
    }

    public boolean isPartial() {
        return sent > 0 && sent < owed;
    }
}
