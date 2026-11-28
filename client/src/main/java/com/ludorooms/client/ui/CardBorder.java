package com.ludorooms.client.ui;

import javax.swing.border.AbstractBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Rounded card: fills with the component's background and draws an outline.
 * Borders paint before children, so the panel itself should be non-opaque (see UiTheme.card).
 */
public class CardBorder extends AbstractBorder {

    private final int radius;
    private final Insets padding;
    private final Color outline;

    public CardBorder(int radius, Insets padding) {
        this(radius, padding, UiTheme.BORDER_COLOR);
    }

    // a colored outline, e.g. the turn banner on your own turn
    public CardBorder(int radius, Insets padding, Color outline) {
        this.radius = radius;
        this.padding = padding;
        this.outline = outline;
    }

    @Override
    public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f, radius, radius);
        g2.setColor(c.getBackground());
        g2.fill(shape);
        g2.setColor(outline);
        g2.setStroke(new BasicStroke(outline.equals(UiTheme.BORDER_COLOR) ? 1f : 2f));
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
