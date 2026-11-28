package com.ludorooms.client.ui;

import javax.swing.*;
import java.awt.*;

/**
 * Create or join a room, or disconnect.
 */
public class LobbyChoicePanel extends JPanel {

    private final MainFrame mainFrame;
    private final JLabel welcomeLabel;

    public LobbyChoicePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 28, 32);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.insets = new Insets(0, 0, 4, 0);
        welcomeLabel = UiTheme.label("Welcome!", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        welcomeLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(welcomeLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 24, 0);
        JLabel subtitle = UiTheme.label("Start a new room or join a friend's.", UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(0, 0, 0, 8);
        JButton createButton = tile(ThemedButtonUI.primary(""), "Create Room", "Get a code to share");
        createButton.addActionListener(e -> mainFrame.showCard(MainFrame.CARD_CREATE));
        card.add(createButton, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 8, 0, 0);
        JButton joinButton = tile(ThemedButtonUI.success(""), "Join Room", "Enter a friend's code");
        joinButton.addActionListener(e -> mainFrame.showCard(MainFrame.CARD_JOIN));
        card.add(joinButton, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.CENTER;
        gbc.insets = new Insets(22, 0, 0, 0);
        JButton disconnectButton = ThemedButtonUI.link("Disconnect");
        disconnectButton.addActionListener(e -> mainFrame.disconnect());
        card.add(disconnectButton, gbc);

        add(card);
    }

    // big two-line button: title and a short description
    private static JButton tile(JButton button, String title, String description) {
        button.setText("<html><div style='text-align:center'>"
                + "<div style='font-size:15pt; font-weight:bold'>" + title + "</div>"
                + "<div style='font-size:11pt; font-weight:normal; margin-top:6px'>" + description + "</div>"
                + "</div></html>");
        button.setForeground(UiTheme.TEXT_ON_FILL); // HTML text uses the foreground color
        button.setPreferredSize(new Dimension(210, 120));
        return button;
    }

    public void onEntered(String nickname) {
        welcomeLabel.setText("Welcome, " + (nickname != null ? nickname : "Player") + "!");
    }
}
