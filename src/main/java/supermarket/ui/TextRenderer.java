package supermarket.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;

// text that gets cut off can be read by hovering over it
public class TextRenderer extends DefaultTableCellRenderer {

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                   boolean focused, int row, int column) {
        super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        setBorder(BorderFactory.createEmptyBorder(0, Theme.GAP_S, 0, Theme.GAP_S));
        showWhenCutOff(table, column);
        return this;
    }

    protected void showWhenCutOff(JTable table, int column) {
        boolean cutOff = getPreferredSize().width > table.getColumnModel().getColumn(column).getWidth();
        setToolTipText(cutOff ? getText() : null);
    }
}
