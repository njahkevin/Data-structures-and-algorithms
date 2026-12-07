package supermarket.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

// one set of bars starting at 0, hover over a bar for its value
// only the tallest and the last are labelled, so the numbers dont crowd each other
public class BarChart extends JPanel {

    public record Bar(String label, double value) {}

    private static final int TOP = 20;    // room for a value above the tallest bar
    private static final int BOTTOM = 20; // room for the labels
    private static final int GAP = 2;
    private static final int MAX_BAR = 24;

    private List<Bar> bars = List.of();

    public BarChart() {
        setFont(Theme.SMALL);
        setPreferredSize(new Dimension(280, 170));
        ToolTipManager.sharedInstance().registerComponent(this);
    }

    public void setBars(String title, List<Bar> bars) {
        this.bars = bars;

        // the picture in words, for screen readers
        List<String> values = new ArrayList<>();
        for (Bar bar : bars) {
            values.add(bar.label() + " " + format(bar.value()));
        }
        getAccessibleContext().setAccessibleName("Chart of " + title);
        getAccessibleContext().setAccessibleDescription(String.join(", ", values));
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (bars.isEmpty()) return;
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(getFont());

        double max = 0;
        int tallest = 0;
        for (int i = 0; i < bars.size(); i++) {
            if (bars.get(i).value() > max) {
                max = bars.get(i).value();
                tallest = i;
            }
        }

        int base = getHeight() - BOTTOM;
        double slot = (double) getWidth() / bars.size();
        double width = Math.max(1, Math.min(MAX_BAR, slot - GAP));

        g.setColor(Theme.CHART);
        for (int i = 0; i < bars.size(); i++) {
            double height = max == 0 ? 0 : bars.get(i).value() / max * (base - TOP);
            if (height > 0) g.fill(bar(i * slot + (slot - width) / 2, base, width, height));
        }

        g.setColor(Theme.MUTED);
        g.drawLine(0, base, getWidth(), base);

        drawLabels(g, slot);
        if (max > 0) drawValues(g, tallest, slot, width, base, max);
        g.dispose();
    }

    // first and last day along the bottom, or every label if they fit
    private void drawLabels(Graphics2D g, double slot) {
        int widest = 0;
        for (Bar bar : bars) {
            widest = Math.max(widest, g.getFontMetrics().stringWidth(bar.label()));
        }
        boolean all = slot >= widest + Theme.GAP_S;
        for (int i = 0; i < bars.size(); i++) {
            if (all || i == 0 || i == bars.size() - 1) {
                drawCentred(g, bars.get(i).label(), (i + 0.5) * slot, getHeight() - 5);
            }
        }
    }

    private void drawValues(Graphics2D g, int tallest, double slot, double width, int base, double max) {
        int last = bars.size() - 1;
        label(g, tallest, slot, base, max);
        if (last != tallest && hasRoom(g, last, slot, width, base, max)) label(g, last, slot, base, max);
    }

    // rounded at the top, square on the baseline
    private static Path2D bar(double x, double base, double width, double height) {
        double r = Math.min(4, Math.min(width / 2, height));
        double top = base - height;
        Path2D path = new Path2D.Double();
        path.moveTo(x, base);
        path.lineTo(x, top + r);
        path.quadTo(x, top, x + r, top);
        path.lineTo(x + width - r, top);
        path.quadTo(x + width, top, x + width, top + r);
        path.lineTo(x + width, base);
        path.closePath();
        return path;
    }

    // a label has to miss every bar it passes over, and the tallest bars label
    private boolean hasRoom(Graphics2D g, int index, double slot, double width, int base, double max) {
        double scale = (base - TOP) / max;
        double top = base - bars.get(index).value() * scale;
        int textWidth = g.getFontMetrics().stringWidth(format(bars.get(index).value()));
        double left = Math.min(getWidth() - textWidth, (index + 0.5) * slot - textWidth / 2.0);

        for (int i = 0; i < index; i++) {
            double value = bars.get(i).value();
            double right = (i + 0.5) * slot + width / 2;
            if (value == max) right += g.getFontMetrics().stringWidth(format(value)) / 2.0;
            if (right > left && base - value * scale < top) return false;
        }
        return true;
    }

    private void label(Graphics2D g, int index, double slot, int base, double max) {
        double value = bars.get(index).value();
        int y = (int) (base - value / max * (base - TOP)) - 4;
        drawCentred(g, format(value), (index + 0.5) * slot, y);
    }

    // kept inside the edges
    private void drawCentred(Graphics2D g, String text, double centre, int y) {
        int width = g.getFontMetrics().stringWidth(text);
        int x = (int) Math.max(0, Math.min(getWidth() - width, centre - width / 2.0));
        g.drawString(text, x, y);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int index = (int) (e.getX() * (long) bars.size() / Math.max(1, getWidth()));
        if (index < 0 || index >= bars.size()) return null;
        return bars.get(index).label() + ": " + format(bars.get(index).value());
    }

    private static String format(double value) {
        return String.format("%,.0f", value);
    }
}
