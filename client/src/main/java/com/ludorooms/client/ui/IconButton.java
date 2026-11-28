package com.ludorooms.client.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Round header button with a painted glyph. "Off" draws a slash through the glyph, so the state
 * never depends on color alone. Optional filled "active" look, red danger look and a status dot.
 */
public class IconButton extends JButton {

    public enum Glyph { SPEAKER, MOTION, MIC, HEADPHONES, EXIT }

    private static final int SIZE = 40;

    private final Glyph glyph;
    private final boolean danger;
    private boolean slashed = false;
    private Color activeFill = null;  // filled background when "on" (mic on, deafened)
    private Color statusDot = null;   // small dot bottom-right (voice status on the mic)

    public IconButton(Glyph glyph, boolean danger) {
        this.glyph = glyph;
        this.danger = danger;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setPreferredSize(new Dimension(SIZE, SIZE));
        setMinimumSize(new Dimension(SIZE, SIZE));
    }

    public void setSlashed(boolean slashed) {
        this.slashed = slashed;
        repaint();
    }

    public void setActiveFill(Color fill) {
        this.activeFill = fill;
        repaint();
    }

    public void setStatusDot(Color dot) {
        this.statusDot = dot;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        ButtonModel model = getModel();
        boolean enabled = isEnabled();
        float d = Math.min(getWidth(), getHeight()) - 2f;
        float ox = (getWidth() - d) / 2f;
        float oy = (getHeight() - d) / 2f;
        Ellipse2D.Float circle = new Ellipse2D.Float(ox, oy, d, d);

        Color fill;
        Color glyphColor;
        Color outline;
        if (!enabled) {
            fill = UiTheme.BG_CARD;
            glyphColor = UiTheme.TEXT_DISABLED;
            outline = UiTheme.BORDER_COLOR;
        } else if (activeFill != null) {
            fill = model.isPressed() ? UiTheme.darken(activeFill, 0.2) : model.isRollover() ? UiTheme.lighten(activeFill, 0.12) : activeFill;
            glyphColor = UiTheme.TEXT_ON_FILL;
            outline = activeFill;
        } else if (danger) {
            fill = model.isRollover() ? UiTheme.withAlpha(UiTheme.DANGER, 40) : UiTheme.BG_CARD;
            glyphColor = UiTheme.DANGER;
            outline = UiTheme.DANGER;
        } else {
            fill = model.isPressed() ? UiTheme.BORDER_COLOR : model.isRollover() ? UiTheme.BG_RAISED : UiTheme.BG_CARD;
            glyphColor = slashed ? UiTheme.TEXT_MUTED : UiTheme.TEXT_PRIMARY;
            outline = UiTheme.BORDER_STRONG;
        }
        g2.setColor(fill);
        g2.fill(circle);
        g2.setColor(outline);
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(circle);
        if (isFocusOwner()) {
            g2.setColor(UiTheme.PRIMARY);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Float(ox + 2.5f, oy + 2.5f, d - 5, d - 5));
        }

        float cx = ox + d / 2f;
        float cy = oy + d / 2f;
        float s = d * 0.45f; // glyph box
        g2.setColor(glyphColor);
        g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawGlyph(g2, cx, cy, s);

        // OFF: a slash through the glyph, with a gap in the fill color so it reads clearly
        if (slashed) {
            Line2D.Float slash = new Line2D.Float(cx - s * 0.62f, cy - s * 0.62f, cx + s * 0.62f, cy + s * 0.62f);
            g2.setColor(fill);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(slash);
            g2.setColor(glyphColor);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(slash);
        }

