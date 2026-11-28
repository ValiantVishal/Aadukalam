package com.ludorooms.client.ui;

import javax.swing.Icon;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Small icons painted in code. Used instead of emoji, which Java on Windows
 * draws as empty boxes in most fonts.
 */
public final class Icons {

    private Icons() {
    }

    // filled or outlined circle (speaking / idle markers)
    public static Icon dot(Color color, int size, boolean filled) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            Ellipse2D.Float circle = new Ellipse2D.Float(x + 1, y + 1, size - 2, size - 2);
            g2.setColor(color);
            if (filled) {
                g2.fill(circle);
            } else {
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(circle);
            }
        });
    }

    // right-pointing triangle (whose turn)
    public static Icon triangle(Color color, int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            Path2D.Float path = new Path2D.Float();
            path.moveTo(x + size * 0.2f, y + size * 0.1f);
            path.lineTo(x + size * 0.9f, y + size * 0.5f);
            path.lineTo(x + size * 0.2f, y + size * 0.9f);
            path.closePath();
            g2.setColor(color);
            g2.fill(path);
        });
    }

    public static Icon star(Color color, int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> fillStar(g2, x + size / 2f, y + size / 2f, size / 2f, color));
    }

    // outline of an eye with a filled pupil (spectator badge)
    public static Icon eye(Color color) {
        return new PaintedIcon(14, 12, (g2, x, y) -> {
            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(new Ellipse2D.Float(x + 0.5f, y + 2.5f, 13, 7));
            g2.fill(new Ellipse2D.Float(x + 4.5f, y + 3.5f, 5, 5));
        });
    }

    // app logo: a circle split into the four player colors with a dark center dot
    public static Icon logo(int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            Color[] colors = {UiTheme.PLAYER_RED, UiTheme.PLAYER_GREEN, UiTheme.PLAYER_YELLOW, UiTheme.PLAYER_BLUE};
            int[] starts = {90, 0, 270, 180};
            for (int i = 0; i < 4; i++) {
                g2.setColor(colors[i]);
                g2.fill(new Arc2D.Float(x, y, size, size, starts[i], 90, Arc2D.PIE));
            }
            float hole = size * 0.36f;
            g2.setColor(UiTheme.BG_CARD);
            g2.fill(new Ellipse2D.Float(x + (size - hole) / 2f, y + (size - hole) / 2f, hole, hole));
        });
    }

    // small rounded square in a player's color
    public static Icon chip(Color color, int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            g2.setColor(color);
            g2.fill(new RoundRectangle2D.Float(x, y, size, size, 4, 4));
        });
    }

    // four dots, the first `finished` filled in the player's color
    public static Icon homePips(int finished, Color color) {
        int dot = 9;
        int gap = 4;
        return new PaintedIcon(4 * dot + 3 * gap, dot, (g2, x, y) -> {
            for (int i = 0; i < 4; i++) {
                if (i < finished) {
                    g2.setColor(color);
                    g2.fill(new Ellipse2D.Float(x + i * (dot + gap), y, dot, dot));
                } else {
                    g2.setColor(UiTheme.BORDER_STRONG);
                    g2.setStroke(new BasicStroke(1.2f));
                    g2.draw(new Ellipse2D.Float(x + i * (dot + gap) + 0.6f, y + 0.6f, dot - 1.2f, dot - 1.2f));
                }
            }
        });
    }

    // five-pointed star centred on (cx, cy); also used directly by the board
    public static void fillStar(Graphics2D g2, float cx, float cy, float outerRadius, Color color) {
        float innerRadius = outerRadius * 0.45f;
        Path2D.Float star = new Path2D.Float();
        for (int i = 0; i < 10; i++) {
            double angle = Math.PI / 5 * i - Math.PI / 2;
            float r = (i % 2 == 0) ? outerRadius : innerRadius;
            float px = cx + (float) (Math.cos(angle) * r);
            float py = cy + (float) (Math.sin(angle) * r);
            if (i == 0) {
                star.moveTo(px, py);
            } else {
                star.lineTo(px, py);
            }
        }
        star.closePath();
        g2.setColor(color);
        g2.fill(star);
    }

    @FunctionalInterface
    private interface Painter {
        void paint(Graphics2D g2, int x, int y);
    }

    private static final class PaintedIcon implements Icon {
        private final int width;
        private final int height;
        private final Painter painter;

        PaintedIcon(int width, int height, Painter painter) {
            this.width = width;
            this.height = height;
            this.painter = painter;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            painter.paint(g2, x, y);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return width;
        }

        @Override
        public int getIconHeight() {
            return height;
        }
    }
}
