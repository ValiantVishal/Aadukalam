package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;

import javax.swing.Timer;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Short event messages ("Your turn!", captures, extra turns...) painted in a strip above the board.
 * At most two show at once; the rest wait in a short queue. They are only painted, never components,
 * so they can't block clicks. The chat keeps the full history.
 */
final class BoardToasts {

    private static final int MAX_VISIBLE = 2;
    private static final int MAX_QUEUED = 4;
    private static final long FADE_IN_MS = 150;
    private static final long SHOW_MS = 3000;
    private static final long FADE_OUT_MS = 400;
    private static final int HEIGHT = 28;
    private static final int GAP = 8;
    private static final int FRAME_MS = 40;

    private static final class Toast {
        final String text;
        final Color accent;
        final boolean priority;
        long startMs = -1;

        Toast(String text, Color accent, boolean priority) {
            this.text = text;
            this.accent = accent;
            this.priority = priority;
        }
    }

    private final List<Toast> visible = new ArrayList<>();
    private final Deque<Toast> queue = new ArrayDeque<>();
    private boolean fades = !ClientPrefs.isReduceMotion();
    // runs only while a toast is on screen; repaint redraws just the strip
    private final Timer timer;

    BoardToasts(Runnable repaint) {
        timer = new Timer(FRAME_MS, e -> {
            boolean active = tick();
            repaint.run();
            if (!active) {
                ((Timer) e.getSource()).stop();
            }
        });
    }

    void setFades(boolean fades) {
        this.fades = fades;
    }

    void clear() {
        visible.clear();
        queue.clear();
    }

    // priority toasts (your turn) skip the queue and push out the oldest visible one
    void add(String text, Color accent, boolean priority) {
        Toast toast = new Toast(text, accent, priority);
        if (priority) {
            if (visible.size() >= MAX_VISIBLE) {
                visible.remove(0);
            }
            show(toast);
        } else if (visible.size() < MAX_VISIBLE && queue.isEmpty()) {
            show(toast);
        } else {
            if (queue.size() >= MAX_QUEUED) {
                queue.pollFirst(); // drop the oldest waiting one
            }
            queue.addLast(toast);
        }
        tick();
        if (!timer.isRunning()) {
            timer.start();
        }
    }

    private void show(Toast toast) {
        toast.startMs = System.currentTimeMillis();
        visible.add(toast);
    }

    // drops finished toasts and promotes queued ones; true while anything is on screen
    boolean tick() {
        long now = System.currentTimeMillis();
        visible.removeIf(t -> now - t.startMs >= FADE_IN_MS + SHOW_MS + FADE_OUT_MS);
        while (visible.size() < MAX_VISIBLE && !queue.isEmpty()) {
            show(queue.pollFirst());
        }
        return !visible.isEmpty();
    }

    private float alphaOf(Toast t, long now) {
        if (!fades) {
            return 1f;
        }
        long age = now - t.startMs;
        if (age < FADE_IN_MS) {
            return age / (float) FADE_IN_MS;
        }
        long outStart = FADE_IN_MS + SHOW_MS;
        if (age > outStart) {
            return Math.max(0f, 1f - (age - outStart) / (float) FADE_OUT_MS);
        }
        return 1f;
    }

    // newest first, left to right from (x, y); stops when the next one wouldn't fit in maxWidth
    void paint(Graphics2D g2, float x, float y, float maxWidth) {
        long now = System.currentTimeMillis();
        g2.setFont(UiTheme.FONT_BODY_BOLD);
        FontMetrics fm = g2.getFontMetrics();
        float cursor = x;
        for (int i = visible.size() - 1; i >= 0; i--) {
            Toast t = visible.get(i);
            float width = fm.stringWidth(t.text) + 30;
            if (cursor + width > x + maxWidth) {
                break;
            }
            float alpha = alphaOf(t, now);
            Composite old = g2.getComposite();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));

            RoundRectangle2D.Float pill = new RoundRectangle2D.Float(cursor, y, width, HEIGHT, HEIGHT, HEIGHT);
            g2.setColor(t.priority ? UiTheme.mix(UiTheme.BG_CARD, t.accent, 0.25) : UiTheme.BG_CARD);
            g2.fill(pill);
            g2.setStroke(new BasicStroke(t.priority ? 2f : 1f));
            g2.setColor(t.accent);
            g2.draw(pill);
            g2.fillOval((int) cursor + 10, (int) y + HEIGHT / 2 - 4, 8, 8);

            g2.setColor(UiTheme.TEXT_PRIMARY);
            g2.drawString(t.text, cursor + 22, y + (HEIGHT + fm.getAscent() - fm.getDescent()) / 2f);
            g2.setComposite(old);
            cursor += width + GAP;
        }
    }

    static int stripHeight() {
        return HEIGHT + 8;
    }
}