        if (statusDot != null) {
            float r = 5.5f;
            float dx = ox + d - r * 2 + 1;
            float dy = oy + d - r * 2 + 1;
            g2.setColor(UiTheme.BG_MAIN);
            g2.fill(new Ellipse2D.Float(dx - 1.5f, dy - 1.5f, r * 2 + 3, r * 2 + 3));
            g2.setColor(statusDot);
            g2.fill(new Ellipse2D.Float(dx, dy, r * 2, r * 2));
        }
        g2.dispose();
    }

    private void drawGlyph(Graphics2D g2, float cx, float cy, float s) {
        float h = s / 2f;
        switch (glyph) {
            case SPEAKER -> {
                Path2D.Float body = new Path2D.Float();
                body.moveTo(cx - h, cy - h * 0.35f);
                body.lineTo(cx - h * 0.45f, cy - h * 0.35f);
                body.lineTo(cx + h * 0.05f, cy - h * 0.85f);
                body.lineTo(cx + h * 0.05f, cy + h * 0.85f);
                body.lineTo(cx - h * 0.45f, cy + h * 0.35f);
                body.lineTo(cx - h, cy + h * 0.35f);
                body.closePath();
                g2.fill(body);
                g2.draw(new Arc2D.Float(cx - h * 0.35f, cy - h * 0.55f, h * 0.9f, h * 1.1f, -50, 100, Arc2D.OPEN));
                g2.draw(new Arc2D.Float(cx - h * 0.55f, cy - h * 0.95f, h * 1.5f, h * 1.9f, -50, 100, Arc2D.OPEN));
            }
            case MOTION -> {
                // two stacked waves
                for (int row = -1; row <= 1; row += 2) {
                    Path2D.Float wave = new Path2D.Float();
                    float y0 = cy + row * h * 0.4f;
                    wave.moveTo(cx - h, y0);
                    for (int i = 1; i <= 24; i++) {
                        float t = i / 24f;
                        float x = cx - h + t * s;
                        float y = y0 - (float) Math.sin(t * Math.PI * 2) * h * 0.3f;
                        wave.lineTo(x, y);
                    }
                    g2.draw(wave);
                }
            }
            case MIC -> {
                g2.fill(new RoundRectangle2D.Float(cx - h * 0.32f, cy - h, h * 0.64f, h * 1.25f, h * 0.64f, h * 0.64f));
                g2.draw(new Arc2D.Float(cx - h * 0.62f, cy - h * 0.55f, h * 1.24f, h * 1.15f, 180, 180, Arc2D.OPEN));
                g2.draw(new Line2D.Float(cx, cy + h * 0.6f, cx, cy + h * 0.95f));
                g2.draw(new Line2D.Float(cx - h * 0.38f, cy + h * 0.95f, cx + h * 0.38f, cy + h * 0.95f));
            }
            case HEADPHONES -> {
                g2.draw(new Arc2D.Float(cx - h * 0.85f, cy - h * 0.9f, h * 1.7f, h * 1.7f, 0, 180, Arc2D.OPEN));
                g2.draw(new Line2D.Float(cx - h * 0.85f, cy - h * 0.05f, cx - h * 0.85f, cy + h * 0.35f));
                g2.draw(new Line2D.Float(cx + h * 0.85f, cy - h * 0.05f, cx + h * 0.85f, cy + h * 0.35f));
                g2.fill(new RoundRectangle2D.Float(cx - h, cy + h * 0.05f, h * 0.55f, h * 0.85f, 4, 4));
                g2.fill(new RoundRectangle2D.Float(cx + h * 0.45f, cy + h * 0.05f, h * 0.55f, h * 0.85f, 4, 4));
            }
            case EXIT -> {
                // door frame open on the right, arrow leaving through it
                Path2D.Float door = new Path2D.Float();
                door.moveTo(cx + h * 0.1f, cy - h);
                door.lineTo(cx - h * 0.8f, cy - h);
                door.lineTo(cx - h * 0.8f, cy + h);
                door.lineTo(cx + h * 0.1f, cy + h);
                g2.draw(door);
                g2.draw(new Line2D.Float(cx - h * 0.3f, cy, cx + h, cy));
                Path2D.Float head = new Path2D.Float();
                head.moveTo(cx + h * 0.55f, cy - h * 0.45f);
                head.lineTo(cx + h, cy);
                head.lineTo(cx + h * 0.55f, cy + h * 0.45f);
                g2.draw(head);
            }
        }
    }
}
