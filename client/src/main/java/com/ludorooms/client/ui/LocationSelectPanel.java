package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.GameLocation;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * Screen where the player selects their 3D playing environment/table.
 * Features an interactive carousel with the high-resolution location scenes
 * (Cafe, Hostel Room, Forest, Restaurant) and a 3D-styled SELECT button.
 */
public class LocationSelectPanel extends JPanel {

    private final MainFrame mainFrame;
    private final GameLocation[] locations = GameLocation.values();
    private int currentIndex = 0;

    private final JButton prevButton;
    private final JButton nextButton;
    private final JButton selectButton;

    public LocationSelectPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(null);
        setBackground(UiTheme.BG_MAIN);
        setFocusable(true);

        // Find saved location index
        GameLocation saved = ClientPrefs.getSelectedLocation();
        for (int i = 0; i < locations.length; i++) {
            if (locations[i] == saved) {
                currentIndex = i;
                break;
            }
        }

        // Navigation arrows
        prevButton = createArrowButton("<", () -> prevLocation());
        nextButton = createArrowButton(">", () -> nextLocation());
        add(prevButton);
        add(nextButton);

        // 3D-styled SELECT Button
        selectButton = new JButton("SELECT") {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                UiTheme.antialias(g2);
                int w = getWidth();
                int h = getHeight();

                boolean pressed = getModel().isPressed();
                boolean hover = getModel().isRollover();

                // 3D button gradient (warm golden orange matching the mockup)
                Color topColor = hover ? new Color(255, 205, 75) : new Color(248, 175, 40);
                Color botColor = hover ? new Color(230, 130, 20) : new Color(215, 110, 15);
                Color borderColor = new Color(255, 245, 200);
                Color shadowColor = new Color(130, 60, 10);

                int offsetY = pressed ? 2 : 0;

                // Deep 3D drop shadow
                g2.setColor(shadowColor);
                g2.fill(new RoundRectangle2D.Float(0, 4 + offsetY, w, h - 4, 22, 22));

                // Button body with golden bevel
                GradientPaint gp = new GradientPaint(0, offsetY, topColor, 0, h - 6 + offsetY, botColor);
                g2.setPaint(gp);
                g2.fill(new RoundRectangle2D.Float(0, offsetY, w, h - 6, 22, 22));

                // Bright top rim highlight
                g2.setColor(borderColor);
                g2.setStroke(new BasicStroke(2.0f));
                g2.draw(new RoundRectangle2D.Float(1, 1 + offsetY, w - 2, h - 8, 20, 20));

                // Text with 3D drop shadow
                Font font = new Font("Arial", Font.BOLD, 22);
                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics(font);
                String text = getText();
                int textX = (w - fm.stringWidth(text)) / 2;
                int textY = ((h - 6 - fm.getHeight()) / 2) + fm.getAscent() + offsetY;

                // Dark text shadow
                g2.setColor(new Color(110, 45, 5));
                g2.drawString(text, textX, textY + 2);

                // Main bright text
                g2.setColor(Color.WHITE);
                g2.drawString(text, textX, textY);

                g2.dispose();
            }
        };
        selectButton.setFocusPainted(false);
        selectButton.setBorderPainted(false);
        selectButton.setContentAreaFilled(false);
        selectButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        selectButton.addActionListener(e -> selectCurrentLocation());
        add(selectButton);

        // Keyboard navigation
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_LEFT || e.getKeyCode() == KeyEvent.VK_A) {
                    prevLocation();
                } else if (e.getKeyCode() == KeyEvent.VK_RIGHT || e.getKeyCode() == KeyEvent.VK_D) {
                    nextLocation();
                } else if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) {
                    selectCurrentLocation();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    mainFrame.showCard(MainFrame.CARD_HOME);
                }
            }
        });

        // Click on panel to request focus
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                requestFocusInWindow();
            }
        });

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                layoutComponents();
            }
        });
    }

    private JButton createArrowButton(String text, Runnable action) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                UiTheme.antialias(g2);
                int w = getWidth();
                int h = getHeight();

                boolean hover = getModel().isRollover();
                boolean pressed = getModel().isPressed();

                g2.setColor(hover ? new Color(0, 0, 0, 180) : new Color(0, 0, 0, 120));
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 28, 28));

                g2.setColor(new Color(255, 255, 255, hover ? 220 : 160));
                g2.setStroke(new BasicStroke(2.0f));
                g2.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 26, 26));

                g2.setFont(new Font("Arial", Font.BOLD, 26));
                FontMetrics fm = g2.getFontMetrics();
                int tx = (w - fm.stringWidth(getText())) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent() + (pressed ? 1 : 0);

                g2.setColor(Color.WHITE);
                g2.drawString(getText(), tx, ty);
                g2.dispose();
            }
        };
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setContentAreaFilled(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> action.run());
        return btn;
    }

    private void layoutComponents() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        int btnW = 200;
        int btnH = 54;
        int btnX = (w - btnW) / 2;
        int btnY = h - btnH - 30;
        selectButton.setBounds(btnX, btnY, btnW, btnH);

        int arrowSize = 56;
        int arrowY = (h - arrowSize) / 2;
        prevButton.setBounds(24, arrowY, arrowSize, arrowSize);
        nextButton.setBounds(w - arrowSize - 24, arrowY, arrowSize, arrowSize);
    }

    public void onEntered() {
        requestFocusInWindow();
        repaint();
    }

    private void prevLocation() {
        currentIndex = (currentIndex - 1 + locations.length) % locations.length;
        repaint();
    }

    private void nextLocation() {
        currentIndex = (currentIndex + 1) % locations.length;
        repaint();
    }

    private void selectCurrentLocation() {
        GameLocation chosen = locations[currentIndex];
        ClientPrefs.setSelectedLocation(chosen);
        mainFrame.onLocationSelected(chosen);
        mainFrame.showCard(MainFrame.CARD_HOME);
    }

    public GameLocation getCurrentLocation() {
        return locations[currentIndex];
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialias(g2);

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            g2.dispose();
            return;
        }

        GameLocation loc = locations[currentIndex];
        BufferedImage img = loc.getImage();

        if (img != null) {
            // Scale and crop/fill preserving aspect ratio
            double imgRatio = (double) img.getWidth() / img.getHeight();
            double panelRatio = (double) w / h;

            int drawW, drawH, drawX, drawY;
            if (panelRatio > imgRatio) {
                drawW = w;
                drawH = (int) (w / imgRatio);
                drawX = 0;
                drawY = (h - drawH) / 2;
            } else {
                drawH = h;
                drawW = (int) (h * imgRatio);
                drawX = (w - drawW) / 2;
                drawY = 0;
            }

            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(img, drawX, drawY, drawW, drawH, null);
        } else {
            g2.setColor(UiTheme.BG_MAIN);
            g2.fillRect(0, 0, w, h);
        }

        // Location carousel dots indicator at the bottom (above button)
        int dotsY = selectButton.getY() - 20;
        int totalDots = locations.length;
        int dotSpacing = 22;
        int startDotX = (w - (totalDots - 1) * dotSpacing) / 2;

        for (int i = 0; i < totalDots; i++) {
            int dx = startDotX + i * dotSpacing;
            if (i == currentIndex) {
                g2.setColor(new Color(255, 180, 40));
                g2.fillOval(dx - 5, dotsY - 5, 12, 12);
                g2.setColor(Color.WHITE);
                g2.drawOval(dx - 5, dotsY - 5, 12, 12);
            } else {
                g2.setColor(new Color(255, 255, 255, 140));
                g2.fillOval(dx - 3, dotsY - 3, 8, 8);
            }
        }

        // Subtitle badge showing description (e.g. "Cozy Coffeehouse Table")
        String desc = loc.getDescription() + " (" + (currentIndex + 1) + " of " + locations.length + ")";
        Font descFont = UiTheme.FONT_BODY;
        g2.setFont(descFont);
        FontMetrics fm = g2.getFontMetrics(descFont);
        int descW = fm.stringWidth(desc) + 24;
        int descH = 28;
        int descX = (w - descW) / 2;
        int descY = dotsY - 36;

        g2.setColor(new Color(0, 0, 0, 160));
        g2.fill(new RoundRectangle2D.Float(descX, descY, descW, descH, 14, 14));
        g2.setColor(new Color(255, 255, 255, 220));
        g2.drawString(desc, descX + 12, descY + fm.getAscent() + 4);

        g2.dispose();
    }
}
