package supermarket.ui;

import supermarket.algorithms.MergeSort;
import supermarket.model.DistributionCentre;
import supermarket.model.Location;
import supermarket.model.Product;
import supermarket.model.StockRecord;
import supermarket.model.StockStatus;
import supermarket.model.Store;
import supermarket.service.ProductSearch;
import supermarket.service.SearchResult;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// browse and search stock, and see which centres hold a product
public class InventoryPanel extends LivePanel {

    private static final String ALL_STORES = "ALL_STORES";
    private static final String ALL_CENTRES = "ALL_CENTRES";
    private static final String ALL_CATEGORIES = "All categories";

    private SupermarketNetwork network;
    private ProductSearch search;
    private boolean loading = false; // stops filters firing while the dropdowns are refilled

    // filters
    private final JComboBox<Option> locationBox = new JComboBox<>();
    private final JComboBox<String> categoryBox = new JComboBox<>();
    private final JTextField searchField = new JTextField(12);
    private final JCheckBox lowStockBox = new JCheckBox("Low or out of stock");
    private final JLabel countLabel = new JLabel(" ");

    // table
    private final StockTableModel stockModel = new StockTableModel();
    private final JTable stockTable = new JTable(stockModel);
    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultPanel = new JPanel(resultCards);

    // details
    private final JLabel productLabel = new JLabel();
    private final JLabel productInfoLabel = new JLabel();
    private final JLabel centreTotalLabel = new JLabel();
    private final RowTableModel centreModel = new RowTableModel(new String[]{"Centre", "Units", "Distance"},
            new Class<?>[]{String.class, Integer.class, Double.class});
    private final JTable centreTable = new JTable(centreModel);
    private final CardLayout detailCards = new CardLayout();
    private final JPanel detailPanel = new JPanel(detailCards);

