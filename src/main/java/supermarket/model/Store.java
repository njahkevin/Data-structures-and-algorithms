package supermarket.model;

// a shop that sells products and asks centres for more stock
public class Store extends Location {

    public Store(String id, String name, double x, double y) {
        super(id, name, x, y);
    }

    @Override
    public String getType() {
        return "Store";
    }
}
