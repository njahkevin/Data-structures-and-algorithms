package supermarket.service;

import supermarket.algorithms.MergeSort;
import supermarket.model.DistributionCentre;
import supermarket.model.Location;
import supermarket.model.Product;
import supermarket.model.SaleRecord;
import supermarket.model.StockRecord;
import supermarket.model.Store;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

// holds the whole network and keeps the lookups in step with stock
// all stock changes must go through here, changing a StockRecord directly would leave the lookups out of date
// P = products, S = stores, C = centres, L = low stock records
public class SupermarketNetwork {

    // id -> object, O(1) lookup, linked so listings keep a stable order
    private final Map<String, Product> products = new LinkedHashMap<>();
    private final Map<String, Store> stores = new LinkedHashMap<>();
    private final Map<String, DistributionCentre> centres = new LinkedHashMap<>();

    // category -> products, TreeMap so categories come out sorted
    private final Map<String, List<Product>> productsByCategory = new TreeMap<>();

    // product id -> ids of the centres that have some of it right now
    private final Map<String, Set<String>> centresWithStock = new HashMap<>();

    // product id -> units held across every centre
    private final Map<String, Long> centreTotals = new HashMap<>();

    // store records at or below their reorder level
    // linked, because going through a plain HashSet also visits slots left empty when it was bigger
    private final Set<StockRecord> lowStock = new LinkedHashSet<>();

    private final List<SaleRecord> sales = new ArrayList<>();
    private final DemandTracker demand = new DemandTracker();
    private int currentDay = 0;

    // told when stock or the day changes
    private final List<NetworkListener> listeners = new ArrayList<>();

    // ==================== SETUP ====================

    public void addProduct(Product product) {
        if (products.containsKey(product.getProductId())) {
            throw new IllegalArgumentException("Duplicate product id: " + product.getProductId());
        }
        products.put(product.getProductId(), product);
        productsByCategory.computeIfAbsent(product.getCategory(), c -> new ArrayList<>()).add(product);
    }

    public void addStore(Store store) {
        checkNewLocation(store);
        stores.put(store.getId(), store);
    }

    public void addCentre(DistributionCentre centre) {
        checkNewLocation(centre);
        centres.put(centre.getId(), centre);
    }

    // a location must start empty, or its stock would be missing from the lookups
    private void checkNewLocation(Location location) {
        if (stores.containsKey(location.getId()) || centres.containsKey(location.getId())) {
            throw new IllegalArgumentException("Duplicate location id: " + location.getId());
        }
        if (!location.getStockRecords().isEmpty()) {
            throw new IllegalArgumentException("Add " + location.getId() + " to the network before adding its stock");
        }
    }

    // start tracking a product at a location
    public void addStockRecord(String locationId, String productId, int quantity, int reorderLevel) {
        Location location = requireLocation(locationId);
        requireProduct(productId);

        StockRecord record = new StockRecord(locationId, productId, quantity, reorderLevel);
        location.addStockRecord(record);
        updateLookups(location, record, 0);
    }

    // finished days cant change, so averages (and the scores using them) cant go out of date
    public void addSale(SaleRecord sale) {
        if (sale.day() < currentDay) {
            throw new IllegalArgumentException("Day " + sale.day() + " is already finished");
        }
        sales.add(sale);
        demand.add(sale);
    }

    public void setCurrentDay(int day) {
        if (day < 0) {
            throw new IllegalArgumentException("Day cannot be negative");
        }
        if (day < currentDay) {
            throw new IllegalArgumentException("Cannot go back from day " + currentDay + " to day " + day);
        }
        currentDay = day;
        demand.setToday(day); // before the listeners, they read it
        for (NetworkListener listener : listeners) {
            listener.dayChanged(day);
        }
    }

    public void addListener(NetworkListener listener) {
        listeners.add(listener);
    }

    // ==================== STOCK CHANGES ====================

    // O(1) average, only the lookups for this one record are touched
    public void addStock(String locationId, String productId, int amount) {
        Location location = requireLocation(locationId);
        StockRecord record = requireRecord(location, productId);
        int before = record.getQuantity();
        record.addStock(amount);
        updateLookups(location, record, before);
    }

    // O(1) average, throws without changing anything if there isnt enough
    public void removeStock(String locationId, String productId, int amount) {
        Location location = requireLocation(locationId);
        StockRecord record = requireRecord(location, productId);
        int before = record.getQuantity();
        record.removeStock(amount);
        updateLookups(location, record, before);
    }

