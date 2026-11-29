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
 * A roll plays a {@link UiTheme#DICE_ROLL_MS} animation: fast faces and shake that slow down
 * smoothly, then the result lands with a small bounce. GamePanel waits for it to land before
 * showing what happens next. Reduce motion shows the result at once.
 */
public class DiceView extends JComponent {

    public static final int SIZE = 104;           // component size, glow and shake room included

    // roll animation: tumble until LAND_AT, then the result bounces until DICE_ROLL_MS
    private static final int ROLL_MS = UiTheme.DICE_ROLL_MS;
    static final int LAND_AT = (int) (ROLL_MS * 0.86);
    private static final int FIRST_FACE_MS = 45;  // face changes at the start of the tumble...
    private static final int LAST_FACE_MS = 220;  // ...and just before it lands
    private static final double GLOW_PERIOD = 220.0; // ms per radian of the roll-me glow

    private final MainFrame mainFrame;
    private final Random random = new Random();
    private final Timer rollTimer = new Timer(UiTheme.FRAME_MS, e -> rollStep());
    private final Timer glowTimer = new Timer(UiTheme.PULSE_FRAME_MS, e -> repaint());

    private int face = 0;            // 0 = not rolled yet this turn
    private int finalValue = 1;
    private long rollStart = 0;
    private long lastFaceChange = 0;
    private boolean rolling = false;
    private double angle = 0;
    private float shakeX = 0;
    private float shakeY = 0;
    private float scale = 1f;
    private Runnable onLanded = () -> { };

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

    // called when a roll animation lands (or right away when there is no animation)
    public void setOnLanded(Runnable onLanded) {
        this.onLanded = onLanded != null ? onLanded : () -> { };
    }

    public boolean isRolling() {
        return rolling;
    }

    public boolean canRoll() {
        return active && myTurn && !hasRolled && !spectating && !rolling;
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
        stopRolling();
        updateAffordance();
    }

    public void onTurnChanged(String currentTurnNick, boolean isMe) {
        this.turnNick = currentTurnNick;
        this.myTurn = isMe;
        this.hasRolled = false;
        this.awaitingRoll = false;
        this.face = 0; // blank until they roll
        stopRolling();
        updateAffordance();
    }

    // animate = false for a snapshot (joining mid-game): just show the face
    public void onDiceResult(String rollerNick, int value, boolean animate) {
        awaitingRoll = false;
        if (myTurn) {
            hasRolled = true;
        }
        finalValue = Math.min(6, Math.max(1, value));
        setToolTipText((rollerNick.equalsIgnoreCase(mainFrame.getCurrentNickname()) ? "You" : rollerNick)
                + " rolled a " + finalValue);
        if (!animate || ClientPrefs.isReduceMotion()) {
            stopRolling();
            face = finalValue;
            updateAffordance();
            onLanded.run();
            return;
        }
        rolling = true;
        rollStart = System.currentTimeMillis();
        lastFaceChange = 0;
        updateAffordance();
        rollTimer.restart();
        rollStep();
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

    private void stopRolling() {
        rollTimer.stop();
        rolling = false;
        angle = 0;
        shakeX = 0;
        shakeY = 0;
        scale = 1f;
    }

    private void updateAffordance() {
        boolean clickable = canRoll();
        setCursor(clickable ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
        if (clickable) {
            setToolTipText("Click to roll (R)");
        } else if (face == 0 && !rolling && active && !turnNick.isEmpty()) {
            setToolTipText(myTurn ? "Rolling..." : "Waiting for " + turnNick + " to roll");
        }
        if (clickable && !ClientPrefs.isReduceMotion()) {
            glowTimer.start();
        } else {
            glowTimer.stop();
        }
        repaint();
    }

    // one animation frame: fast faces and shake, slowing down, then land and bounce
    private void rollStep() {
        long t = System.currentTimeMillis() - rollStart;
        if (t >= ROLL_MS) {
            stopRolling();
            face = finalValue;
            updateAffordance();
            onLanded.run();
            return;
        }
        if (t < LAND_AT) {
            if (t - lastFaceChange >= faceInterval(t) || face == 0) {
                int next;
                do {
                    next = 1 + random.nextInt(6);
                } while (next == face);
                face = next;
                lastFaceChange = t;
            }
            float strength = (float) tumbleStrength(t);
            shakeX = (random.nextFloat() * 2 - 1) * 6f * strength;
            shakeY = (random.nextFloat() * 2 - 1) * 4f * strength;
            angle = Math.sin(t / 28.0) * 0.45 * strength;
            scale = 1f;
        } else {
            // landed: show the result with a small bounce
            face = finalValue;
            shakeX = 0;
            angle = 0;
            double p = (t - LAND_AT) / (double) (ROLL_MS - LAND_AT);
            scale = 1f + (float) (Math.sin(p * Math.PI) * 0.12);
            shakeY = (float) (-Math.sin(p * Math.PI) * 5);
        }
        repaint();
    }

    // the tumble slows down smoothly: faces change less and less often...
    static long faceInterval(long t) {
        double p = Math.min(1.0, t / (double) LAND_AT);
        return Math.round(FIRST_FACE_MS + (LAST_FACE_MS - FIRST_FACE_MS) * p * p);
    }

    // ...and the shake and tilt die away (1 at the start, 0 when it lands)
    static double tumbleStrength(long t) {
        double p = Math.min(1.0, t / (double) LAND_AT);
        return (1 - p) * (1 - p);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialias(g2);
        // the die scales with the space it's given (BoardArea shrinks it when the column is tight)
        int die = Math.max(20, Math.min(getWidth(), getHeight()) - 16);
        float x = (getWidth() - die) / 2f;
        float y = (getHeight() - die) / 2f;
        float radius = die * 0.22f;

        // your turn to roll: glow (pulsing, or a steady outline with Reduce motion on)
        if (canRoll()) {
            double pulse = ClientPrefs.isReduceMotion() ? 0.7 : (Math.sin(System.currentTimeMillis() / GLOW_PERIOD) + 1) / 2;
            for (int i = 3; i >= 1; i--) {
                g2.setColor(UiTheme.withAlpha(UiTheme.MOVE_RING, (int) ((60 + 120 * pulse) / i)));
                g2.setStroke(new BasicStroke(i * 2.4f));
                g2.draw(new RoundRectangle2D.Float(x - 2, y - 2, die + 4, die + 4, radius + 4, radius + 4));
            }
        }

        double cx = getWidth() / 2.0 + shakeX;
        double cy = getHeight() / 2.0 + shakeY;
        g2.translate(cx, cy);
        g2.rotate(angle);
        g2.scale(scale, scale);
        g2.translate(-getWidth() / 2.0, -getHeight() / 2.0);

        g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, 70));
        g2.fill(new RoundRectangle2D.Float(x + 2, y + 5, die, die, radius, radius));
        // before the roll: a "?" on your turn (it's the roll button), faded and blank on others' turns
        boolean waitingForMe = face == 0 && canRoll();
        g2.setColor(face == 0 && !waitingForMe ? UiTheme.mix(UiTheme.DIE_FACE, UiTheme.BG_MAIN, 0.55) : UiTheme.DIE_FACE);
        g2.fill(new RoundRectangle2D.Float(x, y, die, die, radius, radius));
        if (face > 0) {
            drawPips(g2, x, y, die, face);
        } else if (waitingForMe) {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(UiTheme.FONT_TITLE.deriveFont(die * 0.58f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(UiTheme.DIE_PIP);
            g2.drawString("?", x + (die - fm.stringWidth("?")) / 2f, UiTheme.centeredBaseline(fm, y + die / 2f));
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
