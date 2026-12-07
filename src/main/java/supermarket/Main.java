package supermarket;

import supermarket.ui.Dialogs;
import supermarket.ui.MainWindow;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import java.util.Locale;

public class Main {
    public static void main(String[] args) {
        // the words are english, so the numbers should be too, 1.200 means something else in some countries
        Locale.setDefault(Locale.UK);

        // anything unexpected is shown instead of the app seeming to do nothing
        Thread.setDefaultUncaughtExceptionHandler((thread, problem) -> Dialogs.unexpected(problem));

        // use the platform look so the window feels native
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException e) {
            System.err.println("Could not set look and feel: " + e.getMessage());
        }

        SwingUtilities.invokeLater(MainWindow::new);
    }
}
