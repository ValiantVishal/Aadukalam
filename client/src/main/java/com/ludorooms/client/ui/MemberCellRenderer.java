package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One seat row of the waiting room's 4-seat lobby: 3D-shaded player token avatar,
 * name, seat color label, and pill badges (YOU / HOST / MUTED).
 */
final class MemberCellRenderer extends JPanel implements ListCellRenderer<String> {

    private final MainFrame mainFrame;
    private final Supplier<String> hostName;
    private final Set<String> speakingUsers; // lower-case nicknames
    private final AvatarIcon avatar = new AvatarIcon();
    private final JLabel nameLabel = new JLabel();
    private final JLabel seatLabel = new JLabel();
    private final JLabel tagsLabel = new JLabel();

    private boolean selected;
    private boolean focused;
    private PlayerColor seatColor;

    MemberCellRenderer(MainFrame mainFrame, Supplier<String> hostName, Set<String> speakingUsers) {
        this.mainFrame = mainFrame;
        this.hostName = hostName;
        this.speakingUsers = speakingUsers;
        setOpaque(false);
        setLayout(new BorderLayout(10, 0));
        setBorder(new EmptyBorder(8, 12, 8, 12));

        add(new JLabel(avatar), BorderLayout.WEST);

        JPanel center = new JPanel(new GridLayout(2, 1, 0, 1));
        center.setOpaque(false);
        nameLabel.setFont(UiTheme.FONT_BODY_BOLD);
        seatLabel.setFont(UiTheme.FONT_SMALL);
        center.add(nameLabel);
        center.add(seatLabel);
        add(center, BorderLayout.CENTER);

        tagsLabel.setFont(UiTheme.FONT_SMALL_BOLD);
        tagsLabel.setBorder(new EmptyBorder(0, 0, 0, 4));
        add(tagsLabel, BorderLayout.EAST);
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends String> list, String nick, int index, boolean isSelected, boolean cellHasFocus) {
        this.selected = isSelected;
        this.focused = cellHasFocus && list.isFocusOwner();
        if (nick == null) {
            return this;
        }

        boolean isHost = nick.equalsIgnoreCase(hostName.get());
        boolean isSpeaking = speakingUsers.contains(nick.toLowerCase());
        boolean isMuted = mainFrame.getVoiceClient() != null && mainFrame.getVoiceClient().isUserMuted(nick);
        boolean isSelf = nick.equalsIgnoreCase(mainFrame.getCurrentNickname());

        List<PlayerColor> seats = PlayerColor.seatsFor(Math.min(list.getModel().getSize(), PlayerColor.values().length));
        this.seatColor = index < seats.size() ? seats.get(index) : null;
        avatar.set(nick, seatColor, isSpeaking);

        nameLabel.setText(nick);
        nameLabel.setForeground(UiTheme.TEXT_PRIMARY);

        if (seatColor != null) {
            String colorName = seatColor.name().charAt(0) + seatColor.name().substring(1).toLowerCase();
            seatLabel.setText(colorName + " Seat");
            seatLabel.setForeground(UiTheme.lighten(UiTheme.colorOf(seatColor), 0.35));
        } else {
            seatLabel.setText("Spectator");
            seatLabel.setForeground(UiTheme.TEXT_MUTED);
        }

        StringBuilder tags = new StringBuilder();
        if (isSelf) {
            tags.append("YOU   ");
        }
        if (isHost) {
            tags.append("HOST   ");
        }
        if (isMuted) {
            tags.append("MUTED");
        }
        tagsLabel.setText(tags.toString().trim());
        tagsLabel.setForeground(isMuted ? UiTheme.DANGER : (isHost ? UiTheme.GOLD : UiTheme.TEXT_MUTED));
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialias(g2);
        int w = getWidth();
        int h = getHeight();
        RoundRectangle2D.Float card = new RoundRectangle2D.Float(1, 3, w - 2, h - 6, 12, 12);

        g2.setColor(selected ? new Color(255, 255, 255, 38) : new Color(255, 255, 255, 16));
        g2.fill(card);

        if (seatColor != null) {
            g2.setColor(UiTheme.colorOf(seatColor));
            g2.fill(new RoundRectangle2D.Float(2, 6, 4, h - 12, 4, 4));
        }

        if (focused) {
            g2.setColor(UiTheme.PRIMARY);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(card);
        } else {
            g2.setColor(new Color(255, 255, 255, selected ? 85 : 28));
            g2.setStroke(new BasicStroke(1f));
            g2.draw(card);
        }
        g2.dispose();
        super.paintComponent(g);
    }

    private static final class AvatarIcon implements Icon {
        private static final int SIZE = 36;
        private String initial = "?";
        private PlayerColor playerColor;
        private boolean speaking;

        void set(String nick, PlayerColor playerColor, boolean speaking) {
            this.initial = nick.isEmpty() ? "?" : nick.substring(0, 1).toUpperCase();
            this.playerColor = playerColor;
            this.speaking = speaking;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            UiTheme.antialiasWithText(g2);
            if (speaking) {
                g2.setColor(UiTheme.SUCCESS);
                g2.setStroke(new BasicStroke(2.5f));
                g2.drawOval(x + 1, y + 1, SIZE - 2, SIZE - 2);
            }
            Icons.paintAvatar(g2, x, y, SIZE, initial, playerColor);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
