package supermarket.data;

// a short burst of extra sales of one product at one store, both days included
public record Spike(String storeId, String productId, int startDay, int endDay) {

    public Spike {
        if (startDay < 0 || endDay < startDay) {
            throw new IllegalArgumentException("A spike has to end on or after the day it starts");
        }
    }
}
