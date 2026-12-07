package supermarket.model;

// a warehouse that supplies stock to stores
public class DistributionCentre extends Location {

    public DistributionCentre(String id, String name, double x, double y) {
        super(id, name, x, y);
    }

    @Override
    public String getType() {
        return "Distribution centre";
    }
}
