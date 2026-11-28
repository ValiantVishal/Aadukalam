package com.ludorooms.client.ui;

import com.ludorooms.client.SoundEffects;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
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
    private final JLabel spectatorBadge;
    private final JButton leaveButton;
    private final JToggleButton soundToggleButton;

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

        spectatorBadge = new JLabel("SPECTATING", new EyeIcon(UiTheme.GOLD), SwingConstants.LEFT);
        spectatorBadge.setFont(UiTheme.FONT_SMALL.deriveFont(Font.BOLD));
        spectatorBadge.setForeground(UiTheme.GOLD);
        spectatorBadge.setIconTextGap(6);
        spectatorBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.GOLD, 1, true),
                new EmptyBorder(2, 8, 2, 8)
        ));
        spectatorBadge.setToolTipText("You're not playing in this match. You'll be able to play in the next one.");
        spectatorBadge.setVisible(false);
        leftHeader.add(spectatorBadge);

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

        JLabel shortcutsLabel = new JLabel("Hold Space: talk    R: roll    1-4: move pawn    Esc: leave chat box", SwingConstants.CENTER);
        shortcutsLabel.setFont(UiTheme.FONT_SMALL);
        shortcutsLabel.setForeground(UiTheme.TEXT_MUTED);
        add(shortcutsLabel, BorderLayout.SOUTH);

        installShortcuts();
    }

    private void installShortcuts() {
        InputMap inputMap = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actionMap = getActionMap();

        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, 0), "roll");
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "rollAlways");
        actionMap.put("roll", shortcut(() -> {
            if (!isTyping()) {
                dicePanel.requestRoll();
            }
        }));
        actionMap.put("rollAlways", shortcut(dicePanel::requestRoll));

        for (int i = 0; i < 4; i++) {
            int pawnIndex = i;
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_1 + i, 0), "pawn" + i);
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD1 + i, 0), "pawn" + i);
            actionMap.put("pawn" + i, shortcut(() -> {
                if (!isTyping()) {
                    movePawnByNumber(pawnIndex);
                }
            }));
        }

        // Esc out of the chat box so Space and the letter shortcuts work again
        chatInputField.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "leaveChat");
        chatInputField.getActionMap().put("leaveChat", shortcut(gameBoardPanel::requestFocusInWindow));
        gameBoardPanel.setFocusable(true);
    }

    private static Action shortcut(Runnable runnable) {
        return new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                runnable.run();
            }
        };
    }

    private boolean isTyping() {
        return KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof JTextComponent;
    }

    // pawn number as drawn on the board (1-4) -> our pawn id, if it's a legal move right now
    private void movePawnByNumber(int pawnIndex) {
        if (!myTurn || movePending) {
            return;
        }
        PlayerColor myColor = null;
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(mainFrame.getCurrentNickname())) {
                myColor = entry.getValue();
            }
        }
        if (myColor == null) {
            return;
        }
        String pawnId = myColor.name() + "-" + pawnIndex;
        if (lastValidMoves.contains(pawnId)) {
            gameBoardPanel.clearValidMoves();
            handlePawnClicked(pawnId);
        }
    }

    public void onMatchStarted(Map<String, PlayerColor> assignments) {
        setupMatch(assignments);
        appendSystemChat(isSpectating()
                ? "Match has started. Only the first 4 members play, so you're watching this one."
                : "Match has started! Good luck!");
    }

    private void setupMatch(Map<String, PlayerColor> assignments) {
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

        gameBoardPanel.setupGame(assignments);
        playerListPanel.setupPlayers(assignments);

        boolean spectating = isSpectating();
        spectatorBadge.setVisible(spectating);
        dicePanel.setSpectating(spectating);
        leaveButton.setText(spectating ? "Leave Room" : "🚪 Leave Game");

        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
    }

    public boolean isMatchActive() {
        return matchActive;
    }

    // members without a color (joined late, or 5th+ in the room) just watch
    private boolean isSpectating() {
        String me = mainFrame.getCurrentNickname();
        return playerColors.keySet().stream().noneMatch(n -> n.equalsIgnoreCase(me));
    }

    private void recountFinished() {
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
    public void onGameState(Map<String, PlayerColor> colors, Map<String, Integer> steps,
                            String currentTurnNick, long localDeadlineMillis, int lastRoll) {
        setupMatch(colors);
        for (Map.Entry<String, Integer> entry : steps.entrySet()) {
            pawnSteps.put(entry.getKey(), entry.getValue());
            gameBoardPanel.placePawn(entry.getKey(), entry.getValue());
        }
        recountFinished();
        onTurnChanged(currentTurnNick, localDeadlineMillis);
        if (lastRoll > 0) {
            dicePanel.onDiceResult(currentTurnNick, lastRoll);
        }
        appendSystemChat("You joined during a match, so you're watching. You can play in the next one.");
    }

    @Override
    public void onTurnChanged(String currentTurnNick, long localDeadlineMillis) {
        PlayerColor c = playerColors.get(currentTurnNick);
        boolean isMe = currentTurnNick.equalsIgnoreCase(mainFrame.getCurrentNickname());
        myTurn = isMe;
        movePending = false;
        lastValidMoves = new ArrayList<>();

        if (isMe && matchActive) {
            SoundEffects.play(SoundEffects.Sound.YOUR_TURN);
            mainFrame.requestAttention("Your turn");
        }
        gameBoardPanel.setTurnColor(c);
        turnIndicatorPanel.setTurn(currentTurnNick, c, isMe, localDeadlineMillis);
        dicePanel.onTurnChanged(currentTurnNick, isMe);
        playerListPanel.setTurn(currentTurnNick);
        gameBoardPanel.clearValidMoves();
    }

    @Override
    public void onDiceResult(String rollerNick, int value) {
        SoundEffects.play(SoundEffects.Sound.DICE);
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
        if (newSteps >= BoardGeometry.STEPS_TO_FINISH) {
            SoundEffects.play(SoundEffects.Sound.PAWN_HOME);
        }
        pawnSteps.put(pawnId, newSteps);
        gameBoardPanel.updatePawnPosition(pawnId, newSteps);

        recountFinished();
    }

    @Override
    public void onPawnCaptured(String capturedPawnId, String byPawnId) {
        SoundEffects.play(SoundEffects.Sound.CAPTURE);
        pawnSteps.put(capturedPawnId, 0);
        gameBoardPanel.capturePawn(capturedPawnId);
    }

    @Override
    public void onGameOver(String winnerNickname) {
        matchActive = false;
        turnIndicatorPanel.stopTimer();
        gameBoardPanel.setTurnColor(null);
        dicePanel.onGameOver();
        gameBoardPanel.clearValidMoves();
        myTurn = false;

        boolean isMe = winnerNickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
        if (isMe) {
            SoundEffects.play(SoundEffects.Sound.WIN);
        }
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

    // outline of an eye with a filled pupil
    private static class EyeIcon implements Icon {
        private final Color color;

        EyeIcon(Color color) {
            this.color = color;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(new Ellipse2D.Float(x + 0.5f, y + 2.5f, 13, 7));
            g2.fill(new Ellipse2D.Float(x + 4.5f, y + 3.5f, 5, 5));
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 14;
        }

        @Override
        public int getIconHeight() {
            return 12;
        }
    }
}
