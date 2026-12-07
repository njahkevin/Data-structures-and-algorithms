package supermarket.ui;

import supermarket.model.StockRecord;
import supermarket.model.StockStatus;
import supermarket.service.SupermarketNetwork;

import javax.swing.table.AbstractTableModel;
import java.util.List;

// shows stock records without copying every cell into the table
public class StockTableModel extends AbstractTableModel {

    public static final int STATUS_COLUMN = 5;

    private static final String[] COLUMNS = {"Location", "Product", "Category", "Quantity", "Reorder at", "Status"};

    private SupermarketNetwork network;
    private List<StockRecord> records = List.of();

    public void setRecords(SupermarketNetwork network, List<StockRecord> records) {
        this.network = network;
        this.records = records;
        fireTableDataChanged();
    }

    public StockRecord getRecord(int row) {
        return records.get(row);
    }

    @Override
    public int getRowCount() { return records.size(); }

    @Override
    public int getColumnCount() { return COLUMNS.length; }

    @Override
    public String getColumnName(int column) { return COLUMNS[column]; }

    // lets numbers and statuses sort properly instead of as text
    @Override
    public Class<?> getColumnClass(int column) {
        return switch (column) {
            case 3, 4 -> Integer.class;
            case STATUS_COLUMN -> StockStatus.class;
            default -> String.class;
        };
    }

    @Override
    public Object getValueAt(int row, int column) {
        StockRecord record = records.get(row);
        return switch (column) {
            case 0 -> network.getLocation(record.getLocationId()).getName();
            case 1 -> network.getProduct(record.getProductId()).getName();
            case 2 -> network.getProduct(record.getProductId()).getCategory();
            case 3 -> record.getQuantity();
            // centres dont have a reorder level
            case 4 -> network.getStore(record.getLocationId()) == null ? null : record.getReorderLevel();
            default -> record.getStatus();
        };
    }
}
