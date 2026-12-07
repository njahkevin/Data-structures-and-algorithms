package supermarket.model;

// where a replenishment request is in its life
public enum RequestStatus {
    PENDING,              // nothing sent yet
    PARTIALLY_FULFILLED,  // some sent, some still owed
    FULFILLED,            // everything sent
    CANCELLED             // stopped, whatever is still owed is dropped
}
