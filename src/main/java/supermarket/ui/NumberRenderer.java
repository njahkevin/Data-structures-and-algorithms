package supermarket.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;

// right aligned, with a gap so numbers dont run into the next column
public class NumberRenderer extends DefaultTableCellRenderer {

    private final String format;

    public NumberRenderer(String format) {
        this.format = format;
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                   boolean focused, int row, int column) {
        super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        setHorizontalAlignment(SwingConstants.RIGHT);
        setText(value == null ? "-" : String.format(format, value));
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, Theme.GAP_L));
        return this;
    }
}
