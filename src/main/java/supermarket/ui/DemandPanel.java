package supermarket.ui;

import supermarket.demand.DemandAnalyzer;
import supermarket.demand.Increase;
import supermarket.demand.Level;
import supermarket.demand.ProductDemand;
import supermarket.demand.ShortageRisk;
import supermarket.demand.StoreDemand;
import supermarket.demand.Trend;
import supermarket.demand.WeekdayDemand;
import supermarket.model.Product;
import supermarket.service.DaySeries;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

// what sells, where, what changed and what is about to run out
public class DemandPanel extends LivePanel {

    private static final String PRODUCTS = "Products";
    private static final String STORES = "Stores";
    private static final String SHORTAGES = "Running out";
    private static final String INCREASES = "Unusual increases";
    private static final String WEEKDAYS = "Days of the week";

    private static final String[] WEEKDAY_NAMES = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday",
            "Saturday", "Sunday"};
    private static final int CHART_WEEKS = 8;
    private static final int CHART_DAYS = 28;

    // help for a shortage
    private static final String NOT_REQUESTED = "Not requested";
    private static final String NO_STOCK = "No centre stock";
    private static final String CAN_SEND = "Can be sent";

    // which product and store a row is about, either can be null
    private record Key(String storeId, String productId) {}

    private SupermarketNetwork network;
    private DemandAnalyzer analyzer;

    private final JComboBox<String> viewBox =
            new JComboBox<>(new String[]{PRODUCTS, STORES, SHORTAGES, INCREASES, WEEKDAYS});
    private final JLabel summaryLabel = new JLabel(" ");
    private final JLabel noteLabel = new JLabel(" ");

    private final RowTableModel productModel = new RowTableModel(
            new String[]{"Product", "Category", "Sold", "Per day", "Level", "Trend", "Per week"},
            new Class<?>[]{String.class, String.class, Long.class, Double.class, String.class, String.class, Double.class});
    private final RowTableModel storeModel = new RowTableModel(
            new String[]{"Store", "Sold", "Per day", "Against average"},
            new Class<?>[]{String.class, Long.class, Double.class, Double.class});
    private final RowTableModel shortageModel = new RowTableModel(
            new String[]{"Store", "Product", "In stock", "Per day", "Days left", "Requested", "At centres", "Help"},
            new Class<?>[]{String.class, String.class, Integer.class, Double.class, Double.class, Long.class, Long.class, String.class});
    private final RowTableModel increaseModel = new RowTableModel(
            new String[]{"Store", "Product", "From day", "To day", "Sold", "Usually", "Times"},
            new Class<?>[]{String.class, String.class, Integer.class, Integer.class, Long.class, Double.class, Double.class});
    private final RowTableModel weekdayModel = new RowTableModel(
            new String[]{"Day", "Sold per day", "Against average"},
            new Class<?>[]{String.class, Double.class, Double.class});

    private final JTable productTable = new JTable(productModel);
    private final JTable storeTable = new JTable(storeModel);
    private final JTable shortageTable = new JTable(shortageModel);
    private final JTable increaseTable = new JTable(increaseModel);
    private final JTable weekdayTable = new JTable(weekdayModel);
    private List<Key> keys = List.of(); // one for each row of the table being shown
    private String shownView = null;    // which view the keys belong to

    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultPanel = new JPanel(resultCards);

    // chart
    private final JLabel chartTitle = new JLabel();
    private final JLabel chartSubtitle = new JLabel();
    private final BarChart chart = new BarChart();
    private final RowTableModel valueModel = new RowTableModel(new String[]{"When", "Units"},
            new Class<?>[]{String.class, Double.class});
    private final JTable valueTable = new JTable(valueModel);
    private final CardLayout detailCards = new CardLayout();
    private final JPanel detailPanel = new JPanel(detailCards);

    public DemandPanel() {
        add(buildFilterBar(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildResultPanel(), buildDetailPanel());
        split.setResizeWeight(1.0);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        noteLabel.setFont(Theme.SMALL);
        noteLabel.setForeground(Theme.MUTED);
        add(noteLabel, BorderLayout.SOUTH);
    }

    public void setNetwork(SupermarketNetwork network, RequestManager manager) {
        this.network = network;
        this.analyzer = new DemandAnalyzer(network, manager);

        // nothing from the old network can stay, its stores might not exist in this one
        keys = List.of();
        for (JTable table : tables()) {
            ((RowTableModel) table.getModel()).setRows(List.of());
            table.getRowSorter().setSortKeys(null);
        }
        markStale();
    }

    private List<JTable> tables() {
        return List.of(productTable, storeTable, shortageTable, increaseTable, weekdayTable);
    }

    private JTable currentTable() {
        return tables().get(viewBox.getSelectedIndex());
    }

    // ==================== VIEWS ====================

    private JPanel buildFilterBar() {
        JLabel viewLabel = new JLabel("Show");
        viewLabel.setLabelFor(viewBox);
        viewBox.addActionListener(e -> refresh());

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.GAP_M, 0));
        bar.add(viewLabel);
        bar.add(viewBox);
        bar.add(summaryLabel);
        return bar;
    }

    @Override
    protected void refresh() {
        if (analyzer == null) return;

        String view = (String) viewBox.getSelectedItem();
        Key selected = view.equals(shownView) ? selectedKey() : null;
        shownView = view;
        List<Key> newKeys = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();

        switch (view) {
            case PRODUCTS -> fillProducts(rows, newKeys);
            case STORES -> fillStores(rows, newKeys);
            case SHORTAGES -> fillShortages(rows, newKeys);
            case INCREASES -> fillIncreases(rows, newKeys);
            default -> fillWeekdays(rows, newKeys);
        }

        keys = newKeys;
        ((RowTableModel) currentTable().getModel()).setRows(rows);
        resultCards.show(resultPanel, rows.isEmpty() ? "no " + view : view);
        select(selected);
        showDetails();
    }

    private void fillProducts(List<Object[]> rows, List<Key> newKeys) {
        for (ProductDemand product : analyzer.products()) {
            Product details = network.getProduct(product.productId());
            newKeys.add(new Key(null, product.productId()));
            rows.add(new Object[]{details.getName(), details.getCategory(), product.units(), product.perDay(),
                    labelFor(product.level()), labelFor(product.trend()),
                    product.trend() == Trend.UNKNOWN ? null : product.weeklyChange() * 100});
        }
        summaryLabel.setText("Highest: " + names(analyzer.highest(3)) + ". Lowest: " + names(analyzer.lowest(3)) + ".");
        noteLabel.setText("Sold in the last " + network.getDemand().windowDays() + " days. "
                + "High and Low are the top and bottom fifth. Rising and Falling are 3% or more a week.");
    }

    private void fillStores(List<Object[]> rows, List<Key> newKeys) {
        List<StoreDemand> stores = analyzer.stores();
        for (StoreDemand store : stores) {
            newKeys.add(new Key(store.storeId(), null));
            rows.add(new Object[]{storeName(store.storeId()), store.units(), store.perDay(), store.againstAverage() * 100});
        }
        summaryLabel.setText(stores.isEmpty() ? " " : "Busiest: " + storeName(stores.get(0).storeId())
                + ". Quietest: " + storeName(stores.get(stores.size() - 1).storeId()) + ".");
        noteLabel.setText("Sold in the last " + network.getDemand().windowDays() + " days, all products together.");
    }

    private void fillShortages(List<Object[]> rows, List<Key> newKeys) {
        int out = 0;
        for (ShortageRisk risk : analyzer.shortages()) {
            if (risk.stock() == 0) out++;
            newKeys.add(new Key(risk.storeId(), risk.productId()));
            rows.add(new Object[]{storeName(risk.storeId()), productName(risk.productId()), risk.stock(), risk.perDay(),
                    risk.daysLeft(), risk.onOrder(), risk.centreStock(),
                    risk.onOrder() == 0 ? NOT_REQUESTED : risk.centreStock() == 0 ? NO_STOCK : CAN_SEND});
        }
        summaryLabel.setText(String.format("%,d likely to run out within %.0f days, %,d already have.",
                rows.size() - out, DemandAnalyzer.SHORTAGE_DAYS, out));
        noteLabel.setText("Per day is the faster of the last 7 and 28 days. "
                + "It can be too low where a store was out of stock, because nothing could be sold.");
    }

    private void fillIncreases(List<Object[]> rows, List<Key> newKeys) {
        int ongoing = 0;
        for (Increase increase : analyzer.increases()) {
            if (increase.endDay() == network.getCurrentDay() - 1) ongoing++;
            newKeys.add(new Key(increase.storeId(), increase.productId()));
            rows.add(new Object[]{storeName(increase.storeId()), productName(increase.productId()),
                    increase.startDay(), increase.endDay(), increase.sold(), increase.usual(), increase.times()});
        }
        summaryLabel.setText(String.format("%,d in the last 14 days, %,d still going yesterday.", rows.size(), ongoing));
        noteLabel.setText("At least double the usual sales for that weekday, and 5 units more, for 2 days or longer. "
                + "Slow sellers are often missed.");
    }

    private void fillWeekdays(List<Object[]> rows, List<Key> newKeys) {
        WeekdayDemand busiest = null;
        for (WeekdayDemand weekday : analyzer.weekdays()) {
            if (busiest == null || weekday.perDay() > busiest.perDay()) busiest = weekday;
            newKeys.add(new Key(null, null));
            rows.add(new Object[]{WEEKDAY_NAMES[weekday.weekday()], weekday.perDay(), weekday.againstAverage() * 100});
        }
        summaryLabel.setText(busiest == null ? " " : "Busiest: " + WEEKDAY_NAMES[busiest.weekday()] + ".");
        noteLabel.setText("Whole weeks from the last " + CHART_DAYS + " days, every store and product together.");
    }

    // ==================== RESULTS ====================

    private JPanel buildResultPanel() {
        String[] views = {PRODUCTS, STORES, SHORTAGES, INCREASES, WEEKDAYS};
        String[] empty = {"There are no products to show.", "There are no stores to show.",
                "Every store has at least 3 days of stock.", "No store sold far more than usual in the last 14 days.",
                "This needs at least a full week of sales."};

        int[][] widths = {{170, 100, 70, 70, 60, 70, 85}, {170, 90, 90, 120}, {110, 140, 75, 70, 80, 85, 85, 110},
                {110, 150, 75, 70, 65, 75, 65}, {130, 110, 120}};

        for (int i = 0; i < views.length; i++) {
            JTable table = tables().get(i);
            Tables.setUpList(table, views[i], widths[i]);
            table.getSelectionModel().addListSelectionListener(e -> {
                if (!e.getValueIsAdjusting() && table == currentTable()) showDetails();
            });
            resultPanel.add(new JScrollPane(table), views[i]);
            resultPanel.add(Theme.emptyState("Nothing to show", empty[i], 260), "no " + views[i]);
        }

        productTable.getColumnModel().getColumn(6).setCellRenderer(new NumberRenderer("%+.1f%%"));
        storeTable.getColumnModel().getColumn(3).setCellRenderer(new NumberRenderer("%+.1f%%"));
        weekdayTable.getColumnModel().getColumn(2).setCellRenderer(new NumberRenderer("%+.1f%%"));
        increaseTable.getColumnModel().getColumn(6).setCellRenderer(new NumberRenderer("%.1fx"));
        shortageTable.getColumnModel().getColumn(7).setCellRenderer(new ColourRenderer(Object::toString,
                help -> help.equals(CAN_SEND) ? Theme.OK : help.equals(NOT_REQUESTED) ? Theme.WARNING : Theme.DANGER));
        return resultPanel;
    }

    private Key selectedKey() {
        int row = currentTable().getSelectedRow();
        if (row == -1) return null;
        int modelRow = currentTable().convertRowIndexToModel(row);
        return modelRow < keys.size() ? keys.get(modelRow) : null;
    }

    private void select(Key wanted) {
        int row = wanted == null ? -1 : keys.indexOf(wanted);
        if (row == -1) return;
        int viewRow = currentTable().convertRowIndexToView(row);
        currentTable().setRowSelectionInterval(viewRow, viewRow);
        currentTable().scrollRectToVisible(currentTable().getCellRect(viewRow, 0, true));
    }

    // ==================== CHART ====================

    private JPanel buildDetailPanel() {
        chartTitle.setFont(Theme.HEADING);
        chartSubtitle.setForeground(Theme.MUTED);

        JPanel heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(chartTitle);
        heading.add(Box.createVerticalStrut(Theme.GAP_S));
        heading.add(chartSubtitle);

        JPanel details = new JPanel(new BorderLayout(0, Theme.GAP_M));
        details.setBorder(BorderFactory.createEmptyBorder(0, Theme.GAP_L, 0, 0));
        JPanel top = new JPanel(new BorderLayout(0, Theme.GAP_M));
        top.add(heading, BorderLayout.NORTH);
        top.add(chart, BorderLayout.CENTER);
        details.add(top, BorderLayout.NORTH);

        // the same numbers as the chart, for reading exactly or without a mouse
        Tables.setUpList(valueTable, "Chart values", 120, 100);
        valueTable.setRowSorter(null);
        valueTable.setDefaultRenderer(Double.class, new NumberRenderer("%,.0f"));
        details.add(new JScrollPane(valueTable), BorderLayout.CENTER);

        detailPanel.add(Theme.emptyState("Nothing selected", "Select a row to see its sales over time.", 180), "empty");
        detailPanel.add(details, "details");
        detailPanel.setPreferredSize(new Dimension(310, 0));
        detailPanel.setMinimumSize(new Dimension(250, 0));
        return detailPanel;
    }

    private void showDetails() {
        String view = (String) viewBox.getSelectedItem();
        Key key = selectedKey();

        // the days of the week are one picture, so nothing has to be selected
        if (view.equals(WEEKDAYS) && !keys.isEmpty()) {
            showWeekdayChart();
        } else if (key == null) {
            detailCards.show(detailPanel, "empty");
        } else if (view.equals(PRODUCTS)) {
            showWeeks(productName(key.productId()), network.getDemand().getProductSeries(key.productId()));
        } else if (view.equals(STORES)) {
            showWeeks(storeName(key.storeId()), network.getDemand().getStoreSeries(key.storeId()));
        } else {
            showDays(productName(key.productId()) + ", " + storeName(key.storeId()),
                    network.getDemand().getSeries(key.storeId(), key.productId()));
        }
    }

    private void showWeeks(String title, DaySeries series) {
        int weeks = Math.min(CHART_WEEKS, network.getCurrentDay() / 7);
        double[] totals = analyzer.weeklyTotals(series, weeks);
        List<BarChart.Bar> bars = new ArrayList<>();
        for (int i = 0; i < weeks; i++) {
            bars.add(new BarChart.Bar("Day " + (network.getCurrentDay() - 7 * (weeks - i)), totals[i]));
        }
        showChart(title, "Units sold each week, by first day", bars);
    }

    private void showDays(String title, DaySeries series) {
        int today = network.getCurrentDay();
        List<BarChart.Bar> bars = new ArrayList<>();
        for (int day = Math.max(0, today - CHART_DAYS); day < today; day++) {
            bars.add(new BarChart.Bar("Day " + day, series.get(day)));
        }
        showChart(title, "Units sold each day", bars);
    }

    private void showWeekdayChart() {
        List<BarChart.Bar> bars = new ArrayList<>();
        for (WeekdayDemand weekday : analyzer.weekdays()) {
            bars.add(new BarChart.Bar(WEEKDAY_NAMES[weekday.weekday()].substring(0, 3), weekday.perDay()));
        }
        showChart("All stores and products", "Average units sold", bars);
    }

    private void showChart(String title, String subtitle, List<BarChart.Bar> bars) {
        chartTitle.setText(title);
        chartSubtitle.setText(bars.isEmpty() ? "No full weeks of sales yet" : subtitle);
        chart.setBars(title, bars);

        List<Object[]> rows = new ArrayList<>();
        for (BarChart.Bar bar : bars) {
            rows.add(new Object[]{bar.label(), bar.value()});
        }
        valueModel.setRows(rows);
        detailCards.show(detailPanel, "details");
    }

    // ==================== LABELS ====================

    private String names(List<Product> products) {
        List<String> names = new ArrayList<>();
        for (Product product : products) {
            names.add(product.getName());
        }
        return String.join(", ", names);
    }

    private String storeName(String storeId) { return network.getStore(storeId).getName(); }
    private String productName(String productId) { return network.getProduct(productId).getName(); }

    private static String labelFor(Level level) {
        return switch (level) {
            case HIGH -> "High";
            case NORMAL -> "Normal";
            case LOW -> "Low";
        };
    }

    private static String labelFor(Trend trend) {
        return switch (trend) {
            case RISING -> "Rising";
            case STEADY -> "Steady";
            case FALLING -> "Falling";
            case UNKNOWN -> "Unknown";
        };
    }
}
