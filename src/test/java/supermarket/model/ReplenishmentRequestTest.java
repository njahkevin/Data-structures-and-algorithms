package supermarket.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReplenishmentRequestTest {

    private ReplenishmentRequest newRequest(int quantity) {
        return new ReplenishmentRequest("R1", "S1", "P1", quantity, 2, 5, false);
    }

    @Test
    void startsPendingWithEverythingOutstanding() {
        ReplenishmentRequest request = newRequest(10);
        assertEquals(RequestStatus.PENDING, request.getStatus());
        assertEquals(10, request.getOutstanding());
        assertTrue(request.isOpen());
    }

    @Test
    void partialThenFullFulfilment() {
        ReplenishmentRequest request = newRequest(10);
        request.recordFulfilment(4);
        assertEquals(RequestStatus.PARTIALLY_FULFILLED, request.getStatus());
        assertEquals(6, request.getOutstanding());

        request.recordFulfilment(6);
        assertEquals(RequestStatus.FULFILLED, request.getStatus());
        assertEquals(0, request.getOutstanding());
        assertFalse(request.isOpen());
    }

    @Test
    void fulfilmentNeverExceedsRequest() {
        ReplenishmentRequest request = newRequest(10);
        request.recordFulfilment(7);
        assertThrows(IllegalArgumentException.class, () -> request.recordFulfilment(4));
        // the failed attempt must not change anything
        assertEquals(7, request.getQuantityFulfilled());
    }

    @Test
    void cannotFulfilClosedRequests() {
        ReplenishmentRequest done = newRequest(3);
        done.recordFulfilment(3);
        assertThrows(IllegalStateException.class, () -> done.recordFulfilment(1));

        ReplenishmentRequest cancelled = newRequest(3);
        cancelled.cancel();
        assertThrows(IllegalStateException.class, () -> cancelled.recordFulfilment(1));
    }

    @Test
    void cancelKeepsWhatWasAlreadySent() {
        ReplenishmentRequest request = newRequest(10);
        request.recordFulfilment(4);
        request.cancel();
        assertEquals(RequestStatus.CANCELLED, request.getStatus());
        assertEquals(4, request.getQuantityFulfilled());
    }

    @Test
    void cannotCancelTwice() {
        ReplenishmentRequest request = newRequest(10);
        request.cancel();
        assertThrows(IllegalStateException.class, request::cancel);
    }

    @Test
    void invalidRequestsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> newRequest(0));
        // deadline before the day it was made
        assertThrows(IllegalArgumentException.class,
                () -> new ReplenishmentRequest("R1", "S1", "P1", 5, 5, 4, false));
    }

    @Test
    void urgencyCanOnlyChangeWhileOpen() {
        ReplenishmentRequest request = newRequest(5);
        request.setUrgent(true);
        assertTrue(request.isUrgent());

        request.recordFulfilment(5);
        assertThrows(IllegalStateException.class, () -> request.setUrgent(false));
    }
}
