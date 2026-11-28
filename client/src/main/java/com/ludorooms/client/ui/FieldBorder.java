package com.ludorooms.client.ui;

import javax.swing.border.AbstractBorder;
import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Rounded outline for text fields, indigo while focused. The field still paints its own
 * square background, so the corners outside the curve are painted over in the parent's color.
 */
public class FieldBorder extends AbstractBorder {

    private static final int RADIUS = 10;
    private static final Insets PADDING = new Insets(8, 12, 8, 12);

    @Override
    public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f, RADIUS, RADIUS);

        Container parent = c.getParent();
        if (parent != null) {
            Area corners = new Area(new Rectangle2D.Float(x, y, width, height));
            corners.subtract(new Area(shape));
            g2.setColor(parent.getBackground());
            g2.fill(corners);
        }

        boolean focused = c.isFocusOwner();
        g2.setColor(focused ? UiTheme.PRIMARY : UiTheme.BORDER_STRONG);
        g2.setStroke(new BasicStroke(focused ? 1.6f : 1f));
        g2.draw(shape);
        g2.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) {
        return new Insets(PADDING.top, PADDING.left, PADDING.bottom, PADDING.right);
    }

    @Override
    public Insets getBorderInsets(Component c, Insets insets) {
        insets.set(PADDING.top, PADDING.left, PADDING.bottom, PADDING.right);
        return insets;
    }
}
