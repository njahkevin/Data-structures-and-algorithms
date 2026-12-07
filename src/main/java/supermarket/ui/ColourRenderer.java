package supermarket.ui;

import javax.swing.*;
import java.awt.*;
import java.util.function.Function;

// a value in words and a colour, so it never relies on colour alone
public class ColourRenderer extends TextRenderer {

    private final transient Function<Object, String> label;
    private final transient Function<Object, Color> colour;

    // colour can give null for the normal text colour
    public ColourRenderer(Function<Object, String> label, Function<Object, Color> colour) {
        this.label = label;
        this.colour = colour;
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                   boolean focused, int row, int column) {
        super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        setText(value == null ? "-" : label.apply(value));
        Color wanted = value == null || selected ? null : colour.apply(value);
        setForeground(wanted != null ? wanted : selected ? table.getSelectionForeground() : table.getForeground());
        showWhenCutOff(table, column);
        return this;
    }
}
