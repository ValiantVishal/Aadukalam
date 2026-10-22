package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Displays the current player's turn, color badge, and a real-time countdown timer
 * driven by javax.swing.Timer tracking the turn deadline.
 */
public class TurnIndicatorPanel extends JPanel {

    private final JLabel turnPlayerLabel;
    private final JLabel countdownLabel;
    private final JPanel colorBadge;
    private javax.swing.Timer countdownTimer;
    private long currentDeadlineEpochMillis = 0;
    private PlayerColor currentColor = PlayerColor.RED;

    public TurnIndicatorPanel() {
        setLayout(new BorderLayout(10, 8));
        setBackground(UiTheme.BG_CARD);
        setBorder(UiTheme.createCardBorder());

        // Top Row: Color badge + Turn Name
        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topRow.setOpaque(false);

        colorBadge = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color c = switch (currentColor) {
                    case RED -> new Color(239, 68, 68);
                    case GREEN -> new Color(16, 185, 129);
                    case YELLOW -> new Color(245, 158, 11);
                    case BLUE -> new Color(59, 130, 246);
                };
                g2.setColor(c);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 6, 6));
                g2.dispose();
            }
        };
        colorBadge.setPreferredSize(new Dimension(16, 16));
        colorBadge.setOpaque(false);
        topRow.add(colorBadge);

        turnPlayerLabel = new JLabel("Turn: Waiting...");
        turnPlayerLabel.setFont(UiTheme.FONT_HEADER);
        turnPlayerLabel.setForeground(UiTheme.TEXT_PRIMARY);
        topRow.add(turnPlayerLabel);

        add(topRow, BorderLayout.WEST);

        // Right / Countdown Timer
        countdownLabel = new JLabel("⏱️ 20s", SwingConstants.RIGHT);
        countdownLabel.setFont(UiTheme.FONT_BODY_BOLD);
        countdownLabel.setForeground(UiTheme.PRIMARY);
        add(countdownLabel, BorderLayout.EAST);

        initTimer();
    }

    private void initTimer() {
        countdownTimer = new javax.swing.Timer(100, e -> updateCountdown());
    }

    public void setTurn(String nickname, PlayerColor color, boolean isMe, long deadlineEpochMillis) {
        this.currentDeadlineEpochMillis = deadlineEpochMillis;
        this.currentColor = color != null ? color : PlayerColor.RED;
        colorBadge.repaint();

        if (isMe) {
            turnPlayerLabel.setText("Your Turn! (" + currentColor.getDisplayName() + ")");
            turnPlayerLabel.setForeground(UiTheme.PRIMARY);
        } else {
            turnPlayerLabel.setText("Turn: " + nickname + " (" + currentColor.getDisplayName() + ")");
            turnPlayerLabel.setForeground(UiTheme.TEXT_PRIMARY);
        }

        updateCountdown();
        if (!countdownTimer.isRunning()) {
            countdownTimer.start();
        }
    }

    public void stopTimer() {
        if (countdownTimer != null) {
            countdownTimer.stop();
        }
        countdownLabel.setText("⏱️ --");
    }

    private void updateCountdown() {
        long remainingMs = currentDeadlineEpochMillis - System.currentTimeMillis();
        int remainingSec = (int) Math.max(0, Math.ceil(remainingMs / 1000.0));

        countdownLabel.setText("⏱️ " + remainingSec + "s");

        if (remainingSec <= 5) {
            countdownLabel.setForeground(UiTheme.DANGER);
        } else {
            countdownLabel.setForeground(UiTheme.PRIMARY);
        }

        if (remainingMs <= 0) {
            countdownTimer.stop();
        }
    }
}
