package com.ludorooms.client.ui;

import javax.swing.*;
import java.awt.*;

/**
 * Screen 2: Lobby Choice Menu.
 * Presents options to Create a Room, Join an existing Room, or Disconnect.
 */
public class LobbyChoicePanel extends JPanel {

    private final MainFrame mainFrame;
    private final JLabel welcomeLabel;

    public LobbyChoicePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        // Center card
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(UiTheme.BG_CARD);
        card.setBorder(UiTheme.createCardBorder());
        card.setPreferredSize(new Dimension(500, 420));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 16, 8, 16);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.gridy = 0;

        // Welcome Nickname Header
        welcomeLabel = new JLabel("Welcome!", SwingConstants.CENTER);
        welcomeLabel.setFont(UiTheme.FONT_TITLE);
        welcomeLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(welcomeLabel, gbc);

        gbc.gridy++;
        JLabel subtitle = new JLabel("Select an option below to play with friends:", SwingConstants.CENTER);
        subtitle.setFont(UiTheme.FONT_SUBTITLE);
        subtitle.setForeground(UiTheme.TEXT_MUTED);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 16, 16, 16);
        JSeparator sep = new JSeparator();
        sep.setForeground(UiTheme.BORDER_COLOR);
        card.add(sep, gbc);

        // Create Room Button
        gbc.gridy++;
        gbc.insets = new Insets(10, 16, 10, 16);
        JButton createButton = new JButton("➕  Create Private Room");
        createButton.setFont(UiTheme.FONT_HEADER);
        createButton.setBackground(UiTheme.PRIMARY);
        createButton.setForeground(Color.WHITE);
        createButton.setFocusPainted(false);
        createButton.setPreferredSize(new Dimension(420, 50));
        createButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        createButton.addActionListener(e -> mainFrame.showCard(MainFrame.CARD_CREATE));
        card.add(createButton, gbc);

        // Join Room Button
        gbc.gridy++;
        JButton joinButton = new JButton("🔑  Join Existing Room");
        joinButton.setFont(UiTheme.FONT_HEADER);
        joinButton.setBackground(UiTheme.SUCCESS);
        joinButton.setForeground(Color.WHITE);
        joinButton.setFocusPainted(false);
        joinButton.setPreferredSize(new Dimension(420, 50));
        joinButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        joinButton.addActionListener(e -> mainFrame.showCard(MainFrame.CARD_JOIN));
        card.add(joinButton, gbc);

        // Disconnect Button
        gbc.gridy++;
        gbc.insets = new Insets(18, 16, 8, 16);
        JButton disconnectButton = new JButton("Disconnect & Return to Home");
        disconnectButton.setFont(UiTheme.FONT_BODY);
        disconnectButton.setBackground(Color.WHITE);
        disconnectButton.setForeground(UiTheme.DANGER);
        disconnectButton.setFocusPainted(false);
        disconnectButton.setBorder(BorderFactory.createLineBorder(UiTheme.DANGER, 1, true));
        disconnectButton.setPreferredSize(new Dimension(420, 38));
        disconnectButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        disconnectButton.addActionListener(e -> mainFrame.disconnect());
        card.add(disconnectButton, gbc);

        add(card);
    }

    public void onEntered(String nickname) {
        welcomeLabel.setText("Welcome, " + (nickname != null ? nickname : "Player") + "!");
    }
}
