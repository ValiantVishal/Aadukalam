package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Shown when the match ends. Only way out is back to the lobby.
 */
public class GameOverDialog extends JDialog {

    private boolean closed = false;

    public GameOverDialog(Frame owner, String winnerNickname, boolean isLocalWinner, Runnable onBackToLobby) {
        super(owner, "Game Over", true);
        // the X button does the same as "Back to Lobby", otherwise we'd be stuck on a dead game screen
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close(onBackToLobby);
            }
        });
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(UiTheme.BG_CARD);
        content.setBorder(new EmptyBorder(24, 32, 24, 32));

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

        JButton lobbyButton = new JButton("Back to Lobby");
        lobbyButton.setFont(UiTheme.FONT_HEADER);
        lobbyButton.setBackground(UiTheme.PRIMARY);
        lobbyButton.setForeground(Color.WHITE);
        lobbyButton.setFocusPainted(false);
        lobbyButton.setPreferredSize(new Dimension(220, 42));
        lobbyButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        lobbyButton.addActionListener(e -> close(onBackToLobby));

        JPanel buttonWrapper = new JPanel(new FlowLayout(FlowLayout.CENTER));
        buttonWrapper.setOpaque(false);
        buttonWrapper.add(lobbyButton);
        content.add(buttonWrapper, BorderLayout.SOUTH);

        getContentPane().add(content);
        pack();
        setLocationRelativeTo(owner);
    }

    private void close(Runnable action) {
        if (closed) {
            return;
        }
        closed = true;
        dispose();
        if (action != null) {
            action.run();
        }
    }
}
