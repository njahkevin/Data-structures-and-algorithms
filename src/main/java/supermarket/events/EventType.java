package supermarket.events;

public enum EventType {
    DAY("Day finished"),
    DELIVERY("Delivery"),
    STOCK_LOSS("Stock loss"),
    UNAVAILABLE("Unavailable"),
    AVAILABLE("Available again"),
    REQUEST("New request"),
    URGENCY("Urgency changed"),
    CANCELLED("Cancelled"),
    SPIKE("Demand spike"),
    SENT("Stock sent");

    private final String label;

    EventType(String label) {
        this.label = label;
    }

    public String getLabel() { return label; }
}
