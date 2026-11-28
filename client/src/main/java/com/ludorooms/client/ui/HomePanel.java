package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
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
    // what we're connecting with; saved once the server accepts the nickname
    private String pendingHost;
    private int pendingPort;
    private String pendingNickname;
    // gives up if the server accepts the socket but never answers NICK
    private final Timer replyTimer;

    public HomePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 28, 32);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        JLabel logo = new JLabel(Icons.logo(56), SwingConstants.CENTER);
        gbc.insets = new Insets(0, 0, 12, 0);
        card.add(logo, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel titleLabel = UiTheme.label("Ludo Rooms", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        titleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 24, 0);
        JLabel subtitleLabel = UiTheme.label("Play Ludo with friends, with voice chat", UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitleLabel, gbc);

        // last successful connection, falling back to config.properties
        hostField = new JTextField(ClientPrefs.getLastHost(ConfigLoader.getString("server.host", "127.0.0.1")));
        portField = new JTextField(String.valueOf(ClientPrefs.getLastPort(ConfigLoader.getInt("server.tcp.port", 5000))));
        nicknameField = new JTextField(ClientPrefs.getLastNickname());
        addField(card, gbc, "Server address", hostField);
        addField(card, gbc, "Port", portField);
        addField(card, gbc, "Nickname (2-16 letters, numbers, _ or -)", nicknameField);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(4, 0, 8, 0);
        connectButton = ThemedButtonUI.primary("Connect to Server");
        connectButton.setFont(UiTheme.FONT_HEADER);
        connectButton.setPreferredSize(new Dimension(360, 46));
        connectButton.addActionListener(e -> attemptConnect());
        card.add(connectButton, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 0, 0);
        statusLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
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

    // small label above, field below
    private static void addField(JPanel card, GridBagConstraints gbc, String labelText, JTextField field) {
        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 6, 0);
        card.add(UiTheme.label(labelText, UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 14, 0);
        UiTheme.styleField(field);
        field.setPreferredSize(new Dimension(360, 40));
        card.add(field, gbc);
    }

    // wraps long messages (e.g. connection errors) to the card width
    private void showError(String message) {
        errorLabel.setText(UiTheme.wrap(message, 340));
    }

    private void attemptConnect() {
        showError(" ");
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            showError("Please enter a valid server host or IP.");
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            showError("Port must be a number between 1 and 65535.");
            return;
        }

        String nickname = nicknameField.getText().trim();
        if (!RoomCodeUtil.isValidNickname(nickname)) {
            showError("Nickname must be 2–16 characters (letters, numbers, _, -).");
            return;
        }

        pendingHost = host;
        pendingPort = port;
        pendingNickname = nickname;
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
        showError(message);
    }

    @Override
    public void onOk(String message) {
        if (connecting) {
            ClientPrefs.saveLastConnection(pendingHost, pendingPort, pendingNickname);
            setConnectingState(false);
            showError(" ");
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
            showError(errorMessage);
        }
    }
}