    public InventoryPanel() {
        add(buildFilterBar(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildResultPanel(), buildDetailPanel());
        split.setResizeWeight(1.0); // extra width goes to the table
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        countLabel.setFont(Theme.SMALL);
        countLabel.setForeground(Theme.MUTED);
        add(countLabel, BorderLayout.SOUTH);
    }

    public void setNetwork(SupermarketNetwork network) {
        this.network = network;
        this.search = new ProductSearch(network);

        loading = true;
        locationBox.removeAllItems();
        locationBox.addItem(new Option(ALL_STORES, "All stores"));
        locationBox.addItem(new Option(ALL_CENTRES, "All distribution centres"));
        for (DistributionCentre centre : network.getCentres()) {
            locationBox.addItem(Option.of(centre));
        }
        for (Store store : network.getStores()) {
            locationBox.addItem(Option.of(store));
        }

        categoryBox.removeAllItems();
        categoryBox.addItem(ALL_CATEGORIES);
        for (String category : network.getCategories()) {
            categoryBox.addItem(category);
        }
        loading = false;

        clearFilters();
    }

    // ==================== FILTERS ====================

    private JPanel buildFilterBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.GAP_M, 0));

        // wait for a pause in typing before searching
        Timer searchTimer = new Timer(150, e -> refresh());
        searchTimer.setRepeats(false);
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { searchTimer.restart(); }
            public void removeUpdate(DocumentEvent e) { searchTimer.restart(); }
            public void changedUpdate(DocumentEvent e) { searchTimer.restart(); }
        });

        locationBox.addActionListener(e -> refresh());
        categoryBox.addActionListener(e -> refresh());
        lowStockBox.addActionListener(e -> refresh());

        JButton clearBtn = new JButton("Clear filters");
        clearBtn.addActionListener(e -> clearFilters());

        JLabel searchLabel = new JLabel("Product");
        searchLabel.setLabelFor(searchField);
        searchField.setToolTipText("Product name or id, the start of any word works");
        JLabel locationLabel = new JLabel("Location");
        locationLabel.setLabelFor(locationBox);
        categoryBox.getAccessibleContext().setAccessibleName("Category");

        bar.add(searchLabel);
        bar.add(searchField);
        bar.add(locationLabel);
        bar.add(locationBox);
        bar.add(categoryBox);
        bar.add(lowStockBox);
        bar.add(clearBtn);
        return bar;
    }

    private void clearFilters() {
        loading = true;
        searchField.setText("");
        if (locationBox.getItemCount() > 0) locationBox.setSelectedIndex(0);
        if (categoryBox.getItemCount() > 0) categoryBox.setSelectedIndex(0);
        lowStockBox.setSelected(false);
        stockTable.getRowSorter().setSortKeys(null);
        loading = false;
        refresh();
    }

    @Override
    protected void refresh() {
        if (loading || network == null) return;

        String selected = ((Option) locationBox.getSelectedItem()).id();
        String category = categoryBox.getSelectedIndex() <= 0 ? null : (String) categoryBox.getSelectedItem();

        // search gives every matching product its position, best match first
        Map<String, Integer> position = new HashMap<>();
        for (SearchResult result : search.search(searchField.getText(), category)) {
            position.put(result.product().getProductId(), position.size());
        }

        List<StockRecord> shown = new ArrayList<>();
        for (StockRecord record : candidates(selected)) {
            if (!position.containsKey(record.getProductId())) continue;
            if (lowStockBox.isSelected() && !record.isLowStock()) continue;
            shown.add(record);
        }

        // best product match first, then by location
        MergeSort.sort(shown, Comparator.<StockRecord>comparingInt(r -> position.get(r.getProductId()))
                .thenComparing(StockRecord::getLocationId));

        int selectedRow = stockTable.getSelectedRow();
        StockRecord selectedRecord = selectedRow == -1 ? null
                : stockModel.getRecord(stockTable.convertRowIndexToModel(selectedRow));

        stockModel.setRecords(network, shown);
        resultCards.show(resultPanel, shown.isEmpty() ? "empty" : "table");
        countLabel.setText(String.format("%,d stock records", shown.size()));

        // keep the same one selected, records are never replaced so it can be compared directly
        int index = selectedRecord == null ? -1 : shown.indexOf(selectedRecord);
        if (index != -1) {
            int viewRow = stockTable.convertRowIndexToView(index);
            stockTable.setRowSelectionInterval(viewRow, viewRow);
        }
        showDetails();
    }

    private List<StockRecord> candidates(String selected) {
        List<StockRecord> records = new ArrayList<>();

        if (selected.equals(ALL_STORES)) {
            // low stock is already indexed so theres no need to go through every store
            if (lowStockBox.isSelected()) {
                records.addAll(network.getLowStock());
            } else {
                for (Store store : network.getStores()) records.addAll(store.getStockRecords());
            }
        } else if (selected.equals(ALL_CENTRES)) {
            for (DistributionCentre centre : network.getCentres()) records.addAll(centre.getStockRecords());
        } else {
            records.addAll(network.getLocation(selected).getStockRecords());
        }
        return records;
    }

    // ==================== RESULTS ====================

    private JPanel buildResultPanel() {
        // names get the room, numbers dont need it
        Tables.setUpList(stockTable, "Stock", 150, 190, 110, 80, 90, 110);
        stockTable.setDefaultRenderer(StockStatus.class, new ColourRenderer(
                status -> Theme.labelFor((StockStatus) status), status -> Theme.colourFor((StockStatus) status)));
        stockTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showDetails();
        });

        resultPanel.add(new JScrollPane(stockTable), "table");
        resultPanel.add(Theme.emptyState("No stock matches",
                "Nothing fits these filters. Try a shorter search, another location, or press Clear filters."), "empty");
        return resultPanel;
    }

    // ==================== DETAILS ====================

    private JPanel buildDetailPanel() {
        JPanel details = new JPanel(new BorderLayout(0, Theme.GAP_M));
        details.setBorder(BorderFactory.createEmptyBorder(0, Theme.GAP_L, 0, 0));

        JPanel heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        productLabel.setFont(Theme.HEADING);
        productInfoLabel.setForeground(Theme.MUTED);
        heading.add(productLabel);
        heading.add(Box.createVerticalStrut(Theme.GAP_S));
        heading.add(productInfoLabel);
        heading.add(Box.createVerticalStrut(Theme.GAP_L));
        heading.add(centreTotalLabel);
        details.add(heading, BorderLayout.NORTH);

        Tables.setUpDetails(centreTable, "Centres holding this product", 120, 70, 80);
        JPanel top = new JPanel(new BorderLayout());
        top.add(new JScrollPane(centreTable), BorderLayout.NORTH);
        details.add(top, BorderLayout.CENTER);

        detailPanel.add(Theme.emptyState("No product selected",
                "Select a row to see which centres hold it.", 180), "empty");
        detailPanel.add(details, "details");
        detailPanel.setPreferredSize(new Dimension(290, 0));
        detailPanel.setMinimumSize(new Dimension(220, 0));
        return detailPanel;
    }

    private void showDetails() {
        int row = stockTable.getSelectedRow();
        if (row == -1) {
            detailCards.show(detailPanel, "empty");
            return;
        }

        StockRecord record = stockModel.getRecord(stockTable.convertRowIndexToModel(row));
        Product product = network.getProduct(record.getProductId());
        Location location = network.getLocation(record.getLocationId());

        productLabel.setText(product.getName());
        productInfoLabel.setText(product.getProductId() + ", " + product.getCategory()
                + (product.isAvailable() ? "" : ", unavailable"));
        productInfoLabel.setForeground(product.isAvailable() ? Theme.MUTED : Theme.DANGER);

        long total = network.getCentreTotal(product.getProductId());
        centreTotalLabel.setText(total == 0 ? "No centre has any in stock"
                : String.format("%,d units across all centres", total));
        centreTotalLabel.setForeground(total == 0 ? Theme.DANGER : UIManager.getColor("Label.foreground"));

        // closest first from a store, most stock first from a centre
        List<DistributionCentre> centres = network.getCentresWithStock(product.getProductId());
        boolean fromStore = location instanceof Store;
        if (fromStore) {
            MergeSort.sort(centres, Comparator.comparingDouble(location::distanceTo));
        }

        List<Object[]> rows = new ArrayList<>();
        for (DistributionCentre centre : centres) {
            rows.add(new Object[]{centre.getName(), centre.getQuantity(product.getProductId()),
                    fromStore ? location.distanceTo(centre) : null});
        }
        centreModel.setRows(rows);
        Tables.fitHeight(centreTable);
        detailCards.show(detailPanel, "details");
    }
}
