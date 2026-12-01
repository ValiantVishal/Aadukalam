package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.shared.RoomCodeUtil;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * First screen: your nickname, then "Host a Game" (the server runs in this app and you play
 * too) or "Join a Game" (find a host on the network).
 */
public class HomePanel extends JPanel {

    private static final int CARD_WIDTH = 440;

    private final MainFrame mainFrame;
    private final JTextField nicknameField;
    private final JButton locationButton;
    private final JLabel errorLabel;
    private final JLabel statusLabel;
    private final JButton hostButton;
    private final JButton joinButton;
    private final BufferedImage bgImage;
    private boolean busy = false;

    public HomePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        this.bgImage = loadBackground();
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 28, 32);
        card.setBackground(new Color(18, 26, 44, 180));
        card.setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(28, 32, 28, 32), new Color(255, 255, 255, 50)));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        JLabel logo = new JLabel(Icons.logo(56), SwingConstants.CENTER);
        gbc.insets = new Insets(0, 0, 12, 0);
        card.add(logo, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel titleLabel = UiTheme.label("Aadukalam", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        titleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 24, 0);
        JLabel subtitleLabel = UiTheme.label("Ludo with friends on the same Wi-Fi, with voice chat",
                UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 6, 0);
        card.add(UiTheme.label("Your nickname (2-16 letters, numbers, _ or -)", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 14, 0);
        nicknameField = new JTextField(ClientPrefs.getLastNickname());
        UiTheme.styleField(nicknameField);
        nicknameField.setPreferredSize(new Dimension(CARD_WIDTH, 40));
        card.add(nicknameField, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 16, 0);
        locationButton = ThemedButtonUI.secondary("Playing Environment: " + ClientPrefs.getSelectedLocation().getDisplayName() + " (Change)");
        locationButton.setPreferredSize(new Dimension(CARD_WIDTH, 36));
        locationButton.addActionListener(e -> mainFrame.showCard(MainFrame.CARD_LOCATION));
        card.add(locationButton, gbc);

        gbc.gridy++;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(0, 0, 0, 8);
        hostButton = tile(ThemedButtonUI.primary(""), "Host a Game", "Play on this PC, friends join you");
        hostButton.addActionListener(e -> host());
        card.add(hostButton, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 8, 0, 0);
        joinButton = tile(ThemedButtonUI.success(""), "Join a Game", "Find a game on your network");
        joinButton.addActionListener(e -> join());
        card.add(joinButton, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(14, 0, 0, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(4, 0, 0, 0);
        statusLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(statusLabel, gbc);

        add(card);
    }

    private static BufferedImage loadBackground() {
        try (InputStream in = HomePanel.class.getResourceAsStream("/locations/home_bg.jpg")) {
            return in != null ? ImageIO.read(in) : null;
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int w = getWidth();
        int h = getHeight();
        if (bgImage != null && w > 0 && h > 0) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double imgRatio = (double) bgImage.getWidth() / bgImage.getHeight();
            double pRatio = (double) w / h;
            int drawW, drawH, drawX, drawY;
            if (pRatio > imgRatio) {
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
            g2.drawImage(bgImage, drawX, drawY, drawW, drawH, null);
            g2.dispose();
        }
    }

    // big two-line button: title and a short description
    private static JButton tile(JButton button, String title, String description) {
        button.setText("<html><div style='text-align:center'>"
                + "<div style='font-size:15pt; font-weight:bold'>" + title + "</div>"
                + "<div style='font-size:11pt; font-weight:normal; margin-top:6px'>" + description + "</div>"
                + "</div></html>");
        button.setForeground(UiTheme.TEXT_ON_FILL); // HTML text uses the foreground color
        button.setPreferredSize(new Dimension(CARD_WIDTH / 2 - 8, 120));
        return button;
    }

    public void onEntered() {
        setBusy(false, " ");
        locationButton.setText("Playing Environment: " + ClientPrefs.getSelectedLocation().getDisplayName() + " (Change)");
        SwingUtilities.invokeLater(nicknameField::requestFocusInWindow);
    }

    public String nickname() {
        return nicknameField.getText().trim();
    }

    // null and an error shown when the nickname isn't valid
    private String validNickname() {
        String nickname = nickname();
        if (!RoomCodeUtil.isValidNickname(nickname)) {
            showError("Nickname must be 2-16 characters (letters, numbers, _, -).");
            return null;
        }
        return nickname;
    }

    private void host() {
        String nickname = validNickname();
        if (nickname == null || busy) {
            return;
        }
        showError(" ");
        setBusy(true, "Starting the game on this PC...");
        mainFrame.hostGame(nickname, this::onFailed);
    }

    private void join() {
        String nickname = validNickname();
        if (nickname == null || busy) {
            return;
        }
        ClientPrefs.saveLastNickname(nickname);
        mainFrame.showCard(MainFrame.CARD_JOIN);
    }

    private void onFailed(String message) {
        setBusy(false, " ");
        showError(message);
        mainFrame.showCard(MainFrame.CARD_HOME);
    }

    private void setBusy(boolean busy, String status) {
        this.busy = busy;
        hostButton.setEnabled(!busy);
        joinButton.setEnabled(!busy);
        nicknameField.setEnabled(!busy);
        statusLabel.setText(status);
    }

    // wraps long messages (e.g. port errors) to the card width
    private void showError(String message) {
        errorLabel.setText(message.isBlank() ? " " : UiTheme.wrap(message, CARD_WIDTH - 20));
    }
}
