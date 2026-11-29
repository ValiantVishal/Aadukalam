package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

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

    // Each player color also has its own shape, so pawns and players can be told apart
    // without relying on color (red/green is the classic colorblind problem).
    // All four leave room in the middle for the pawn number.
    public static Shape playerShape(PlayerColor color, float cx, float cy, float r) {
        return switch (color) {
            case RED -> new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2);
            case GREEN -> {
                float half = r * 0.88f;
                yield new RoundRectangle2D.Float(cx - half, cy - half, half * 2, half * 2, r * 0.5f, r * 0.5f);
            }
            case YELLOW -> polygon(cx, cy, r * 1.15f, 4, -Math.PI / 2);   // diamond
            case BLUE -> polygon(cx, cy, r * 1.05f, 6, -Math.PI / 2);     // hexagon
        };
    }

    // avatar: the first letter on the player's shape in their color, or on a grey circle without a seat
    public static void paintAvatar(Graphics2D g2, float x, float y, int size, String initial, PlayerColor color) {
        float half = size / 2f;
        Color letterColor;
        if (color != null) {
            g2.setColor(UiTheme.colorOf(color));
            g2.fill(playerShape(color, x + half, y + half, half - size / 8f));
            letterColor = UiTheme.TEXT_ON_PLAYER; // dark text: white fails on yellow
        } else {
            float inset = size / 8f;
            g2.setColor(UiTheme.CHAT_AVATAR_NO_COLOR);
            g2.fill(new Ellipse2D.Float(x + inset, y + inset, size - 2 * inset, size - 2 * inset));
            letterColor = UiTheme.CHAT_AVATAR_LETTER_ON_GREY;
        }
        Font font = size >= 36 ? UiTheme.FONT_BODY_BOLD : UiTheme.FONT_SMALL_BOLD;
        g2.setFont(font);
        g2.setColor(letterColor);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(initial, x + (size - fm.stringWidth(initial)) / 2f, UiTheme.centeredBaseline(fm, y + half));
    }

    // small chevron pointing down ("New messages" button)
    public static Icon arrowDown(Color color, int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            g2.setColor(color);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float path = new Path2D.Float();
            path.moveTo(x + size * 0.2f, y + size * 0.38f);
            path.lineTo(x + size * 0.5f, y + size * 0.68f);
            path.lineTo(x + size * 0.8f, y + size * 0.38f);
            g2.draw(path);
        });
    }

    // the player's shape filled with a color (chips, avatars, banners)
    public static Icon playerMark(PlayerColor color, Color fill, int size) {
        return new PaintedIcon(size, size, (g2, x, y) -> {
            g2.setColor(fill);
            g2.fill(playerShape(color, x + size / 2f, y + size / 2f, size / 2f - 0.5f));
        });
    }

    private static Shape polygon(float cx, float cy, float r, int sides, double startAngle) {
        Path2D.Float path = new Path2D.Float();
        for (int i = 0; i < sides; i++) {
            double a = startAngle + 2 * Math.PI * i / sides;
            float px = cx + (float) (Math.cos(a) * r);
            float py = cy + (float) (Math.sin(a) * r);
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.closePath();
        return path;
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
            UiTheme.antialias(g2);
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
