package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Screen 6: Active Ludo Game Screen.
 * Hosts the Graphics2D game board, turn indicator, dice panel, player scores,
 * plus docked room chat and UDP voice controls.
 */
public class GamePanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;

    // Sub-panels
    private final GameBoardPanel gameBoardPanel;
    private final TurnIndicatorPanel turnIndicatorPanel;
    private final DicePanel dicePanel;
    private final PlayerListPanel playerListPanel;

    // Voice & Chat Controls
    private final JToggleButton micToggleButton;
    private final JToggleButton deafenToggleButton;
    private final JLabel voiceStatusLabel;
    private final JTextArea chatArea;
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    // Top Header
    private final JLabel roomCodeLabel;
    private final JButton leaveButton;

    // Game state tracking
    private final Map<String, PlayerColor> playerColors = new LinkedHashMap<>();
    private final Map<String, Integer> pawnSteps = new ConcurrentHashMap<>();

    public GamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        // ==========================================
        // 1. TOP HEADER BAR
        // ==========================================
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(UiTheme.BG_CARD);
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1, true),
                new EmptyBorder(8, 16, 8, 16)
        ));

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftHeader.setOpaque(false);

        JLabel titleLabel = new JLabel("Ludo Match");
        titleLabel.setFont(UiTheme.FONT_HEADER);
        titleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        leftHeader.add(titleLabel);

        roomCodeLabel = new JLabel("Room: ------");
        roomCodeLabel.setFont(UiTheme.FONT_BODY_BOLD);
        roomCodeLabel.setForeground(UiTheme.PRIMARY);
        leftHeader.add(roomCodeLabel);

        headerPanel.add(leftHeader, BorderLayout.WEST);

        leaveButton = new JButton("🚪 Leave Game");
        leaveButton.setFont(UiTheme.FONT_BODY_BOLD);
        leaveButton.setBackground(Color.WHITE);
        leaveButton.setForeground(UiTheme.DANGER);
        leaveButton.setBorder(BorderFactory.createLineBorder(UiTheme.DANGER, 1, true));
        leaveButton.setFocusPainted(false);
        leaveButton.setPreferredSize(new Dimension(130, 32));
        leaveButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        leaveButton.addActionListener(e -> leaveGame());
        headerPanel.add(leaveButton, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        // ==========================================
        // 2. MAIN CENTER + RIGHT SIDEBAR SPLIT
        // ==========================================
        JPanel mainContent = new JPanel(new BorderLayout(10, 0));
        mainContent.setOpaque(false);

        // Center: Game Board
        gameBoardPanel = new GameBoardPanel();
        gameBoardPanel.setOnPawnClickListener(this::handlePawnClicked);
        mainContent.add(gameBoardPanel, BorderLayout.CENTER);

        // Right Sidebar: Controls, Players, Voice, Chat
        JPanel sidebar = new JPanel(new BorderLayout(0, 8));
        sidebar.setOpaque(false);
        sidebar.setPreferredSize(new Dimension(320, 600));

        // Top Sidebar: Turn Indicator + Dice Panel
        JPanel topSidebar = new JPanel(new BorderLayout(0, 8));
        topSidebar.setOpaque(false);

        turnIndicatorPanel = new TurnIndicatorPanel();
        topSidebar.add(turnIndicatorPanel, BorderLayout.NORTH);

        dicePanel = new DicePanel(mainFrame);
        topSidebar.add(dicePanel, BorderLayout.SOUTH);

        sidebar.add(topSidebar, BorderLayout.NORTH);

        // Middle Sidebar: Player List & Score
        playerListPanel = new PlayerListPanel(mainFrame);
        sidebar.add(playerListPanel, BorderLayout.CENTER);

        // Bottom Sidebar: Voice Controls & Chat
        JPanel bottomSidebar = new JPanel(new BorderLayout(0, 6));
        bottomSidebar.setOpaque(false);
        bottomSidebar.setPreferredSize(new Dimension(320, 260));

        // Voice Bar
        JPanel voiceBar = new JPanel(new BorderLayout(6, 4));
        voiceBar.setBackground(UiTheme.BG_CARD);
        voiceBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1, true),
                new EmptyBorder(6, 8, 6, 8)
        ));

        JPanel voiceButtons = new JPanel(new GridLayout(1, 2, 6, 0));
        voiceButtons.setOpaque(false);

        micToggleButton = new JToggleButton("🎙️ Mic: OFF");
        micToggleButton.setFont(UiTheme.FONT_SMALL);
        micToggleButton.setBackground(Color.WHITE);
        micToggleButton.setForeground(UiTheme.TEXT_MUTED);
        micToggleButton.setFocusPainted(false);
        micToggleButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        micToggleButton.addActionListener(e -> toggleMic());
        voiceButtons.add(micToggleButton);

        deafenToggleButton = new JToggleButton("🔊 Deafen: OFF");
        deafenToggleButton.setFont(UiTheme.FONT_SMALL);
        deafenToggleButton.setBackground(Color.WHITE);
        deafenToggleButton.setForeground(UiTheme.TEXT_MUTED);
        deafenToggleButton.setFocusPainted(false);
        deafenToggleButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        deafenToggleButton.addActionListener(e -> toggleDeafen());
        voiceButtons.add(deafenToggleButton);

        voiceBar.add(voiceButtons, BorderLayout.NORTH);

        voiceStatusLabel = new JLabel("Voice Ready", SwingConstants.CENTER);
        voiceStatusLabel.setFont(UiTheme.FONT_SMALL);
        voiceStatusLabel.setForeground(UiTheme.SUCCESS);
        voiceBar.add(voiceStatusLabel, BorderLayout.SOUTH);

        bottomSidebar.add(voiceBar, BorderLayout.NORTH);

        // Chat Box
        JPanel chatBox = new JPanel(new BorderLayout(0, 4));
        chatBox.setBackground(UiTheme.BG_CARD);
        chatBox.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1, true),
                new EmptyBorder(6, 8, 6, 8)
        ));

        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setFont(UiTheme.FONT_SMALL);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);

        JScrollPane chatScroll = new JScrollPane(chatArea);
        chatScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        chatBox.add(chatScroll, BorderLayout.CENTER);

        // Chat Input Row
        JPanel inputRow = new JPanel(new BorderLayout(4, 0));
        inputRow.setOpaque(false);

        chatInputField = new JTextField();
        chatInputField.setFont(UiTheme.FONT_SMALL);
        chatInputField.setPreferredSize(new Dimension(160, 28));
        chatInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendChatMessage();
                }
            }
        });
        inputRow.add(chatInputField, BorderLayout.CENTER);

        sendChatButton = new JButton("Send");
        sendChatButton.setFont(UiTheme.FONT_SMALL);
        sendChatButton.setBackground(UiTheme.PRIMARY);
        sendChatButton.setForeground(Color.WHITE);
        sendChatButton.setFocusPainted(false);
        sendChatButton.setPreferredSize(new Dimension(65, 28));
        sendChatButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        sendChatButton.addActionListener(e -> sendChatMessage());
        inputRow.add(sendChatButton, BorderLayout.EAST);

        chatBox.add(inputRow, BorderLayout.SOUTH);
        bottomSidebar.add(chatBox, BorderLayout.CENTER);

        sidebar.add(bottomSidebar, BorderLayout.SOUTH);

        mainContent.add(sidebar, BorderLayout.EAST);
        add(mainContent, BorderLayout.CENTER);
    }

    public void onMatchStarted(Map<String, PlayerColor> assignments) {
        playerColors.clear();
        playerColors.putAll(assignments);
        pawnSteps.clear();

        for (PlayerColor c : playerColors.values()) {
            for (int i = 0; i < 4; i++) {
                pawnSteps.put(c.name() + "-" + i, 0);
            }
        }

        roomCodeLabel.setText("Room: " + (mainFrame.getCurrentRoomCode() != null ? mainFrame.getCurrentRoomCode() : "------"));
        chatArea.setText("");
        appendSystemChat("Match has started! Good luck!");

        gameBoardPanel.setupGame(assignments);
        playerListPanel.setupPlayers(assignments);
    }

    private void handlePawnClicked(String pawnId) {
        mainFrame.send(Protocol.CMD_MOVE_PAWN + Protocol.SEPARATOR + pawnId);
    }

    private void leaveGame() {
        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to leave the active match?",
                "Leave Match",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm == JOptionPane.YES_OPTION) {
            turnIndicatorPanel.stopTimer();
            mainFrame.send(Protocol.CMD_LEAVE);
            mainFrame.showCard(MainFrame.CARD_LOBBY);
        }
    }

    private void toggleMic() {
        if (mainFrame.getVoiceClient() == null) {
            return;
        }
        boolean active = micToggleButton.isSelected();
        mainFrame.getVoiceClient().setTransmitting(active);
        if (active) {
            micToggleButton.setText("🎙️ Mic: ON");
            micToggleButton.setBackground(UiTheme.PRIMARY);
            micToggleButton.setForeground(Color.WHITE);
        } else {
            micToggleButton.setText("🎙️ Mic: OFF");
            micToggleButton.setBackground(Color.WHITE);
            micToggleButton.setForeground(UiTheme.TEXT_MUTED);
        }
    }

    private void toggleDeafen() {
        if (mainFrame.getVoiceClient() == null) {
            return;
        }
        boolean deafened = deafenToggleButton.isSelected();
        mainFrame.getVoiceClient().toggleDeafen();
        if (deafened) {
            deafenToggleButton.setText("🔇 Deafen: ON");
            deafenToggleButton.setBackground(UiTheme.DANGER);
            deafenToggleButton.setForeground(Color.WHITE);
        } else {
            deafenToggleButton.setText("🔊 Deafen: OFF");
            deafenToggleButton.setBackground(Color.WHITE);
            deafenToggleButton.setForeground(UiTheme.TEXT_MUTED);
        }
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

    private void appendSystemChat(String text) {
        chatArea.append("[System] " + text + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    // ==========================================
    // UiEventListener Callbacks
    // ==========================================

    @Override
    public void onGameStarted(Map<String, PlayerColor> colors) {
        onMatchStarted(colors);
    }

    @Override
    public void onTurnChanged(String currentTurnNick, long deadlineEpochMillis) {
        PlayerColor c = playerColors.get(currentTurnNick);
        boolean isMe = currentTurnNick.equalsIgnoreCase(mainFrame.getCurrentNickname());

        turnIndicatorPanel.setTurn(currentTurnNick, c, isMe, deadlineEpochMillis);
        dicePanel.onTurnChanged(currentTurnNick, isMe);
        playerListPanel.setTurn(currentTurnNick);
        gameBoardPanel.clearValidMoves();
    }

    @Override
    public void onDiceResult(String rollerNick, int value) {
        dicePanel.onDiceResult(rollerNick, value);
    }

    @Override
    public void onValidMoves(List<String> validPawnIds) {
        gameBoardPanel.setValidMoves(validPawnIds);
    }

    @Override
    public void onPawnMoved(String pawnId, int newSteps) {
        pawnSteps.put(pawnId, newSteps);
        gameBoardPanel.updatePawnPosition(pawnId, newSteps);

        // Recalculate finished pawns per player
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            PlayerColor color = entry.getValue();
            int finished = 0;
            for (int i = 0; i < 4; i++) {
                Integer s = pawnSteps.get(color.name() + "-" + i);
                if (s != null && s >= BoardGeometry.STEPS_TO_FINISH) {
                    finished++;
                }
            }
            playerListPanel.updateFinishedCount(color, finished);
        }
    }

    @Override
    public void onPawnCaptured(String capturedPawnId, String byPawnId) {
        pawnSteps.put(capturedPawnId, 0);
        gameBoardPanel.capturePawn(capturedPawnId);
        appendSystemChat("Pawn " + capturedPawnId + " was captured by " + byPawnId + "!");
    }

    @Override
    public void onGameOver(String winnerNickname) {
        turnIndicatorPanel.stopTimer();
        boolean isMe = winnerNickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
        GameOverDialog dialog = new GameOverDialog(
                (Frame) SwingUtilities.getWindowAncestor(this),
                winnerNickname,
                isMe,
                () -> {
                    mainFrame.send(Protocol.CMD_LEAVE);
                    mainFrame.showCard(MainFrame.CARD_LOBBY);
                }
        );
        dialog.setVisible(true);
    }

    @Override
    public void onChatMessage(String sender, String timestamp, String text) {
        chatArea.append("[" + timestamp + "] " + sender + ": " + text + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    @Override
    public void onSpeakingChanged(String nickname, boolean speaking) {
        playerListPanel.setSpeaking(nickname, speaking);
    }
}
