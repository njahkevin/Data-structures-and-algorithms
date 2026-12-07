package supermarket.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LocationTest {

    @Test
    void distanceIsStraightLine() {
        Store store = new Store("S1", "Store One", 0, 0);
        DistributionCentre centre = new DistributionCentre("D1", "Centre One", 3, 4);
        assertEquals(5.0, store.distanceTo(centre), 1e-9);
        assertEquals(store.distanceTo(centre), centre.distanceTo(store), 1e-9);
    }

    @Test
    void stockLookupByProduct() {
        Store store = new Store("S1", "Store One", 0, 0);
        store.addStockRecord(new StockRecord("S1", "P1", 12, 4));

        assertEquals(12, store.getQuantity("P1"));
        // products the store doesnt hold count as 0, not an error
        assertEquals(0, store.getQuantity("P2"));
        assertNull(store.getStockRecord("P2"));
    }

    @Test
    void rejectsDuplicateOrWrongRecords() {
        Store store = new Store("S1", "Store One", 0, 0);
        store.addStockRecord(new StockRecord("S1", "P1", 12, 4));

        assertThrows(IllegalArgumentException.class,
                () -> store.addStockRecord(new StockRecord("S1", "P1", 1, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> store.addStockRecord(new StockRecord("S2", "P3", 1, 1)));
    }

    @Test
    void stockViewIsReadOnly() {
        Store store = new Store("S1", "Store One", 0, 0);
        store.addStockRecord(new StockRecord("S1", "P1", 12, 4));
        assertThrows(UnsupportedOperationException.class, () -> store.getStockRecords().clear());
    }
}
