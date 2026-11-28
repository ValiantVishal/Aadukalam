package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One row of the waiting room's member list: avatar with the initial (in the color they'd get
 * if they play), name and tags.
 */
final class MemberCellRenderer extends JPanel implements ListCellRenderer<String> {

    private static final Border NORMAL_ROW = new EmptyBorder(6, 8, 6, 8);
    private static final Border FOCUSED_ROW = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(UiTheme.PRIMARY, 2, true), new EmptyBorder(4, 6, 4, 6));

    private final MainFrame mainFrame;
    private final Supplier<String> hostName;
    private final Set<String> speakingUsers; // lower-case nicknames
    private final AvatarIcon avatar = new AvatarIcon();
    private final JLabel nameLabel = new JLabel();
    private final JLabel tagsLabel = new JLabel();

    MemberCellRenderer(MainFrame mainFrame, Supplier<String> hostName, Set<String> speakingUsers) {
        this.mainFrame = mainFrame;
        this.hostName = hostName;
        this.speakingUsers = speakingUsers;
        setLayout(new BorderLayout(10, 0));
        setBorder(NORMAL_ROW);
        add(new JLabel(avatar), BorderLayout.WEST);
        nameLabel.setFont(UiTheme.FONT_BODY_BOLD);
        add(nameLabel, BorderLayout.CENTER);
        tagsLabel.setFont(UiTheme.FONT_SMALL_BOLD);
        // bold anti-aliased text draws a little wider than the label measures; padding stops the last letter clipping
        tagsLabel.setBorder(new EmptyBorder(0, 0, 0, 4));
        add(tagsLabel, BorderLayout.EAST);
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends String> list, String nick, int index, boolean isSelected, boolean cellHasFocus) {
        setBackground(isSelected ? UiTheme.BG_RAISED : UiTheme.BG_CARD);
        // keyboard focus: an outline, not just a background change
        setBorder(cellHasFocus && list.isFocusOwner() ? FOCUSED_ROW : NORMAL_ROW);
        if (nick == null) {
            return this;
        }

        boolean isHost = nick.equalsIgnoreCase(hostName.get());
        boolean isSpeaking = speakingUsers.contains(nick.toLowerCase());
        boolean isMuted = mainFrame.getVoiceClient() != null && mainFrame.getVoiceClient().isUserMuted(nick);
        boolean isSelf = nick.equalsIgnoreCase(mainFrame.getCurrentNickname());

        // join order and member count decide colors (PlayerColor.seatsFor), so the first 4 avatars
        // preview the game colors; with two members that's red and yellow
        List<PlayerColor> seats = PlayerColor.seatsFor(Math.min(list.getModel().getSize(), PlayerColor.values().length));
        avatar.set(nick, index < seats.size() ? seats.get(index) : null, isSpeaking);

        nameLabel.setText(nick);
        nameLabel.setForeground(UiTheme.TEXT_PRIMARY);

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
        tagsLabel.setForeground(isMuted ? UiTheme.DANGER : UiTheme.TEXT_MUTED);
        return this;
    }

    // avatar with the first letter, in the color and shape they'd play as (grey circle for 5th+);
    // a green ring while speaking
    private static final class AvatarIcon implements Icon {
        private static final int SIZE = 32;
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
            float half = SIZE / 2f;
            if (playerColor != null) {
                g2.setColor(UiTheme.colorOf(playerColor));
                g2.fill(Icons.playerShape(playerColor, x + half, y + half, half - 4));
            } else {
                g2.setColor(UiTheme.BORDER_STRONG);
                g2.fillOval(x + 4, y + 4, SIZE - 8, SIZE - 8);
            }
            g2.setFont(UiTheme.FONT_SMALL_BOLD);
            g2.setColor(UiTheme.TEXT_ON_PLAYER); // dark text: white fails on yellow
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initial, x + (SIZE - fm.stringWidth(initial)) / 2f, UiTheme.centeredBaseline(fm, y + SIZE / 2f));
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
