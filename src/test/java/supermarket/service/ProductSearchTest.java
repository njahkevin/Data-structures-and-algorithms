package supermarket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProductSearchTest {

    private SupermarketNetwork network;
    private ProductSearch search;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addCentre(new DistributionCentre("D1", "North", 0, 0));
        add("P1", "Milk", "Dairy", 5);
        add("P2", "Milk Chocolate", "Snacks", 10);
        add("P3", "Whole Milk", "Dairy", 90);
        add("P4", "Oat Milk", "Dairy", 40);
        add("P5", "Bagels", "Bakery", 30);
        search = new ProductSearch(network);
    }

    private void add(String id, String name, String category, int stock) {
        network.addProduct(new Product(id, name, category));
        network.addStockRecord("D1", id, stock, 0);
    }

    private List<String> ids(String query, String category) {
        List<String> ids = new ArrayList<>();
        for (SearchResult result : search.search(query, category)) {
            ids.add(result.product().getProductId());
        }
        return ids;
    }

    @Test
    void ranksExactThenNameStartThenOtherWords() {
        // P1 has the least stock but its an exact match so it still comes first
        assertEquals(List.of("P1", "P2", "P3", "P4"), ids("milk", null));
    }

    @Test
    void equalMatchesAreOrderedByStockRightNow() {
        network.removeStock("D1", "P3", 80);
        assertEquals(List.of("P1", "P2", "P4", "P3"), ids("milk", null));
    }

    @Test
    void unavailableProductsComeAfterAvailableOnes() {
        network.getProduct("P3").setAvailable(false);
        assertEquals(List.of("P1", "P2", "P4", "P3"), ids("milk", null));
    }

    @Test
    void ignoresCaseAndExtraSpaces() {
        assertEquals(List.of("P3"), ids("  WHOLE   milk ", null));
    }

    @Test
    void everyWordHasToMatchInAnyOrder() {
        assertEquals(List.of("P3"), ids("mil who", null));
        assertTrue(ids("whole oat", null).isEmpty());
    }

    @Test
    void onlyTheStartOfAWordMatches() {
        assertTrue(ids("ilk", null).isEmpty());
    }

    @Test
    void findsById() {
        assertEquals(List.of("P5"), ids("p5", null));
    }

    @Test
    void categoryNarrowsTheResults() {
        assertEquals(List.of("P1", "P3", "P4"), ids("milk", "Dairy"));
        assertTrue(ids("milk", "Bakery").isEmpty());
    }

    @Test
    void emptyQueryReturnsEverything() {
        assertEquals(5, ids("", null).size());
        assertEquals(5, ids(null, null).size());
        assertEquals(3, ids("  ", "Dairy").size());
    }

    @Test
    void punctuationOnlyFindsNothing() {
        assertTrue(ids("!!", null).isEmpty());
    }

    // the index has to give exactly what checking every product gives
    @Test
    void matchesAFullScan() {
        SupermarketNetwork big = new DataGenerator(new GeneratorConfig(3, 3, 2, 400, 0)).generate();
        ProductSearch bigSearch = new ProductSearch(big);
        String[] queries = {"", "m", "milk", "org", "fro pea", "p0012", "value", "2", "zzz", "!!", "Semi Skimmed Milk"};

        for (String query : queries) {
            assertEquals(bigSearch.searchByScan(query, null), bigSearch.search(query, null), query);
            assertEquals(bigSearch.searchByScan(query, "Dairy"), bigSearch.search(query, "Dairy"), query);
        }
    }
}
