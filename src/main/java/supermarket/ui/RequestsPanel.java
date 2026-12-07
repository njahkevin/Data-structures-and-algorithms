package supermarket.ui;

import supermarket.events.EventService;
import supermarket.model.Product;
import supermarket.model.ReplenishmentRequest;
import supermarket.model.RequestStatus;
import supermarket.model.Store;
import supermarket.service.PriorityCalculator;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// requests in priority order, why they are in that order, and the actions on them
public class RequestsPanel extends LivePanel {

    private static final String OPEN = "Open";
    private static final String ALL = "All statuses";

    private SupermarketNetwork network;
    private RequestManager manager;
    private EventService events; // changes go through here so they get logged
    private final Runnable onChange; // lets the main window refresh every screen
    private boolean loading = false;

    // filters
    private final JComboBox<String> statusBox = new JComboBox<>();
    private final JComboBox<Option> storeBox = new JComboBox<>();
    private final JCheckBox urgentBox = new JCheckBox("Urgent only");

    // table
    private final RequestTableModel requestModel = new RequestTableModel();
    private final JTable requestTable = new JTable(requestModel);
    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultPanel = new JPanel(resultCards);
    private final JLabel countLabel = new JLabel(" ");

    // details
    private final JLabel requestLabel = new JLabel();
    private final JLabel productLabel = new JLabel();
    private final JLabel sentLabel = new JLabel();
    private final JLabel scoreLabel = new JLabel();
    private final RowTableModel factorModel = new RowTableModel(new String[]{"Factor", "Why", "Points"},
            new Class<?>[]{String.class, String.class, Double.class});
    private final JTable factorTable = new JTable(factorModel);
    private final JScrollPane factorScroll = new JScrollPane(factorTable);
    private final CardLayout detailCards = new CardLayout();
    private final JPanel detailPanel = new JPanel(detailCards);

    // actions
    private final JButton urgentBtn = new JButton("Mark urgent");
    private final JButton cancelBtn = new JButton("Cancel request");

