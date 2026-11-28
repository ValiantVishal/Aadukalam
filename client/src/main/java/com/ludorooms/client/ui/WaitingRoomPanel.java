package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Room screen before the game: members, voice controls, chat and the host's Start Game button.
 */
public class WaitingRoomPanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;

    private final JLabel codeLabel;
    private final JButton copyCodeButton;
    private final JButton leaveButton;
    private final JToggleButton soundToggleButton;
    private final JToggleButton motionToggleButton;

    private final JLabel membersHeaderLabel;
    private final DefaultListModel<String> memberListModel = new DefaultListModel<>();
    private final JList<String> memberList = new JList<>(memberListModel);
    private final JButton kickButton;
    private final JButton muteMemberButton;
    private final JButton startGameButton;
    private final JLabel startNoteLabel;

    private final JToggleButton micToggleButton;
    private final JToggleButton deafenToggleButton;
    private final JLabel voiceStatusLabel;

    private final ChatView chatArea;
    private final ToastStrip toastStrip = new ToastStrip();
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    private String roomCode = "";
    private String hostName = "";
    private int capacity = 4;
    private boolean startPending = false; // START_GAME sent, waiting for GAME_STARTED or ERR
    private final Set<String> speakingUsers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public WaitingRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(UiTheme.GAP, UiTheme.GAP));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(16, 16, 16, 16));

        // header: big copyable room code on the left, sound + leave on the right
        JPanel headerPanel = UiTheme.card(new JPanel(new BorderLayout()), 12, 18);

        JPanel codeBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        codeBox.setOpaque(false);
        JPanel codeText = new JPanel(new BorderLayout());
        codeText.setOpaque(false);
        codeText.add(UiTheme.label("ROOM CODE", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), BorderLayout.NORTH);
        codeLabel = UiTheme.label("------", UiTheme.FONT_CODE, UiTheme.PRIMARY);
        codeLabel.setToolTipText("Share this code so friends can join");
        codeText.add(codeLabel, BorderLayout.CENTER);
        codeBox.add(codeText);

        copyCodeButton = ThemedButtonUI.secondary("Copy Code");
        copyCodeButton.addActionListener(e -> copyRoomCode());
        JPanel copyWrap = new JPanel(new GridBagLayout()); // vertically centred next to the code
        copyWrap.setOpaque(false);
        copyWrap.add(copyCodeButton);
        codeBox.add(copyWrap);
        headerPanel.add(codeBox, BorderLayout.WEST);

        soundToggleButton = ThemedButtonUI.toggle("Sound: ON", ThemedButtonUI.Variant.SECONDARY);
        soundToggleButton.setToolTipText("Game sounds (dice, turns, captures)");
        soundToggleButton.addActionListener(e -> mainFrame.setSoundOn(soundToggleButton.isSelected()));
        applySoundState(mainFrame.isSoundOn());

        motionToggleButton = ThemedButtonUI.toggle("Reduce motion: OFF", ThemedButtonUI.Variant.SECONDARY);
        motionToggleButton.setToolTipText("Turns off the dice tumble, yard pulse, pawn hops and message fades");
        motionToggleButton.addActionListener(e -> mainFrame.setReduceMotion(motionToggleButton.isSelected()));
        applyMotionState(mainFrame.isReduceMotion());

        leaveButton = ThemedButtonUI.danger("Leave Room");
        leaveButton.addActionListener(e -> leaveRoom());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundToggleButton);
        rightHeader.add(motionToggleButton);
        rightHeader.add(leaveButton);
        JPanel rightWrap = new JPanel(new GridBagLayout()); // vertically centred
        rightWrap.setOpaque(false);
        rightWrap.add(rightHeader);
        headerPanel.add(rightWrap, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel(new GridBagLayout());
        contentPanel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        // left: members, voice, start button
        gbc.gridx = 0;
        gbc.weightx = 0.36;
        JPanel leftColumn = new JPanel(new BorderLayout(0, UiTheme.GAP));
        leftColumn.setOpaque(false);
        leftColumn.setPreferredSize(new Dimension(330, 400));

        JPanel membersCard = UiTheme.card(new JPanel(new BorderLayout(0, 10)));

        JPanel membersHeader = new JPanel(new BorderLayout());
        membersHeader.setOpaque(false);
        membersHeader.add(UiTheme.label("Members", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.WEST);
        membersHeaderLabel = UiTheme.label("0/4", UiTheme.FONT_BODY_BOLD, UiTheme.TEXT_MUTED);
        membersHeader.add(membersHeaderLabel, BorderLayout.EAST);
        membersCard.add(membersHeader, BorderLayout.NORTH);

        memberList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        memberList.setCellRenderer(new MemberCellRenderer());
        memberList.setBackground(UiTheme.BG_CARD);
        memberList.addListSelectionListener(e -> updateMemberActionButtons());

        JScrollPane memberScrollPane = new JScrollPane(memberList);
        UiTheme.styleScroll(memberScrollPane);
        membersCard.add(memberScrollPane, BorderLayout.CENTER);

        JPanel memberActionsRow = new JPanel(new GridLayout(1, 2, 8, 0));
        memberActionsRow.setOpaque(false);

        muteMemberButton = ThemedButtonUI.secondary("Mute");
        muteMemberButton.setFont(UiTheme.FONT_SMALL_BOLD);
        muteMemberButton.setEnabled(false);
        muteMemberButton.addActionListener(e -> toggleMuteSelectedMember());
        memberActionsRow.add(muteMemberButton);

        kickButton = ThemedButtonUI.danger("Kick");
        kickButton.setFont(UiTheme.FONT_SMALL_BOLD);
        kickButton.setEnabled(false);
        kickButton.addActionListener(e -> kickSelectedMember());
        memberActionsRow.add(kickButton);

        membersCard.add(memberActionsRow, BorderLayout.SOUTH);
        leftColumn.add(membersCard, BorderLayout.CENTER);

        JPanel leftBottomPanel = new JPanel(new BorderLayout(0, UiTheme.GAP));
        leftBottomPanel.setOpaque(false);

        JPanel voiceCard = UiTheme.card(new JPanel(new BorderLayout(0, 10)), 16, 18);
        voiceCard.add(UiTheme.label("Voice", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.NORTH);

        // two halves of one control: Mic | Deafen
        JPanel voiceButtonsRow = new JPanel(new GridLayout(1, 2, 6, 0));
        voiceButtonsRow.setOpaque(false);

        micToggleButton = ThemedButtonUI.toggle("Mic: OFF", ThemedButtonUI.Variant.SUCCESS);
        micToggleButton.addActionListener(e -> toggleMic());
        voiceButtonsRow.add(micToggleButton);

        deafenToggleButton = ThemedButtonUI.toggle("Deafen: OFF", ThemedButtonUI.Variant.DANGER_SOLID);
        deafenToggleButton.addActionListener(e -> toggleDeafen());
        voiceButtonsRow.add(deafenToggleButton);

        voiceCard.add(voiceButtonsRow, BorderLayout.CENTER);

        voiceStatusLabel = UiTheme.label("Voice off", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        voiceStatusLabel.setIconTextGap(8);
        voiceCard.add(voiceStatusLabel, BorderLayout.SOUTH);

        leftBottomPanel.add(voiceCard, BorderLayout.NORTH);

        startGameButton = ThemedButtonUI.primary("Start Game");
        startGameButton.setFont(UiTheme.FONT_HEADER);
        startGameButton.setPreferredSize(new Dimension(300, 52));
        startGameButton.setEnabled(false);
        startGameButton.setToolTipText("Waiting for at least 2 members to start the game.");
        startGameButton.addActionListener(e -> handleStartGame());

        startNoteLabel = new JLabel(" ", SwingConstants.CENTER);
        startNoteLabel.setFont(UiTheme.FONT_SMALL);
        startNoteLabel.setForeground(UiTheme.TEXT_MUTED);

        JPanel startArea = new JPanel(new BorderLayout(0, 6));
        startArea.setOpaque(false);
        startArea.add(startGameButton, BorderLayout.CENTER);
        startArea.add(startNoteLabel, BorderLayout.SOUTH);
        leftBottomPanel.add(startArea, BorderLayout.SOUTH);

        leftColumn.add(leftBottomPanel, BorderLayout.SOUTH);
        contentPanel.add(leftColumn, gbc);

        // right: chat
        gbc.gridx = 1;
        gbc.weightx = 0.64;
        gbc.insets = new Insets(0, UiTheme.GAP, 0, 0);

        JPanel chatCard = UiTheme.card(new JPanel(new BorderLayout(0, 10)));
        // header row: title, then short event messages (errors, host changes, match finished...)
        JPanel chatHeader = new JPanel(new BorderLayout(16, 0));
        chatHeader.setOpaque(false);
        chatHeader.add(UiTheme.label("Chat", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.WEST);
        chatHeader.add(toastStrip, BorderLayout.CENTER);
        chatCard.add(chatHeader, BorderLayout.NORTH);

        chatArea = new ChatView(UiTheme.FONT_BODY);
        chatCard.add(chatArea.inScrollPane(), BorderLayout.CENTER);

        JPanel chatInputRow = new JPanel(new BorderLayout(8, 0));
        chatInputRow.setOpaque(false);

        chatInputField = new JTextField();
        UiTheme.styleField(chatInputField);
        chatInputField.setPreferredSize(new Dimension(200, 42));
        chatInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendChatMessage();
                }
            }
        });
        chatInputRow.add(ChatView.withCounter(chatInputField), BorderLayout.CENTER);

        sendChatButton = ThemedButtonUI.primary("Send");
        sendChatButton.setPreferredSize(new Dimension(86, 42));
        sendChatButton.addActionListener(e -> sendChatMessage());
        chatInputRow.add(sendChatButton, BorderLayout.EAST);

        chatCard.add(chatInputRow, BorderLayout.SOUTH);
        contentPanel.add(chatCard, gbc);

        add(contentPanel, BorderLayout.CENTER);

        // Esc out of the chat box so hold-Space push-to-talk works
        chatInputField.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "leaveChat");
        chatInputField.getActionMap().put("leaveChat", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                memberList.requestFocusInWindow();
            }
        });
        chatInputField.setToolTipText("Enter to send, Esc to leave the chat box (then hold Space to talk)");

        // Enter (when not already typing) jumps into the chat box
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "focusChat");
        getActionMap().put("focusChat", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof JTextComponent)) {
                    chatInputField.requestFocusInWindow();
                }
            }
        });
    }

    public void onEntered(String roomCode, String hostName, int capacity, List<String> members) {
        this.roomCode = roomCode;
        this.hostName = hostName;
        this.capacity = capacity;
        this.startPending = false;

        codeLabel.setText(roomCode != null ? roomCode : "------");
        memberListModel.clear();
        speakingUsers.clear();
        chatArea.clear();

        for (String m : members) {
            memberListModel.addElement(m);
        }

        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        toastStrip.clear();
        // focus the member list, not the chat box, so hold-Space push-to-talk works straight away
        SwingUtilities.invokeLater(memberList::requestFocusInWindow);
    }

    // back from a finished match: keep the chat and member list (we kept listening during the game)
    public void onReturned() {
        this.startPending = false;
        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        SwingUtilities.invokeLater(memberList::requestFocusInWindow);
        if (mainFrame.isCurrentUserHost()) {
            toastStrip.show("Match finished. Press Start Game for a rematch", UiTheme.PRIMARY);
        } else {
            toastStrip.show("Match finished. Waiting for the host to start a rematch", UiTheme.PRIMARY);
        }
    }

    private void updateRoomState() {
        int count = memberListModel.size();
        membersHeaderLabel.setText(count + "/" + capacity);

        boolean isHost = mainFrame.isCurrentUserHost();

        // only the host sees Start Game, and it needs 2+ people
        startGameButton.setVisible(isHost);
        startGameButton.setText(startPending ? "Starting..." : "Start Game");
        if (isHost) {
            if (startPending) {
                startGameButton.setEnabled(false);
            } else if (count >= 2) {
                startGameButton.setEnabled(true);
                startGameButton.setToolTipText("Start the match with the current room members.");
            } else {
                startGameButton.setEnabled(false);
                startGameButton.setToolTipText("Waiting for at least 2 players to join before starting.");
            }
        }

        // non-hosts get a note where the Start button would be.
        // Ludo has 4 colors, so anyone after the 4th member watches.
        String note = isHost ? "" : "Waiting for " + hostName + " to start the game.";
        if (count > 4) {
            note = (note.isEmpty() ? "" : note + " ") + "Only the first 4 members play. The rest will watch.";
        }
        startNoteLabel.setText(note.isEmpty() ? " " : "<html><div style='text-align:center'>" + note + "</div></html>");
        startNoteLabel.setFont(isHost ? UiTheme.FONT_SMALL : UiTheme.FONT_BODY_BOLD);
        startNoteLabel.setForeground(isHost ? UiTheme.TEXT_MUTED : UiTheme.PRIMARY);
        // non-hosts: the note takes the button's place
        startNoteLabel.setBorder(isHost ? null : new EmptyBorder(14, 0, 14, 0));

        updateMemberActionButtons();
        memberList.repaint();
    }

    private void updateMemberActionButtons() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute");
            kickButton.setEnabled(false);
            return;
        }

        boolean isSelf = selected.equalsIgnoreCase(mainFrame.getCurrentNickname());
        boolean isHost = mainFrame.isCurrentUserHost();

        if (isSelf) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute");
        } else {
            muteMemberButton.setEnabled(true);
            boolean muted = mainFrame.getVoiceClient() != null && mainFrame.getVoiceClient().isUserMuted(selected);
            muteMemberButton.setText(muted ? "Unmute " + selected : "Mute " + selected);
        }

        kickButton.setVisible(isHost);
        kickButton.setEnabled(isHost && !isSelf);
    }

    private void toggleMic() {
        mainFrame.setMicOn(micToggleButton.isSelected());
    }

    private void toggleDeafen() {
        mainFrame.setDeafened(deafenToggleButton.isSelected());
    }

    private void applyVoiceState(boolean micOn, boolean deafened) {
        // the toggles paint their "on" look themselves (ThemedButtonUI selected variant)
        micToggleButton.setSelected(micOn);
        micToggleButton.setText(micOn ? "Mic: ON" : "Mic: OFF");
        deafenToggleButton.setSelected(deafened);
        deafenToggleButton.setText(deafened ? "Deafen: ON" : "Deafen: OFF");
    }

    private void toggleMuteSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null || mainFrame.getVoiceClient() == null) {
            return;
        }
        boolean currentlyMuted = mainFrame.getVoiceClient().isUserMuted(selected);
        if (currentlyMuted) {
            mainFrame.getVoiceClient().unmuteUser(selected);
            toastStrip.show("Unmuted " + selected, UiTheme.TEXT_MUTED);
        } else {
            mainFrame.getVoiceClient().muteUser(selected);
            toastStrip.show("Muted " + selected + " (only for you)", UiTheme.TEXT_MUTED);
        }
        updateMemberActionButtons();
        memberList.repaint();
    }

    private void kickSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            return;
        }
        if (ConfirmDialog.ask(this, "Kick " + selected + "?",
                selected + " will be removed from the room. They can rejoin with the code.", "Kick", true)) {
            mainFrame.send(Protocol.CMD_KICK + Protocol.SEPARATOR + selected);
        }
    }

    private void handleStartGame() {
        if (startPending) {
            return;
        }
        startPending = true;
        updateRoomState();
        mainFrame.send(Protocol.CMD_START_GAME);
    }

    private void sendChatMessage() {
        String text = chatInputField.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        String sanitized = Protocol.sanitizeText(text);
        if (!sanitized.isEmpty()) {
            mainFrame.send(Protocol.CMD_CHAT + Protocol.SEPARATOR + sanitized);
        }
        chatInputField.setText("");
        chatInputField.requestFocusInWindow();
    }

    private void copyRoomCode() {
        if (roomCode != null && !roomCode.isBlank()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(roomCode), null);
            copyCodeButton.setText("Copied!");
            Timer timer = new Timer(1500, e -> copyCodeButton.setText("Copy Code"));
            timer.setRepeats(false);
            timer.start();
        }
    }

    private void leaveRoom() {
        mainFrame.send(Protocol.CMD_LEAVE);
        if (mainFrame.getVoiceClient() != null) {
            mainFrame.getVoiceClient().stop();
        }
        mainFrame.showCard(MainFrame.CARD_LOBBY);
    }

    public void appendChatMessage(String sender, String timestamp, String text) {
        chatArea.appendChat(sender, timestamp, text, sender.equalsIgnoreCase(mainFrame.getCurrentNickname()));
    }


    // the server also sends a SYSTEM line for joins, leaves and host changes, so we don't add our own
    @Override
    public void onMemberJoined(String nickname) {
        if (!memberListModel.contains(nickname)) {
            memberListModel.addElement(nickname);
            updateRoomState();
        }
    }

    @Override
    public void onMemberLeft(String nickname) {
        if (memberListModel.removeElement(nickname)) {
            speakingUsers.remove(nickname.toLowerCase());
            updateRoomState();
        }
    }

    @Override
    public void onHostChanged(String newHost) {
        this.hostName = newHost;
        updateRoomState();
    }

    @Override
    public void onChatMessage(String sender, String timestamp, String text) {
        appendChatMessage(sender, timestamp, text);
    }

    @Override
    public void onGameStarted(Map<String, PlayerColor> playerColors) {
        startPending = false;
        updateRoomState();
    }

    // joins and leaves stay in the chat as one small grey line (nowhere else shows them);
    // other notices become short messages in the strip
    @Override
    public void onSystemMessage(String message) {
        if (message.endsWith(" joined the room.") || message.endsWith(" left the room.") || message.contains(" was kicked by host ")) {
            chatArea.appendNotice(message);
        } else if (message.startsWith("Room host changed to ")) {
            toastStrip.show(message.substring("Room host changed to ".length()) + " is now the host", UiTheme.TEXT_MUTED);
        } else {
            toastStrip.show(message.endsWith(".") ? message.substring(0, message.length() - 1) : message, UiTheme.TEXT_MUTED);
        }
    }

    @Override
    public void onError(String errorMessage) {
        if (startPending) {
            startPending = false;
            updateRoomState();
        }
        if (MainFrame.CARD_WAITING.equals(mainFrame.getCurrentCard())) {
            toastStrip.show(errorMessage, UiTheme.DANGER);
        }
    }

    private void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatusLabel.setText(status.getLabel());
        voiceStatusLabel.setForeground(UiTheme.colorOf(status));
        voiceStatusLabel.setIcon(Icons.dot(UiTheme.colorOf(status), 8, true));
        micToggleButton.setEnabled(status.canTalk());
        micToggleButton.setToolTipText(status.canTalk() ? "Hold Space to talk, or click to keep the mic on." : status.getLabel());
    }

    @Override
    public void onVoiceStatusChanged(VoiceClient.Status status) {
        applyVoiceStatus(status);
    }

    private void applySoundState(boolean soundOn) {
        soundToggleButton.setSelected(soundOn);
        soundToggleButton.setText(soundOn ? "Sound: ON" : "Sound: OFF");
    }

    private void applyMotionState(boolean reduceMotion) {
        motionToggleButton.setSelected(reduceMotion);
        motionToggleButton.setText(reduceMotion ? "Reduce motion: ON" : "Reduce motion: OFF");
    }

    @Override
    public void onMotionChanged(boolean reduceMotion) {
        applyMotionState(reduceMotion);
    }

    @Override
    public void onSoundChanged(boolean soundOn) {
        applySoundState(soundOn);
    }

    @Override
    public void onVoiceStateChanged(boolean micOn, boolean deafened) {
        applyVoiceState(micOn, deafened);
    }

    @Override
    public void onSpeakingChanged(String nickname, boolean speaking) {
        if (speaking) {
            speakingUsers.add(nickname.toLowerCase());
        } else {
            speakingUsers.remove(nickname.toLowerCase());
        }
        memberList.repaint();
    }


    private static final Border NORMAL_ROW = new EmptyBorder(6, 8, 6, 8);
    private static final Border FOCUSED_ROW = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(UiTheme.PRIMARY, 2, true), new EmptyBorder(4, 6, 4, 6));

    // one row: avatar with the initial (in the color they'd get if they play), name and tags
    private class MemberCellRenderer extends JPanel implements ListCellRenderer<String> {

        private final AvatarIcon avatar = new AvatarIcon();
        private final JLabel nameLabel = new JLabel();
        private final JLabel tagsLabel = new JLabel();

        MemberCellRenderer() {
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

            boolean isHost = nick.equalsIgnoreCase(hostName);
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
    }

    // avatar with the first letter, in the color and shape they'd play as (grey circle for 5th+);
    // a green ring while speaking
    private static class AvatarIcon implements Icon {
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
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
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
            g2.drawString(initial, x + (SIZE - fm.stringWidth(initial)) / 2f, y + (SIZE + fm.getAscent() - fm.getDescent()) / 2f);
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
