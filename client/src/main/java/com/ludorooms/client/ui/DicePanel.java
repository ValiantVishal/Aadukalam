package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.shared.Protocol;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

/**
 * Dice face and the Roll button.
 */
public class DicePanel extends JPanel {

    private static final int DIE_SIZE = 64;
    private static final int TUMBLE_FRAMES = 9;   // ~450 ms at 50 ms per frame

    private final MainFrame mainFrame;
    private final JButton rollButton;
    private final JLabel statusLabel;
    private int currentDiceValue = 1;
    private boolean isMyTurn = false;
    private boolean hasRolled = false;
    private boolean awaitingRoll = false; // ROLL_DICE sent, no DICE_RESULT yet

    private final JPanel diceFacePanel;

    // short tumble before the real value shows: random faces and a little spin
    private final Timer tumbleTimer = new Timer(50, e -> tumbleStep());
    private final Random random = new Random();
    private int tumbleFramesLeft = 0;
    private int finalValue = 1;
    private double tumbleAngle = 0;

    public DicePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(16, 0));
        UiTheme.card(this, 10, 16);

        // die on the left, status and button on the right: keeps the card short
        diceFacePanel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int x = (getWidth() - DIE_SIZE) / 2;
                int y = (getHeight() - DIE_SIZE) / 2;
                g2.rotate(tumbleAngle, getWidth() / 2.0, getHeight() / 2.0);

                g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, 70));
                g2.fill(new RoundRectangle2D.Float(x + 1, y + 4, DIE_SIZE, DIE_SIZE, 16, 16));
                g2.setColor(UiTheme.DIE_FACE);
                g2.fill(new RoundRectangle2D.Float(x, y, DIE_SIZE, DIE_SIZE, 16, 16));
                drawPips(g2, x, y, DIE_SIZE, currentDiceValue);
                g2.dispose();
            }
        };
        diceFacePanel.setPreferredSize(new Dimension(DIE_SIZE + 8, DIE_SIZE + 8));
        diceFacePanel.setOpaque(false);
        add(diceFacePanel, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout(0, 10));
        right.setOpaque(false);

        statusLabel = UiTheme.label("Waiting for match...", UiTheme.FONT_BODY_BOLD, UiTheme.TEXT_MUTED);
        right.add(statusLabel, BorderLayout.NORTH);

        rollButton = ThemedButtonUI.primary("Roll Dice");
        rollButton.setFont(UiTheme.FONT_HEADER);
        rollButton.setPreferredSize(new Dimension(180, 42));
        rollButton.setEnabled(false);
        rollButton.setToolTipText("Shortcut: R");
        rollButton.addActionListener(e -> onRollClicked());
        right.add(rollButton, BorderLayout.SOUTH);

        add(right, BorderLayout.CENTER);

        // keep the die visible even when the sidebar runs short of space (or Roll is hidden)
        diceFacePanel.setMinimumSize(diceFacePanel.getPreferredSize());
        setMinimumSize(new Dimension(200, DIE_SIZE + 8 + 20));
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
        setStatus("Rolling...", UiTheme.TEXT_MUTED);
        mainFrame.send(Protocol.CMD_ROLL_DICE);
    }

    public void onTurnChanged(String currentTurnNick, boolean isMe) {
        this.isMyTurn = isMe;
        this.hasRolled = false;
        this.awaitingRoll = false;

        if (isMe) {
            setStatus("Your turn! Roll the dice.", UiTheme.PRIMARY);
            rollButton.setEnabled(true);
        } else {
            setStatus(currentTurnNick + "'s turn...", UiTheme.TEXT_MUTED);
            rollButton.setEnabled(false);
        }
    }

    public void onDiceResult(String rollerNick, int value) {
        this.awaitingRoll = false;
        int face = Math.min(6, Math.max(1, value));
        if (ClientPrefs.isReduceMotion()) {
            currentDiceValue = face; // no tumble
            diceFacePanel.repaint();
        } else {
            startTumble(face);
        }

        if (isMyTurn) {
            hasRolled = true;
            rollButton.setEnabled(false);
            if (value == 6) {
                setStatus("You rolled a 6! Pick a pawn.", UiTheme.PRIMARY);
            } else {
                setStatus("You rolled a " + value + ".", UiTheme.TEXT_PRIMARY);
            }
        } else {
            setStatus(rollerNick + " rolled a " + value, UiTheme.TEXT_MUTED);
        }
    }

    // spectators get no Roll button
    public void setSpectating(boolean spectating) {
        rollButton.setVisible(!spectating);
        if (spectating) {
            setStatus("You're watching this match.", UiTheme.TEXT_MUTED);
        }
    }

    public void onGameOver() {
        isMyTurn = false;
        awaitingRoll = false;
        rollButton.setEnabled(false);
        setStatus("Game over", UiTheme.TEXT_MUTED);
    }

    // server rejected our roll: let the player try again
    public void onRequestFailed() {
        if (awaitingRoll && isMyTurn) {
            awaitingRoll = false;
            hasRolled = false;
            rollButton.setEnabled(true);
            setStatus("Roll didn't go through. Try again.", UiTheme.DANGER);
        }
    }

    private void startTumble(int value) {
        finalValue = value;
        tumbleFramesLeft = TUMBLE_FRAMES;
        tumbleTimer.restart();
        tumbleStep();
    }

    private void tumbleStep() {
        if (tumbleFramesLeft <= 0) {
            tumbleTimer.stop();
            currentDiceValue = finalValue;
            tumbleAngle = 0;
        } else {
            tumbleFramesLeft--;
            currentDiceValue = 1 + random.nextInt(6);
            tumbleAngle = (tumbleFramesLeft % 2 == 0 ? 1 : -1) * 0.18 * tumbleFramesLeft / TUMBLE_FRAMES;
        }
        diceFacePanel.repaint();
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(UiTheme.wrap(text, 170));
        statusLabel.setForeground(color);
    }

    private void drawPips(Graphics2D g2, int x, int y, int size, int val) {
        g2.setColor(UiTheme.DIE_PIP);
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
