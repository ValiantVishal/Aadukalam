package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Whose turn it is, and a countdown to the turn deadline. On your own turn the card
 * is tinted with your color and gets a colored outline.
 */
public class TurnIndicatorPanel extends JPanel {

    private final JLabel turnPlayerLabel;
    private final JLabel subLabel;
    private final JLabel countdownLabel;
    private final JPanel colorBar;
    private Timer countdownTimer;
    private long turnDeadline = 0;
    private PlayerColor currentColor = null;

    public TurnIndicatorPanel() {
        setLayout(new BorderLayout(14, 0));
        UiTheme.card(this, 10, 16);

        // vertical bar in the current player's color
        colorBar = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(currentColor != null ? UiTheme.colorOf(currentColor) : UiTheme.BORDER_STRONG);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 6, 6));
                g2.dispose();
            }
        };
        colorBar.setOpaque(false);
        colorBar.setPreferredSize(new Dimension(6, 40));
        add(colorBar, BorderLayout.WEST);

        JPanel text = new JPanel(new BorderLayout(0, 2));
        text.setOpaque(false);
        turnPlayerLabel = UiTheme.label("Waiting for match...", UiTheme.FONT_TITLE.deriveFont(20f), UiTheme.TEXT_PRIMARY);
        turnPlayerLabel.setIconTextGap(10);
        text.add(turnPlayerLabel, BorderLayout.CENTER);
        subLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        text.add(subLabel, BorderLayout.SOUTH);
        add(text, BorderLayout.CENTER);

        countdownLabel = UiTheme.label("--", UiTheme.FONT_TITLE.deriveFont(22f), UiTheme.TEXT_MUTED);
        countdownLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        countdownLabel.setToolTipText("Time left this turn");
        add(countdownLabel, BorderLayout.EAST);

        countdownTimer = new Timer(100, e -> updateCountdown());
        setMinimumSize(new Dimension(200, 66));
    }

    public void setTurn(String nickname, PlayerColor color, boolean isMe, long localDeadlineMillis) {
        this.turnDeadline = localDeadlineMillis;
        this.currentColor = color;
        colorBar.repaint();

        String colorName = color != null ? color.getDisplayName() : "";
        // the player's shape next to the name, so the turn doesn't depend on color alone
        turnPlayerLabel.setIcon(color != null ? Icons.playerMark(color, UiTheme.colorOf(color), 20) : null);
        if (isMe) {
            turnPlayerLabel.setText("Your turn!");
            subLabel.setText("You're " + colorName + " (" + Icons.shapeName(color) + "). Roll the dice.");
            Color playerColor = UiTheme.colorOf(color != null ? color : PlayerColor.RED);
            setBackground(UiTheme.mix(UiTheme.BG_CARD, playerColor, 0.18));
            setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(10, 16, 10, 16), playerColor));
        } else {
            turnPlayerLabel.setText(nickname + "'s turn");
            subLabel.setText(colorName + " (" + Icons.shapeName(color) + ")");
            setBackground(UiTheme.BG_CARD);
            setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(10, 16, 10, 16)));
        }
        repaint();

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
        setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(10, 16, 10, 16)));
        countdownLabel.setText("--");
        countdownLabel.setForeground(UiTheme.TEXT_MUTED);
        turnPlayerLabel.setIcon(null);
        repaint();
    }

    private void updateCountdown() {
        long remainingMs = turnDeadline - System.currentTimeMillis();
        int remainingSec = (int) Math.max(0, Math.ceil(remainingMs / 1000.0));

        countdownLabel.setText(remainingSec + "s");
        countdownLabel.setForeground(remainingSec <= 5 ? UiTheme.DANGER : UiTheme.TEXT_PRIMARY);

        if (remainingMs <= 0) {
            countdownTimer.stop();
        }
    }
}
