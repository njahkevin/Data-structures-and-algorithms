package supermarket.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

// the parts every screen shares, none of these need a window
class SharedPartsTest {

    private Locale normal;

    // some of these check how numbers are written, which depends on the computer unless its set
    @BeforeEach
    void useEnglishNumbers() {
        normal = Locale.getDefault();
        Locale.setDefault(Locale.UK);
    }

    @AfterEach
    void putItBack() {
        Locale.setDefault(normal);
    }

    private JTable table() {
        RowTableModel model = new RowTableModel(new String[]{"Name", "Units"}, new Class<?>[]{String.class, Integer.class});
        model.setRows(List.of(new Object[]{"Semi Skimmed Milk Family Pack", 1200}, new Object[]{"Milk", null}));
        return new JTable(model);
    }

    private JLabel cell(JTable table, int row, int column) {
        return (JLabel) table.prepareRenderer(table.getCellRenderer(row, column), row, column);
    }

    private JLabel heading(JTable table, int column) {
        return (JLabel) table.getTableHeader().getDefaultRenderer()
                .getTableCellRendererComponent(table, "Heading", false, false, -1, column);
    }

    // ==================== NUMBERS ====================

    @Test
    void wholeNumbersInRangeAreAccepted() {
        assertEquals(1, Dialogs.wholeNumber(new JTextField("1"), "Units", 1));
        assertEquals(0, Dialogs.wholeNumber(new JTextField(" 0 "), "Days", 0));
        assertEquals(1_000_000, Dialogs.wholeNumber(new JTextField("1000000"), "Units", 1));
    }

    @Test
    void everythingElseIsRefusedAndSaysWhichField() {
        for (String text : List.of("", "abc", "0", "-1", "1.5", "1000001", "99999999999")) {
            JTextField field = new JTextField(text);
            Dialogs.InputException problem = assertThrows(Dialogs.InputException.class,
                    () -> Dialogs.wholeNumber(field, "Units", 1));
            assertEquals("Units must be a whole number, 1 to 1,000,000.", problem.getMessage());
            assertEquals(text, field.getText()); // what was typed is kept
        }
    }

    // ==================== TABLES ====================

    @Test
    void numbersLineUpWithTheirHeading() {
        JTable table = table();
        Tables.setUpList(table, "Products", 100, 60);
        assertEquals(SwingConstants.LEFT, heading(table, 0).getHorizontalAlignment());
        assertEquals(SwingConstants.RIGHT, heading(table, 1).getHorizontalAlignment());
        assertEquals(SwingConstants.RIGHT, cell(table, 0, 1).getHorizontalAlignment());
        assertEquals("1,200", cell(table, 0, 1).getText());
        assertEquals("-", cell(table, 1, 1).getText());
    }

    @Test
    void cutOffTextCanBeReadAndTheRestHasNoTooltip() {
        JTable table = table();
        Tables.setUpList(table, "Products", 100, 60);
        table.getColumnModel().getColumn(0).setWidth(60);
        assertEquals("Semi Skimmed Milk Family Pack", cell(table, 0, 0).getToolTipText());
        assertNull(cell(table, 1, 0).getToolTipText());
    }

