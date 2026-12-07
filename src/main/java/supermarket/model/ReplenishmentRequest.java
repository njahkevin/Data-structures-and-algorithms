package supermarket.model;

// a store asking for more of a product
// rule: quantityFulfilled can never go above quantityRequested
// days are simulation days (day 0, 1, 2 ...) so runs are reproducible
public class ReplenishmentRequest {

    private final String requestId;
    private final String storeId;
    private final String productId;
    private final int quantityRequested;
    private final int createdDay;
    private final int deadlineDay;
    private int quantityFulfilled;
    private boolean urgent;
    private RequestStatus status;

    public ReplenishmentRequest(String requestId, String storeId, String productId,
                                int quantityRequested, int createdDay, int deadlineDay, boolean urgent) {
        if (quantityRequested <= 0) {
            throw new IllegalArgumentException("Requested quantity must be positive");
        }
        if (createdDay < 0) {
            throw new IllegalArgumentException("Created day cannot be negative");
        }
        if (deadlineDay < createdDay) {
            throw new IllegalArgumentException("Deadline cannot be before the request was made");
        }
        this.requestId = requestId;
        this.storeId = storeId;
        this.productId = productId;
        this.quantityRequested = quantityRequested;
        this.createdDay = createdDay;
        this.deadlineDay = deadlineDay;
        this.urgent = urgent;
        this.quantityFulfilled = 0;
        this.status = RequestStatus.PENDING;
    }

    // Getters
    public String getRequestId() { return requestId; }
    public String getStoreId() { return storeId; }
    public String getProductId() { return productId; }
    public int getQuantityRequested() { return quantityRequested; }
    public int getQuantityFulfilled() { return quantityFulfilled; }
    public int getCreatedDay() { return createdDay; }
    public int getDeadlineDay() { return deadlineDay; }
    public boolean isUrgent() { return urgent; }
    public RequestStatus getStatus() { return status; }

    // how much is still owed
    public int getOutstanding() {
        return quantityRequested - quantityFulfilled;
    }

    // still waiting for stock
    public boolean isOpen() {
        return status == RequestStatus.PENDING || status == RequestStatus.PARTIALLY_FULFILLED;
    }

    // record stock sent to the store
    public void recordFulfilment(int amount) {
        if (!isOpen()) {
            throw new IllegalStateException("Request " + requestId + " is " + status + " and cannot be fulfilled");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Fulfilled amount must be positive");
        }
        if (amount > getOutstanding()) {
            throw new IllegalArgumentException("Cannot send " + amount + " to " + requestId
                    + ", only " + getOutstanding() + " is outstanding");
        }
        quantityFulfilled += amount;
        status = (getOutstanding() == 0) ? RequestStatus.FULFILLED : RequestStatus.PARTIALLY_FULFILLED;
    }

    // stock already sent stays sent, only the outstanding part is dropped
    public void cancel() {
        if (!isOpen()) {
            throw new IllegalStateException("Request " + requestId + " is already " + status);
        }
        status = RequestStatus.CANCELLED;
    }

    // a request can be escalated (or calmed down) while open
    public void setUrgent(boolean urgent) {
        if (!isOpen()) {
            throw new IllegalStateException("Request " + requestId + " is closed");
        }
        this.urgent = urgent;
    }

    @Override
    public String toString() {
        return String.format("Request[ID=%s, Store=%s, Product=%s, Sent=%d/%d, Day=%d, Deadline=%d, Urgent=%b, Status=%s]",
                requestId, storeId, productId, quantityFulfilled, quantityRequested,
                createdDay, deadlineDay, urgent, status);
    }
}
