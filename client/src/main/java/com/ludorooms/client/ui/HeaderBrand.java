package com.ludorooms.client.ui;

import com.ludorooms.shared.AppIcon;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BaseMultiResolutionImage;

/**
 * The left of the waiting-room and game headers: the app logo (the .exe's icon) and "Aadukalam".
 */
final class HeaderBrand extends JPanel {

    static final int LOGO_SIZE = 28;

    HeaderBrand() {
        super(new FlowLayout(FlowLayout.LEFT, 0, 0));
        setOpaque(false);

        // 1x, 1.5x and 2x pictures, so the logo stays sharp on scaled displays
        JLabel logo = new JLabel();
        Image normal = AppIcon.image(LOGO_SIZE);
        Image larger = AppIcon.image(LOGO_SIZE * 3 / 2);
        Image twice = AppIcon.image(LOGO_SIZE * 2);
        if (normal != null && larger != null && twice != null) {
            logo.setIcon(new ImageIcon(new BaseMultiResolutionImage(normal, larger, twice)));
        }
        logo.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));
        add(logo);

        add(UiTheme.label("Aadukalam", UiTheme.FONT_HEADER.deriveFont(18f), UiTheme.TEXT_PRIMARY));
    }
}
