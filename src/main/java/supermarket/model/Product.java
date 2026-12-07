package supermarket.model;

// a product sold across the network
public class Product {

    private final String productId;
    private final String name;
    private final String category;
    private boolean available; // false when its been withdrawn, so centres cant send it

    public Product(String productId, String name, String category) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Product id is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("Product category is required");
        }
        this.productId = productId;
        this.name = name;
        this.category = category;
        this.available = true;
    }

    // Getters
    public String getProductId() { return productId; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public boolean isAvailable() { return available; }

    // Setters
    // id, name and category are final because other structures are keyed on them
    public void setAvailable(boolean available) { this.available = available; }

    @Override
    public String toString() {
        return String.format("Product[ID=%s, Name=%s, Category=%s, Available=%b]",
                productId, name, category, available);
    }
}
