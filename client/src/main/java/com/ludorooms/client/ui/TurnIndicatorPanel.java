package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Whose turn it is, and a countdown to the server's turn deadline.
 */
public class TurnIndicatorPanel extends JPanel {

    private final JLabel turnPlayerLabel;
    private final JLabel countdownLabel;
    private final JPanel colorBadge;
    private Timer countdownTimer;
    private long turnDeadline = 0;
    private PlayerColor currentColor = PlayerColor.RED;

    public TurnIndicatorPanel() {
        setLayout(new BorderLayout(10, 8));
        setBackground(UiTheme.BG_CARD);
        setBorder(UiTheme.createCardBorder());

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topRow.setOpaque(false);

        colorBadge = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color c = UiTheme.colorOf(currentColor);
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

        countdownLabel = new JLabel("⏱️ 20s", SwingConstants.RIGHT);
        countdownLabel.setFont(UiTheme.FONT_BODY_BOLD);
        countdownLabel.setForeground(UiTheme.PRIMARY);
        add(countdownLabel, BorderLayout.EAST);

        initTimer();
    }

    private void initTimer() {
        countdownTimer = new Timer(100, e -> updateCountdown());
    }

    public void setTurn(String nickname, PlayerColor color, boolean isMe, long localDeadlineMillis) {
        this.turnDeadline = localDeadlineMillis;
        this.currentColor = color != null ? color : PlayerColor.RED;
        colorBadge.repaint();

        Color playerColor = UiTheme.colorOf(currentColor);
        if (isMe) {
            // banner look: tinted with your color and a thick border
            turnPlayerLabel.setText("Your turn! (" + currentColor.getDisplayName() + ")");
            turnPlayerLabel.setForeground(playerColor.darker());
            setBackground(tint(playerColor));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(playerColor, 3, true),
                    BorderFactory.createEmptyBorder(18, 22, 18, 22)
            ));
        } else {
            turnPlayerLabel.setText("Turn: " + nickname + " (" + currentColor.getDisplayName() + ")");
            turnPlayerLabel.setForeground(UiTheme.TEXT_PRIMARY);
            setBackground(UiTheme.BG_CARD);
            setBorder(UiTheme.createCardBorder());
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
        setBackground(UiTheme.BG_CARD);
        setBorder(UiTheme.createCardBorder());
        countdownLabel.setText("⏱️ --");
    }

    // 85% white, 15% player color
    private static Color tint(Color c) {
        return new Color(
                (int) (c.getRed() * 0.15 + 255 * 0.85),
                (int) (c.getGreen() * 0.15 + 255 * 0.85),
                (int) (c.getBlue() * 0.15 + 255 * 0.85));
    }

    private void updateCountdown() {
        long remainingMs = turnDeadline - System.currentTimeMillis();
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