    public RequestsPanel(Runnable onChange) {
        this.onChange = onChange;
        add(buildFilterBar(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildResultPanel(), buildDetailPanel());
        split.setResizeWeight(1.0);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        add(buildActionBar(), BorderLayout.SOUTH);
    }

    public void setNetwork(SupermarketNetwork network, RequestManager manager, EventService events) {
        this.network = network;
        this.manager = manager;
        this.events = events;

        loading = true;
        storeBox.removeAllItems();
        storeBox.addItem(new Option(null, "All stores"));
        for (Store store : network.getStores()) {
            storeBox.addItem(Option.of(store));
        }
        loading = false;

        // request ids repeat between networks, so the old selection means nothing here
        requestTable.clearSelection();
        clearFilters();
    }

    // ==================== FILTERS ====================

    private JPanel buildFilterBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.GAP_M, 0));

        statusBox.addItem(OPEN);
        statusBox.addItem(ALL);
        for (RequestStatus status : RequestStatus.values()) {
            statusBox.addItem(Theme.labelFor(status));
        }

        statusBox.addActionListener(e -> refresh());
        storeBox.addActionListener(e -> refresh());
        urgentBox.addActionListener(e -> refresh());

        JButton clearBtn = new JButton("Clear filters");
        clearBtn.addActionListener(e -> clearFilters());

        JLabel statusLabel = new JLabel("Status");
        statusLabel.setLabelFor(statusBox);
        JLabel storeLabel = new JLabel("Store");
        storeLabel.setLabelFor(storeBox);

        bar.add(statusLabel);
        bar.add(statusBox);
        bar.add(storeLabel);
        bar.add(storeBox);
        bar.add(urgentBox);
        bar.add(clearBtn);
        return bar;
    }

    private void clearFilters() {
        loading = true;
        statusBox.setSelectedIndex(0);
        if (storeBox.getItemCount() > 0) storeBox.setSelectedIndex(0);
        urgentBox.setSelected(false);
        requestTable.getRowSorter().setSortKeys(null);
        loading = false;
        refresh();
    }

    @Override
    protected void refresh() {
        if (loading || manager == null) return;
        ReplenishmentRequest selected = selectedRequest();

        // rank is the place in the whole queue, so filtering doesnt change it
        List<ReplenishmentRequest> open = manager.getOpenInOrder();
        Map<String, Integer> ranks = new HashMap<>();
        for (ReplenishmentRequest request : open) {
            ranks.put(request.getRequestId(), ranks.size() + 1);
        }

        // open ones in priority order, then closed ones
        List<ReplenishmentRequest> candidates = new ArrayList<>(open);
        for (ReplenishmentRequest request : manager.getAll()) {
            if (!request.isOpen()) candidates.add(request);
        }

        List<ReplenishmentRequest> shown = new ArrayList<>();
        for (ReplenishmentRequest request : candidates) {
            if (matchesFilters(request)) shown.add(request);
        }

        requestModel.setRequests(network, manager, shown, ranks);
        resultCards.show(resultPanel, shown.isEmpty() ? "empty" : "table");
        countLabel.setText(String.format("%,d shown, %,d open in total", shown.size(), open.size()));
        select(selected);
        showDetails();
    }

    private boolean matchesFilters(ReplenishmentRequest request) {
        String status = (String) statusBox.getSelectedItem();
        String storeId = ((Option) storeBox.getSelectedItem()).id();

        if (status.equals(OPEN) && !request.isOpen()) return false;
        if (!status.equals(OPEN) && !status.equals(ALL)
                && !status.equals(Theme.labelFor(request.getStatus()))) return false;
        if (storeId != null && !storeId.equals(request.getStoreId())) return false;
        return !urgentBox.isSelected() || request.isUrgent();
    }

    // ==================== RESULTS ====================

    private JPanel buildResultPanel() {
        Tables.setUpList(requestTable, "Requests", 56, 70, 120, 190, 60, 100, 60, 80, 66);
        requestTable.setDefaultRenderer(RequestStatus.class, new ColourRenderer(
                status -> Theme.labelFor((RequestStatus) status), status -> Theme.colourFor((RequestStatus) status)));
        requestTable.getColumnModel().getColumn(RequestTableModel.URGENT_COLUMN).setCellRenderer(
                new ColourRenderer(Object::toString, urgent -> Theme.DANGER));

        // stored as a number so it sorts properly, shown as words
        requestTable.getColumnModel().getColumn(RequestTableModel.DUE_COLUMN).setCellRenderer(new ColourRenderer(
                days -> PriorityCalculator.describeDaysLeft((Integer) days),
                days -> (Integer) days < 0 ? Theme.DANGER : null));
        requestTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showDetails();
        });

        // names can be cut short in a small window (hovering shows them), these cant
        int[][] fixed = {{0, 56}, {1, 66}, {4, 56}, {RequestTableModel.DUE_COLUMN, 94}, {RequestTableModel.URGENT_COLUMN, 56},
                {7, 72}, {8, 62}};
        for (int[] column : fixed) {
            requestTable.getColumnModel().getColumn(column[0]).setMinWidth(column[1]);
            requestTable.getColumnModel().getColumn(column[0]).setMaxWidth(column[1] + 30);
        }

        resultPanel.add(new JScrollPane(requestTable), "table");
        resultPanel.add(Theme.emptyState("No requests match",
                "Nothing fits these filters. Press Clear filters to see every open request.", 260), "empty");
        return resultPanel;
    }

    private ReplenishmentRequest selectedRequest() {
        int row = requestTable.getSelectedRow();
        return row == -1 ? null : requestModel.getRequest(requestTable.convertRowIndexToModel(row));
    }

    private void select(ReplenishmentRequest request) {
        int row = request == null ? -1 : requestModel.rowOf(request.getRequestId());
        if (row == -1) return;

        int viewRow = requestTable.convertRowIndexToView(row);
        requestTable.setRowSelectionInterval(viewRow, viewRow);
        requestTable.scrollRectToVisible(requestTable.getCellRect(viewRow, 0, true));
    }

    // ==================== DETAILS ====================

    private JPanel buildDetailPanel() {
        JPanel details = new JPanel(new BorderLayout(0, Theme.GAP_M));
        details.setBorder(BorderFactory.createEmptyBorder(0, Theme.GAP_L, 0, 0));

        JPanel heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        requestLabel.setFont(Theme.HEADING);
        productLabel.setForeground(Theme.MUTED);
        heading.add(requestLabel);
        heading.add(Box.createVerticalStrut(Theme.GAP_S));
        heading.add(productLabel);
        heading.add(Box.createVerticalStrut(Theme.GAP_L));
        heading.add(sentLabel);
        heading.add(Box.createVerticalStrut(Theme.GAP_S));
        heading.add(scoreLabel);
        details.add(heading, BorderLayout.NORTH);

        Tables.setUpDetails(factorTable, "Why it has this score", 75, 178, 56);
        JPanel top = new JPanel(new BorderLayout());
        top.add(factorScroll, BorderLayout.NORTH);
        details.add(top, BorderLayout.CENTER);

        detailPanel.add(Theme.emptyState("No request selected",
                "Select a row to see why it has its place in the queue.", 180), "empty");
        detailPanel.add(details, "details");
        detailPanel.setPreferredSize(new Dimension(325, 0));
        detailPanel.setMinimumSize(new Dimension(260, 0));
        return detailPanel;
    }

    private void showDetails() {
        ReplenishmentRequest request = selectedRequest();
        boolean open = request != null && request.isOpen();

        urgentBtn.setEnabled(open);
        cancelBtn.setEnabled(open);
        urgentBtn.setText(open && request.isUrgent() ? "Remove urgent" : "Mark urgent");

        if (request == null) {
            detailCards.show(detailPanel, "empty");
            return;
        }

        requestLabel.setText(request.getRequestId() + ", " + network.getStore(request.getStoreId()).getName());
        productLabel.setText(network.getProduct(request.getProductId()).getName());
        sentLabel.setText(String.format("%,d of %,d sent", request.getQuantityFulfilled(), request.getQuantityRequested()));

        List<Object[]> rows = new ArrayList<>();
        if (open) {
            scoreLabel.setText(String.format("Priority score %.1f", manager.getScore(request.getRequestId()).total()));
            for (PriorityCalculator.Factor factor : manager.explain(request.getRequestId())) {
                rows.add(new Object[]{factor.name(), factor.reason(), factor.points()});
            }
        } else {
            scoreLabel.setText(Theme.labelFor(request.getStatus()) + ", no longer in the queue");
        }
        factorModel.setRows(rows);
        Tables.fitHeight(factorTable);
        factorScroll.setVisible(open); // a closed request has no score to explain
        detailCards.show(detailPanel, "details");
    }

    // ==================== ACTIONS ====================

    private JPanel buildActionBar() {
        JButton newBtn = new JButton("New request...");
        newBtn.addActionListener(e -> showNewRequestDialog());
        urgentBtn.addActionListener(e -> toggleUrgent());
        cancelBtn.addActionListener(e -> cancelSelected());
        urgentBtn.setEnabled(false);
        cancelBtn.setEnabled(false);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.GAP_M, 0));
        buttons.add(cancelBtn);
        buttons.add(urgentBtn);
        buttons.add(newBtn);

        countLabel.setFont(Theme.SMALL);
        countLabel.setForeground(Theme.MUTED);

        JPanel bar = new JPanel(new BorderLayout());
        bar.add(countLabel, BorderLayout.WEST);
        bar.add(buttons, BorderLayout.EAST);
        return bar;
    }

    private void showNewRequestDialog() {
        JComboBox<Option> newStoreBox = new JComboBox<>();
        for (Store store : network.getStores()) {
            newStoreBox.addItem(Option.of(store));
        }
        JComboBox<Option> newProductBox = new JComboBox<>();
        for (Product product : network.getProducts()) {
            newProductBox.addItem(Option.of(product));
        }
        JTextField quantityField = new JTextField();
        JTextField daysField = new JTextField("7");
        JCheckBox newUrgentBox = new JCheckBox("Urgent");

        List<Dialogs.Field> fields = List.of(
                new Dialogs.Field("Store", newStoreBox),
                new Dialogs.Field("Product", newProductBox),
                new Dialogs.Field("Quantity", quantityField),
                new Dialogs.Field("Days until needed (0 is today)", daysField),
                new Dialogs.Field(null, newUrgentBox));

        ReplenishmentRequest[] created = new ReplenishmentRequest[1];
        boolean made = Dialogs.form(this, "New Request", null, "Create request", fields, form -> {
            String storeId = ((Option) newStoreBox.getSelectedItem()).id();
            String productId = ((Option) newProductBox.getSelectedItem()).id();
            int quantity = Dialogs.wholeNumber(quantityField, "Quantity", 1);
            int days = Dialogs.wholeNumber(daysField, "Days", 0);

            if (manager.hasOpenRequest(storeId, productId) && !Dialogs.confirm(form, "Already Requested",
                    "This store already has an open request for this product.", "Add another", "Go back")) {
                return false;
            }
            created[0] = events.createRequest(storeId, productId, quantity,
                    network.getCurrentDay() + days, newUrgentBox.isSelected());
            return true;
        });

        if (made) {
            clearFilters(); // or the new request could be hidden
            select(created[0]);
            onChange.run();
        }
    }

    private void toggleUrgent() {
        ReplenishmentRequest request = selectedRequest();
        if (request == null) return;

        events.setUrgent(request.getRequestId(), !request.isUrgent());
        onChange.run();
    }

    private void cancelSelected() {
        ReplenishmentRequest request = selectedRequest();
        if (request == null) return;

        boolean confirmed = Dialogs.confirm(this, "Cancel Request",
                String.format("Cancel %s? The %,d units still owed will not be sent.",
                        request.getRequestId(), request.getOutstanding()), "Cancel request", "Keep request");
        if (confirmed) {
            events.cancel(request.getRequestId());
            onChange.run();
        }
    }
}
