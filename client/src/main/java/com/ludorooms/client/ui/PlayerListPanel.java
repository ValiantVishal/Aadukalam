package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Players in the match: color, finished pawns, and a turn/speaking marker.
 */
public class PlayerListPanel extends JPanel {

    public static class PlayerEntry {
        public final String nickname;
        public final PlayerColor color;
        public int finishedCount = 0;
        public boolean isTurn = false;
        public boolean left = false;

        public PlayerEntry(String nickname, PlayerColor color) {
            this.nickname = nickname;
            this.color = color;
        }
    }

    private static final Icon SPEAKING_DOT = Icons.dot(UiTheme.SUCCESS, 12, true);
    private static final Icon EMPTY_MARKER = Icons.dot(new Color(0, 0, 0, 0), 12, true);

    private final MainFrame mainFrame;
    private final DefaultListModel<PlayerEntry> listModel = new DefaultListModel<>();
    private final JList<PlayerEntry> list = new JList<>(listModel);
    private final Set<String> speakingUsers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public PlayerListPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(0, 8));
        setBackground(UiTheme.BG_CARD);
        setBorder(UiTheme.createCardBorder());

        JLabel header = new JLabel("Players & Score");
        header.setFont(UiTheme.FONT_HEADER);
        header.setForeground(UiTheme.TEXT_PRIMARY);
        add(header, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new PlayerCellRenderer());
        list.setOpaque(false);
        list.setToolTipText("Right-click a player to mute or unmute them");
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShowMuteMenu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowMuteMenu(e); // popup trigger comes on release on Windows
            }
        });

        JScrollPane scrollPane = new JScrollPane(list);
        scrollPane.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        scrollPane.setPreferredSize(new Dimension(220, 140));
        add(scrollPane, BorderLayout.CENTER);
    }

    private void maybeShowMuteMenu(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        int index = list.locationToIndex(e.getPoint());
        if (index < 0 || !list.getCellBounds(index, index).contains(e.getPoint())) {
            return;
        }
        list.setSelectedIndex(index);
        String nick = listModel.get(index).nickname;
        VoiceClient voice = mainFrame.getVoiceClient();
        if (voice == null || nick.equalsIgnoreCase(mainFrame.getCurrentNickname())) {
            return;
        }

        boolean muted = voice.isUserMuted(nick);
        JMenuItem item = new JMenuItem(muted ? "Unmute " + nick : "Mute " + nick);
        item.addActionListener(a -> {
            if (muted) {
                voice.unmuteUser(nick);
            } else {
                voice.muteUser(nick);
            }
            list.repaint();
        });
        JPopupMenu menu = new JPopupMenu();
        menu.add(item);
        menu.show(list, e.getX(), e.getY());
    }

    public void setupPlayers(Map<String, PlayerColor> playerColors) {
        listModel.clear();
        speakingUsers.clear();
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            listModel.addElement(new PlayerEntry(entry.getKey(), entry.getValue()));
        }
        list.repaint();
    }

    public void setTurn(String currentTurnNick) {
        for (int i = 0; i < listModel.size(); i++) {
            PlayerEntry p = listModel.get(i);
            p.isTurn = p.nickname.equalsIgnoreCase(currentTurnNick);
        }
        list.repaint();
    }

    public void updateFinishedCount(PlayerColor color, int finishedCount) {
        for (int i = 0; i < listModel.size(); i++) {
            PlayerEntry p = listModel.get(i);
            if (p.color == color) {
                p.finishedCount = finishedCount;
            }
        }
        list.repaint();
    }

    public void markLeft(String nickname) {
        for (int i = 0; i < listModel.size(); i++) {
            PlayerEntry p = listModel.get(i);
            if (p.nickname.equalsIgnoreCase(nickname)) {
                p.left = true;
                p.isTurn = false;
            }
        }
        list.repaint();
    }

    public void setSpeaking(String nickname, boolean speaking) {
        if (speaking) {
            speakingUsers.add(nickname);
        } else {
            speakingUsers.remove(nickname);
        }
        list.repaint();
    }

    private class PlayerCellRenderer extends JPanel implements ListCellRenderer<PlayerEntry> {

        private final JPanel colorSwatch;
        private final JLabel nameLabel;
        private final JLabel scoreLabel;
        private final JLabel statusLabel;

        public PlayerCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(new EmptyBorder(6, 8, 6, 8));
            setOpaque(true);

            JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            leftBox.setOpaque(false);

            // non-opaque so the row background shows around it; paints its own rounded square
            colorSwatch = new JPanel() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(getBackground());
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 5, 5));
                    g2.dispose();
                }
            };
            colorSwatch.setPreferredSize(new Dimension(14, 14));
            colorSwatch.setOpaque(false);
            leftBox.add(colorSwatch);

            statusLabel = new JLabel(EMPTY_MARKER);
            statusLabel.setFont(UiTheme.FONT_BODY_BOLD);
            leftBox.add(statusLabel);

            nameLabel = new JLabel();
            nameLabel.setFont(UiTheme.FONT_BODY);
            leftBox.add(nameLabel);

            add(leftBox, BorderLayout.WEST);

            scoreLabel = new JLabel("Home 0/4");
            scoreLabel.setFont(UiTheme.FONT_SMALL);
            scoreLabel.setForeground(UiTheme.TEXT_MUTED);
            add(scoreLabel, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends PlayerEntry> list, PlayerEntry p, int index, boolean isSelected, boolean cellHasFocus) {
            if (p == null) {
                return this;
            }

            setBackground(isSelected ? new Color(241, 245, 249) : Color.WHITE);

            Color c = UiTheme.colorOf(p.color);

            colorSwatch.setBackground(c);
            colorSwatch.setToolTipText(p.color.getDisplayName());

            boolean isSpeaking = speakingUsers.contains(p.nickname);
            // painted markers: green dot = speaking, triangle in their color = their turn
            if (isSpeaking) {
                statusLabel.setIcon(SPEAKING_DOT);
            } else if (p.isTurn) {
                statusLabel.setIcon(Icons.triangle(c, 12));
            } else {
                statusLabel.setIcon(EMPTY_MARKER);
            }

            boolean isHost = p.nickname.equalsIgnoreCase(mainFrame.getCurrentHost());
            boolean isMe = p.nickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
            StringBuilder sb = new StringBuilder();
            sb.append(p.nickname);
            if (isHost) {
                sb.append(" [Host]");
            }
            if (isMe) {
                sb.append(" (You)");
            }
            if (p.left) {
                sb.append(" (left)");
            }
            VoiceClient voice = mainFrame.getVoiceClient();
            if (voice != null && voice.isUserMuted(p.nickname)) {
                sb.append(" [muted]");
            }
            nameLabel.setText(sb.toString());
            nameLabel.setFont(p.isTurn ? UiTheme.FONT_BODY_BOLD : UiTheme.FONT_BODY);
            nameLabel.setForeground(p.left ? UiTheme.TEXT_MUTED : UiTheme.TEXT_PRIMARY);
            if (p.left) {
                // faded swatch for players who are out of the match
                colorSwatch.setBackground(new Color(c.getRed(), c.getGreen(), c.getBlue(), 70));
            }

            scoreLabel.setText("Home " + p.finishedCount + "/4");
            if (p.finishedCount == 4) {
                scoreLabel.setForeground(UiTheme.SUCCESS);
                scoreLabel.setFont(UiTheme.FONT_BODY_BOLD);
            } else {
                scoreLabel.setForeground(UiTheme.TEXT_MUTED);
                scoreLabel.setFont(UiTheme.FONT_SMALL);
            }

            return this;
        }
    }
}
