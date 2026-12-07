package supermarket.ui;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.util.List;

// every question the app asks
public final class Dialogs {

    public static final int MAX_NUMBER = 1_000_000;

    private static boolean showingUnexpected = false;

    private Dialogs() {}

    // label can be null for something that has its own, like a checkbox
    public record Field(String label, JComponent input) {}

    // makes the change and nothing else, so other failures arent mistaken for something typed wrong
    // false keeps the form open, and IllegalArgumentException means what was entered isnt valid
    // form is there to ask more questions over
    public interface Change {
        boolean make(Component form);
    }

    // knows which field was wrong, so the form can go straight to it
    static class InputException extends IllegalArgumentException {
        private final transient JComponent input;

        InputException(String message, JComponent input) {
            super(message);
            this.input = input;
        }
    }

    // stays open until the change works or its cancelled, so nothing typed is lost
    // true if the change was made
    public static boolean form(Component parent, String title, String note, String action,
                            List<Field> fields, Change change) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(parent), title, Dialog.ModalityType.APPLICATION_MODAL);

        JLabel error = new JLabel(" ");
        error.setForeground(Theme.DANGER);

        boolean[] made = {false};
        JButton actionBtn = new JButton(action);
        JButton cancelBtn = new JButton("Cancel");
        cancelBtn.addActionListener(e -> dialog.dispose());
        actionBtn.addActionListener(e -> {
            try {
                made[0] = change.make(dialog);
                if (made[0]) dialog.dispose();
            } catch (IllegalArgumentException problem) {
                error.setText(problem.getMessage());
                error.getAccessibleContext().setAccessibleName("Problem: " + problem.getMessage());
                dialog.pack(); // the message might need more room
                focus(problem instanceof InputException wrong ? wrong.input : fields.get(0).input());
            }
        });

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, Theme.GAP_M, 0));
        buttons.add(cancelBtn);
        buttons.add(actionBtn);

        JPanel content = new JPanel(new BorderLayout(0, Theme.GAP_M));
        Theme.pad(content);
        content.add(buildFields(note, fields, error), BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(content);

        dialog.getRootPane().setDefaultButton(actionBtn);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(parent);
        SwingUtilities.invokeLater(() -> focus(fields.get(0).input()));
        dialog.setVisible(true); // waits here until its closed
        return made[0];
    }

    private static JPanel buildFields(String note, List<Field> fields, JLabel error) {
        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints place = new GridBagConstraints();
        place.insets = new Insets(Theme.GAP_S, 0, Theme.GAP_S, Theme.GAP_M);
        place.anchor = GridBagConstraints.WEST;
        place.fill = GridBagConstraints.HORIZONTAL;
        place.gridy = 0;

        if (note != null) {
            place.gridwidth = 2;
            panel.add(new JLabel(note), place);
            place.gridy++;
        }
        for (Field field : fields) {
            place.gridwidth = 1;
            place.gridx = 0;
            place.weightx = 0;
            if (field.label() != null) {
                JLabel label = new JLabel(field.label());
                label.setLabelFor(field.input());
                panel.add(label, place);
            }
            place.gridx = 1;
            place.weightx = 1;
            panel.add(field.input(), place);
            place.gridy++;
        }
        place.gridx = 0;
        place.gridwidth = 2;
        panel.add(error, place);
        return panel;
    }

    private static void focus(JComponent input) {
        input.requestFocusInWindow();
        if (input instanceof JTextComponent text) text.selectAll();
    }

    // both buttons say what they do, and the safe one is what return presses
    public static boolean confirm(Component parent, String title, String message, String action, String keep) {
        Object[] choices = {action, keep};
        int choice = JOptionPane.showOptionDialog(parent, message, title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, choices, keep);
        return choice == 0;
    }

    public static void error(Component parent, String title, String message) {
        JOptionPane.showMessageDialog(parent, message, title, JOptionPane.ERROR_MESSAGE);
    }

    // something the code didnt expect, printed every time but only one window at once
    public static void unexpected(Throwable problem) {
        problem.printStackTrace();
        if (GraphicsEnvironment.isHeadless()) return;

        SwingUtilities.invokeLater(() -> {
            if (showingUnexpected) return;
            showingUnexpected = true;
            error(null, "Something Went Wrong",
                    "The last action may not have finished. The details are in the terminal.");
            showingUnexpected = false;
        });
    }

    public static int wholeNumber(JTextField field, String name, int minimum) {
        try {
            int value = Integer.parseInt(field.getText().trim());
            if (value >= minimum && value <= MAX_NUMBER) return value;
        } catch (NumberFormatException e) {
            // not a number gets the same message as out of range
        }
        throw new InputException(String.format("%s must be a whole number, %,d to %,d.", name, minimum, MAX_NUMBER), field);
    }
}
