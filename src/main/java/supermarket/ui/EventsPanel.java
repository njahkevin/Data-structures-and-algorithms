package supermarket.ui;

import supermarket.events.EventService;
import supermarket.events.EventType;
import supermarket.events.NetworkEvent;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.Store;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

// make things happen, and see everything that has
public class EventsPanel extends LivePanel {

    private static final String ALL = "All events";

    private SupermarketNetwork network;
    private EventService events;
    private final Runnable onChange; // lets the main window refresh every screen
    private final Runnable onNextDay;

    private final JComboBox<String> typeBox = new JComboBox<>();
    private final RowTableModel eventModel = new RowTableModel(
            new String[]{"Day", "Event", "What happened", "Effect", "Rescored"},
            new Class<?>[]{Integer.class, String.class, String.class, String.class, String.class});
    private final JTable eventTable = new JTable(eventModel);
    private final CardLayout resultCards = new CardLayout();
    private final JPanel resultPanel = new JPanel(resultCards);
    private final JLabel countLabel = new JLabel(" ");

    public EventsPanel(Runnable onChange, Runnable onNextDay) {
        this.onChange = onChange;
        this.onNextDay = onNextDay;
        add(buildActionBar(), BorderLayout.NORTH);
        add(buildResultPanel(), BorderLayout.CENTER);

        countLabel.setFont(Theme.SMALL);
        countLabel.setForeground(Theme.MUTED);
        add(countLabel, BorderLayout.SOUTH);
    }

    public void setNetwork(SupermarketNetwork network, EventService events) {
        this.network = network;
        this.events = events;
        eventTable.getRowSorter().setSortKeys(null);
        typeBox.setSelectedIndex(0);
        refresh();
    }

    @Override
    protected void refresh() {
        if (events == null) return;

        List<Object[]> rows = new ArrayList<>();
        List<NetworkEvent> log = events.getLog();
        String wanted = (String) typeBox.getSelectedItem();

        // newest first
        for (int i = log.size() - 1; i >= 0; i--) {
            NetworkEvent event = log.get(i);
            if (!wanted.equals(ALL) && !wanted.equals(event.type().getLabel())) continue;
            rows.add(new Object[]{event.day(), event.type().getLabel(), event.description(), event.effect(),
                    String.format("%,d (%,d open)", event.rescored(), event.open())});
        }

        eventModel.setRows(rows);
        resultCards.show(resultPanel, !rows.isEmpty() ? "table" : log.isEmpty() ? "none" : "noMatch");
        countLabel.setText(String.format("%,d %s shown. Rescored is how many scores were worked out again. "
                + "A day can do some more than once, for the sale and for the new day.",
                rows.size(), rows.size() == 1 ? "event" : "events"));
    }

    // ==================== LAYOUT ====================

    private JPanel buildActionBar() {
        typeBox.addItem(ALL);
        for (EventType type : EventType.values()) {
            typeBox.addItem(type.getLabel());
        }
        typeBox.addActionListener(e -> refresh());
        typeBox.getAccessibleContext().setAccessibleName("Event type");

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, Theme.GAP_M, 0));
        bar.add(typeBox);
        addButton(bar, "Delivery...", this::showDelivery);
        addButton(bar, "Stock loss...", this::showStockLoss);
        addButton(bar, "Availability...", this::showAvailability);
        addButton(bar, "Urgent request...", this::showUrgentRequest);
        addButton(bar, "Demand spike...", this::showDemandSpike);
        addButton(bar, "Next day", onNextDay);
        return bar;
    }

    private static void addButton(JPanel bar, String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(e -> action.run());
        bar.add(button);
    }

    private JPanel buildResultPanel() {
        Tables.setUpList(eventTable, "Events", 50, 115, 340, 375, 130);

        resultPanel.add(new JScrollPane(eventTable), "table");
        resultPanel.add(Theme.emptyState("No events yet",
                "Use the buttons above, or Next day to let the stores trade for a day."), "none");
        resultPanel.add(Theme.emptyState("No events of this type",
                "Choose All events to see everything that has happened."), "noMatch");
        return resultPanel;
    }

    // ==================== ACTIONS ====================

    private void showDelivery() {
        JComboBox<Option> centre = centreBox();
        JComboBox<Option> product = productBox();
        JTextField units = new JTextField();
        ask("Delivery", "Add delivery", List.of(new Dialogs.Field("To", centre),
                new Dialogs.Field("Product", product), new Dialogs.Field("Units", units)),
                () -> events.delivery(id(centre), id(product), Dialogs.wholeNumber(units, "Units", 1)));
    }

    private void showStockLoss() {
        JComboBox<Option> centre = centreBox();
        JComboBox<Option> product = productBox();
        ask("Stock Loss", "Remove stock", List.of(new Dialogs.Field("Centre", centre),
                new Dialogs.Field("Product to lose all of", product)),
                () -> events.stockLoss(id(centre), id(product)));
    }

    private void showAvailability() {
        JComboBox<Option> product = productBox();
        JComboBox<String> change = new JComboBox<>(new String[]{"Withdraw it", "Make it available again"});
        ask("Availability", "Change availability", List.of(new Dialogs.Field("Product", product),
                new Dialogs.Field("Change", change)),
                () -> events.setAvailable(id(product), change.getSelectedIndex() == 1));
    }

    private void showUrgentRequest() {
        JComboBox<Option> store = storeBox();
        JComboBox<Option> product = productBox();
        JTextField units = new JTextField();
        ask("Urgent Request", "Create request", List.of(new Dialogs.Field("Store", store),
                new Dialogs.Field("Product", product), new Dialogs.Field("Units, needed today", units)),
                () -> events.createRequest(id(store), id(product), Dialogs.wholeNumber(units, "Units", 1),
                        network.getCurrentDay(), true));
    }

    private void showDemandSpike() {
        JComboBox<Option> store = storeBox();
        JComboBox<Option> product = productBox();
        JTextField days = new JTextField("5");
        ask("Demand Spike", "Start spike", List.of(new Dialogs.Field("Store", store),
                new Dialogs.Field("Product", product), new Dialogs.Field("Days demand triples for", days)),
                () -> events.demandSpike(id(store), id(product), Dialogs.wholeNumber(days, "Days", 1)));
    }

    private void ask(String title, String action, List<Dialogs.Field> fields, Runnable change) {
        boolean made = Dialogs.form(this, title, null, action, fields, form -> {
            change.run();
            return true;
        });
        if (made) {
            typeBox.setSelectedIndex(0); // or the new event could be hidden
            onChange.run();
        }
    }

    private JComboBox<Option> centreBox() {
        JComboBox<Option> box = new JComboBox<>();
        for (DistributionCentre centre : network.getCentres()) box.addItem(Option.of(centre));
        return box;
    }

    private JComboBox<Option> storeBox() {
        JComboBox<Option> box = new JComboBox<>();
        for (Store store : network.getStores()) box.addItem(Option.of(store));
        return box;
    }

    private JComboBox<Option> productBox() {
        JComboBox<Option> box = new JComboBox<>();
        for (Product product : network.getProducts()) box.addItem(Option.of(product));
        return box;
    }

    private static String id(JComboBox<Option> box) {
        return ((Option) box.getSelectedItem()).id();
    }
}
