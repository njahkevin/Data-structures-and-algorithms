package supermarket.ui;

import supermarket.model.RequestStatus;
import supermarket.model.StockStatus;

import javax.swing.*;
import java.awt.*;

// the few visual rules every screen uses, so screens stay consistent
// colour is only used to mean something (status), never for decoration
public final class Theme {

    private Theme() {}

    // spacing, all padding uses one of these
    public static final int GAP_S = 4;
    public static final int GAP_M = 8;
    public static final int GAP_L = 16;

    // status colours
    public static final Color OK = new Color(0x2A752E);      // in stock, success
    public static final Color WARNING = new Color(0x985700); // low stock, partly sent
    public static final Color DANGER = new Color(0xC62828);  // out of stock, errors
    public static final Color CHART = new Color(0x2A6FBB);   // chart bars, not a status
    public static final Color MUTED = new Color(0x6B6B6B);   // secondary text, waiting or closed

    // fonts are based on the platform font so they scale with the system
    private static final Font BASE = UIManager.getFont("Label.font") != null
            ? UIManager.getFont("Label.font") : new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font HEADING = BASE.deriveFont(Font.BOLD, BASE.getSize2D() + 1);
    public static final Font BODY = BASE;
    public static final Font SMALL = BASE.deriveFont(BASE.getSize2D() - 1);

    public static Color colourFor(StockStatus status) {
        return switch (status) {
            case IN_STOCK -> OK;
            case LOW -> WARNING;
            case OUT_OF_STOCK -> DANGER;
        };
    }

    public static String labelFor(StockStatus status) {
        return switch (status) {
            case IN_STOCK -> "In stock";
            case LOW -> "Low";
            case OUT_OF_STOCK -> "Out of stock";
        };
    }

    public static Color colourFor(RequestStatus status) {
        return switch (status) {
            case PENDING, CANCELLED -> MUTED;
            case PARTIALLY_FULFILLED -> WARNING;
            case FULFILLED -> OK;
        };
    }

    public static String labelFor(RequestStatus status) {
        return switch (status) {
            case PENDING -> "Pending";
            case PARTIALLY_FULFILLED -> "Partly sent";
            case FULFILLED -> "Fulfilled";
            case CANCELLED -> "Cancelled";
        };
    }

    // shown when a screen has nothing to show yet
    public static JPanel emptyState(String title, String detail) {
        return emptyState(title, detail, 320);
    }

    // width is how wide the detail text can get before it wraps
    public static JPanel emptyState(String title, String detail, int width) {
        return emptyState(title, detail, width, null);
    }

    // extra goes underneath, like a button that does something about it
    public static JPanel emptyState(String title, String detail, int width, JComponent extra) {
        JPanel panel = new JPanel(new GridBagLayout());

        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(HEADING);
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        // html lets the detail wrap instead of running off the edge
        JLabel detailLabel = new JLabel("<html><div style='text-align:center;width:" + width + "px'>" + detail + "</div></html>");
        detailLabel.setFont(BODY);
        detailLabel.setForeground(MUTED);
        detailLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        text.add(titleLabel);
        text.add(Box.createVerticalStrut(GAP_M));
        text.add(detailLabel);
        if (extra != null) {
            extra.setAlignmentX(Component.CENTER_ALIGNMENT);
            text.add(Box.createVerticalStrut(GAP_L));
            text.add(extra);
        }

        panel.add(text);
        return panel;
    }

    // standard padding around a screen
    public static void pad(JComponent component) {
        component.setBorder(BorderFactory.createEmptyBorder(GAP_L, GAP_L, GAP_L, GAP_L));
    }
}
