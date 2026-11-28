package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicArrowButton;
import javax.swing.plaf.basic.BasicButtonUI;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

/**
 * Paints buttons ourselves: rounded, with hover, pressed and disabled states.
 * The look comes from a {@link Variant}; toggles can switch variant when selected.
 * (The Windows look and feel ignores setBackground on buttons, so we can't rely on it.)
 */
public class ThemedButtonUI extends BasicButtonUI {

    public enum Variant {
        PRIMARY,   // filled indigo, white text
        SUCCESS,   // filled green, white text
        DANGER,    // red outline and text
        DANGER_SOLID, // filled red, white text (destructive confirm, deafened)
        SECONDARY, // outline, light text
        LINK       // text only
    }

    private static final int ARC = 12;
    private static final String VARIANT_KEY = "ThemedButtonUI.variant";
    private static final String SELECTED_VARIANT_KEY = "ThemedButtonUI.selectedVariant";

    public static <T extends AbstractButton> T style(T b, Variant variant) {
        b.putClientProperty(VARIANT_KEY, variant);
        b.setUI(new ThemedButtonUI());
        b.setBorder(variant == Variant.LINK ? new EmptyBorder(4, 4, 4, 4) : new EmptyBorder(8, 16, 8, 16));
        b.setContentAreaFilled(false);
        b.setOpaque(false);
        b.setRolloverEnabled(true);
        b.setFocusPainted(false);
        b.setFont(variant == Variant.LINK ? UiTheme.FONT_BODY : UiTheme.FONT_BODY_BOLD);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    // a toggle that looks like `selected` while it's on
    public static JToggleButton toggle(String text, Variant selected) {
        JToggleButton t = style(new JToggleButton(text), Variant.SECONDARY);
        t.putClientProperty(SELECTED_VARIANT_KEY, selected);
        return t;
    }

    public static JButton primary(String text) {
        return style(new JButton(text), Variant.PRIMARY);
    }

    public static JButton success(String text) {
        return style(new JButton(text), Variant.SUCCESS);
    }

    public static JButton danger(String text) {
        return style(new JButton(text), Variant.DANGER);
    }

    public static JButton dangerSolid(String text) {
        return style(new JButton(text), Variant.DANGER_SOLID);
    }

    public static JButton secondary(String text) {
        return style(new JButton(text), Variant.SECONDARY);
    }

    public static JButton link(String text) {
        return style(new JButton(text), Variant.LINK);
    }

    // style any plain button or toggle in a screen that wasn't made with the factories above
    public static void installAll(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof AbstractButton b && !(b instanceof BasicArrowButton)
                    && (b instanceof JButton || b instanceof JToggleButton)
                    && !(b.getUI() instanceof ThemedButtonUI)) {
                style(b, Variant.SECONDARY);
            }
            if (c instanceof Container child) {
                installAll(child);
            }
        }
    }

    private static Variant variantOf(AbstractButton b) {
        Object selected = b.getClientProperty(SELECTED_VARIANT_KEY);
        if (selected instanceof Variant v && b.isSelected()) {
            return v;
        }
        Object v = b.getClientProperty(VARIANT_KEY);
        return v instanceof Variant variant ? variant : Variant.SECONDARY;
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        AbstractButton b = (AbstractButton) c;
        ButtonModel model = b.getModel();
        Variant variant = variantOf(b);
        boolean enabled = b.isEnabled();
        boolean pressed = model.isPressed() && model.isArmed();
        boolean hover = model.isRollover();

        Color fill = switch (variant) {
            case PRIMARY -> UiTheme.PRIMARY_FILL;
            case SUCCESS -> UiTheme.SUCCESS_FILL;
            case DANGER_SOLID -> UiTheme.DANGER_FILL;
            case DANGER -> hover ? withAlpha(UiTheme.DANGER, 36) : null;
            case SECONDARY -> hover ? UiTheme.BG_RAISED : null;
            case LINK -> null;
        };
        Color outline = switch (variant) {
            case DANGER -> UiTheme.DANGER;
            case SECONDARY -> UiTheme.BORDER_STRONG;
            default -> null;
        };

        if (fill != null && isFilled(variant)) {
            if (!enabled) {
                fill = mix(fill, UiTheme.BG_CARD, 0.6);
            } else if (pressed) {
                fill = mix(fill, Color.BLACK, 0.2);
            } else if (hover) {
                fill = mix(fill, Color.WHITE, 0.12);
            }
        } else if (pressed && enabled && variant != Variant.LINK) {
            fill = UiTheme.BORDER_COLOR;
        }
        if (!enabled && outline != null) {
            outline = UiTheme.BORDER_COLOR;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(0.5f, 0.5f, b.getWidth() - 1f, b.getHeight() - 1f, ARC, ARC);
        if (fill != null && (enabled || isFilled(variant))) {
            g2.setColor(fill);
            g2.fill(shape);
        }
        if (outline != null) {
            g2.setColor(outline);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(shape);
        }
        if (b.isFocusOwner() && variant != Variant.LINK) {
            g2.setColor(UiTheme.PRIMARY);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Float(2f, 2f, b.getWidth() - 4f, b.getHeight() - 4f, ARC - 2, ARC - 2));
        }
        g2.dispose();

        super.paint(g, c);
    }

    @Override
    protected void paintText(Graphics g, AbstractButton b, Rectangle textRect, String text) {
        Variant variant = variantOf(b);
        Color color;
        if (!b.isEnabled()) {
            color = UiTheme.TEXT_DISABLED;
        } else {
            color = switch (variant) {
                case PRIMARY, SUCCESS, DANGER_SOLID -> UiTheme.TEXT_ON_FILL;
                case DANGER -> UiTheme.DANGER;
                case LINK -> b.getModel().isRollover() ? UiTheme.TEXT_PRIMARY : UiTheme.PRIMARY;
                case SECONDARY -> UiTheme.TEXT_PRIMARY;
            };
        }
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setFont(b.getFont());
        g2.setColor(color);
        FontMetrics fm = g2.getFontMetrics();
        int baseline = textRect.y + fm.getAscent();
        g2.drawString(text, textRect.x, baseline);
        if (variant == Variant.LINK && b.getModel().isRollover() && b.isEnabled()) {
            g2.drawLine(textRect.x, baseline + 2, textRect.x + fm.stringWidth(text), baseline + 2);
        }
    }

    @Override
    protected void paintButtonPressed(Graphics g, AbstractButton b) {
        // pressed look is handled in paint()
    }

    private static boolean isFilled(Variant v) {
        return v == Variant.PRIMARY || v == Variant.SUCCESS || v == Variant.DANGER_SOLID;
    }

    private static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    static Color mix(Color a, Color b, double amountOfB) {
        double k = 1 - amountOfB;
        return new Color(
                (int) (a.getRed() * k + b.getRed() * amountOfB),
                (int) (a.getGreen() * k + b.getGreen() * amountOfB),
                (int) (a.getBlue() * k + b.getBlue() * amountOfB));
    }
}
