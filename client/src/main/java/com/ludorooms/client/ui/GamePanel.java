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
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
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
    private final ChatView chatArea;
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    private final JLabel roomCodeLabel;
    private final JPanel spectatorBadge;
    private final JPanel voiceBar;
    private final JButton leaveButton;
    private final JToggleButton soundToggleButton;
    private final JToggleButton motionToggleButton;

    private final Map<String, PlayerColor> playerColors = new LinkedHashMap<>();
    private final Map<String, Integer> pawnSteps = new ConcurrentHashMap<>();
    private boolean myTurn = false;
    private GameOverDialog gameOverDialog;
    private boolean matchActive = false;
    private static final int CHAT_MIN_HEIGHT = 120; // about four lines plus the input row
    private List<String> lastValidMoves = new ArrayList<>();
    private boolean movePending = false; // MOVE_PAWN sent, no PAWN_MOVED yet
    private String lastRoller = "";
    private final Set<String> leftPlayers = new HashSet<>();
    private String lastTurnNick = "";
    private int lastRoll = 0;

    public GamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(UiTheme.GAP, UiTheme.GAP));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(12, 14, 8, 14));

        // slim header: room code, spectator badge, sound + leave
        JPanel headerPanel = UiTheme.card(new JPanel(new BorderLayout()), 8, 16);

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftHeader.setOpaque(false);
        leftHeader.add(UiTheme.label("ROOM", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED));
        roomCodeLabel = UiTheme.label("------", UiTheme.FONT_CODE.deriveFont(20f), UiTheme.PRIMARY);
        leftHeader.add(roomCodeLabel);

        // gold pill; the label sits inside a panel because a card border paints over a label's own text
        JLabel spectatorText = new JLabel("SPECTATING", Icons.eye(UiTheme.GOLD), SwingConstants.LEFT);
        spectatorText.setFont(UiTheme.FONT_SMALL_BOLD);
        spectatorText.setForeground(UiTheme.GOLD);
        spectatorText.setIconTextGap(6);
        spectatorBadge = new JPanel(new BorderLayout());
        spectatorBadge.setOpaque(false);
        spectatorBadge.setBackground(UiTheme.BG_CARD);
        spectatorBadge.setBorder(new CardBorder(12, new Insets(3, 10, 3, 10), UiTheme.GOLD));
        spectatorBadge.add(spectatorText, BorderLayout.CENTER);
        spectatorBadge.setToolTipText("You're not playing in this match. You'll be able to play in the next one.");
        spectatorBadge.setVisible(false);
        leftHeader.add(spectatorBadge);

        JPanel leftWrap = new JPanel(new GridBagLayout()); // vertically centred
        leftWrap.setOpaque(false);
        leftWrap.add(leftHeader);
        headerPanel.add(leftWrap, BorderLayout.WEST);

        soundToggleButton = ThemedButtonUI.toggle("Sound: ON", ThemedButtonUI.Variant.SECONDARY);
        soundToggleButton.setToolTipText("Game sounds (dice, turns, captures)");
        soundToggleButton.addActionListener(e -> mainFrame.setSoundOn(soundToggleButton.isSelected()));
        applySoundState(mainFrame.isSoundOn());

        motionToggleButton = ThemedButtonUI.toggle("Reduce motion: OFF", ThemedButtonUI.Variant.SECONDARY);
        motionToggleButton.setToolTipText("Turns off the dice tumble, yard pulse, pawn hops and message fades");
        motionToggleButton.addActionListener(e -> mainFrame.setReduceMotion(motionToggleButton.isSelected()));
        applyMotionState(mainFrame.isReduceMotion());

        leaveButton = ThemedButtonUI.danger("Leave Game");
        leaveButton.addActionListener(e -> leaveGame());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundToggleButton);
        rightHeader.add(motionToggleButton);
        rightHeader.add(leaveButton);
        headerPanel.add(rightHeader, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        JPanel mainContent = new JPanel(new BorderLayout(UiTheme.GAP, 0));
        mainContent.setOpaque(false);

        gameBoardPanel = new GameBoardPanel();
        gameBoardPanel.setOnPawnClickListener(this::handlePawnClicked);
        mainContent.add(gameBoardPanel, BorderLayout.CENTER);

        // sidebar, top to bottom: turn, dice, players, voice, chat (chat takes what's left)
        JPanel sidebar = new JPanel(new GridBagLayout());
        sidebar.setOpaque(false);
        sidebar.setPreferredSize(new Dimension(330, 600));
        GridBagConstraints sc = new GridBagConstraints();
        sc.gridx = 0;
        sc.gridy = 0;
        sc.weightx = 1;
        sc.fill = GridBagConstraints.BOTH;
        sc.insets = new Insets(0, 0, 10, 0);

        turnIndicatorPanel = new TurnIndicatorPanel();
        sidebar.add(turnIndicatorPanel, sc);

        sc.gridy++;
        dicePanel = new DicePanel(mainFrame);
        sidebar.add(dicePanel, sc);

        sc.gridy++;
        playerListPanel = new PlayerListPanel(mainFrame);
        sidebar.add(playerListPanel, sc);

        sc.gridy++;
        voiceBar = UiTheme.card(new JPanel(new BorderLayout(0, 8)), 10, 12);
        JPanel voiceButtons = new JPanel(new GridLayout(1, 2, 6, 0));
        voiceButtons.setOpaque(false);

        micToggleButton = ThemedButtonUI.toggle("Mic: OFF", ThemedButtonUI.Variant.SUCCESS);
        micToggleButton.addActionListener(e -> toggleMic());
        voiceButtons.add(micToggleButton);

        deafenToggleButton = ThemedButtonUI.toggle("Deafen: OFF", ThemedButtonUI.Variant.DANGER_SOLID);
        deafenToggleButton.addActionListener(e -> toggleDeafen());
        voiceButtons.add(deafenToggleButton);
        voiceBar.add(voiceButtons, BorderLayout.CENTER);

        voiceStatusLabel = UiTheme.label("Voice off", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        voiceStatusLabel.setIconTextGap(8);
        voiceBar.add(voiceStatusLabel, BorderLayout.SOUTH);
        voiceBar.setMinimumSize(new Dimension(200, 78));
        sidebar.add(voiceBar, sc);

        sc.gridy++;
        sc.weighty = 1;
        sc.insets = new Insets(0, 0, 0, 0);
        JPanel chatBox = UiTheme.card(new JPanel(new BorderLayout(0, 8)), 10, 12);
        // modest preferred height so all cards fit; weighty then gives the chat what's left
        chatBox.setMinimumSize(new Dimension(200, CHAT_MIN_HEIGHT));
        chatBox.setPreferredSize(new Dimension(300, CHAT_MIN_HEIGHT));

        chatArea = new ChatView(UiTheme.FONT_BODY);
        chatBox.add(chatArea.inScrollPane(), BorderLayout.CENTER);

        JPanel inputRow = new JPanel(new BorderLayout(6, 0));
        inputRow.setOpaque(false);

        chatInputField = new JTextField();
        UiTheme.styleField(chatInputField);
        chatInputField.setPreferredSize(new Dimension(160, 38));
        chatInputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    sendChatMessage();
                }
            }
        });
        inputRow.add(ChatView.withCounter(chatInputField), BorderLayout.CENTER);

        sendChatButton = ThemedButtonUI.primary("Send");
        sendChatButton.setPreferredSize(new Dimension(72, 38));
        sendChatButton.addActionListener(e -> sendChatMessage());
        inputRow.add(sendChatButton, BorderLayout.EAST);

        chatBox.add(inputRow, BorderLayout.SOUTH);
        sidebar.add(chatBox, sc);

        // fit as many player rows as the height allows (2 to 4) and give the chat the rest
        sidebar.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fitSidebar(sidebar.getHeight());
            }
        });

        mainContent.add(sidebar, BorderLayout.EAST);
        add(mainContent, BorderLayout.CENTER);

        JLabel shortcutsLabel = UiTheme.label("Hold Space: talk     R: roll     1-4: move pawn     M: mute selected player     Esc: leave chat box",
                UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        shortcutsLabel.setHorizontalAlignment(SwingConstants.CENTER);
        add(shortcutsLabel, BorderLayout.SOUTH);

        installShortcuts();
    }

    private void fitSidebar(int height) {
        int gaps = 4 * 10;
        int fixed = turnIndicatorPanel.getPreferredSize().height + dicePanel.getPreferredSize().height
                + voiceBar.getPreferredSize().height + gaps;
        int rows = 4;
        while (rows > 2 && fixed + PlayerListPanel.heightForRows(rows) + CHAT_MIN_HEIGHT > height) {
            rows--;
        }
        playerListPanel.setVisibleRows(rows);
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
        leftPlayers.clear();
        lastTurnNick = "";
        gameBoardPanel.clearToasts();
        roomCodeLabel.setText(mainFrame.getCurrentRoomCode() != null ? mainFrame.getCurrentRoomCode() : "------");

        gameBoardPanel.setupGame(assignments);
        playerListPanel.setupPlayers(assignments);

        boolean spectating = isSpectating();
        spectatorBadge.setVisible(spectating);
        dicePanel.setSpectating(spectating);
        leaveButton.setText(spectating ? "Leave Room" : "Leave Game");

        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
    }

    public boolean isMatchActive() {
        return matchActive;
    }

    private List<GameOverDialog.Standing> buildStandings() {
        List<GameOverDialog.Standing> standings = new ArrayList<>();
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            PlayerColor color = entry.getValue();
            int finished = 0;
            for (int i = 0; i < 4; i++) {
                Integer s = pawnSteps.get(color.name() + "-" + i);
                if (s != null && s >= BoardGeometry.STEPS_TO_FINISH) {
                    finished++;
                }
            }
            standings.add(new GameOverDialog.Standing(entry.getKey(), color, finished, leftPlayers.contains(entry.getKey())));
        }
        standings.sort((a, b) -> Integer.compare(b.finished(), a.finished()));
        return standings;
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
        if (ConfirmDialog.ask(this, "Leave the match?",
                "You'll leave the room too. The others keep playing without you.", "Leave", true)) {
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
        // the toggles paint their "on" look themselves (ThemedButtonUI selected variant)
        micToggleButton.setSelected(micOn);
        micToggleButton.setText(micOn ? "Mic: ON" : "Mic: OFF");
        deafenToggleButton.setSelected(deafened);
        deafenToggleButton.setText(deafened ? "Deafen: ON" : "Deafen: OFF");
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
        chatArea.appendSystem(text);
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
            // an extra turn already got its own message
            if (!currentTurnNick.equalsIgnoreCase(lastTurnNick)) {
                gameBoardPanel.showToast("Your turn!", c != null ? UiTheme.colorOf(c) : UiTheme.PRIMARY, true);
            }
        }
        lastTurnNick = currentTurnNick;
        gameBoardPanel.setTurnColor(c);
        turnIndicatorPanel.setTurn(currentTurnNick, c, isMe, localDeadlineMillis);
        dicePanel.onTurnChanged(currentTurnNick, isMe);
        playerListPanel.setTurn(currentTurnNick);
        gameBoardPanel.clearValidMoves();
    }

    @Override
    public void onDiceResult(String rollerNick, int value) {
        lastRoller = rollerNick;
        lastRoll = value;
        SoundEffects.play(SoundEffects.Sound.DICE);
        dicePanel.onDiceResult(rollerNick, value);
    }

    @Override
    public void onValidMoves(List<String> validPawnIds) {
        lastValidMoves = new ArrayList<>(validPawnIds);
        // empty list = nothing to move; the turn passes right away, so say so in the chat.
        // (an empty list after a 6 is the three-6s forfeit, which the server already announces)
        if (validPawnIds.isEmpty() && lastRoll != 6 && !lastRoller.isEmpty()) {
            boolean me = lastRoller.equalsIgnoreCase(mainFrame.getCurrentNickname());
            appendSystemChat((me ? "You" : lastRoller) + " rolled a " + lastRoll + ": no moves, turn passes.");
        }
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
        toastCapture(capturedPawnId, byPawnId);
        SoundEffects.play(SoundEffects.Sound.CAPTURE);
        pawnSteps.put(capturedPawnId, 0);
        gameBoardPanel.capturePawn(capturedPawnId);
    }

    @Override
    public void onGameOver(String winnerNickname) {
        matchActive = false;
        gameBoardPanel.clearToasts();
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
                buildStandings(),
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
        chatArea.appendChat(sender, timestamp, text, sender.equalsIgnoreCase(mainFrame.getCurrentNickname()));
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
        gameBoardPanel.setReduceMotion(reduceMotion);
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
        chatArea.appendError(errorMessage);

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
                gameBoardPanel.showToast(entry.getKey() + " left the match", UiTheme.GOLD, false);
                leftPlayers.add(entry.getKey());
                playerListPanel.markLeft(entry.getKey());
                gameBoardPanel.removePawnsOf(entry.getValue());
            }
        }
    }

    // timeouts, extra turns, three 6s, captures, joins and leaves
    @Override
    public void onSystemMessage(String message) {
        appendSystemChat(message);
        if (matchActive) {
            toastFromSystem(message);
        }
    }

    // short board messages for the server notices that matter during play (full text stays in chat)
    private void toastFromSystem(String message) {
        String extraTurn = " earned an extra turn!";
        String timedOut = "Turn timed out for ";
        String forfeited = "Turn forfeited for ";
        if (message.endsWith(extraTurn)) {
            String who = message.substring(0, message.length() - extraTurn.length());
            gameBoardPanel.showToast(isMe(who) ? "Extra turn!" : who + " gets an extra turn", UiTheme.SUCCESS, false);
        } else if (message.startsWith(timedOut)) {
            String who = stripDot(message.substring(timedOut.length()));
            gameBoardPanel.showToast(isMe(who) ? "Your turn timed out" : "Time's up for " + who, UiTheme.GOLD, false);
        } else if (message.contains(forfeited)) {
            String who = stripDot(message.substring(message.indexOf(forfeited) + forfeited.length()));
            gameBoardPanel.showToast(isMe(who) ? "Three 6s: you lose the turn" : "Three 6s: " + who + " loses the turn", UiTheme.GOLD, false);
        }
    }

    private void toastCapture(String capturedPawnId, String byPawnId) {
        String victim = ownerOf(capturedPawnId);
        String hunter = ownerOf(byPawnId);
        if (victim == null || hunter == null) {
            return;
        }
        if (isMe(victim)) {
            gameBoardPanel.showToast(hunter + " captured your pawn!", UiTheme.DANGER, false);
        } else if (isMe(hunter)) {
            gameBoardPanel.showToast("You captured " + victim + "'s pawn!", UiTheme.SUCCESS, false);
        } else {
            gameBoardPanel.showToast(hunter + " captured " + victim + "'s pawn", UiTheme.TEXT_MUTED, false);
        }
    }

    // "RED-2" -> the nickname playing red
    private String ownerOf(String pawnId) {
        int dash = pawnId.indexOf('-');
        PlayerColor color = PlayerColor.fromString(dash > 0 ? pawnId.substring(0, dash) : pawnId);
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getValue() == color) {
                return entry.getKey();
            }
        }
        return null;
    }

    private boolean isMe(String nickname) {
        return nickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
    }

    private static String stripDot(String s) {
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    @Override
    public void onSpeakingChanged(String nickname, boolean speaking) {
        playerListPanel.setSpeaking(nickname, speaking);
    }
}
