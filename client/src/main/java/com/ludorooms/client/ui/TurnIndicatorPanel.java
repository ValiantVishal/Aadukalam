package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.SoundEffects;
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
    private final JPanel timerBar;
    private Timer countdownTimer;
    private long turnDeadline = 0;
    private long turnLengthMs = 1;    // full length of the current turn, for the bar
    private boolean myTurn = false;
    private boolean lowTimeWarned = false;
    private PlayerColor currentColor = null;

    private static final int LOW_TIME_SECONDS = 5;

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

        countdownLabel = UiTheme.label("--", UiTheme.FONT_TITLE.deriveFont(24f), UiTheme.TEXT_MUTED);
        countdownLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        countdownLabel.setToolTipText("Time left this turn");
        add(countdownLabel, BorderLayout.EAST);

        // draining bar under the text: the time left at a glance. It keeps draining with
        // Reduce motion on (it's information); only the low-time pulse is switched off.
        timerBar = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                paintTimerBar((Graphics2D) g, getWidth(), getHeight());
            }
        };
        timerBar.setOpaque(false);
        timerBar.setPreferredSize(new Dimension(10, 6));
        JPanel barWrap = new JPanel(new BorderLayout());
        barWrap.setOpaque(false);
        barWrap.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        barWrap.add(timerBar, BorderLayout.CENTER);
        add(barWrap, BorderLayout.SOUTH);

        countdownTimer = new Timer(100, e -> updateCountdown());
    }

    // never squeeze below the content (text + timer bar) when the sidebar is short
    @Override
    public Dimension getMinimumSize() {
        return new Dimension(200, getPreferredSize().height);
    }

    public void setTurn(String nickname, PlayerColor color, boolean isMe, long localDeadlineMillis) {
        this.turnDeadline = localDeadlineMillis;
        this.currentColor = color;
        this.myTurn = isMe;
        this.lowTimeWarned = false;
        // TURN_CHANGED always starts a full turn; a mid-game snapshot may start part-way
        long remaining = Math.max(1, localDeadlineMillis - System.currentTimeMillis());
        this.turnLengthMs = Math.max(remaining, 1);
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
        turnDeadline = 0;
        timerBar.repaint();
        repaint();
    }

    private void paintTimerBar(Graphics2D g, int w, int h) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(UiTheme.BG_INPUT);
        g2.fill(new RoundRectangle2D.Float(0, 0, w, h, h, h));

        long remainingMs = Math.max(0, turnDeadline - System.currentTimeMillis());
        float fraction = turnDeadline == 0 ? 0f : Math.min(1f, remainingMs / (float) turnLengthMs);
        if (fraction > 0) {
            boolean low = remainingMs <= LOW_TIME_SECONDS * 1000L;
            Color fill = low ? UiTheme.DANGER : (currentColor != null ? UiTheme.colorOf(currentColor) : UiTheme.PRIMARY);
            if (low && !ClientPrefs.isReduceMotion()) {
                // gentle pulse in the last seconds
                double pulse = (Math.sin(System.currentTimeMillis() / 160.0) + 1) / 2;
                fill = UiTheme.mix(fill, UiTheme.TEXT_PRIMARY, 0.25 * pulse);
            }
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, Math.max(h, w * fraction), h, h, h));
        }
        g2.dispose();
    }

    private void updateCountdown() {
        long remainingMs = turnDeadline - System.currentTimeMillis();
        int remainingSec = (int) Math.max(0, Math.ceil(remainingMs / 1000.0));

        countdownLabel.setText(remainingSec + "s");
        boolean low = remainingMs > 0 && remainingSec <= LOW_TIME_SECONDS;
        countdownLabel.setForeground(low ? UiTheme.DANGER : UiTheme.TEXT_PRIMARY);
        if (low && myTurn && !lowTimeWarned) {
            lowTimeWarned = true;
            SoundEffects.play(SoundEffects.Sound.TIME_LOW); // one tick, only on your own turn
        }
        timerBar.repaint();

        if (remainingMs <= 0) {
            countdownTimer.stop();
        }
    }
}
