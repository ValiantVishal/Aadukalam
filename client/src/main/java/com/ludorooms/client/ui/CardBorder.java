package com.ludorooms.client.ui;

import javax.swing.border.AbstractBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Rounded card: fills with the component's background and draws a 1px outline.
 * Borders paint before children, so the panel itself should be non-opaque (see UiTheme.card).
 */
public class CardBorder extends AbstractBorder {

    private final int radius;
    private final Insets padding;

    public CardBorder(int radius, Insets padding) {
        this.radius = radius;
        this.padding = padding;
    }

    @Override
    public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f, radius, radius);
        g2.setColor(c.getBackground());
        g2.fill(shape);
        g2.setColor(UiTheme.BORDER_COLOR);
        g2.draw(shape);
        g2.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) {
        return new Insets(padding.top, padding.left, padding.bottom, padding.right);
    }

    @Override
    public Insets getBorderInsets(Component c, Insets insets) {
        insets.set(padding.top, padding.left, padding.bottom, padding.right);
        return insets;
    }
}
