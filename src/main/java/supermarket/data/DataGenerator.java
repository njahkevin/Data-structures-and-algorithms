package supermarket.data;

import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.SaleRecord;
import supermarket.model.Store;
import supermarket.service.SupermarketNetwork;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

// builds a simulated network from a seed
// patterns are planted on purpose (trends, spikes) so demand analysis can be checked against the truth
public class DataGenerator {

    private static final String[] CATEGORIES = {
            "Bakery", "Dairy", "Drinks", "Frozen", "Household", "Meat & Fish", "Produce", "Snacks"
    };

    private static final String[][] ITEMS = {
            {"White Bread", "Wholemeal Bread", "Bagels", "Croissants", "Crumpets", "Tortilla Wraps", "Burger Buns", "Sourdough Loaf"},
            {"Semi Skimmed Milk", "Whole Milk", "Cheddar Cheese", "Mozzarella", "Greek Yoghurt", "Salted Butter", "Double Cream", "Oat Milk"},
            {"Orange Juice", "Apple Juice", "Sparkling Water", "Still Water", "Cola", "Lemonade", "Ground Coffee", "Tea Bags"},
            {"Frozen Peas", "Oven Chips", "Fish Fingers", "Vanilla Ice Cream", "Margherita Pizza", "Frozen Berries", "Hash Browns", "Garlic Bread"},
            {"Washing Up Liquid", "Laundry Detergent", "Kitchen Roll", "Toilet Roll", "Bin Bags", "Surface Cleaner", "Sponges", "Foil"},
            {"Chicken Breast", "Beef Mince", "Pork Sausages", "Bacon Rashers", "Salmon Fillets", "Cod Fillets", "Sliced Ham", "Turkey Mince"},
            {"Bananas", "Gala Apples", "Carrots", "Potatoes", "Tomatoes", "Cucumber", "Broccoli", "Strawberries"},
            {"Ready Salted Crisps", "Salted Peanuts", "Milk Chocolate", "Digestive Biscuits", "Popcorn", "Cereal Bars", "Crackers", "Jelly Sweets"}
    };

    private static final String[] VARIANTS = {"", " Multipack", " Family Pack", " Value", " Organic", " Premium"};

    private static final String[] TOWNS = {
            "Ashbourne", "Bramley", "Carlow", "Denham", "Eastwick", "Fairford", "Greenhill", "Harwood",
            "Ivybridge", "Kingsley", "Langford", "Millbrook", "Northgate", "Oakham", "Preston Vale", "Queensbury",
            "Redhill", "Stanmore", "Thornton", "Westbury"
    };

    private static final String[] REGIONS = {
            "North", "South", "East", "West", "Central", "Coastal", "Valley", "Highland"
    };

    private static final double RISING_PER_WEEK = 1.08;
    private static final double FALLING_PER_WEEK = 0.94;
    private static final double SCARCE_CHANCE = 0.15;
    private static final double SCARCE_FACTOR = 0.15;
    private static final int LEAD_DAYS = 3; // reorder level covers this many days of sales

    private final GeneratorConfig config;

    // separate random per part, so changing how one part is generated doesnt shift the others
    private final Random layoutRandom;
    private final Random demandRandom;
    private final Random salesRandom;
    private final Random stockRandom;

    private final DemandModel model = new DemandModel();

    // the planted truth
    private final List<String> risingProducts = new ArrayList<>();
    private final List<String> fallingProducts = new ArrayList<>();
    private final List<Spike> spikes = new ArrayList<>();
    private boolean generated = false;

    public DataGenerator(GeneratorConfig config) {
        this.config = config;
        this.layoutRandom = new Random(config.seed());
        this.demandRandom = new Random(config.seed() * 31 + 1);
        this.salesRandom = new Random(config.seed() * 31 + 2);
        this.stockRandom = new Random(config.seed() * 31 + 3);
    }

    // can only be used once, a second call would carry on from the first ones random state
    public SupermarketNetwork generate() {
        if (generated) {
            throw new IllegalStateException("This generator has already been used");
        }
        generated = true;

        SupermarketNetwork network = new SupermarketNetwork();
        addProducts(network);
        addCentres(network);
        addStores(network);
        plantSpikes(network);
        addSales(network);
        addStock(network);
        network.setCurrentDay(config.historyDays());
        return network;
    }

    // Getters
    public DemandModel getDemandModel() { return model; }
    public List<String> getRisingProducts() { return Collections.unmodifiableList(risingProducts); }
    public List<String> getFallingProducts() { return Collections.unmodifiableList(fallingProducts); }
    public List<Spike> getSpikes() { return Collections.unmodifiableList(spikes); }

