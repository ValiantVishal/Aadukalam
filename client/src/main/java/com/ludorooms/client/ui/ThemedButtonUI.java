package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.plaf.basic.BasicArrowButton;
import javax.swing.plaf.basic.BasicButtonUI;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Paints buttons ourselves: rounded background in the button's own background color,
 * lighter on hover, darker when pressed, faded when disabled. The Windows look and feel
 * ignores setBackground on buttons, which left white text on white buttons.
 */
public class ThemedButtonUI extends BasicButtonUI {

    private static final int ARC = 10;
    private static final String OUTLINE_KEY = "ThemedButtonUI.outline";

    // style every plain button and toggle in a screen (skips spinner and scrollbar arrows)
    public static void installAll(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof AbstractButton b && !(b instanceof BasicArrowButton) && (b instanceof JButton || b instanceof JToggleButton)) {
                install(b);
            }
            if (c instanceof Container child) {
                installAll(child);
            }
        }
    }

    public static void install(AbstractButton b) {
        // keep an existing line border's color as our outline
        Border border = b.getBorder();
        if (border instanceof LineBorder line) {
            b.putClientProperty(OUTLINE_KEY, line.getLineColor());
        }
        b.setUI(new ThemedButtonUI());
        b.setBorder(new EmptyBorder(6, 14, 6, 14));
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setRolloverEnabled(true);
        b.setFocusPainted(false);
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        AbstractButton b = (AbstractButton) c;
        ButtonModel model = b.getModel();
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Color bg = b.getBackground() != null ? b.getBackground() : UiTheme.BG_CARD;
        if (!b.isEnabled()) {
            bg = mix(bg, UiTheme.BORDER_COLOR, 0.6);
        } else if (model.isPressed() && model.isArmed()) {
            bg = mix(bg, Color.BLACK, 0.15);
        } else if (model.isRollover()) {
            bg = mix(bg, isLight(bg) ? Color.BLACK : Color.WHITE, isLight(bg) ? 0.05 : 0.12);
        }

        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(0.5f, 0.5f, b.getWidth() - 1f, b.getHeight() - 1f, ARC, ARC);
        g2.setColor(bg);
        g2.fill(shape);

        // light buttons need an edge to read as buttons
        Color outline = (Color) b.getClientProperty(OUTLINE_KEY);
        if (outline == null && isLight(bg)) {
            outline = UiTheme.BORDER_COLOR.darker();
        }
        if (outline != null) {
            g2.setColor(b.isEnabled() ? outline : mix(outline, UiTheme.BORDER_COLOR, 0.6));
            g2.setStroke(new BasicStroke(1f));
            g2.draw(shape);
        }

        // keyboard focus ring
        if (b.isFocusOwner()) {
            g2.setColor(mix(UiTheme.PRIMARY, Color.WHITE, 0.3));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Float(2f, 2f, b.getWidth() - 4f, b.getHeight() - 4f, ARC, ARC));
        }
        g2.dispose();

        super.paint(g, c);
    }

    @Override
    protected void paintText(Graphics g, AbstractButton b, Rectangle textRect, String text) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        FontMetrics fm = g2.getFontMetrics(b.getFont());
        g2.setColor(b.isEnabled() ? b.getForeground() : UiTheme.TEXT_MUTED);
        g2.setFont(b.getFont());
        g2.drawString(text, textRect.x, textRect.y + fm.getAscent());
    }

    @Override
    protected void paintButtonPressed(Graphics g, AbstractButton b) {
        // pressed look is handled in paint()
    }

    private static boolean isLight(Color c) {
        return (c.getRed() * 299 + c.getGreen() * 587 + c.getBlue() * 114) / 1000 > 200;
    }

    static Color mix(Color a, Color b, double amountOfB) {
        double k = 1 - amountOfB;
        return new Color(
                (int) (a.getRed() * k + b.getRed() * amountOfB),
                (int) (a.getGreen() * k + b.getGreen() * amountOfB),
                (int) (a.getBlue() * k + b.getBlue() * amountOfB));
    }
}
