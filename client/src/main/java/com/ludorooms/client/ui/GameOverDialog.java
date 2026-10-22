package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Modal dialog presented when a player wins the Ludo game.
 * Displays celebratory message and a "Back to Lobby" button.
 */
public class GameOverDialog extends JDialog {

    public GameOverDialog(Frame owner, String winnerNickname, boolean isLocalWinner, Runnable onBackToLobby) {
        super(owner, "Game Over", true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(UiTheme.BG_CARD);
        content.setBorder(new EmptyBorder(24, 32, 24, 32));

        // Center: Trophy & Message
        JPanel centerPanel = new JPanel(new GridLayout(3, 1, 6, 8));
        centerPanel.setOpaque(false);

        JLabel trophyLabel = new JLabel("🏆", SwingConstants.CENTER);
        trophyLabel.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 56));
        centerPanel.add(trophyLabel);

        JLabel titleLabel = new JLabel(isLocalWinner ? "Victory!" : "Game Over", SwingConstants.CENTER);
        titleLabel.setFont(UiTheme.FONT_TITLE);
        titleLabel.setForeground(isLocalWinner ? UiTheme.SUCCESS : UiTheme.TEXT_PRIMARY);
        centerPanel.add(titleLabel);

        String desc = isLocalWinner
                ? "Congratulations! You moved all 4 pawns to home!"
                : winnerNickname + " won the match by finishing all 4 pawns!";
        JLabel messageLabel = new JLabel(desc, SwingConstants.CENTER);
        messageLabel.setFont(UiTheme.FONT_BODY);
        messageLabel.setForeground(UiTheme.TEXT_MUTED);
        centerPanel.add(messageLabel);

        content.add(centerPanel, BorderLayout.CENTER);

        // Bottom Button
        JButton lobbyButton = new JButton("Back to Lobby");
        lobbyButton.setFont(UiTheme.FONT_HEADER);
        lobbyButton.setBackground(UiTheme.PRIMARY);
        lobbyButton.setForeground(Color.WHITE);
        lobbyButton.setFocusPainted(false);
        lobbyButton.setPreferredSize(new Dimension(220, 42));
        lobbyButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        lobbyButton.addActionListener(e -> {
            dispose();
            if (onBackToLobby != null) {
                onBackToLobby.run();
            }
        });

        JPanel buttonWrapper = new JPanel(new FlowLayout(FlowLayout.CENTER));
        buttonWrapper.setOpaque(false);
        buttonWrapper.add(lobbyButton);
        content.add(buttonWrapper, BorderLayout.SOUTH);

        getContentPane().add(content);
        pack();
        setLocationRelativeTo(owner);
    }
}
