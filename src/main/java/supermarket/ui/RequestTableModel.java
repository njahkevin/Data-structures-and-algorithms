package supermarket.ui;

import supermarket.model.ReplenishmentRequest;
import supermarket.model.RequestStatus;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import javax.swing.table.AbstractTableModel;
import java.util.List;
import java.util.Map;

public class RequestTableModel extends AbstractTableModel {

    public static final int DUE_COLUMN = 5;
    public static final int URGENT_COLUMN = 6;

    private static final String[] COLUMNS =
            {"Rank", "Request", "Store", "Product", "Owed", "Due", "Urgent", "Status", "Score"};

    private SupermarketNetwork network;
    private RequestManager manager;
    private List<ReplenishmentRequest> requests = List.of();
    private Map<String, Integer> ranks = Map.of(); // open requests only

    public void setRequests(SupermarketNetwork network, RequestManager manager,
                            List<ReplenishmentRequest> requests, Map<String, Integer> ranks) {
        this.network = network;
        this.manager = manager;
        this.requests = requests;
        this.ranks = ranks;
        fireTableDataChanged();
    }

    public ReplenishmentRequest getRequest(int row) {
        return requests.get(row);
    }

    // -1 if its not shown
    public int rowOf(String requestId) {
        for (int i = 0; i < requests.size(); i++) {
            if (requests.get(i).getRequestId().equals(requestId)) return i;
        }
        return -1;
    }

    @Override
    public int getRowCount() { return requests.size(); }

    @Override
    public int getColumnCount() { return COLUMNS.length; }

    @Override
    public String getColumnName(int column) { return COLUMNS[column]; }

    @Override
    public Class<?> getColumnClass(int column) {
        return switch (column) {
            case 0, 4, DUE_COLUMN -> Integer.class;
            case 7 -> RequestStatus.class;
            case 8 -> Double.class;
            default -> String.class;
        };
    }

    // rank, due and score only mean something while a request is open
    @Override
    public Object getValueAt(int row, int column) {
        ReplenishmentRequest request = requests.get(row);
        boolean open = request.isOpen();
        return switch (column) {
            case 0 -> ranks.get(request.getRequestId());
            case 1 -> request.getRequestId();
            case 2 -> network.getStore(request.getStoreId()).getName();
            case 3 -> network.getProduct(request.getProductId()).getName();
            case 4 -> open ? request.getOutstanding() : null;
            case DUE_COLUMN -> open ? manager.getDaysLeft(request.getRequestId()) : null;
            case URGENT_COLUMN -> request.isUrgent() ? "Urgent" : "";
            case 7 -> request.getStatus();
            default -> open ? manager.getScore(request.getRequestId()).total() : null;
        };
    }
}
