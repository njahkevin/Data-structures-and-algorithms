package supermarket.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;

// a screen that is only worked out again when it can be seen
public abstract class LivePanel extends JPanel {

    private boolean stale = false;

    protected LivePanel() {
        setLayout(new BorderLayout(Theme.GAP_M, Theme.GAP_M));
        Theme.pad(this);
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) refreshIfSeen();
        });
    }

    // something changed, so what this shows is out of date
    public void markStale() {
        stale = true;
        refreshIfSeen();
    }

    private void refreshIfSeen() {
        if (!stale || !isShowing()) return;
        stale = false;
        refresh();
    }

    protected abstract void refresh();
}
