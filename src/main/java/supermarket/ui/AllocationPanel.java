package supermarket.ui;

import supermarket.allocation.AllocationMetrics;
import supermarket.allocation.AllocationPlan;
import supermarket.allocation.AllocationService;
import supermarket.allocation.Allocator;
import supermarket.allocation.FairShareAllocator;
import supermarket.allocation.FirstComeAllocator;
import supermarket.allocation.PriorityAllocator;
import supermarket.allocation.RequestOutcome;
import supermarket.events.EventService;
import supermarket.model.Allocation;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

// compares the strategies, previews what each one would send, and applies one
public class AllocationPanel extends LivePanel {

    private static final String PLAN = "Plan";
    private static final String HISTORY = "Already sent";

    private static final String IN_FULL = "In full";
    private static final String IN_PART = "In part";
    private static final String NOTHING = "Nothing";

    private static final String[] STRATEGY_HELP = {
            "How stock is shared out",
            "Units this would send, the same for every strategy",
            "Requests that would get everything they are owed",
            "Requests that would get some of what they are owed",
            "Requests that would get nothing",
            "Scarce products: units urgent requests would get, out of what they are owed",
            "Scarce products: the same for all requests, with each unit weighted by priority score",
            "Scarce products: 1 means every request gets the same percentage (Jain's index)",
            "Scarce products: percentage the worst off store would get",
            "Average distance per unit sent"
    };

    private final List<Allocator> allocators =
            List.of(new FirstComeAllocator(), new PriorityAllocator(), new FairShareAllocator());

    private SupermarketNetwork network;
    private RequestManager manager;
    private AllocationService service;
    private EventService events; // sending goes through here so it gets logged
    private final Runnable onChange; // lets the main window refresh every screen

    private final List<AllocationPlan> plans = new ArrayList<>(); // same order as allocators
    private List<RequestOutcome> shown = List.of();
    private boolean loading = false;

    // strategies
    private final RowTableModel strategyModel = new RowTableModel(
            new String[]{"Strategy", "Units sent", "In full", "In part", "Nothing", "Urgent filled", "By priority",
                    "Fairness", "Worst store", "Distance"},
            new Class<?>[]{String.class, Long.class, Integer.class, Integer.class, Integer.class, Double.class, Double.class,
                    Double.class, Double.class, Double.class});
    private final JTable strategyTable = new JTable(strategyModel);
    private final JLabel contestedLabel = new JLabel(" ");

    // filters
    private final JComboBox<String> viewBox = new JComboBox<>(new String[]{PLAN, HISTORY});
    private final JCheckBox contestedBox = new JCheckBox("Scarce products only");

    // plan and history
    private final RowTableModel outcomeModel = new RowTableModel(
            new String[]{"Rank", "Request", "Store", "Product", "Owed", "Would send", "Result"},
            new Class<?>[]{Integer.class, String.class, String.class, String.class, Integer.class, Integer.class, String.class});
    private final JTable outcomeTable = new JTable(outcomeModel);
    private final RowTableModel historyModel = new RowTableModel(
            new String[]{"Day", "Request", "Store", "Product", "From", "Units", "Why"},
            new Class<?>[]{Integer.class, String.class, String.class, String.class, String.class, Integer.class, String.class});
    private final JTable historyTable = new JTable(historyModel);
    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultPanel = new JPanel(resultCards);
    private final JLabel countLabel = new JLabel(" ");

    // details
    private final JLabel requestLabel = new JLabel();
    private final JLabel productLabel = new JLabel();
    private final JLabel sentLabel = new JLabel();
    private final JTextArea reasonArea = new JTextArea(3, 20);
    private final RowTableModel sourceModel = new RowTableModel(new String[]{"From", "Units", "Distance"},
            new Class<?>[]{String.class, Integer.class, Double.class});
    private final JTable sourceTable = new JTable(sourceModel);
    private final JScrollPane sourceScroll = new JScrollPane(sourceTable);
    private final CardLayout detailCards = new CardLayout();
    private final JPanel detailPanel = new JPanel(detailCards);

    private final JButton applyBtn = new JButton("Send stock...");

