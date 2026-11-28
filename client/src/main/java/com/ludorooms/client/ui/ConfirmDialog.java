package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Small dialog in the app's dark card style; replaces JOptionPane confirms and messages.
 * Esc or closing the window cancels; Enter presses the focused default (Cancel for destructive actions).
 */
public final class ConfirmDialog extends JDialog {

    private boolean confirmed = false;

    // cancelLabel null = a single OK-style button (inform)
    private ConfirmDialog(Window owner, String title, String message, String confirmLabel, String cancelLabel, boolean danger) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(UiTheme.BG_CARD);
        content.setBorder(new EmptyBorder(22, 26, 20, 26));

        JPanel text = new JPanel(new BorderLayout(0, 8));
        text.setOpaque(false);
        text.add(UiTheme.label(title, UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.NORTH);
        text.add(UiTheme.label(UiTheme.wrap(message, 320), UiTheme.FONT_BODY, UiTheme.TEXT_MUTED), BorderLayout.CENTER);
        content.add(text, BorderLayout.CENTER);

        JButton cancelButton = ThemedButtonUI.secondary(cancelLabel != null ? cancelLabel : "Cancel");
        cancelButton.addActionListener(e -> dispose());
        JButton confirmButton = danger ? ThemedButtonUI.dangerSolid(confirmLabel) : ThemedButtonUI.primary(confirmLabel);
        confirmButton.addActionListener(e -> {
            confirmed = true;
            dispose();
        });

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        if (cancelLabel != null) {
            buttons.add(cancelButton);
        }
        buttons.add(confirmButton);
        content.add(buttons, BorderLayout.SOUTH);

        // destructive actions default to Cancel, so a stray Enter doesn't kick or leave
        JButton defaultButton = danger && cancelLabel != null ? cancelButton : confirmButton;
        getRootPane().setDefaultButton(defaultButton);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                defaultButton.requestFocusInWindow();
            }
        });
        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        setContentPane(content);
        pack();
        setLocationRelativeTo(owner);
    }

    // blocks until the user answers; true only for the confirm button
    public static boolean ask(Component parent, String title, String message, String confirmLabel, boolean danger) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        ConfirmDialog dialog = new ConfirmDialog(owner, title, message, confirmLabel, "Cancel", danger);
        dialog.setVisible(true);
        return dialog.confirmed;
    }

    // a message with one OK button (replaces JOptionPane.showMessageDialog)
    public static void inform(Component parent, String title, String message) {
        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        new ConfirmDialog(owner, title, message, "OK", null, false).setVisible(true);
    }
}