    @Test
    void tablesHaveNamesAndDontTrapTheTabKey() {
        JTable table = table();
        Tables.setUpList(table, "Products", 100, 60);
        assertEquals("Products", table.getAccessibleContext().getAccessibleName());
        assertTrue(table.getFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS)
                .contains(KeyStroke.getKeyStroke("TAB")));
        assertTrue(table.getFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS)
                .contains(KeyStroke.getKeyStroke("shift TAB")));
    }

    @Test
    void detailTablesAreSkippedByTheKeyboard() {
        JTable table = table();
        Tables.setUpDetails(table, "Centres", 100, 60);
        assertFalse(table.isFocusable());
        Tables.fitHeight(table);
        assertEquals(table.getRowHeight() * 2, table.getPreferredScrollableViewportSize().height);
    }

    @Test
    void headingsCanBeExplained() {
        JTable table = table();
        Tables.setUpList(table, "Products", 100, 60);
        assertNull(heading(table, 1).getToolTipText());
        Tables.explainHeadings(table, "The product", "How many are left");
        assertEquals("How many are left", heading(table, 1).getToolTipText());
    }

    // ==================== COLOURED CELLS ====================

    @Test
    void colourComesWithWordsAndGivesWayToTheSelection() {
        JTable table = table();
        Tables.setUpList(table, "Products", 100, 60);
        ColourRenderer renderer = new ColourRenderer(value -> "Value " + value,
                value -> value.equals(1200) ? Theme.DANGER : null);

        JLabel label = (JLabel) renderer.getTableCellRendererComponent(table, 1200, false, false, 0, 1);
        assertEquals("Value 1200", label.getText());
        assertEquals(Theme.DANGER, label.getForeground());

        label = (JLabel) renderer.getTableCellRendererComponent(table, 1200, true, false, 0, 1);
        assertEquals(table.getSelectionForeground(), label.getForeground());

        // the same object draws every cell, so nothing may carry over
        label = (JLabel) renderer.getTableCellRendererComponent(table, 5, false, false, 0, 1);
        assertEquals(table.getForeground(), label.getForeground());
        label = (JLabel) renderer.getTableCellRendererComponent(table, null, false, false, 0, 1);
        assertEquals("-", label.getText());
        assertEquals(table.getForeground(), label.getForeground());
    }

    // 4.5 to 1 is the usual minimum for text
    @Test
    void textColoursCanBeRead() {
        for (Color colour : List.of(Theme.OK, Theme.WARNING, Theme.DANGER, Theme.MUTED)) {
            assertTrue(contrast(colour, Color.WHITE) >= 4.5);
            assertTrue(contrast(colour, new Color(0xEEEEEE)) >= 4.5); // the window background
        }
        assertTrue(contrast(Theme.CHART, new Color(0xEEEEEE)) >= 3); // shapes need less than text
    }

    private double contrast(Color a, Color b) {
        double first = brightness(a);
        double second = brightness(b);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    private double brightness(Color colour) {
        double[] parts = {colour.getRed() / 255.0, colour.getGreen() / 255.0, colour.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            parts[i] = parts[i] <= 0.03928 ? parts[i] / 12.92 : Math.pow((parts[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
    }

    // ==================== CHART ====================

    @Test
    void theChartIsAlsoInWords() {
        BarChart chart = new BarChart();
        chart.setBars("Whole Milk", List.of(new BarChart.Bar("Day 1", 1200), new BarChart.Bar("Day 2", 0)));
        assertEquals("Chart of Whole Milk", chart.getAccessibleContext().getAccessibleName());
        assertEquals("Day 1 1,200, Day 2 0", chart.getAccessibleContext().getAccessibleDescription());
    }

    // how many pixels above a height arent background
    private int inked(BarChart chart, int above) {
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        chart.setSize(200, 100);
        chart.setBackground(Color.WHITE);
        chart.paint(image.getGraphics());

        int count = 0;
        for (int x = 0; x < 200; x++) {
            for (int y = 0; y < above; y++) {
                if (image.getRGB(x, y) != Color.WHITE.getRGB()) count++;
            }
        }
        return count;
    }

    @Test
    void anEmptyChartIsBlank() {
        assertEquals(0, inked(new BarChart(), 100));
    }

    // the line and the day, but no bars or values
    @Test
    void aChartOfNothingSoldHasNoBars() {
        BarChart chart = new BarChart();
        chart.setBars("Nothing", List.of(new BarChart.Bar("Day 1", 0), new BarChart.Bar("Day 2", 0)));
        assertEquals(0, inked(chart, 75));
        assertTrue(inked(chart, 100) > 0);
    }

    @Test
    void tallerBarsHaveMoreInk() {
        BarChart one = new BarChart();
        one.setBars("One", List.of(new BarChart.Bar("Day 1", 10), new BarChart.Bar("Day 2", 1)));
        BarChart both = new BarChart();
        both.setBars("Both", List.of(new BarChart.Bar("Day 1", 10), new BarChart.Bar("Day 2", 10)));
        assertTrue(inked(both, 80) > inked(one, 80));
    }
}
