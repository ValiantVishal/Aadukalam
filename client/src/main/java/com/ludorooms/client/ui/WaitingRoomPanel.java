package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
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

    private final JTextArea chatArea;
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    private String roomCode = "";
    private String hostName = "";
    private int capacity = 4;
    private boolean startPending = false; // START_GAME sent, waiting for GAME_STARTED or ERR
    private final Set<String> speakingUsers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public WaitingRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(12, 14, 12, 14));

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(UiTheme.BG_CARD);
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1, true),
                new EmptyBorder(10, 16, 10, 16)
        ));

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftHeader.setOpaque(false);

        JLabel labelPrefix = new JLabel("Room Code:");
        labelPrefix.setFont(UiTheme.FONT_BODY_BOLD);
        labelPrefix.setForeground(UiTheme.TEXT_MUTED);
        leftHeader.add(labelPrefix);

        codeLabel = new JLabel("------");
        codeLabel.setFont(UiTheme.FONT_CODE);
        codeLabel.setForeground(UiTheme.PRIMARY);
        leftHeader.add(codeLabel);

        copyCodeButton = new JButton("Copy Code");
        copyCodeButton.setFont(UiTheme.FONT_BODY);
        copyCodeButton.setFocusPainted(false);
        copyCodeButton.setBackground(Color.WHITE);
        copyCodeButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        copyCodeButton.addActionListener(e -> copyRoomCode());
        leftHeader.add(copyCodeButton);

        headerPanel.add(leftHeader, BorderLayout.WEST);

        leaveButton = new JButton("Leave Room");
        leaveButton.setFont(UiTheme.FONT_BODY_BOLD);
        leaveButton.setBackground(Color.WHITE);
        leaveButton.setForeground(UiTheme.DANGER);
        leaveButton.setBorder(BorderFactory.createLineBorder(UiTheme.DANGER, 1, true));
        leaveButton.setFocusPainted(false);
        leaveButton.setPreferredSize(new Dimension(130, 34));
        leaveButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        leaveButton.addActionListener(e -> leaveRoom());
        soundToggleButton = new JToggleButton();
        soundToggleButton.setFont(UiTheme.FONT_BODY);
        soundToggleButton.setFocusPainted(false);
        soundToggleButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        soundToggleButton.setToolTipText("Game sounds (dice, turns, captures)");
        soundToggleButton.addActionListener(e -> mainFrame.setSoundOn(soundToggleButton.isSelected()));
        applySoundState(mainFrame.isSoundOn());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundToggleButton);
        rightHeader.add(leaveButton);
        headerPanel.add(rightHeader, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel(new GridBagLayout());
        contentPanel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        // left: members, voice, start button
        gbc.gridx = 0;
        gbc.weightx = 0.38;
        JPanel leftColumn = new JPanel(new BorderLayout(0, 10));
        leftColumn.setOpaque(false);

        JPanel membersCard = new JPanel(new BorderLayout(0, 8));
        membersCard.setBackground(UiTheme.BG_CARD);
        membersCard.setBorder(UiTheme.createCardBorder());

        membersHeaderLabel = new JLabel("Room Members (0/4)");
        membersHeaderLabel.setFont(UiTheme.FONT_HEADER);
        membersHeaderLabel.setForeground(UiTheme.TEXT_PRIMARY);
        membersCard.add(membersHeaderLabel, BorderLayout.NORTH);

        memberList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        memberList.setCellRenderer(new MemberCellRenderer());
        memberList.addListSelectionListener(e -> updateMemberActionButtons());

        JScrollPane memberScrollPane = new JScrollPane(memberList);
        memberScrollPane.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        membersCard.add(memberScrollPane, BorderLayout.CENTER);

        JPanel memberActionsRow = new JPanel(new GridLayout(1, 2, 8, 0));
        memberActionsRow.setOpaque(false);

        muteMemberButton = new JButton("Mute Selected");
        muteMemberButton.setFont(UiTheme.FONT_SMALL);
        muteMemberButton.setFocusPainted(false);
        muteMemberButton.setEnabled(false);
        muteMemberButton.addActionListener(e -> toggleMuteSelectedMember());
        memberActionsRow.add(muteMemberButton);

        kickButton = new JButton("Kick Member");
        kickButton.setFont(UiTheme.FONT_SMALL);
        kickButton.setForeground(UiTheme.DANGER);
        kickButton.setFocusPainted(false);
        kickButton.setEnabled(false);
        kickButton.addActionListener(e -> kickSelectedMember());
        memberActionsRow.add(kickButton);

        membersCard.add(memberActionsRow, BorderLayout.SOUTH);
        leftColumn.add(membersCard, BorderLayout.CENTER);

        JPanel leftBottomPanel = new JPanel(new BorderLayout(0, 8));
        leftBottomPanel.setOpaque(false);

        JPanel voiceCard = new JPanel(new GridLayout(2, 1, 6, 6));
        voiceCard.setBackground(UiTheme.BG_CARD);
        voiceCard.setBorder(UiTheme.createCardBorder());

        JPanel voiceButtonsRow = new JPanel(new GridLayout(1, 2, 8, 0));
        voiceButtonsRow.setOpaque(false);

        micToggleButton = new JToggleButton("Mic: OFF");
        micToggleButton.setFont(UiTheme.FONT_BODY_BOLD);
        micToggleButton.setBackground(Color.WHITE);
        micToggleButton.setForeground(UiTheme.TEXT_MUTED);
        micToggleButton.setFocusPainted(false);
        micToggleButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        micToggleButton.addActionListener(e -> toggleMic());
        voiceButtonsRow.add(micToggleButton);

        deafenToggleButton = new JToggleButton("Deafen: OFF");
        deafenToggleButton.setFont(UiTheme.FONT_BODY_BOLD);
        deafenToggleButton.setBackground(Color.WHITE);
        deafenToggleButton.setForeground(UiTheme.TEXT_MUTED);
        deafenToggleButton.setFocusPainted(false);
        deafenToggleButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        deafenToggleButton.addActionListener(e -> toggleDeafen());
        voiceButtonsRow.add(deafenToggleButton);

        voiceCard.add(voiceButtonsRow);

        voiceStatusLabel = new JLabel("Voice off", SwingConstants.CENTER);
        voiceStatusLabel.setFont(UiTheme.FONT_SMALL);
        voiceStatusLabel.setForeground(UiTheme.SUCCESS);
        voiceCard.add(voiceStatusLabel);

        leftBottomPanel.add(voiceCard, BorderLayout.NORTH);

        startGameButton = new JButton("Start Game");
        startGameButton.setFont(UiTheme.FONT_HEADER);
        startGameButton.setBackground(UiTheme.PRIMARY);
        startGameButton.setForeground(Color.WHITE);
        startGameButton.setFocusPainted(false);
        startGameButton.setPreferredSize(new Dimension(300, 46));
        startGameButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        startGameButton.setEnabled(false);
        startGameButton.setToolTipText("Waiting for at least 2 members to start the game.");
        startGameButton.addActionListener(e -> handleStartGame());

        leftBottomPanel.add(startGameButton, BorderLayout.SOUTH);

        startNoteLabel = new JLabel(" ", SwingConstants.CENTER);
        startNoteLabel.setFont(UiTheme.FONT_SMALL);
        startNoteLabel.setForeground(UiTheme.TEXT_MUTED);
        leftBottomPanel.add(startNoteLabel, BorderLayout.CENTER);

        leftColumn.add(leftBottomPanel, BorderLayout.SOUTH);
        contentPanel.add(leftColumn, gbc);

        // right: chat
        gbc.gridx = 1;
        gbc.weightx = 0.62;
        gbc.insets = new Insets(0, 10, 0, 0);

        JPanel chatCard = new JPanel(new BorderLayout(0, 8));
        chatCard.setBackground(UiTheme.BG_CARD);
        chatCard.setBorder(UiTheme.createCardBorder());

        JLabel chatHeader = new JLabel("Room Chat");
        chatHeader.setFont(UiTheme.FONT_HEADER);
        chatHeader.setForeground(UiTheme.TEXT_PRIMARY);
        chatCard.add(chatHeader, BorderLayout.NORTH);

        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setFont(UiTheme.FONT_BODY);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setMargin(new Insets(8, 8, 8, 8));

        JScrollPane chatScrollPane = new JScrollPane(chatArea);
        chatScrollPane.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        chatCard.add(chatScrollPane, BorderLayout.CENTER);

        JPanel chatInputRow = new JPanel(new BorderLayout(8, 0));
        chatInputRow.setOpaque(false);

        chatInputField = new JTextField();
        chatInputField.setFont(UiTheme.FONT_BODY);
        chatInputField.setPreferredSize(new Dimension(200, 38));
        chatInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendChatMessage();
                }
            }
        });
        chatInputRow.add(chatInputField, BorderLayout.CENTER);

        sendChatButton = new JButton("Send");
        sendChatButton.setFont(UiTheme.FONT_BODY_BOLD);
        sendChatButton.setBackground(UiTheme.PRIMARY);
        sendChatButton.setForeground(Color.WHITE);
        sendChatButton.setFocusPainted(false);
        sendChatButton.setPreferredSize(new Dimension(85, 38));
        sendChatButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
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
    }

    public void onEntered(String roomCode, String hostName, int capacity, List<String> members) {
        this.roomCode = roomCode;
        this.hostName = hostName;
        this.capacity = capacity;
        this.startPending = false;

        codeLabel.setText(roomCode != null ? roomCode : "------");
        memberListModel.clear();
        speakingUsers.clear();
        chatArea.setText("");

        for (String m : members) {
            memberListModel.addElement(m);
        }

        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        appendSystemMessage("Joined room " + roomCode + " (Host: " + hostName + ")");
        appendSystemMessage("Hold Space to talk, or click Mic to keep it on. Type below to chat.");
    }

    // back from a finished match: keep the chat and member list (we kept listening during the game)
    public void onReturned() {
        this.startPending = false;
        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        if (mainFrame.isCurrentUserHost()) {
            appendSystemMessage("Match finished. Press Start Game for a rematch.");
        } else {
            appendSystemMessage("Match finished. Waiting for the host to start a rematch.");
        }
    }

    private void updateRoomState() {
        int count = memberListModel.size();
        membersHeaderLabel.setText("Room Members (" + count + "/" + capacity + ")");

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

        updateMemberActionButtons();
        memberList.repaint();
    }

    private void updateMemberActionButtons() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute Selected");
            kickButton.setEnabled(false);
            return;
        }

        boolean isSelf = selected.equalsIgnoreCase(mainFrame.getCurrentNickname());
        boolean isHost = mainFrame.isCurrentUserHost();

        if (isSelf) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute (You)");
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
        micToggleButton.setSelected(micOn);
        if (micOn) {
            micToggleButton.setText("Mic: ON");
            micToggleButton.setBackground(UiTheme.SUCCESS);
            micToggleButton.setForeground(Color.WHITE);
        } else {
            micToggleButton.setText("Mic: OFF");
            micToggleButton.setBackground(Color.WHITE);
            micToggleButton.setForeground(UiTheme.TEXT_MUTED);
        }

        deafenToggleButton.setSelected(deafened);
        if (deafened) {
            deafenToggleButton.setText("Deafen: ON");
            deafenToggleButton.setBackground(UiTheme.DANGER);
            deafenToggleButton.setForeground(Color.WHITE);
        } else {
            deafenToggleButton.setText("Deafen: OFF");
            deafenToggleButton.setBackground(Color.WHITE);
            deafenToggleButton.setForeground(UiTheme.TEXT_MUTED);
        }
    }

    private void toggleMuteSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null || mainFrame.getVoiceClient() == null) {
            return;
        }
        boolean currentlyMuted = mainFrame.getVoiceClient().isUserMuted(selected);
        if (currentlyMuted) {
            mainFrame.getVoiceClient().unmuteUser(selected);
            appendSystemMessage("Unmuted " + selected + " locally.");
        } else {
            mainFrame.getVoiceClient().muteUser(selected);
            appendSystemMessage("Muted " + selected + " locally.");
        }
        updateMemberActionButtons();
        memberList.repaint();
    }

    private void kickSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to kick " + selected + " from the room?",
                "Confirm Kick",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm == JOptionPane.YES_OPTION) {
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
        chatArea.append("[" + timestamp + "] " + sender + ": " + text + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    public void appendSystemMessage(String message) {
        chatArea.append("[System] " + message + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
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

    @Override
    public void onSystemMessage(String message) {
        appendSystemMessage(message);
    }

    @Override
    public void onError(String errorMessage) {
        if (startPending) {
            startPending = false;
            updateRoomState();
        }
        if (MainFrame.CARD_WAITING.equals(mainFrame.getCurrentCard())) {
            chatArea.append("[Error] " + errorMessage + "\n");
            chatArea.setCaretPosition(chatArea.getDocument().getLength());
        }
    }

    private void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatusLabel.setText(status.getLabel());
        voiceStatusLabel.setForeground(UiTheme.colorOf(status));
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
        soundToggleButton.setForeground(soundOn ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_MUTED);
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


    private static final Icon SPEAKING_DOT = Icons.dot(UiTheme.SUCCESS, 10, true);
    private static final Icon IDLE_DOT = Icons.dot(UiTheme.BORDER_COLOR.darker(), 10, false);

    private class MemberCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            label.setBorder(new EmptyBorder(6, 10, 6, 10));

            String nick = (String) value;
            if (nick == null) {
                return label;
            }

            boolean isHost = nick.equalsIgnoreCase(hostName);
            boolean isSpeaking = speakingUsers.contains(nick.toLowerCase());
            boolean isMuted = mainFrame.getVoiceClient() != null && mainFrame.getVoiceClient().isUserMuted(nick);
            boolean isSelf = nick.equalsIgnoreCase(mainFrame.getCurrentNickname());

            // painted dot: filled green while speaking, grey outline otherwise
            label.setIcon(isSpeaking ? SPEAKING_DOT : IDLE_DOT);
            label.setIconTextGap(8);

            StringBuilder sb = new StringBuilder(nick);
            if (isSelf) {
                sb.append(" (You)");
            }
            if (isHost) {
                sb.append(" [Host]");
            }
            if (isMuted) {
                sb.append(" [Muted]");
            }

            label.setText(sb.toString());
            label.setFont(isHost || isSelf ? UiTheme.FONT_BODY_BOLD : UiTheme.FONT_BODY);

            if (isSpeaking && !isSelected) {
                label.setForeground(UiTheme.SUCCESS);
                label.setBackground(new Color(236, 253, 245));
            } else if (!isSelected) {
                label.setForeground(UiTheme.TEXT_PRIMARY);
                label.setBackground(Color.WHITE);
            }

            return label;
        }
    }
}
