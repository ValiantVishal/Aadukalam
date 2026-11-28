package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Shown when the match ends. Back to the room (for a rematch) or leave the room.
 */
public class GameOverDialog extends JDialog {

    private boolean closed = false;

    public GameOverDialog(Frame owner, String winnerNickname, boolean isLocalWinner, Runnable onBackToRoom, Runnable onLeaveRoom) {
        super(owner, "Game Over", true);
        // the X button does the same as "Back to Room", otherwise we'd be stuck on a dead game screen
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close(onBackToRoom);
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

        JButton roomButton = new JButton("Back to Room");
        roomButton.setFont(UiTheme.FONT_HEADER);
        roomButton.setBackground(UiTheme.PRIMARY);
        roomButton.setForeground(Color.WHITE);
        roomButton.setFocusPainted(false);
        roomButton.setPreferredSize(new Dimension(180, 42));
        roomButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        roomButton.setToolTipText("Stay in the room. The host can start a rematch.");
        roomButton.addActionListener(e -> close(onBackToRoom));

        JButton leaveButton = new JButton("Leave Room");
        leaveButton.setFont(UiTheme.FONT_BODY_BOLD);
        leaveButton.setBackground(Color.WHITE);
        leaveButton.setForeground(UiTheme.DANGER);
        leaveButton.setFocusPainted(false);
        leaveButton.setPreferredSize(new Dimension(140, 42));
        leaveButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        leaveButton.addActionListener(e -> close(onLeaveRoom));

        JPanel buttonWrapper = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        buttonWrapper.setOpaque(false);
        buttonWrapper.add(roomButton);
        buttonWrapper.add(leaveButton);
        content.add(buttonWrapper, BorderLayout.SOUTH);

        getContentPane().add(content);
        getRootPane().setDefaultButton(roomButton);
        pack();
        setLocationRelativeTo(owner);
    }

    // closes without running either action (e.g. the host already started a rematch)
    public void dismiss() {
        close(null);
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
