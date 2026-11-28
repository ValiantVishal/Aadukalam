package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;

import javax.swing.*;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.font.TextAttribute;
import java.util.List;
import java.util.Map;

/**
 * Join a room by code.
 */
public class JoinRoomPanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;
    private final JTextField codeField;
    private final JLabel errorLabel;
    private final JButton joinButton;
    private final JButton backButton;

    private volatile boolean joining = false;

    public JoinRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 28, 32);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel titleLabel = UiTheme.label("Join a Room", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        titleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 24, 0);
        JLabel subtitle = UiTheme.label("Enter the 6-character code from the host.", UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        card.add(UiTheme.label("Room code", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        codeField = new JTextField();
        UiTheme.styleField(codeField);
        // big monospace with wide letter spacing so the code is easy to check
        codeField.setFont(UiTheme.FONT_CODE_INPUT.deriveFont(Map.of(TextAttribute.TRACKING, 0.3f)));
        codeField.setHorizontalAlignment(JTextField.CENTER);
        codeField.setPreferredSize(new Dimension(360, 60));

        // uppercase as you type, max 6 chars
        ((AbstractDocument) codeField.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr) throws BadLocationException {
                if (string == null) return;
                int newLength = fb.getDocument().getLength() + string.length();
                if (newLength <= Protocol.ROOM_CODE_LENGTH) {
                    super.insertString(fb, offset, string.toUpperCase(), attr);
                }
            }

            @Override
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
                if (text == null) return;
                int newLength = fb.getDocument().getLength() - length + text.length();
                if (newLength <= Protocol.ROOM_CODE_LENGTH) {
                    super.replace(fb, offset, length, text.toUpperCase(), attrs);
                }
            }
        });
        card.add(codeField, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(4, 0, 10, 0);
        joinButton = ThemedButtonUI.primary("Join Room");
        joinButton.setFont(UiTheme.FONT_HEADER);
        joinButton.setPreferredSize(new Dimension(360, 46));
        joinButton.addActionListener(e -> attemptJoin());
        card.add(joinButton, gbc);

        gbc.gridy++;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 0, 0, 0);
        backButton = ThemedButtonUI.link("Back to Lobby");
        backButton.addActionListener(e -> {
            if (!joining) {
                mainFrame.showCard(MainFrame.CARD_LOBBY);
            }
        });
        card.add(backButton, gbc);

        codeField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !joining) {
                    attemptJoin();
                }
            }
        });

        add(card);
    }

    public void onEntered() {
        errorLabel.setText(" ");
        codeField.setText("");
        setJoiningState(false);
        codeField.requestFocusInWindow();
    }

    private void attemptJoin() {
        errorLabel.setText(" ");
        String code = codeField.getText().trim();
        if (code.length() != Protocol.ROOM_CODE_LENGTH) {
            errorLabel.setText("Room code must be exactly 6 characters.");
            return;
        }

        setJoiningState(true);
        mainFrame.send(Protocol.CMD_JOIN + Protocol.SEPARATOR + code);
    }

    private void setJoiningState(boolean isJoining) {
        this.joining = isJoining;
        joinButton.setEnabled(!isJoining);
        backButton.setEnabled(!isJoining);
        codeField.setEnabled(!isJoining);

        if (isJoining) {
            joinButton.setText("Joining Room...");
        } else {
            joinButton.setText("Join Room");
        }
    }

    @Override
    public void onRoomJoined(String roomCode, String hostName, List<String> members, int capacity) {
        setJoiningState(false);
        errorLabel.setText(" ");
    }

    @Override
    public void onError(String errorMessage) {
        if (joining) {
            setJoiningState(false);
            errorLabel.setText(UiTheme.wrap(errorMessage, 340));
        }
    }
}
