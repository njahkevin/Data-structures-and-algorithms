package supermarket.ui;

import supermarket.model.Location;
import supermarket.model.Product;

// an id shown as a name in a dropdown
record Option(String id, String label) {

    static Option of(Location location) {
        return new Option(location.getId(), location.getId() + "  " + location.getName());
    }

    static Option of(Product product) {
        return new Option(product.getProductId(), product.getProductId() + "  " + product.getName()
                + (product.isAvailable() ? "" : " (unavailable)"));
    }

    @Override
    public String toString() { return label; }
}