    public AllocationPanel(Runnable onChange) {
        this.onChange = onChange;
        add(buildTop(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildResultPanel(), buildDetailPanel());
        split.setResizeWeight(1.0);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);

        add(buildActionBar(), BorderLayout.SOUTH);
    }

    public void setNetwork(SupermarketNetwork network, RequestManager manager,
                           AllocationService service, EventService events) {
        this.network = network;
        this.manager = manager;
        this.service = service;
        this.events = events;

        // everything from the old network goes first, its stores might not exist in this one
        plans.clear();
        shown = List.of();
        outcomeModel.setRows(List.of());
        historyModel.setRows(List.of());
        outcomeTable.getRowSorter().setSortKeys(null);
        historyTable.getRowSorter().setSortKeys(null);
        viewBox.setSelectedItem(PLAN);
        contestedBox.setSelected(false);
        markStale();
    }

    @Override
    protected void refresh() {
        if (network == null) return;

        int strategy = Math.max(strategyTable.getSelectedRow(), 0);
        loading = true;
        plans.clear();
        List<Object[]> rows = new ArrayList<>();
        for (Allocator allocator : allocators) {
            AllocationPlan plan = allocator.plan(network, manager);
            plans.add(plan);
            rows.add(strategyRow(plan, AllocationMetrics.of(plan, network)));
        }
        strategyModel.setRows(rows);
        strategyTable.setRowSelectionInterval(strategy, strategy);
        loading = false;

        showSelected();
    }

    // ==================== STRATEGIES ====================

