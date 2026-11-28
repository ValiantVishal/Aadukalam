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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-game screen: board, dice, turn timer and players, plus chat and voice.
 */
public class GamePanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;

    private final GameBoardPanel gameBoardPanel;
    private final DiceView diceView;
    private final BoardArea boardArea;

    private final IconButton micButton;
    private final IconButton deafenButton;
    private final ChatView chatArea;
    private final JTextField chatInputField;
    private final JButton sendChatButton;

    private final JLabel roomCodeLabel;
    private final JPanel spectatorBadge;
    private final JPanel testDiceBadge;
    private final IconButton leaveButton;
    private final IconButton soundButton;
    private final IconButton motionButton;
    private VoiceClient.Status voiceStatus = VoiceClient.Status.OFF;

    private final Map<String, PlayerColor> playerColors = new LinkedHashMap<>();
    private final Map<String, Integer> pawnSteps = new ConcurrentHashMap<>();
    private boolean myTurn = false;
    private GameOverDialog gameOverDialog;
    private boolean matchActive = false;
    private static final int SIDEBAR_MIN = 240;
    private static final int SIDEBAR_MAX = 360;
    private List<String> lastValidMoves = new ArrayList<>();
    private boolean movePending = false; // MOVE_PAWN sent, no PAWN_MOVED yet
    private String lastRoller = "";
    private final Set<String> leftPlayers = new HashSet<>();
    private final Map<String, Integer> places = new LinkedHashMap<>(); // nick -> 1st, 2nd...
    private String lastTurnNick = "";
    private int lastRoll = 0;
    // while the die rolls, what happens next (highlights, moves, next turn...) waits for it to land
    private final Deque<Runnable> afterLanding = new ArrayDeque<>();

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

        // red pill when the server's dice are fixed, so a run of 6s isn't mistaken for a bug
        JLabel testDiceText = UiTheme.label("TEST DICE", UiTheme.FONT_SMALL_BOLD, UiTheme.DANGER);
        testDiceText.setBorder(new EmptyBorder(0, 0, 0, 3)); // bold caps run a little wide
        testDiceBadge = new JPanel(new BorderLayout());
        testDiceBadge.setOpaque(false);
        testDiceBadge.setBackground(UiTheme.BG_CARD);
        testDiceBadge.setBorder(new CardBorder(12, new Insets(3, 10, 3, 10), UiTheme.DANGER));
        testDiceBadge.add(testDiceText, BorderLayout.CENTER);
        testDiceBadge.setVisible(false);
        leftHeader.add(testDiceBadge);

        JPanel leftWrap = new JPanel(new GridBagLayout()); // vertically centred
        leftWrap.setOpaque(false);
        leftWrap.add(leftHeader);
        headerPanel.add(leftWrap, BorderLayout.WEST);

        // round icon buttons: sound, motion | mic, deafen | leave. OFF = glyph with a slash.
        soundButton = new IconButton(IconButton.Glyph.SPEAKER, false);
        soundButton.addActionListener(e -> mainFrame.setSoundOn(!mainFrame.isSoundOn()));
        applySoundState(mainFrame.isSoundOn());

        motionButton = new IconButton(IconButton.Glyph.MOTION, false);
        motionButton.addActionListener(e -> mainFrame.setReduceMotion(!mainFrame.isReduceMotion()));
        applyMotionState(mainFrame.isReduceMotion());

        micButton = new IconButton(IconButton.Glyph.MIC, false);
        micButton.addActionListener(e -> mainFrame.setMicOn(!mainFrame.isMicOn()));

        deafenButton = new IconButton(IconButton.Glyph.HEADPHONES, false);
        deafenButton.addActionListener(e -> mainFrame.setDeafened(!mainFrame.isDeafened()));

        leaveButton = new IconButton(IconButton.Glyph.EXIT, true);
        leaveButton.setToolTipText("Leave the game");
        leaveButton.addActionListener(e -> leaveGame());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundButton);
        rightHeader.add(motionButton);
        rightHeader.add(Box.createHorizontalStrut(10));
        rightHeader.add(micButton);
        rightHeader.add(deafenButton);
        rightHeader.add(Box.createHorizontalStrut(10));
        rightHeader.add(leaveButton);
        headerPanel.add(rightHeader, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        JPanel mainContent = new JPanel(new BorderLayout(UiTheme.GAP, 0));
        mainContent.setOpaque(false);

        gameBoardPanel = new GameBoardPanel();
        gameBoardPanel.setOnPawnClickListener(this::handlePawnClicked);
        // each player's card sits beside their own yard, outside the board
        // the die sits next to the current player's card; on your turn you click it to roll
        diceView = new DiceView(mainFrame);
        diceView.setOnLanded(this::flushAfterDice);
        boardArea = new BoardArea(mainFrame, gameBoardPanel, diceView);
        mainContent.add(boardArea, BorderLayout.CENTER);

        // the sidebar is just the chat, full height; its width follows the window
        JPanel chatBox = UiTheme.card(new JPanel(new BorderLayout(0, 8)), 10, 12);
        chatBox.setPreferredSize(new Dimension(SIDEBAR_MIN, 400));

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

        mainContent.add(chatBox, BorderLayout.EAST);
        // about a quarter of the window, so small windows keep room for the board and cards
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int width = Math.max(SIDEBAR_MIN, Math.min(SIDEBAR_MAX, (int) (getWidth() * 0.24)));
                if (chatBox.getPreferredSize().width != width) {
                    chatBox.setPreferredSize(new Dimension(width, 400));
                    mainContent.revalidate();
                }
            }
        });
        add(mainContent, BorderLayout.CENTER);

        JLabel shortcutsLabel = UiTheme.label("Hold Space: talk     R: roll     1-4: move pawn     M: mute selected player     Enter: chat     Esc: leave chat",
                UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        shortcutsLabel.setHorizontalAlignment(SwingConstants.CENTER);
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
                diceView.requestRoll();
            }
        }));
        actionMap.put("rollAlways", shortcut(diceView::requestRoll));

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
        // clicking the board takes focus out of the chat box
        gameBoardPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                gameBoardPanel.requestFocusInWindow();
            }
        });

        // Enter (when not already typing) jumps into the chat box
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "focusChat");
        actionMap.put("focusChat", shortcut(() -> {
            if (!isTyping()) {
                chatInputField.requestFocusInWindow();
            }
        }));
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
        gameBoardPanel.showToast(isSpectating()
                ? "Match started. Only the first 4 members play: you're watching"
                : "Match started. Good luck!", UiTheme.PRIMARY, false);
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
        afterLanding.clear();
        leftPlayers.clear();
        places.clear();
        testDiceBadge.setVisible(false); // TEST_DICE follows GAME_STARTED when it applies
        lastTurnNick = "";
        gameBoardPanel.clearToasts();
        roomCodeLabel.setText(mainFrame.getCurrentRoomCode() != null ? mainFrame.getCurrentRoomCode() : "------");

        gameBoardPanel.setupGame(assignments);
        boardArea.setupPlayers(assignments);

        boolean spectating = isSpectating();
        spectatorBadge.setVisible(spectating);
        diceView.onMatchStarted(spectating);
        leaveButton.setToolTipText(spectating ? "Leave the room" : "Leave the game");

        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        // focus the board, not the chat box, so hold-Space push-to-talk works straight away
        SwingUtilities.invokeLater(gameBoardPanel::requestFocusInWindow);
    }

    private void afterDice(Runnable action) {
        if (diceView.isRolling() || !afterLanding.isEmpty()) {
            afterLanding.addLast(action);
        } else {
            action.run();
        }
    }

    // run queued events in order; stop if one of them starts another roll
    private void flushAfterDice() {
        while (!afterLanding.isEmpty() && !diceView.isRolling()) {
            afterLanding.pollFirst().run();
        }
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
            boolean left = leftPlayers.contains(entry.getKey());
            int place = left ? 0 : places.getOrDefault(entry.getKey(), 0);
            standings.add(new GameOverDialog.Standing(entry.getKey(), color, finished, left, place));
        }
        // 1st, 2nd, 3rd...; anyone without a place after that; players who left at the bottom
        standings.sort(Comparator
                .comparing(GameOverDialog.Standing::left)
                .thenComparing(st -> st.place() == 0 ? Integer.MAX_VALUE : st.place())
                .thenComparing(st -> -st.finished()));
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
            boardArea.setFinished(color, finished);
        }
    }

    private void handlePawnClicked(String pawnId) {
        movePending = true;
        mainFrame.send(Protocol.CMD_MOVE_PAWN + Protocol.SEPARATOR + pawnId);
    }

    private void leaveGame() {
        if (ConfirmDialog.ask(this, "Leave the match?",
                "You'll leave the room too. The others keep playing without you.", "Leave", true)) {
            boardArea.stopTimer();
            mainFrame.send(Protocol.CMD_LEAVE);
            mainFrame.showCard(MainFrame.CARD_LOBBY);
        }
    }

    private void applyVoiceState(boolean micOn, boolean deafened) {
        // on = filled green mic; off = slashed mic. Deafened = filled red, slashed headphones.
        micButton.setSlashed(!micOn);
        micButton.setActiveFill(micOn ? UiTheme.SUCCESS_FILL : null);
        deafenButton.setSlashed(deafened);
        deafenButton.setActiveFill(deafened ? UiTheme.DANGER_FILL : null);
        deafenButton.setToolTipText(deafened
                ? "Deafened: you can't hear anyone. Click to hear again"
                : "Hearing everyone. Click to deafen");
        updateMicTooltip();
    }

    private void updateMicTooltip() {
        String action;
        if (!voiceStatus.canTalk()) {
            action = "Mic unavailable";
        } else if (mainFrame.isMicOn()) {
            action = "Mic on. Click to turn it off";
        } else {
            action = "Mic off. Hold Space to talk, or click to keep it on";
        }
        micButton.setToolTipText("<html>" + action + "<br>" + voiceStatus.getLabel() + "</html>");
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


    @Override
    public void onGameStarted(Map<String, PlayerColor> colors) {
        onMatchStarted(colors);
    }

    @Override
    public void onGameState(Map<String, PlayerColor> colors, Map<String, Integer> steps,
                            String currentTurnNick, long localDeadlineMillis, int lastRoll,
                            Map<String, Integer> finishedPlaces) {
        setupMatch(colors);
        finishedPlaces.forEach((nick, place) -> {
            places.put(nick, place);
            boardArea.setPlace(nick, place);
        });
        for (Map.Entry<String, Integer> entry : steps.entrySet()) {
            pawnSteps.put(entry.getKey(), entry.getValue());
            gameBoardPanel.placePawn(entry.getKey(), entry.getValue());
        }
        recountFinished();
        onTurnChanged(currentTurnNick, localDeadlineMillis);
        if (lastRoll > 0) {
            diceView.onDiceResult(currentTurnNick, lastRoll, false);
        }
        gameBoardPanel.showToast("You joined mid-match: watching until the next one", UiTheme.PRIMARY, false);
    }

    @Override
    public void onTestDice(int value) {
        testDiceBadge.setToolTipText("The server was started with game.dice.fixed.value=" + value
                + ": every roll is " + value + ". Not for real games.");
        testDiceBadge.setVisible(true);
        testDiceBadge.revalidate();
    }

    @Override
    public void onPlayerFinished(String nickname, int place) {
        afterDice(() -> applyPlayerFinished(nickname, place));
    }

    // everyone sees the place on the card and in the strip; finishing 1st plays the win sound
    private void applyPlayerFinished(String nickname, int place) {
        places.put(nickname, place);
        boardArea.setPlace(nickname, place);
        String text = GameOverDialog.placeText(place);
        if (isMe(nickname)) {
            gameBoardPanel.showToast("You finished " + text + "!", UiTheme.SUCCESS, true);
            if (place == 1) {
                SoundEffects.play(SoundEffects.Sound.WIN);
            }
        } else {
            gameBoardPanel.showToast(nickname + " finished " + text, UiTheme.SUCCESS, false);
        }
    }

    @Override
    public void onTurnChanged(String currentTurnNick, long localDeadlineMillis) {
        afterDice(() -> applyTurnChanged(currentTurnNick, localDeadlineMillis));
    }

    private void applyTurnChanged(String currentTurnNick, long localDeadlineMillis) {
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
        diceView.onTurnChanged(currentTurnNick, isMe);
        boardArea.setTurn(c, localDeadlineMillis);
        gameBoardPanel.clearValidMoves();
    }

    @Override
    public void onDiceResult(String rollerNick, int value) {
        afterDice(() -> applyDiceResult(rollerNick, value));
    }

    private void applyDiceResult(String rollerNick, int value) {
        lastRoller = rollerNick;
        lastRoll = value;
        SoundEffects.play(SoundEffects.Sound.DICE);
        diceView.onDiceResult(rollerNick, value, true);
    }

    @Override
    public void onValidMoves(List<String> validPawnIds) {
        afterDice(() -> applyValidMoves(validPawnIds));
    }

    private void applyValidMoves(List<String> validPawnIds) {
        lastValidMoves = new ArrayList<>(validPawnIds);
        // empty list = nothing to move; the turn passes right away, so say so.
        // (an empty list after a 6 is the three-6s forfeit, which has its own message)
        if (validPawnIds.isEmpty() && lastRoll != 6 && !lastRoller.isEmpty()) {
            boolean me = lastRoller.equalsIgnoreCase(mainFrame.getCurrentNickname());
            gameBoardPanel.showToast((me ? "You" : lastRoller) + " rolled a " + lastRoll + ": no moves", UiTheme.TEXT_MUTED, false);
        }
        // VALID_MOVES goes to everyone, but only the current player may click
        gameBoardPanel.setValidMoves(validPawnIds, myTurn);
    }

    @Override
    public void onPawnMoved(String pawnId, int newSteps) {
        afterDice(() -> applyPawnMoved(pawnId, newSteps));
    }

    private void applyPawnMoved(String pawnId, int newSteps) {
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
        afterDice(() -> applyPawnCaptured(capturedPawnId, byPawnId));
    }

    private void applyPawnCaptured(String capturedPawnId, String byPawnId) {
        toastCapture(capturedPawnId, byPawnId);
        SoundEffects.play(SoundEffects.Sound.CAPTURE);
        pawnSteps.put(capturedPawnId, 0);
        gameBoardPanel.capturePawn(capturedPawnId);
    }

    @Override
    public void onGameOver(String winnerNickname) {
        afterDice(() -> applyGameOver(winnerNickname));
    }

    private void applyGameOver(String winnerNickname) {
        matchActive = false;
        gameBoardPanel.clearToasts();
        boardArea.stopTimer();
        gameBoardPanel.setTurnColor(null);
        diceView.onGameOver();
        gameBoardPanel.clearValidMoves();
        myTurn = false;

        boolean isMe = winnerNickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
        int myPlace = 0; // stays 0 when watching
        for (Map.Entry<String, Integer> e : places.entrySet()) {
            if (isMe(e.getKey())) {
                myPlace = e.getValue();
            }
        }
        GameOverDialog dialog = new GameOverDialog(
                (Frame) SwingUtilities.getWindowAncestor(this),
                winnerNickname,
                isMe,
                myPlace,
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

    // greyed out until voice works; a small dot shows the status, the tooltip spells it out
    private void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatus = status;
        micButton.setEnabled(status.canTalk());
        micButton.setStatusDot(switch (status) {
            case READY -> UiTheme.SUCCESS;
            case CONNECTING, SPEAKER_UNAVAILABLE -> UiTheme.GOLD;
            case MIC_UNAVAILABLE, NO_AUDIO, FAILED -> UiTheme.DANGER;
            case OFF -> UiTheme.TEXT_DISABLED;
        });
        updateMicTooltip();
    }

    @Override
    public void onVoiceStatusChanged(VoiceClient.Status status) {
        applyVoiceStatus(status);
    }

    private void applySoundState(boolean soundOn) {
        soundButton.setSlashed(!soundOn);
        soundButton.setToolTipText(soundOn ? "Game sounds on. Click to mute them" : "Game sounds off. Click to turn them on");
    }

    // slashed wave = motion reduced
    private void applyMotionState(boolean reduceMotion) {
        motionButton.setSlashed(reduceMotion);
        motionButton.setToolTipText(reduceMotion
                ? "Reduce motion is on (no dice tumble, pulses, hops or fades). Click to turn animations back on"
                : "Animations on. Click to reduce motion");
    }

    @Override
    public void onMotionChanged(boolean reduceMotion) {
        applyMotionState(reduceMotion);
        gameBoardPanel.setReduceMotion(reduceMotion);
        diceView.onReduceMotionChanged();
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
        // errors are short red messages above the board, not chat lines
        gameBoardPanel.showToast(errorMessage, UiTheme.DANGER, false);

        diceView.onRequestFailed();
        if (movePending && myTurn) {
            // the move was rejected, so put the highlights back
            movePending = false;
            gameBoardPanel.setValidMoves(lastValidMoves, true);
        }
    }

    @Override
    public void onMemberLeft(String nickname) {
        afterDice(() -> applyMemberLeft(nickname));
    }

    private void applyMemberLeft(String nickname) {
        if (!matchActive) {
            return;
        }
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(nickname)) {
                gameBoardPanel.showToast(entry.getKey() + " left the match", UiTheme.GOLD, false);
                leftPlayers.add(entry.getKey());
                boardArea.markLeft(entry.getKey());
                gameBoardPanel.removePawnsOf(entry.getValue());
            }
        }
    }

    // the game chat only shows what players type; server notices become messages above the board
    @Override
    public void onSystemMessage(String message) {
        afterDice(() -> applySystemMessage(message));
    }

    private void applySystemMessage(String message) {
        if (matchActive) {
            toastFromSystem(message);
        }
    }

    private void toastFromSystem(String message) {
        String extraTurn = " earned an extra turn!";
        String timedOut = "Turn timed out for ";
        String forfeited = "Turn forfeited for ";
        String joined = " joined the room.";
        String leftRoom = " left the room.";
        String hostChanged = "Room host changed to ";
        String kicked = " was kicked by host ";
        if (message.contains(" captured ") && message.endsWith(")!")) {
            return; // captures get their own message from PAWN_CAPTURED
        } else if (message.endsWith(joined)) {
            String who = message.substring(0, message.length() - joined.length());
            gameBoardPanel.showToast(who + " joined to watch", UiTheme.TEXT_MUTED, false);
        } else if (message.endsWith(leftRoom)) {
            String who = message.substring(0, message.length() - leftRoom.length());
            if (playerColors.keySet().stream().noneMatch(n -> n.equalsIgnoreCase(who))) {
                // players leaving already get "left the match"
                gameBoardPanel.showToast(who + " left the room", UiTheme.TEXT_MUTED, false);
            }
        } else if (message.startsWith(hostChanged)) {
            gameBoardPanel.showToast(message.substring(hostChanged.length()) + " is now the host", UiTheme.TEXT_MUTED, false);
        } else if (message.contains(kicked)) {
            gameBoardPanel.showToast(message.substring(0, message.indexOf(kicked)) + " was removed by the host", UiTheme.GOLD, false);
        } else if (message.endsWith(extraTurn)) {
            String who = message.substring(0, message.length() - extraTurn.length());
            gameBoardPanel.showToast(isMe(who) ? "Extra turn!" : who + " gets an extra turn", UiTheme.SUCCESS, false);
        } else if (message.startsWith(timedOut)) {
            String who = stripDot(message.substring(timedOut.length()));
            gameBoardPanel.showToast(isMe(who) ? "Your turn timed out" : "Time's up for " + who, UiTheme.GOLD, false);
        } else if (message.contains(forfeited)) {
            String who = stripDot(message.substring(message.indexOf(forfeited) + forfeited.length()));
            gameBoardPanel.showToast(isMe(who) ? "Three 6s: you lose the turn" : "Three 6s: " + who + " loses the turn", UiTheme.GOLD, false);
        } else {
            gameBoardPanel.showToast(stripDot(message), UiTheme.TEXT_MUTED, false); // anything else, so nothing is lost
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
        boardArea.setSpeaking(nickname, speaking);
    }

    @Override
    public void onHostChanged(String newHost) {
        boardArea.repaintCards(); // HOST tag moves
    }
}
