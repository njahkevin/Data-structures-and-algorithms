package supermarket.service;

// told about changes after the networks own lookups are up to date
public interface NetworkListener {

    void stockChanged(String locationId, String productId);

    void dayChanged(int day);
}
