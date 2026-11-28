package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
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
 * In-game screen: board, dice, turn timer and players, plus chat and voice.
 */
public class GamePanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;

    private final GameBoardPanel gameBoardPanel;
    private final TurnIndicatorPanel turnIndicatorPanel;
    private final DicePanel dicePanel;
    private final PlayerListPanel playerListPanel;

    private final JToggleButton micToggleButton;
    private final JToggleButton deafenToggleButton;
    private final JLabel voiceStatusLabel;
    private final JTextArea chatArea;
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    private final JLabel roomCodeLabel;
    private final JButton leaveButton;

    private final Map<String, PlayerColor> playerColors = new LinkedHashMap<>();
    private final Map<String, Integer> pawnSteps = new ConcurrentHashMap<>();
    private boolean myTurn = false;
    private GameOverDialog gameOverDialog;
    private boolean matchActive = false;
    private List<String> lastValidMoves = new ArrayList<>();
    private boolean movePending = false; // MOVE_PAWN sent, no PAWN_MOVED yet

    public GamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(10, 12, 10, 12));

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

        JPanel mainContent = new JPanel(new BorderLayout(10, 0));
        mainContent.setOpaque(false);

        gameBoardPanel = new GameBoardPanel();
        gameBoardPanel.setOnPawnClickListener(this::handlePawnClicked);
        mainContent.add(gameBoardPanel, BorderLayout.CENTER);

        // sidebar: turn, dice, players, voice, chat
        JPanel sidebar = new JPanel(new BorderLayout(0, 8));
        sidebar.setOpaque(false);
        sidebar.setPreferredSize(new Dimension(320, 600));

        JPanel topSidebar = new JPanel(new BorderLayout(0, 8));
        topSidebar.setOpaque(false);

        turnIndicatorPanel = new TurnIndicatorPanel();
        topSidebar.add(turnIndicatorPanel, BorderLayout.NORTH);

        dicePanel = new DicePanel(mainFrame);
        topSidebar.add(dicePanel, BorderLayout.SOUTH);

        sidebar.add(topSidebar, BorderLayout.NORTH);

        playerListPanel = new PlayerListPanel(mainFrame);
        sidebar.add(playerListPanel, BorderLayout.CENTER);

        JPanel bottomSidebar = new JPanel(new BorderLayout(0, 6));
        bottomSidebar.setOpaque(false);
        bottomSidebar.setPreferredSize(new Dimension(320, 260));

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

        voiceStatusLabel = new JLabel("Voice off", SwingConstants.CENTER);
        voiceStatusLabel.setFont(UiTheme.FONT_SMALL);
        voiceStatusLabel.setForeground(UiTheme.SUCCESS);
        voiceBar.add(voiceStatusLabel, BorderLayout.SOUTH);

        bottomSidebar.add(voiceBar, BorderLayout.NORTH);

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
        // a rematch can start while someone still has the last game's dialog open
        if (gameOverDialog != null) {
            gameOverDialog.dismiss();
            gameOverDialog = null;
        }
        playerColors.clear();
        playerColors.putAll(assignments);
        pawnSteps.clear();

        for (PlayerColor c : playerColors.values()) {
            for (int i = 0; i < 4; i++) {
                pawnSteps.put(c.name() + "-" + i, 0);
            }
        }

        matchActive = true;
        roomCodeLabel.setText("Room: " + (mainFrame.getCurrentRoomCode() != null ? mainFrame.getCurrentRoomCode() : "------"));
        chatArea.setText("");
        appendSystemChat("Match has started! Good luck!");

        gameBoardPanel.setupGame(assignments);
        playerListPanel.setupPlayers(assignments);
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
    }

    private void handlePawnClicked(String pawnId) {
        movePending = true;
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
        mainFrame.setMicOn(micToggleButton.isSelected());
    }

    private void toggleDeafen() {
        mainFrame.setDeafened(deafenToggleButton.isSelected());
    }

    private void applyVoiceState(boolean micOn, boolean deafened) {
        micToggleButton.setSelected(micOn);
        if (micOn) {
            micToggleButton.setText("🎙️ Mic: ON");
            micToggleButton.setBackground(UiTheme.PRIMARY);
            micToggleButton.setForeground(Color.WHITE);
        } else {
            micToggleButton.setText("🎙️ Mic: OFF");
            micToggleButton.setBackground(Color.WHITE);
            micToggleButton.setForeground(UiTheme.TEXT_MUTED);
        }

        deafenToggleButton.setSelected(deafened);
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


    @Override
    public void onGameStarted(Map<String, PlayerColor> colors) {
        onMatchStarted(colors);
    }

    @Override
    public void onTurnChanged(String currentTurnNick, long localDeadlineMillis) {
        PlayerColor c = playerColors.get(currentTurnNick);
        boolean isMe = currentTurnNick.equalsIgnoreCase(mainFrame.getCurrentNickname());
        myTurn = isMe;
        movePending = false;
        lastValidMoves = new ArrayList<>();

        turnIndicatorPanel.setTurn(currentTurnNick, c, isMe, localDeadlineMillis);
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
        lastValidMoves = new ArrayList<>(validPawnIds);
        // VALID_MOVES goes to everyone, but only the current player may click
        gameBoardPanel.setValidMoves(validPawnIds, myTurn);
    }

    @Override
    public void onPawnMoved(String pawnId, int newSteps) {
        movePending = false;
        pawnSteps.put(pawnId, newSteps);
        gameBoardPanel.updatePawnPosition(pawnId, newSteps);

        // recount finished pawns for the score column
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
    }

    @Override
    public void onGameOver(String winnerNickname) {
        matchActive = false;
        turnIndicatorPanel.stopTimer();
        dicePanel.onGameOver();
        gameBoardPanel.clearValidMoves();
        myTurn = false;

        boolean isMe = winnerNickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
        GameOverDialog dialog = new GameOverDialog(
                (Frame) SwingUtilities.getWindowAncestor(this),
                winnerNickname,
                isMe,
                () -> {
                    gameOverDialog = null;
                    mainFrame.returnToRoom();
                },
                () -> {
                    gameOverDialog = null;
                    mainFrame.send(Protocol.CMD_LEAVE);
                    mainFrame.showCard(MainFrame.CARD_LOBBY);
                }
        );
        gameOverDialog = dialog;
        // the dialog is modal; open it after this event so the other listeners still get GAME_OVER first
        SwingUtilities.invokeLater(() -> {
            if (gameOverDialog == dialog) {
                dialog.setVisible(true);
            }
        });
    }

    @Override
    public void onChatMessage(String sender, String timestamp, String text) {
        chatArea.append("[" + timestamp + "] " + sender + ": " + text + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    private void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatusLabel.setText(status.getLabel());
        voiceStatusLabel.setForeground(UiTheme.colorOf(status));
        micToggleButton.setEnabled(status.canTalk());
        micToggleButton.setToolTipText(status.canTalk() ? null : status.getLabel());
    }

    @Override
    public void onVoiceStatusChanged(VoiceClient.Status status) {
        applyVoiceStatus(status);
    }

    @Override
    public void onVoiceStateChanged(boolean micOn, boolean deafened) {
        applyVoiceState(micOn, deafened);
    }

    @Override
    public void onError(String errorMessage) {
        if (!MainFrame.CARD_GAME.equals(mainFrame.getCurrentCard())) {
            return;
        }
        chatArea.append("[Error] " + errorMessage + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());

        dicePanel.onRequestFailed();
        if (movePending && myTurn) {
            // the move was rejected, so put the highlights back
            movePending = false;
            gameBoardPanel.setValidMoves(lastValidMoves, true);
        }
    }

    @Override
    public void onMemberLeft(String nickname) {
        if (!matchActive) {
            return;
        }
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(nickname)) {
                playerListPanel.markLeft(entry.getKey());
                gameBoardPanel.removePawnsOf(entry.getValue());
            }
        }
    }

    // timeouts, extra turns, three 6s, captures, joins and leaves
    @Override
    public void onSystemMessage(String message) {
        appendSystemChat(message);
    }

    @Override
    public void onSpeakingChanged(String nickname, boolean speaking) {
        playerListPanel.setSpeaking(nickname, speaking);
    }
}
