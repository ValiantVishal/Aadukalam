package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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

    private static final int ROW_HEIGHT = 32;
    private static final Border NORMAL_ROW = new EmptyBorder(2, 8, 2, 8);
    private static final Border FOCUSED_ROW = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(UiTheme.PRIMARY, 2, true), new EmptyBorder(0, 6, 0, 6));
    private static final Icon SPEAKING_DOT = Icons.dot(UiTheme.SUCCESS, 10, true);
    private static final Icon EMPTY_MARKER = Icons.dot(UiTheme.TRANSPARENT, 10, true);

    private final MainFrame mainFrame;
    private final DefaultListModel<PlayerEntry> listModel = new DefaultListModel<>();
    private final JList<PlayerEntry> list = new JList<>(listModel);
    private final Set<String> speakingUsers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public PlayerListPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(0, 8));
        UiTheme.card(this, 14, 14);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(UiTheme.label("Players", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.WEST);
        JLabel homeHeader = UiTheme.label("pawns home", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        homeHeader.setBorder(new EmptyBorder(0, 0, 0, 4));
        header.add(homeHeader, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new PlayerCellRenderer());
        list.setBackground(UiTheme.BG_CARD);
        list.setToolTipText("Right-click a player to mute or unmute them (keyboard: select and press M, or Shift+F10)");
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

        installKeyboardMute();

        JScrollPane scrollPane = new JScrollPane(list);
        UiTheme.styleScroll(scrollPane);
        add(scrollPane, BorderLayout.CENTER);

        setVisibleRows(4);
    }

    // GamePanel lowers this in small windows (the list scrolls) so the chat keeps a few lines
    public void setVisibleRows(int rows) {
        Dimension size = new Dimension(200, rows * ROW_HEIGHT + 60);
        if (!size.equals(getPreferredSize())) {
            setMinimumSize(size);
            setPreferredSize(size);
            revalidate();
        }
    }

    public static int heightForRows(int rows) {
        return rows * ROW_HEIGHT + 60;
    }

    // Keyboard mute. Bound WHEN_FOCUSED on the list only, so M never fires while typing in chat.
    private void installKeyboardMute() {
        InputMap im = list.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = list.getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_M, 0), "toggleMute");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.SHIFT_DOWN_MASK), "muteMenu");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU, 0), "muteMenu");
        am.put("toggleMute", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleMute(list.getSelectedIndex());
            }
        });
        am.put("muteMenu", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int index = list.getSelectedIndex();
                Rectangle cell = index >= 0 ? list.getCellBounds(index, index) : null;
                if (cell != null) {
                    showMuteMenu(index, cell.x + 24, cell.y + cell.height);
                }
            }
        });
        // tabbing in with nothing selected: start on the first player so M has a target
        list.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                if (list.getSelectedIndex() < 0 && !listModel.isEmpty()) {
                    list.setSelectedIndex(0);
                }
            }
        });
    }

    private void toggleMute(int index) {
        if (index < 0 || index >= listModel.size()) {
            return;
        }
        String nick = listModel.get(index).nickname;
        VoiceClient voice = mainFrame.getVoiceClient();
        if (voice == null || nick.equalsIgnoreCase(mainFrame.getCurrentNickname())) {
            return;
        }
        if (voice.isUserMuted(nick)) {
            voice.unmuteUser(nick);
        } else {
            voice.muteUser(nick);
        }
        list.repaint();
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
        showMuteMenu(index, e.getX(), e.getY());
    }

    private void showMuteMenu(int index, int x, int y) {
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
        menu.show(list, x, y);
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

    // color chip, turn/speaking marker, name and tags, then 4 dots for pawns home
    private class PlayerCellRenderer extends JPanel implements ListCellRenderer<PlayerEntry> {

        private final JLabel markerLabel = new JLabel(EMPTY_MARKER);
        private final JLabel chipLabel = new JLabel();
        private final JLabel nameLabel = new JLabel();
        private final JLabel tagsLabel = new JLabel();
        private final JLabel homeLabel = new JLabel();

        PlayerCellRenderer() {
            setLayout(new BorderLayout(8, 0));
            setBorder(NORMAL_ROW);
            setPreferredSize(new Dimension(10, ROW_HEIGHT));

            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            left.setOpaque(false);
            left.add(markerLabel);
            left.add(chipLabel);
            nameLabel.setFont(UiTheme.FONT_BODY_BOLD);
            left.add(nameLabel);
            tagsLabel.setFont(UiTheme.FONT_SMALL_BOLD);
            // bold anti-aliased text draws a little wider than the label measures; padding stops clipping
            tagsLabel.setBorder(new EmptyBorder(0, 0, 0, 4));
            left.add(tagsLabel);

            JPanel leftWrap = new JPanel(new GridBagLayout()); // vertically centred
            leftWrap.setOpaque(false);
            leftWrap.add(left);
            add(leftWrap, BorderLayout.WEST);
            add(homeLabel, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends PlayerEntry> list, PlayerEntry p, int index, boolean isSelected, boolean cellHasFocus) {
            if (p == null) {
                return this;
            }
            setBackground(p.isTurn || isSelected ? UiTheme.BG_RAISED : UiTheme.BG_CARD);
            // keyboard focus: an outline, not just a background change
            setBorder(cellHasFocus && list.isFocusOwner() ? FOCUSED_ROW : NORMAL_ROW);

            Color c = UiTheme.colorOf(p.color);
            Color chip = p.left ? UiTheme.mix(c, UiTheme.BG_CARD, 0.7) : c;
            chipLabel.setIcon(Icons.playerMark(p.color, chip, 14));
            chipLabel.setToolTipText(p.color.getDisplayName() + " (" + Icons.shapeName(p.color) + ")");

            // green dot = speaking, triangle in their color = their turn
            if (speakingUsers.contains(p.nickname)) {
                markerLabel.setIcon(SPEAKING_DOT);
            } else if (p.isTurn) {
                markerLabel.setIcon(Icons.triangle(c, 10));
            } else {
                markerLabel.setIcon(EMPTY_MARKER);
            }

            nameLabel.setText(p.nickname);
            nameLabel.setForeground(p.left ? UiTheme.TEXT_DISABLED : UiTheme.TEXT_PRIMARY);

            boolean isHost = p.nickname.equalsIgnoreCase(mainFrame.getCurrentHost());
            boolean isMe = p.nickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
            VoiceClient voice = mainFrame.getVoiceClient();
            boolean muted = voice != null && voice.isUserMuted(p.nickname);
            StringBuilder tags = new StringBuilder();
            if (isMe) {
                tags.append("YOU ");
            }
            if (isHost) {
                tags.append("HOST ");
            }
            if (muted) {
                tags.append("MUTED ");
            }
            if (p.left) {
                tags.append("LEFT");
            }
            tagsLabel.setText(tags.toString().trim());
            tagsLabel.setForeground(muted || p.left ? UiTheme.DANGER : UiTheme.TEXT_MUTED);

            homeLabel.setIcon(Icons.homePips(p.finishedCount, c));
            homeLabel.setToolTipText(p.finishedCount + " of 4 pawns home");
            return this;
        }
    }
}
