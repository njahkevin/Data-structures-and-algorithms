package supermarket.ui;

import javax.swing.*;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.util.Set;

// how every table looks and behaves
public final class Tables {

    private Tables() {}

    // a list the user picks from and can sort
    public static void setUpList(JTable table, String name, int... widths) {
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setUp(table, name, widths);

        // normally tab moves between cells, which would trap anyone using the keyboard
        table.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
                Set.of(KeyStroke.getKeyStroke("TAB")));
        table.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
                Set.of(KeyStroke.getKeyStroke("shift TAB")));
    }

    // a small table that only gives details
    public static void setUpDetails(JTable table, String name, int... widths) {
        table.setRowSelectionAllowed(false);
        table.setFocusable(false);
        setUp(table, name, widths);
    }

    private static void setUp(JTable table, String name, int... widths) {
        table.getAccessibleContext().setAccessibleName(name);
        table.getTableHeader().setReorderingAllowed(false);
        table.setRowHeight(table.getRowHeight() + Theme.GAP_S);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));

        table.setDefaultRenderer(Object.class, new TextRenderer());
        table.setDefaultRenderer(Integer.class, new NumberRenderer("%,d"));
        table.setDefaultRenderer(Long.class, new NumberRenderer("%,d"));
        table.setDefaultRenderer(Double.class, new NumberRenderer("%,.1f"));

        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        setUpHeadings(table, null);
    }

    // explains each heading when its hovered over
    public static void explainHeadings(JTable table, String... help) {
        setUpHeadings(table, help);
    }

    private static void setUpHeadings(JTable table, String[] help) {
        TableCellRenderer normal = table.getTableHeader().getDefaultRenderer() instanceof HeadingRenderer heading
                ? heading.normal : table.getTableHeader().getDefaultRenderer();
        table.getTableHeader().setDefaultRenderer(new HeadingRenderer(normal, help));
    }

    // only as tall as its rows, so a short table isnt a big empty box
    public static void fitHeight(JTable table) {
        table.setPreferredScrollableViewportSize(new Dimension(0, table.getRowHeight() * table.getRowCount()));
        table.revalidate();
    }

    // the normal heading, but over its numbers when the column is numbers
    private record HeadingRenderer(TableCellRenderer normal, String[] help) implements TableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            Component component = normal.getTableCellRendererComponent(table, value, selected, focused, row, column);
            if (component instanceof JLabel label) {
                boolean number = table.getCellRenderer(0, column) instanceof NumberRenderer;
                label.setHorizontalAlignment(number ? SwingConstants.RIGHT : SwingConstants.LEFT);
                label.setBorder(BorderFactory.createCompoundBorder(label.getBorder(),
                        BorderFactory.createEmptyBorder(0, 0, 0, number ? Theme.GAP_M : 0)));
                label.setToolTipText(help == null ? null : help[table.convertColumnIndexToModel(column)]);
            }
            return component;
        }
    }
}
