package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;

import javax.swing.*;
import java.awt.*;

/**
 * A strip of short event messages for screens without a board (the waiting room).
 * Same look and timing as the game's strip above the board.
 */
public class ToastStrip extends JComponent {

    private final BoardToasts toasts = new BoardToasts();
    private final Timer timer = new Timer(40, e -> {
        boolean active = toasts.tick();
        repaint();
        if (!active) {
            ((Timer) e.getSource()).stop();
        }
    });

    public ToastStrip() {
        setOpaque(false);
    }

    public void show(String text, Color accent) {
        toasts.setFades(!ClientPrefs.isReduceMotion());
        toasts.add(text, accent, false);
        toasts.tick();
        if (!timer.isRunning()) {
            timer.start();
        }
        repaint();
    }

    public void clear() {
        toasts.clear();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(100, BoardToasts.stripHeight());
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        toasts.paint(g2, 0, (getHeight() - 28) / 2f, getWidth());
        g2.dispose();
    }
}
