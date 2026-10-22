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

/**
 * Screen 4: Join Room Panel.
 * Validates and auto-uppercases 6-character room codes to join an existing room.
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

        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(UiTheme.BG_CARD);
        card.setBorder(UiTheme.createCardBorder());
        card.setPreferredSize(new Dimension(480, 420));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 16, 8, 16);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;

        JLabel titleLabel = new JLabel("Join a Private Room", SwingConstants.CENTER);
        titleLabel.setFont(UiTheme.FONT_TITLE);
        titleLabel.setForeground(UiTheme.SUCCESS);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        JLabel subtitle = new JLabel("Enter the 6-character code shared by the host:", SwingConstants.CENTER);
        subtitle.setFont(UiTheme.FONT_SUBTITLE);
        subtitle.setForeground(UiTheme.TEXT_MUTED);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 16, 16, 16);
        JSeparator sep = new JSeparator();
        sep.setForeground(UiTheme.BORDER_COLOR);
        card.add(sep, gbc);

        // Code Input
        gbc.gridy++;
        gbc.insets = new Insets(8, 16, 4, 16);
        JLabel codeLabel = new JLabel("Room Code (6 characters):");
        codeLabel.setFont(UiTheme.FONT_BODY_BOLD);
        codeLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(codeLabel, gbc);

        gbc.gridy++;
        codeField = new JTextField();
        codeField.setFont(UiTheme.FONT_CODE);
        codeField.setHorizontalAlignment(JTextField.CENTER);
        codeField.setPreferredSize(new Dimension(400, 46));

        // Auto-uppercase and 6-character length limit filter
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

        // Inline Error Label
        gbc.gridy++;
        gbc.insets = new Insets(6, 16, 6, 16);
        errorLabel = new JLabel(" ", SwingConstants.CENTER);
        errorLabel.setFont(UiTheme.FONT_SMALL);
        errorLabel.setForeground(UiTheme.DANGER);
        card.add(errorLabel, gbc);

        // Join Button
        gbc.gridy++;
        gbc.insets = new Insets(8, 16, 8, 16);
        joinButton = new JButton("Join Room");
        joinButton.setFont(UiTheme.FONT_HEADER);
        joinButton.setBackground(UiTheme.SUCCESS);
        joinButton.setForeground(Color.WHITE);
        joinButton.setFocusPainted(false);
        joinButton.setPreferredSize(new Dimension(400, 44));
        joinButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        joinButton.addActionListener(e -> attemptJoin());
        card.add(joinButton, gbc);

        // Back Button
        gbc.gridy++;
        backButton = new JButton("← Back to Lobby");
        backButton.setFont(UiTheme.FONT_BODY);
        backButton.setBackground(Color.WHITE);
        backButton.setForeground(UiTheme.TEXT_MUTED);
        backButton.setFocusPainted(false);
        backButton.setPreferredSize(new Dimension(400, 36));
        backButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        backButton.addActionListener(e -> {
            if (!joining) {
                mainFrame.showCard(MainFrame.CARD_LOBBY);
            }
        });
        card.add(backButton, gbc);

        // Enter submits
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
    public void onRoomJoined(String roomCode, String hostName, java.util.List<String> members) {
        setJoiningState(false);
        errorLabel.setText(" ");
    }

    @Override
    public void onError(String errorMessage) {
        if (joining) {
            setJoiningState(false);
            errorLabel.setText(errorMessage);
        }
    }
}
