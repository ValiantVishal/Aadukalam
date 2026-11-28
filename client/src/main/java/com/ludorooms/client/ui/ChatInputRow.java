package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/**
 * The chat input row (text field with a character counter, then Send), shared by the waiting
 * room and the game screen. Enter sends the message.
 */
final class ChatInputRow extends JPanel {

    private final MainFrame mainFrame;
    private final JTextField field = new JTextField();

    ChatInputRow(MainFrame mainFrame, int height, int fieldWidth, int sendWidth, int gap) {
        super(new BorderLayout(gap, 0));
        this.mainFrame = mainFrame;
        setOpaque(false);

        UiTheme.styleField(field);
        field.setPreferredSize(new Dimension(fieldWidth, height));
        field.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    send();
                }
            }
        });
        add(ChatView.withCounter(field), BorderLayout.CENTER);

        JButton sendButton = ThemedButtonUI.primary("Send");
        sendButton.setPreferredSize(new Dimension(sendWidth, height));
        sendButton.addActionListener(e -> send());
        add(sendButton, BorderLayout.EAST);
    }

    JTextField field() {
        return field;
    }

    // Esc leaves the chat box so hold-Space push-to-talk works again; Enter on the screen jumps back in
    void installFocusKeys(JComponent screen, Runnable leaveChat) {
        field.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "leaveChat");
        field.getActionMap().put("leaveChat", action(leaveChat));
        screen.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "focusChat");
        screen.getActionMap().put("focusChat", action(() -> {
            if (!isTyping()) {
                field.requestFocusInWindow();
            }
        }));
    }

    // letter shortcuts must not fire while someone types in any text field
    static boolean isTyping() {
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof JTextComponent;
    }

    static Action action(Runnable runnable) {
        return new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                runnable.run();
            }
        };
    }

    private void send() {
        String text = field.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        String sanitized = Protocol.sanitizeText(text);
        if (!sanitized.isEmpty()) {
            mainFrame.send(Protocol.CMD_CHAT + Protocol.SEPARATOR + sanitized);
        }
        field.setText("");
        field.requestFocusInWindow();
    }
}
