package supermarket.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StockRecordTest {

    @Test
    void cannotStartWithNegativeStock() {
        assertThrows(IllegalArgumentException.class, () -> new StockRecord("S1", "P1", -1, 5));
    }

    @Test
    void addAndRemoveChangeQuantity() {
        StockRecord record = new StockRecord("S1", "P1", 10, 3);
        record.addStock(5);
        record.removeStock(12);
        assertEquals(3, record.getQuantity());
    }

    @Test
    void cannotRemoveMoreThanHeld() {
        StockRecord record = new StockRecord("S1", "P1", 4, 2);
        assertThrows(IllegalStateException.class, () -> record.removeStock(5));
        // a failed remove must not change anything
        assertEquals(4, record.getQuantity());
    }

    @Test
    void canRemoveExactlyEverything() {
        StockRecord record = new StockRecord("S1", "P1", 4, 2);
        record.removeStock(4);
        assertEquals(0, record.getQuantity());
        assertEquals(StockStatus.OUT_OF_STOCK, record.getStatus());
    }

    @Test
    void zeroOrNegativeAmountsAreRejected() {
        StockRecord record = new StockRecord("S1", "P1", 4, 2);
        assertThrows(IllegalArgumentException.class, () -> record.addStock(0));
        assertThrows(IllegalArgumentException.class, () -> record.removeStock(-3));
    }

    @Test
    void addingPastIntLimitFails() {
        StockRecord record = new StockRecord("S1", "P1", Integer.MAX_VALUE, 0);
        assertThrows(ArithmeticException.class, () -> record.addStock(1));
    }

    @Test
    void statusBands() {
        // reorder level 5: 6 is fine, 5 is low, 0 is out
        assertEquals(StockStatus.IN_STOCK, new StockRecord("S1", "P1", 6, 5).getStatus());
        assertEquals(StockStatus.LOW, new StockRecord("S1", "P1", 5, 5).getStatus());
        assertEquals(StockStatus.OUT_OF_STOCK, new StockRecord("S1", "P1", 0, 5).getStatus());
    }
}
