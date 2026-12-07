package supermarket.ui;

import supermarket.allocation.AllocationService;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.RequestGenerator;
import supermarket.events.EventService;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

// main window, one tab per area of the system
public class MainWindow extends JFrame {

    private static final long DEFAULT_SEED = 42;

    // what the middle of the window is showing
    private static final String LOADING = "loading";
    private static final String FAILED = "failed";
    private static final String READY = "ready";

    // a network with everything that goes with it, built together in the background
    record Loaded(SupermarketNetwork network, RequestManager requests,
                  AllocationService allocations, EventService events, long seed) {}

    private final Function<GeneratorConfig, Loaded> builder;
    private Loaded current; // null until the first network is ready
    private GeneratorConfig lastTried;

    private final InventoryPanel inventoryPanel = new InventoryPanel();
    private final RequestsPanel requestsPanel = new RequestsPanel(this::everythingChanged);
    private final AllocationPanel allocationPanel = new AllocationPanel(this::everythingChanged);
    private final DemandPanel demandPanel = new DemandPanel();
    private final EventsPanel eventsPanel = new EventsPanel(this::everythingChanged, this::nextDay);
    private final List<LivePanel> panels =
            List.of(inventoryPanel, requestsPanel, allocationPanel, demandPanel, eventsPanel);

    private final JTabbedPane tabs = new JTabbedPane();
    private final CardLayout contentCards = new CardLayout();
    private final JPanel content = new JPanel(contentCards);
    private final JLabel statusLabel = new JLabel(" ");
    private final JMenuItem generateItem = new JMenuItem("Generate network...");
    private final JMenuItem nextDayItem = new JMenuItem("Next day");

    public MainWindow() {
        this(MainWindow::build);
    }

    // not private, so a build that fails can be tested
    MainWindow(Function<GeneratorConfig, Loaded> builder) {
        this.builder = builder;
        setTitle("Supermarket Distribution & Stock System");
        setSize(1180, 720);
        setMinimumSize(new Dimension(1024, 540));
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        buildTabs(shortcut);
        content.add(buildLoading(), LOADING);
        content.add(buildFailed(), FAILED);
        content.add(tabs, READY);

        setLayout(new BorderLayout());
        add(content, BorderLayout.CENTER);
        add(buildStatusBar(), BorderLayout.SOUTH);
        setJMenuBar(buildMenuBar(shortcut));
        setVisible(true);

        // so the app isnt empty when it opens
        generateNetwork(GeneratorConfig.small(DEFAULT_SEED));
    }

    // ==================== NETWORK ====================

    private void showGenerateDialog() {
        JComboBox<String> sizeBox = new JComboBox<>(new String[]{
                "Small (3 centres, 12 stores, 60 products)",
                "Medium (5 centres, 40 stores, 200 products)",
                "Large (8 centres, 100 stores, 500 products)"
        });
        JTextField seedField = new JTextField(String.valueOf(DEFAULT_SEED));
        List<Dialogs.Field> fields = List.of(
                new Dialogs.Field("Size", sizeBox),
                new Dialogs.Field("Seed, the same one always gives the same network", seedField));

        // nothing is saved, so say if theres something to lose
        int events = current == null ? 0 : current.events().getLog().size();
        String note = events == 0 ? null
                : "This replaces the current network and the " + (events == 1 ? "event" : events + " events") + " in its log.";
        GeneratorConfig[] config = new GeneratorConfig[1];

        boolean made = Dialogs.form(this, "Generate Network", note, events == 0 ? "Generate network" : "Replace network",
                fields, form -> {
                    config[0] = configFor(sizeBox.getSelectedIndex(), seedField);
                    return true;
                });
        if (made) generateNetwork(config[0]);
    }

    private static GeneratorConfig configFor(int size, JTextField seedField) {
        long seed;
        try {
            seed = Long.parseLong(seedField.getText().trim());
        } catch (NumberFormatException e) {
            throw new Dialogs.InputException("The seed must be a whole number.", seedField);
        }
        return switch (size) {
            case 1 -> GeneratorConfig.medium(seed);
            case 2 -> GeneratorConfig.large(seed);
            default -> GeneratorConfig.small(seed);
        };
    }

    private static Loaded build(GeneratorConfig config) {
        DataGenerator generator = new DataGenerator(config);
        SupermarketNetwork network = generator.generate();
        RequestManager requests = new RequestManager(network);
        RequestGenerator.generate(network, requests, config.seed());
        AllocationService allocations = new AllocationService(network, requests);
        EventService events = new EventService(network, requests, allocations,
                generator.getDemandModel(), config.seed());
        return new Loaded(network, requests, allocations, events, config.seed());
    }