    private void addProducts(SupermarketNetwork network) {
        int baseCount = CATEGORIES.length * ITEMS[0].length;

        for (int i = 0; i < config.products(); i++) {
            // go across categories first so small networks still get all of them
            int category = i % CATEGORIES.length;
            int item = (i / CATEGORIES.length) % ITEMS[category].length;
            int round = i / baseCount;

            String name = ITEMS[category][item] + VARIANTS[round % VARIANTS.length];
            if (round >= VARIANTS.length) {
                name += " " + (round / VARIANTS.length + 1);
            }

            Product product = new Product(String.format(Locale.ROOT, "P%04d", i + 1), name, CATEGORIES[category]);
            network.addProduct(product);

            // cubing makes most products slow sellers and a few very fast ones
            double u = demandRandom.nextDouble();
            double base = 2 + 28 * u * u * u;

            double kind = demandRandom.nextDouble();
            double trend = 1.0;
            if (kind < 0.12) {
                trend = RISING_PER_WEEK;
                risingProducts.add(product.getProductId());
            } else if (kind < 0.22) {
                trend = FALLING_PER_WEEK;
                fallingProducts.add(product.getProductId());
            }
            model.addProduct(product.getProductId(), base, trend);
        }
    }

    private void addCentres(SupermarketNetwork network) {
        for (int i = 0; i < config.centres(); i++) {
            String name = REGIONS[i % REGIONS.length] + " Centre" + suffix(i, REGIONS.length);
            double x = 10 + 80 * layoutRandom.nextDouble();
            double y = 10 + 80 * layoutRandom.nextDouble();
            network.addCentre(new DistributionCentre(String.format(Locale.ROOT, "DC%02d", i + 1), name, x, y));
        }
    }

    private void addStores(SupermarketNetwork network) {
        for (int i = 0; i < config.stores(); i++) {
            String name = TOWNS[i % TOWNS.length] + suffix(i, TOWNS.length);
            double x = 100 * layoutRandom.nextDouble();
            double y = 100 * layoutRandom.nextDouble();
            Store store = new Store(String.format(Locale.ROOT, "S%03d", i + 1), name, x, y);
            network.addStore(store);
            model.addStore(store.getId(), 0.6 + demandRandom.nextDouble());
        }
    }

    // spikes land in the last two weeks so they count as recent
    private void plantSpikes(SupermarketNetwork network) {
        if (config.historyDays() < 14) return;

        List<Store> stores = new ArrayList<>(network.getStores());
        List<Product> products = new ArrayList<>(network.getProducts());
        int count = 1 + stores.size() * products.size() / 200;

        for (int i = 0; i < count; i++) {
            Store store = stores.get(demandRandom.nextInt(stores.size()));
            Product product = products.get(demandRandom.nextInt(products.size()));
            int length = 3 + demandRandom.nextInt(3);
            int start = config.historyDays() - 14 + demandRandom.nextInt(14 - length + 1);
            Spike spike = new Spike(store.getId(), product.getProductId(), start, start + length - 1);
            spikes.add(spike);
            model.addSpike(spike);
        }
    }

    private void addSales(SupermarketNetwork network) {
        for (Store store : network.getStores()) {
            for (Product product : network.getProducts()) {
                for (int day = 0; day < config.historyDays(); day++) {
                    double expected = model.expected(store.getId(), product.getProductId(), day);
                    int sold = DemandModel.withNoise(expected, salesRandom.nextDouble());

                    // days with no sales are left out to save memory
                    if (sold > 0) {
                        network.addSale(new SaleRecord(store.getId(), product.getProductId(), day, sold));
                    }
                }
            }
        }
    }

    private void addStock(SupermarketNetwork network) {
        double totalSize = 0;
        for (Store store : network.getStores()) {
            totalSize += model.getStoreSize(store.getId());
        }

        for (Product product : network.getProducts()) {
            String productId = product.getProductId();
            double networkDaily = model.getBaseDemand(productId) * totalSize;

            // scarce products are what make the allocation strategies differ
            double supply = stockRandom.nextDouble() < SCARCE_CHANCE ? SCARCE_FACTOR : 1.0;

            for (DistributionCentre centre : network.getCentres()) {
                // not every centre carries every product
                if (stockRandom.nextDouble() < 0.15) continue;

                double coverDays = 2 + 8 * stockRandom.nextDouble();
                int quantity = (int) Math.round(networkDaily * coverDays * supply / config.centres());
                network.addStockRecord(centre.getId(), productId, quantity, 0);
            }

            for (Store store : network.getStores()) {
                double daily = model.averageDay(store.getId(), productId);
                int reorderLevel = (int) Math.ceil(daily * LEAD_DAYS);

                // about 1 in 33 store records start empty
                int quantity = 0;
                if (stockRandom.nextDouble() >= 0.03) {
                    quantity = (int) Math.round(daily * (1 + 11 * stockRandom.nextDouble()));
                }
                network.addStockRecord(store.getId(), productId, quantity, reorderLevel);
            }
        }
    }

    // "" the first time round a name list, " 2" the second and so on
    private static String suffix(int index, int listLength) {
        int round = index / listLength;
        return round == 0 ? "" : " " + (round + 1);
    }
}
