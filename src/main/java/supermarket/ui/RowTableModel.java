package supermarket.ui;

import javax.swing.table.AbstractTableModel;
import java.util.List;

// a read only table filled in one go, adding rows one at a time would re-sort the table for each one
public class RowTableModel extends AbstractTableModel {

    private final String[] columns;
    private final Class<?>[] types;
    private List<Object[]> rows = List.of();

    public RowTableModel(String[] columns, Class<?>[] types) {
        this.columns = columns;
        this.types = types;
    }

    public void setRows(List<Object[]> rows) {
        this.rows = rows;
        fireTableDataChanged();
    }

    @Override
    public int getRowCount() { return rows.size(); }

    @Override
    public int getColumnCount() { return columns.length; }

    @Override
    public String getColumnName(int column) { return columns[column]; }

    @Override
    public Class<?> getColumnClass(int column) { return types[column]; }

    @Override
    public Object getValueAt(int row, int column) { return rows.get(row)[column]; }
}