    // a store sells what it has, up to what customers want, and returns how much that was
    public int sell(String storeId, String productId, int wanted) {
        if (wanted < 0) {
            throw new IllegalArgumentException("Wanted quantity cannot be negative");
        }
        Store store = stores.get(storeId);
        if (store == null) {
            throw new IllegalArgumentException("Unknown store: " + storeId);
        }

        int sold = Math.min(wanted, requireRecord(store, productId).getQuantity());
        if (sold > 0) {
            removeStock(storeId, productId, sold);
            addSale(new SaleRecord(storeId, productId, currentDay, sold));
        }
        return sold;
    }

    // unavailable products cant be sent out by centres until they are available again
    public void setProductAvailable(String productId, boolean available) {
        requireProduct(productId).setAvailable(available);
    }

    public void setReorderLevel(String locationId, String productId, int reorderLevel) {
        Location location = requireLocation(locationId);
        StockRecord record = requireRecord(location, productId);
        record.setReorderLevel(reorderLevel);
        updateLookups(location, record, record.getQuantity());
    }

    private void updateLookups(Location location, StockRecord record, int quantityBefore) {
        String productId = record.getProductId();

        if (location instanceof DistributionCentre) {
            long change = (long) record.getQuantity() - quantityBefore;
            centreTotals.merge(productId, change, Long::sum);

            Set<String> holders = centresWithStock.computeIfAbsent(productId, p -> new HashSet<>());
            if (record.isOutOfStock()) {
                holders.remove(location.getId());
            } else {
                holders.add(location.getId());
            }
        } else if (record.isLowStock()) {
            lowStock.add(record);
        } else {
            lowStock.remove(record);
        }

        // last, so listeners see lookups that are already right
        for (NetworkListener listener : listeners) {
            listener.stockChanged(location.getId(), productId);
        }
    }

    // ==================== LOOKUPS ====================

    public Product getProduct(String productId) { return products.get(productId); }
    public Store getStore(String storeId) { return stores.get(storeId); }
    public DistributionCentre getCentre(String centreId) { return centres.get(centreId); }

    // a store or a centre, null if neither
    public Location getLocation(String locationId) {
        Location store = stores.get(locationId);
        return store != null ? store : centres.get(locationId);
    }

    public Collection<Product> getProducts() { return Collections.unmodifiableCollection(products.values()); }
    public Collection<Store> getStores() { return Collections.unmodifiableCollection(stores.values()); }
    public Collection<DistributionCentre> getCentres() { return Collections.unmodifiableCollection(centres.values()); }
    public List<SaleRecord> getSales() { return Collections.unmodifiableList(sales); }
    public int getCurrentDay() { return currentDay; }
    public DemandTracker getDemand() { return demand; }

    // sorted by name
    public Set<String> getCategories() {
        return Collections.unmodifiableSet(productsByCategory.keySet());
    }

    public List<Product> getProductsInCategory(String category) {
        return Collections.unmodifiableList(productsByCategory.getOrDefault(category, List.of()));
    }

    // only looks at centres that hold the product, largest stock first
    public List<DistributionCentre> getCentresWithStock(String productId) {
        List<DistributionCentre> result = new ArrayList<>();
        for (String centreId : centresWithStock.getOrDefault(productId, Set.of())) {
            result.add(centres.get(centreId));
        }
        // ties broken by id so the order is always the same
        MergeSort.sort(result, (a, b) -> {
            int byQuantity = Integer.compare(b.getQuantity(productId), a.getQuantity(productId));
            return byQuantity != 0 ? byQuantity : a.getId().compareTo(b.getId());
        });
        return result;
    }

    // O(1), long because many large centres could pass the int limit
    public long getCentreTotal(String productId) {
        return centreTotals.getOrDefault(productId, 0L);
    }

    // O(L), no scanning
    public Set<StockRecord> getLowStock() {
        return Collections.unmodifiableSet(lowStock);
    }

    // O(S * P), same answer as getLowStock but checks every record
    // kept so the lookup can be checked and timed against it
    public Set<StockRecord> findLowStockByScan() {
        Set<StockRecord> result = new HashSet<>();
        for (Store store : stores.values()) {
            for (StockRecord record : store.getStockRecords()) {
                if (record.isLowStock()) {
                    result.add(record);
                }
            }
        }
        return result;
    }

    // ==================== CHECKS ====================

    private Product requireProduct(String productId) {
        Product product = products.get(productId);
        if (product == null) {
            throw new IllegalArgumentException("Unknown product: " + productId);
        }
        return product;
    }

    private Location requireLocation(String locationId) {
        Location location = getLocation(locationId);
        if (location == null) {
            throw new IllegalArgumentException("Unknown location: " + locationId);
        }
        return location;
    }

    private StockRecord requireRecord(Location location, String productId) {
        StockRecord record = location.getStockRecord(productId);
        if (record == null) {
            throw new IllegalArgumentException(location.getId() + " does not stock " + productId);
        }
        return record;
    }
}