    private JPanel buildTop() {
        Tables.setUpList(strategyTable, "Strategies");
        strategyTable.setRowSorter(null); // always in the same order
        Tables.explainHeadings(strategyTable, STRATEGY_HELP);
        for (int percent : new int[]{5, 6, 8}) {
            strategyTable.getColumnModel().getColumn(percent).setCellRenderer(new NumberRenderer("%.0f%%"));
        }
        strategyTable.getColumnModel().getColumn(7).setCellRenderer(new NumberRenderer("%.2f"));
        strategyTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !loading) showSelected();
        });
        strategyTable.setPreferredScrollableViewportSize(
                new Dimension(0, strategyTable.getRowHeight() * allocators.size()));

        contestedLabel.setFont(Theme.SMALL);
        contestedLabel.setForeground(Theme.MUTED);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.GAP_M, 0));
        JLabel viewLabel = new JLabel("Show");
        viewLabel.setLabelFor(viewBox);
        viewBox.addActionListener(e -> showSelected());
        contestedBox.addActionListener(e -> showSelected());
        filters.add(viewLabel);
        filters.add(viewBox);
        filters.add(contestedBox);

        JPanel top = new JPanel(new BorderLayout(0, Theme.GAP_M));
        top.add(new JScrollPane(strategyTable), BorderLayout.NORTH);
        top.add(contestedLabel, BorderLayout.CENTER);
        top.add(filters, BorderLayout.SOUTH);
        return top;
    }

    // measures that dont mean anything yet are left out
    private Object[] strategyRow(AllocationPlan plan, AllocationMetrics metrics) {
        contestedLabel.setText(describeShortage(metrics));
        boolean contested = metrics.contested() > 0;
        return new Object[]{plan.strategy(), metrics.unitsSent(), metrics.full(), metrics.partial(), metrics.none(),
                contested ? metrics.urgentFilled() * 100 : null,
                contested ? metrics.priorityFilled() * 100 : null,
                contested ? metrics.fairness() : null,
                contested ? metrics.worstStore() * 100 : null,
                metrics.unitsSent() > 0 ? metrics.averageDistance() : null};
    }

    private static String describeShortage(AllocationMetrics metrics) {
        if (metrics.contested() > 0) {
            return String.format("The columns from Urgent filled to Worst store only count the %,d requests for "
                    + "scarce products. Everywhere else the strategies agree.", metrics.contested());
        }
        if (metrics.unitsOwed() == 0) return "No stock is owed.";
        if (metrics.unitsSent() == 0) return "The centres have nothing they can send of what is still owed.";
        return "Every product still owed has enough stock or none that can be sent, so the strategies agree.";
    }

    // ==================== RESULTS ====================

    private JPanel buildResultPanel() {
        Tables.setUpList(outcomeTable, "What this strategy would send", 62, 75, 105, 150, 65, 95, 80);
        outcomeTable.getColumnModel().getColumn(6).setCellRenderer(new ColourRenderer(Object::toString,
                result -> result.equals(IN_FULL) ? Theme.OK : result.equals(IN_PART) ? Theme.WARNING : Theme.DANGER));
        outcomeTable.getColumnModel().getColumn(0).setMinWidth(62);
        outcomeTable.getColumnModel().getColumn(1).setMinWidth(70);
        outcomeTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showDetails();
        });
        Tables.setUpList(historyTable, "Deliveries", 50, 70, 100, 140, 100, 65, 330);

        resultPanel.add(new JScrollPane(outcomeTable), "plan");
        resultPanel.add(new JScrollPane(historyTable), "history");
        resultPanel.add(Theme.emptyState("No open requests",
                "There is nothing to allocate until a store asks for stock.", 260), "noRequests");
        resultPanel.add(Theme.emptyState("Nothing to share out",
                "Every product still owed has enough stock for everyone, or none that can be sent.", 260), "noContested");
        resultPanel.add(Theme.emptyState("Nothing sent yet",
                "Choose a strategy and press Send stock to carry out its plan.", 260), "noHistory");
        return resultPanel;
    }

    private AllocationPlan selectedPlan() {
        int row = strategyTable.getSelectedRow();
        return row == -1 || row >= plans.size() ? null : plans.get(row);
    }

    private void showSelected() {
        AllocationPlan plan = selectedPlan();
        if (plan == null) return;

        boolean history = HISTORY.equals(viewBox.getSelectedItem());
        contestedBox.setEnabled(!history);
        applyBtn.setEnabled(plan.getUnitsSent() > 0);

        if (history) {
            showHistory();
        } else {
            showPlan(plan);
        }
        showDetails();
    }

    private void showPlan(AllocationPlan plan) {
        // keep the same request selected, so strategies can be compared on it
        RequestOutcome selected = selectedOutcome();

        List<RequestOutcome> matching = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (RequestOutcome outcome : plan.outcomes()) {
            if (contestedBox.isSelected() && !outcome.isContested()) continue;
            matching.add(outcome);
            rows.add(new Object[]{
                    outcome.rank(), outcome.requestId(),
                    network.getStore(outcome.storeId()).getName(),
                    network.getProduct(outcome.productId()).getName(),
                    outcome.owed(), outcome.sent(),
                    outcome.isFull() ? IN_FULL : outcome.isPartial() ? IN_PART : NOTHING
            });
        }
        shown = matching;
        outcomeModel.setRows(rows);

        resultCards.show(resultPanel, !shown.isEmpty() ? "plan"
                : plan.outcomes().isEmpty() ? "noRequests" : "noContested");
        countLabel.setText(String.format("%s: %,d requests shown, %,d units would be sent",
                plan.strategy(), shown.size(), plan.getUnitsSent()));
        select(selected);
    }

    private void showHistory() {
        List<Object[]> rows = new ArrayList<>();
        List<Allocation> history = service.getHistory();
        long units = 0;

        // newest first
        for (int i = history.size() - 1; i >= 0; i--) {
            Allocation sent = history.get(i);
            units += sent.quantity();
            rows.add(new Object[]{
                    sent.day(), sent.requestId(),
                    network.getStore(sent.storeId()).getName(),
                    network.getProduct(sent.productId()).getName(),
                    network.getCentre(sent.centreId()).getName(),
                    sent.quantity(), sent.reason()
            });
        }
        historyModel.setRows(rows);
        resultCards.show(resultPanel, history.isEmpty() ? "noHistory" : "history");
        countLabel.setText(String.format("%,d deliveries, %,d units sent so far", history.size(), units));
    }

    private RequestOutcome selectedOutcome() {
        int row = outcomeTable.getSelectedRow();
        return row == -1 ? null : shown.get(outcomeTable.convertRowIndexToModel(row));
    }

    private void select(RequestOutcome wanted) {
        if (wanted == null) return;
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).requestId().equals(wanted.requestId())) {
                int viewRow = outcomeTable.convertRowIndexToView(i);
                outcomeTable.setRowSelectionInterval(viewRow, viewRow);
                outcomeTable.scrollRectToVisible(outcomeTable.getCellRect(viewRow, 0, true));
                return;
            }
        }
    }

    // ==================== DETAILS ====================

    private JPanel buildDetailPanel() {
        JPanel details = new JPanel(new BorderLayout(0, Theme.GAP_M));
        details.setBorder(BorderFactory.createEmptyBorder(0, Theme.GAP_L, 0, 0));

        requestLabel.setFont(Theme.HEADING);
        productLabel.setForeground(Theme.MUTED);
        reasonArea.setLineWrap(true);
        reasonArea.setWrapStyleWord(true);
        reasonArea.setEditable(false);
        reasonArea.setFocusable(false);
        reasonArea.setOpaque(false);
        reasonArea.setFont(Theme.BODY);

        JPanel heading = new JPanel();
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        for (JComponent part : List.of(requestLabel, productLabel, sentLabel, reasonArea)) {
            part.setAlignmentX(Component.LEFT_ALIGNMENT);
            heading.add(part);
            heading.add(Box.createVerticalStrut(Theme.GAP_S));
        }
        details.add(heading, BorderLayout.NORTH);

        Tables.setUpDetails(sourceTable, "Where it would come from", 130, 70, 80);
        JPanel top = new JPanel(new BorderLayout());
        top.add(sourceScroll, BorderLayout.NORTH);
        details.add(top, BorderLayout.CENTER);

        detailPanel.add(Theme.emptyState("No request selected",
                "Select a row to see where its stock would come from and why.", 180), "empty");
        detailPanel.add(details, "details");
        detailPanel.setPreferredSize(new Dimension(310, 0));
        detailPanel.setMinimumSize(new Dimension(250, 0));
        return detailPanel;
    }

    private void showDetails() {
        // deliveries already have their reason in the table
        boolean history = HISTORY.equals(viewBox.getSelectedItem());
        detailPanel.setVisible(!history);
        RequestOutcome outcome = selectedOutcome();
        if (history || outcome == null) {
            detailCards.show(detailPanel, "empty");
            return;
        }

        requestLabel.setText(outcome.requestId() + ", " + network.getStore(outcome.storeId()).getName());
        productLabel.setText(network.getProduct(outcome.productId()).getName());
        sentLabel.setText(String.format("Would send %,d of %,d owed", outcome.sent(), outcome.owed()));
        reasonArea.setText(String.format("%s. Centres hold %,d, stores are owed %,d.",
                outcome.reason(), outcome.supply(), outcome.demand()));

        List<Object[]> rows = new ArrayList<>();
        for (Allocation transfer : outcome.transfers()) {
            double distance = network.getStore(transfer.storeId()).distanceTo(network.getCentre(transfer.centreId()));
            rows.add(new Object[]{network.getCentre(transfer.centreId()).getName(), transfer.quantity(), distance});
        }
        sourceModel.setRows(rows);
        Tables.fitHeight(sourceTable);
        sourceScroll.setVisible(!rows.isEmpty());
        detailCards.show(detailPanel, "details");
    }

    // ==================== ACTIONS ====================

    private JPanel buildActionBar() {
        applyBtn.addActionListener(e -> applySelected());

        countLabel.setFont(Theme.SMALL);
        countLabel.setForeground(Theme.MUTED);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.GAP_M, 0));
        buttons.add(applyBtn);

        JPanel bar = new JPanel(new BorderLayout());
        bar.add(countLabel, BorderLayout.WEST);
        bar.add(buttons, BorderLayout.EAST);
        return bar;
    }

    private void applySelected() {
        AllocationPlan plan = selectedPlan();
        if (plan == null) return;

        boolean confirmed = Dialogs.confirm(this, "Send Stock",
                String.format("Send %,d units using %s? This can't be undone.", plan.getUnitsSent(), plan.strategy()),
                "Send stock", "Don't send");
        if (!confirmed) return;

        try {
            events.send(plan);
            viewBox.setSelectedItem(HISTORY); // show what was just sent
        } catch (IllegalStateException e) {
            Dialogs.error(this, "Nothing Was Sent", e.getMessage() + ". The plans have been worked out again.");
        }
        onChange.run();
    }
}
