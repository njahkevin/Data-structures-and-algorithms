package supermarket.demand;

// a run of days that sold far more than usual, both days included
public record Increase(String storeId, String productId, int startDay, int endDay, long sold, double usual) {

    public double times() {
        return sold / usual;
    }
}
