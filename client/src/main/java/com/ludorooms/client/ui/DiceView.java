package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.shared.Protocol;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

/**
 * The die, shown next to the current player's card. On your turn it's the roll button:
 * hand cursor, a soft pulsing glow (steady outline with Reduce motion on), click or R to roll.
 * On other turns it only shows their roll. Blank until the current player rolls.
 */
public class DiceView extends JComponent {

    public static final int SIZE = 64;           // component size, glow included
    private static final int TUMBLE_FRAMES = 9;   // ~450 ms at 50 ms per frame

    private final MainFrame mainFrame;
    private final Random random = new Random();
    private final Timer tumbleTimer = new Timer(50, e -> tumbleStep());
    private final Timer glowTimer = new Timer(60, e -> repaint());

    private int face = 0;            // 0 = not rolled yet this turn
    private int finalValue = 1;
    private int tumbleFramesLeft = 0;
    private double tumbleAngle = 0;

    private String turnNick = "";
    private boolean myTurn = false;
    private boolean hasRolled = false;
    private boolean awaitingRoll = false; // ROLL_DICE sent, no DICE_RESULT yet
    private boolean spectating = false;
    private boolean active = false;       // a match is running

    public DiceView(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setOpaque(false);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                requestRoll();
            }
        });
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(SIZE, SIZE);
    }

    public boolean canRoll() {
        return active && myTurn && !hasRolled && !spectating;
    }

    // click or R
    public void requestRoll() {
        if (!canRoll()) {
            return;
        }
        hasRolled = true;
        awaitingRoll = true;
        updateAffordance();
        mainFrame.send(Protocol.CMD_ROLL_DICE);
    }

    public void onMatchStarted(boolean spectating) {
        this.spectating = spectating;
        this.active = true;
        this.face = 0;
        updateAffordance();
    }

    public void onTurnChanged(String currentTurnNick, boolean isMe) {
        this.turnNick = currentTurnNick;
        this.myTurn = isMe;
        this.hasRolled = false;
        this.awaitingRoll = false;
        this.face = 0; // blank until they roll
        tumbleTimer.stop();
        tumbleAngle = 0;
        updateAffordance();
    }

    public void onDiceResult(String rollerNick, int value) {
        awaitingRoll = false;
        if (myTurn) {
            hasRolled = true;
        }
        finalValue = Math.min(6, Math.max(1, value));
        if (ClientPrefs.isReduceMotion()) {
            face = finalValue; // no tumble
            repaint();
        } else {
            tumbleFramesLeft = TUMBLE_FRAMES;
            tumbleTimer.restart();
            tumbleStep();
        }
        setToolTipText((rollerNick.equalsIgnoreCase(mainFrame.getCurrentNickname()) ? "You" : rollerNick)
                + " rolled a " + finalValue);
        updateAffordance();
    }

    // server rejected our roll: let the player try again
    public void onRequestFailed() {
        if (awaitingRoll && myTurn) {
            awaitingRoll = false;
            hasRolled = false;
            updateAffordance();
        }
    }

    public void onGameOver() {
        active = false;
        myTurn = false;
        awaitingRoll = false;
        updateAffordance();
    }

    public void onReduceMotionChanged() {
        updateAffordance();
    }

    private void updateAffordance() {
        boolean clickable = canRoll();
        setCursor(clickable ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
        if (clickable) {
            setToolTipText("Click to roll (R)");
        } else if (face == 0 && active && !turnNick.isEmpty()) {
            setToolTipText(myTurn ? "Rolling..." : "Waiting for " + turnNick + " to roll");
        }
        if (clickable && !ClientPrefs.isReduceMotion()) {
            glowTimer.start();
        } else {
            glowTimer.stop();
        }
        repaint();
    }

    private void tumbleStep() {
        if (tumbleFramesLeft <= 0) {
            tumbleTimer.stop();
            face = finalValue;
            tumbleAngle = 0;
        } else {
            tumbleFramesLeft--;
            face = 1 + random.nextInt(6);
            tumbleAngle = (tumbleFramesLeft % 2 == 0 ? 1 : -1) * 0.18 * tumbleFramesLeft / TUMBLE_FRAMES;
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // the die scales with the space it's given (BoardArea shrinks it when the column is tight)
        int die = Math.max(20, Math.min(getWidth(), getHeight()) - 16);
        float x = (getWidth() - die) / 2f;
        float y = (getHeight() - die) / 2f;

        // your turn to roll: glow (pulsing, or a steady outline with Reduce motion on)
        if (canRoll()) {
            double pulse = ClientPrefs.isReduceMotion() ? 0.7 : (Math.sin(System.currentTimeMillis() / 220.0) + 1) / 2;
            for (int i = 3; i >= 1; i--) {
                g2.setColor(UiTheme.withAlpha(UiTheme.MOVE_RING, (int) ((60 + 120 * pulse) / i)));
                g2.setStroke(new BasicStroke(i * 2.2f));
                g2.draw(new RoundRectangle2D.Float(x - 2, y - 2, die + 4, die + 4, 16, 16));
            }
        }

        g2.rotate(tumbleAngle, getWidth() / 2.0, getHeight() / 2.0);
        g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, 70));
        g2.fill(new RoundRectangle2D.Float(x + 1, y + 3, die, die, 14, 14));
        // before the roll: a "?" on your turn (it's the roll button), faded and blank on others' turns
        boolean waitingForMe = face == 0 && canRoll();
        g2.setColor(face == 0 && !waitingForMe ? UiTheme.mix(UiTheme.DIE_FACE, UiTheme.BG_MAIN, 0.55) : UiTheme.DIE_FACE);
        g2.fill(new RoundRectangle2D.Float(x, y, die, die, 14, 14));
        if (face > 0) {
            drawPips(g2, x, y, die, face);
        } else if (waitingForMe) {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(UiTheme.FONT_TITLE.deriveFont(die * 0.58f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(UiTheme.DIE_PIP);
            g2.drawString("?", x + (die - fm.stringWidth("?")) / 2f, y + (die + fm.getAscent() - fm.getDescent()) / 2f);
        }
        g2.dispose();
    }

    private void drawPips(Graphics2D g2, float x, float y, int size, int val) {
        g2.setColor(UiTheme.DIE_PIP);
        float r = size * 0.085f;
        float d = r * 2;
        float left = x + size * 0.27f - r;
        float midX = x + size * 0.50f - r;
        float right = x + size * 0.73f - r;
        float top = y + size * 0.27f - r;
        float midY = y + size * 0.50f - r;
        float bottom = y + size * 0.73f - r;
        switch (val) {
            case 1 -> dot(g2, midX, midY, d);
            case 2 -> {
                dot(g2, left, top, d);
                dot(g2, right, bottom, d);
            }
            case 3 -> {
                dot(g2, left, top, d);
                dot(g2, midX, midY, d);
                dot(g2, right, bottom, d);
            }
            case 4 -> {
                dot(g2, left, top, d);
                dot(g2, right, top, d);
                dot(g2, left, bottom, d);
                dot(g2, right, bottom, d);
            }
            case 5 -> {
                dot(g2, left, top, d);
                dot(g2, right, top, d);
                dot(g2, midX, midY, d);
                dot(g2, left, bottom, d);
                dot(g2, right, bottom, d);
            }
            default -> {
                dot(g2, left, top, d);
                dot(g2, right, top, d);
                dot(g2, left, midY, d);
                dot(g2, right, midY, d);
                dot(g2, left, bottom, d);
                dot(g2, right, bottom, d);
            }
        }
    }

    private static void dot(Graphics2D g2, float x, float y, float d) {
        g2.fill(new Ellipse2D.Float(x, y, d, d));
    }
}
