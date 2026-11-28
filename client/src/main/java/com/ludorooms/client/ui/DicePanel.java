package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Dice face and the Roll button.
 */
public class DicePanel extends JPanel {

    private final MainFrame mainFrame;
    private final JButton rollButton;
    private final JLabel statusLabel;
    private int currentDiceValue = 1;
    private boolean isMyTurn = false;
    private boolean hasRolled = false;
    private boolean awaitingRoll = false; // ROLL_DICE sent, no DICE_RESULT yet

    private final JPanel diceFacePanel;

    public DicePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG_CARD);
        setBorder(UiTheme.createCardBorder());

        statusLabel = new JLabel("Waiting for match...", SwingConstants.CENTER);
        statusLabel.setFont(UiTheme.FONT_BODY_BOLD);
        statusLabel.setForeground(UiTheme.TEXT_MUTED);
        add(statusLabel, BorderLayout.NORTH);

        JPanel centerBox = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        centerBox.setOpaque(false);

        diceFacePanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int size = 64;
                int x = (getWidth() - size) / 2;
                int y = (getHeight() - size) / 2;

                g2.setColor(new Color(0, 0, 0, 30));
                g2.fill(new RoundRectangle2D.Float(x + 2, y + 3, size, size, 14, 14));

                g2.setColor(new Color(255, 255, 255));
                g2.fill(new RoundRectangle2D.Float(x, y, size, size, 14, 14));

                g2.setColor(new Color(203, 213, 225));
                g2.setStroke(new BasicStroke(2.0f));
                g2.draw(new RoundRectangle2D.Float(x, y, size, size, 14, 14));

                drawPips(g2, x, y, size, currentDiceValue);

                g2.dispose();
            }
        };
        diceFacePanel.setPreferredSize(new Dimension(74, 74));
        diceFacePanel.setOpaque(false);
        centerBox.add(diceFacePanel);

        add(centerBox, BorderLayout.CENTER);

        rollButton = new JButton("🎲  Roll Dice");
        rollButton.setFont(UiTheme.FONT_HEADER);
        rollButton.setBackground(UiTheme.PRIMARY);
        rollButton.setForeground(Color.WHITE);
        rollButton.setFocusPainted(false);
        rollButton.setPreferredSize(new Dimension(200, 42));
        rollButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        rollButton.setEnabled(false);
        rollButton.setToolTipText("Shortcut: R");
        rollButton.addActionListener(e -> onRollClicked());

        JPanel buttonWrapper = new JPanel(new BorderLayout());
        buttonWrapper.setOpaque(false);
        buttonWrapper.add(rollButton, BorderLayout.CENTER);
        add(buttonWrapper, BorderLayout.SOUTH);
    }

    // keyboard shortcut; same rules as the button
    public void requestRoll() {
        if (rollButton.isVisible() && rollButton.isEnabled()) {
            onRollClicked();
        }
    }

    private void onRollClicked() {
        if (!isMyTurn || hasRolled) {
            return;
        }
        // disable right away so it can't be double clicked
        rollButton.setEnabled(false);
        hasRolled = true;
        awaitingRoll = true;
        statusLabel.setText("Rolling...");
        mainFrame.send(Protocol.CMD_ROLL_DICE);
    }

    public void onTurnChanged(String currentTurnNick, boolean isMe) {
        this.isMyTurn = isMe;
        this.hasRolled = false;
        this.awaitingRoll = false;

        if (isMe) {
            statusLabel.setText("Your turn! Roll the dice.");
            statusLabel.setForeground(UiTheme.PRIMARY);
            rollButton.setEnabled(true);
        } else {
            statusLabel.setText(currentTurnNick + "'s turn...");
            statusLabel.setForeground(UiTheme.TEXT_MUTED);
            rollButton.setEnabled(false);
        }
    }

    public void onDiceResult(String rollerNick, int value) {
        this.awaitingRoll = false;
        this.currentDiceValue = Math.min(6, Math.max(1, value));
        diceFacePanel.repaint();

        if (isMyTurn) {
            hasRolled = true;
            rollButton.setEnabled(false);
            if (value == 6) {
                statusLabel.setText("You rolled a 6! Select a pawn.");
            } else {
                statusLabel.setText("You rolled a " + value + ".");
            }
        } else {
            statusLabel.setText(rollerNick + " rolled a " + value);
        }
    }

    // spectators get no Roll button
    public void setSpectating(boolean spectating) {
        rollButton.setVisible(!spectating);
        if (spectating) {
            statusLabel.setText("You're watching this match.");
            statusLabel.setForeground(UiTheme.TEXT_MUTED);
        }
    }

    public void onGameOver() {
        isMyTurn = false;
        awaitingRoll = false;
        rollButton.setEnabled(false);
        statusLabel.setText("Game over");
        statusLabel.setForeground(UiTheme.TEXT_MUTED);
    }

    // server rejected our roll: let the player try again
    public void onRequestFailed() {
        if (awaitingRoll && isMyTurn) {
            awaitingRoll = false;
            hasRolled = false;
            rollButton.setEnabled(true);
            statusLabel.setText("Roll didn't go through. Try again.");
            statusLabel.setForeground(UiTheme.DANGER);
        }
    }

    private void drawPips(Graphics2D g2, int x, int y, int size, int val) {
        g2.setColor(new Color(15, 23, 42));
        float pipRadius = size * 0.085f;
        float d = pipRadius * 2;

        float left = x + size * 0.25f - pipRadius;
        float midX = x + size * 0.50f - pipRadius;
        float right = x + size * 0.75f - pipRadius;

        float top = y + size * 0.25f - pipRadius;
        float midY = y + size * 0.50f - pipRadius;
        float bottom = y + size * 0.75f - pipRadius;

        switch (val) {
            case 1 -> fillCircle(g2, midX, midY, d);
            case 2 -> {
                fillCircle(g2, left, top, d);
                fillCircle(g2, right, bottom, d);
            }
            case 3 -> {
                fillCircle(g2, left, top, d);
                fillCircle(g2, midX, midY, d);
                fillCircle(g2, right, bottom, d);
            }
            case 4 -> {
                fillCircle(g2, left, top, d);
                fillCircle(g2, right, top, d);
                fillCircle(g2, left, bottom, d);
                fillCircle(g2, right, bottom, d);
            }
            case 5 -> {
                fillCircle(g2, left, top, d);
                fillCircle(g2, right, top, d);
                fillCircle(g2, midX, midY, d);
                fillCircle(g2, left, bottom, d);
                fillCircle(g2, right, bottom, d);
            }
            case 6 -> {
                fillCircle(g2, left, top, d);
                fillCircle(g2, right, top, d);
                fillCircle(g2, left, midY, d);
                fillCircle(g2, right, midY, d);
                fillCircle(g2, left, bottom, d);
                fillCircle(g2, right, bottom, d);
            }
        }
    }

    private void fillCircle(Graphics2D g2, float x, float y, float d) {
        g2.fill(new Ellipse2D.Float(x, y, d, d));
    }
}
