package com.ludorooms.client.ui;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.RoomCodeUtil;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/**
 * First screen: server address and nickname.
 */
public class HomePanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;

    private final JTextField hostField;
    private final JTextField portField;
    private final JTextField nicknameField;
    private final JLabel errorLabel;
    private final JButton connectButton;
    private final JLabel statusLabel;

    private static final int REPLY_TIMEOUT_MS = 10000;

    private volatile boolean connecting = false;
    // gives up if the server accepts the socket but never answers NICK
    private final Timer replyTimer;

    public HomePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(UiTheme.BG_CARD);
        card.setBorder(UiTheme.createCardBorder());
        card.setPreferredSize(new Dimension(460, 480));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 12, 6, 12);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;

        JLabel titleLabel = new JLabel("🎲 Ludo Rooms", SwingConstants.CENTER);
        titleLabel.setFont(UiTheme.FONT_TITLE);
        titleLabel.setForeground(UiTheme.PRIMARY);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        JLabel subtitleLabel = new JLabel("Private Multiplayer Rooms & Live Voice", SwingConstants.CENTER);
        subtitleLabel.setFont(UiTheme.FONT_SUBTITLE);
        subtitleLabel.setForeground(UiTheme.TEXT_MUTED);
        card.add(subtitleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(14, 12, 4, 12);
        JSeparator sep = new JSeparator();
        sep.setForeground(UiTheme.BORDER_COLOR);
        card.add(sep, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(6, 12, 2, 12);
        JLabel hostLabel = new JLabel("Server Host / IP:");
        hostLabel.setFont(UiTheme.FONT_BODY_BOLD);
        hostLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(hostLabel, gbc);

        gbc.gridy++;
        String defaultHost = ConfigLoader.getString("server.host", "127.0.0.1");
        hostField = new JTextField(defaultHost);
        hostField.setFont(UiTheme.FONT_BODY);
        hostField.setPreferredSize(new Dimension(380, 36));
        card.add(hostField, gbc);

        gbc.gridy++;
        JLabel portLabel = new JLabel("Server TCP Port:");
        portLabel.setFont(UiTheme.FONT_BODY_BOLD);
        portLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(portLabel, gbc);

        gbc.gridy++;
        int defaultPort = ConfigLoader.getInt("server.tcp.port", 5000);
        portField = new JTextField(String.valueOf(defaultPort));
        portField.setFont(UiTheme.FONT_BODY);
        portField.setPreferredSize(new Dimension(380, 36));
        card.add(portField, gbc);

        gbc.gridy++;
        JLabel nickLabel = new JLabel("Guest Nickname (2–16 characters):");
        nickLabel.setFont(UiTheme.FONT_BODY_BOLD);
        nickLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(nickLabel, gbc);

        gbc.gridy++;
        nicknameField = new JTextField();
        nicknameField.setFont(UiTheme.FONT_BODY);
        nicknameField.setPreferredSize(new Dimension(380, 36));
        card.add(nicknameField, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(4, 12, 4, 12);
        errorLabel = new JLabel(" ");
        errorLabel.setFont(UiTheme.FONT_SMALL);
        errorLabel.setForeground(UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(8, 12, 6, 12);
        connectButton = new JButton("Connect to Server");
        connectButton.setFont(UiTheme.FONT_HEADER);
        connectButton.setBackground(UiTheme.PRIMARY);
        connectButton.setForeground(Color.WHITE);
        connectButton.setFocusPainted(false);
        connectButton.setPreferredSize(new Dimension(380, 42));
        connectButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        connectButton.addActionListener(e -> attemptConnect());
        card.add(connectButton, gbc);

        gbc.gridy++;
        statusLabel = new JLabel(" ", SwingConstants.CENTER);
        statusLabel.setFont(UiTheme.FONT_SMALL);
        statusLabel.setForeground(UiTheme.TEXT_MUTED);
        card.add(statusLabel, gbc);

        // Enter in any field connects
        KeyAdapter enterSubmit = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !connecting) {
                    attemptConnect();
                }
            }
        };
        hostField.addKeyListener(enterSubmit);
        portField.addKeyListener(enterSubmit);
        nicknameField.addKeyListener(enterSubmit);

        add(card);

        replyTimer = new Timer(REPLY_TIMEOUT_MS, e -> {
            if (connecting) {
                mainFrame.disconnect();
                onConnectionFailed("The server didn't respond. Check the host and port.");
            }
        });
        replyTimer.setRepeats(false);
    }

    private void attemptConnect() {
        errorLabel.setText(" ");
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            errorLabel.setText("Please enter a valid server host or IP.");
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            errorLabel.setText("Port must be a number between 1 and 65535.");
            return;
        }

        String nickname = nicknameField.getText().trim();
        if (!RoomCodeUtil.isValidNickname(nickname)) {
            errorLabel.setText("Nickname must be 2–16 characters (letters, numbers, _, -).");
            return;
        }

        setConnectingState(true);
        mainFrame.connect(host, port, nickname);
    }

    public void setConnectingState(boolean isConnecting) {
        this.connecting = isConnecting;
        connectButton.setEnabled(!isConnecting);
        hostField.setEnabled(!isConnecting);
        portField.setEnabled(!isConnecting);
        nicknameField.setEnabled(!isConnecting);

        if (isConnecting) {
            replyTimer.restart();
        } else {
            replyTimer.stop();
        }

        if (isConnecting) {
            connectButton.setText("Connecting...");
            statusLabel.setText("Connecting and registering nickname with server...");
        } else {
            connectButton.setText("Connect to Server");
            statusLabel.setText(" ");
        }
    }

    public void onConnectionFailed(String message) {
        setConnectingState(false);
        errorLabel.setText(message);
    }

    @Override
    public void onOk(String message) {
        if (connecting) {
            setConnectingState(false);
            errorLabel.setText(" ");
            mainFrame.showCard(MainFrame.CARD_LOBBY);
        }
    }

    @Override
    public void onDisconnected(String reason) {
        if (connecting) {
            onConnectionFailed("Lost connection to the server before it accepted the nickname.");
        }
    }

    @Override
    public void onError(String errorMessage) {
        if (connecting) {
            setConnectingState(false);
            errorLabel.setText(errorMessage);
        }
    }
}
