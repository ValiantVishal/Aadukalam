package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.server.ChatServer;
import com.ludorooms.shared.ConfigLoader;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/**
 * "Join a Game": the host's address typed in by hand (remembered for next time).
 */
public class JoinGamePanel extends JPanel {

    private static final int CARD_WIDTH = 460;

    private final MainFrame mainFrame;
    private final JTextField hostField;
    private final JTextField portField;
    private final JButton joinButton;
    private final JButton backButton;
    private final JLabel errorLabel;
    private boolean joining = false;

    public JoinGamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 24, 28);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel title = UiTheme.label("Join a Game", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(title, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 18, 0);
        JLabel subtitle = UiTheme.label("Type the address the host sees in their waiting room.",
                UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.gridwidth = 1;
        gbc.insets = new Insets(0, 0, 6, 8);
        card.add(UiTheme.label("Host IP address", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);
        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.insets = new Insets(0, 0, 6, 0);
        card.add(UiTheme.label("Port", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 12, 8);
        hostField = new JTextField(ClientPrefs.getLastHost(ConfigLoader.getString("server.host", "")));
        UiTheme.styleField(hostField);
        hostField.setPreferredSize(new Dimension(300, 40));
        card.add(hostField, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.insets = new Insets(0, 0, 12, 0);
        portField = new JTextField(String.valueOf(ClientPrefs.getLastPort(
                ConfigLoader.getInt("server.tcp.port", ChatServer.DEFAULT_TCP_PORT))));
        UiTheme.styleField(portField);
        portField.setPreferredSize(new Dimension(100, 40));
        card.add(portField, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 8, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 10, 0);
        joinButton = ThemedButtonUI.primary("Join");
        joinButton.setFont(UiTheme.FONT_HEADER);
        joinButton.setPreferredSize(new Dimension(CARD_WIDTH, 44));
        joinButton.addActionListener(e -> joinManual());
        card.add(joinButton, gbc);

        gbc.gridy++;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 0, 0, 0);
        backButton = ThemedButtonUI.link("Back");
        backButton.addActionListener(e -> {
            if (!joining) {
                mainFrame.showCard(MainFrame.CARD_HOME);
            }
        });
        card.add(backButton, gbc);

        KeyAdapter enterJoins = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !joining) {
                    joinManual();
                }
            }
        };
        hostField.addKeyListener(enterJoins);
        portField.addKeyListener(enterJoins);

        add(card);
    }

    public void onEntered() {
        setJoining(false);
        showError(" ");
    }

    private void joinManual() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            showError("Type the host's IP address, e.g. 192.168.1.20.");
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
        join(host, port);
    }

    void join(String host, int port) {
        if (joining) {
            return;
        }
        showError(" ");
        setJoining(true);
        mainFrame.joinGame(host, port, ClientPrefs.getLastNickname(), message -> {
            setJoining(false);
            showError(message);
        });
    }

    private void setJoining(boolean joining) {
        this.joining = joining;
        joinButton.setEnabled(!joining);
        backButton.setEnabled(!joining);
        hostField.setEnabled(!joining);
        portField.setEnabled(!joining);
        joinButton.setText(joining ? "Joining..." : "Join");
    }

    private void showError(String message) {
        errorLabel.setText(message.isBlank() ? " " : UiTheme.wrap(message, CARD_WIDTH - 20));
    }
}