    // done in the background so the window doesnt freeze on large networks
    // the screens are hidden meanwhile, so nothing can be changed on a network thats about to go
    private void generateNetwork(GeneratorConfig config) {
        lastTried = config;
        generateItem.setEnabled(false);
        nextDayItem.setEnabled(false);
        contentCards.show(content, LOADING);
        statusLabel.setText("Generating network...");

        new SwingWorker<Loaded, Void>() {
            protected Loaded doInBackground() {
                return builder.apply(config);
            }
            protected void done() {
                generateItem.setEnabled(true);
                try {
                    showNetwork(get());
                } catch (ExecutionException | InterruptedException e) {
                    generationFailed(e.getCause() == null ? e : e.getCause());
                }
            }
        }.execute();
    }

    private void showNetwork(Loaded loaded) {
        current = loaded;
        inventoryPanel.setNetwork(loaded.network());
        requestsPanel.setNetwork(loaded.network(), loaded.requests(), loaded.events());
        allocationPanel.setNetwork(loaded.network(), loaded.requests(), loaded.allocations(), loaded.events());
        demandPanel.setNetwork(loaded.network(), loaded.requests());
        eventsPanel.setNetwork(loaded.network(), loaded.events());
        showReady();
    }

    // the old network still works if there is one
    private void generationFailed(Throwable problem) {
        problem.printStackTrace();
        if (current == null) {
            contentCards.show(content, FAILED);
            statusLabel.setText("The network could not be generated");
        } else {
            showReady();
            Dialogs.error(this, "Network Not Generated",
                    "The current network has been kept. The problem was: " + problem.getMessage());
        }
    }

    private void showReady() {
        contentCards.show(content, READY);
        nextDayItem.setEnabled(true);
        tabs.requestFocusInWindow();
        updateStatus();
    }

    private void nextDay() {
        current.events().nextDay();
        everythingChanged();
    }

    private void everythingChanged() {
        for (LivePanel panel : panels) {
            panel.markStale();
        }
        updateStatus();
    }

    private void updateStatus() {
        SupermarketNetwork network = current.network();
        statusLabel.setText(String.format("Day %d, %d centres, %d stores, %d products, %,d low stock, %,d open requests, "
                        + "simulated from seed %d, not saved on closing",
                network.getCurrentDay(), network.getCentres().size(), network.getStores().size(),
                network.getProducts().size(), network.getLowStock().size(),
                current.requests().getOpenCount(), current.seed()));
    }

    // ==================== LAYOUT ====================

    private void buildTabs(int shortcut) {
        tabs.addTab("Inventory", inventoryPanel);
        tabs.addTab("Requests", requestsPanel);
        tabs.addTab("Allocation", allocationPanel);
        tabs.addTab("Demand", demandPanel);
        tabs.addTab("Events", eventsPanel);

        // keyboard shortcuts for tabs, cmd/ctrl + 1..5
        for (int i = 0; i < tabs.getTabCount(); i++) {
            final int index = i;
            KeyStroke key = KeyStroke.getKeyStroke('1' + i, shortcut);
            tabs.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, "tab" + i);
            tabs.getActionMap().put("tab" + i, new AbstractAction() {
                public void actionPerformed(ActionEvent e) { tabs.setSelectedIndex(index); }
            });
        }
    }

    private JMenuBar buildMenuBar(int shortcut) {
        generateItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_N, shortcut));
        generateItem.addActionListener(e -> showGenerateDialog());
        nextDayItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_D, shortcut));
        nextDayItem.addActionListener(e -> nextDay());

        JMenu menu = new JMenu("Network");
        menu.add(generateItem);
        menu.add(nextDayItem);
        JMenuBar bar = new JMenuBar();
        bar.add(menu);
        return bar;
    }

    private static JPanel buildLoading() {
        JProgressBar progress = new JProgressBar();
        progress.setIndeterminate(true);
        progress.getAccessibleContext().setAccessibleName("Generating network");
        return Theme.emptyState("Generating network", "Large networks can take a few seconds.", 320, progress);
    }

    private JPanel buildFailed() {
        JButton retryBtn = new JButton("Try again");
        retryBtn.addActionListener(e -> generateNetwork(lastTried));
        return Theme.emptyState("The network could not be generated",
                "Try again, or choose Generate network from the Network menu to pick a different one.", 320, retryBtn);
    }

    private JPanel buildStatusBar() {
        statusLabel.setFont(Theme.SMALL);
        statusLabel.setForeground(Theme.MUTED);

        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(Theme.GAP_S, Theme.GAP_M, Theme.GAP_S, Theme.GAP_M)));
        bar.add(statusLabel);
        return bar;
    }
}
