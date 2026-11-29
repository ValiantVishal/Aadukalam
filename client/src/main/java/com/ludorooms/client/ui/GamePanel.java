package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.SoundEffects;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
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

    // the chat sidebar takes about a quarter of the window, within these bounds
    private static final int SIDEBAR_MIN = 240;
    private static final int SIDEBAR_MAX = 360;
    private static final double SIDEBAR_SHARE = 0.24;
    private static final int PAWNS_PER_PLAYER = 4;

    private final MainFrame mainFrame;

    private final GameBoardPanel gameBoardPanel;
    private final DiceView diceView;
    private final BoardArea boardArea;

    private final GameHeader header;
    private final GameNotices notices;
    private final ChatView chatArea;
    private final ChatInputRow chatInput;

    private final Map<String, PlayerColor> playerColors = new LinkedHashMap<>();
    private final Map<String, Integer> pawnSteps = new ConcurrentHashMap<>();
    private boolean myTurn = false;
    private GameOverDialog gameOverDialog;
    private boolean matchActive = false;
    private List<String> lastValidMoves = new ArrayList<>();
    private boolean movePending = false; // MOVE_PAWN sent, no PAWN_MOVED yet
    private String lastRoller = "";
    private final Set<String> leftPlayers = new HashSet<>();
    private final Map<String, Integer> places = new LinkedHashMap<>(); // nick -> 1st, 2nd...
    private String lastTurnNick = "";
    private int lastRoll = 0;
    private Timer autoMoveTimer;
    // while the die rolls, what happens next (highlights, moves, next turn...) waits for it to land
    private final Deque<Runnable> afterLanding = new ArrayDeque<>();

    public GamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(UiTheme.GAP, UiTheme.GAP));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(12, 14, 8, 14));

        header = new GameHeader(mainFrame, this::leaveGame);
        add(header, BorderLayout.NORTH);

        JPanel mainContent = new JPanel(new BorderLayout(UiTheme.GAP, 0));
        mainContent.setOpaque(false);

        gameBoardPanel = new GameBoardPanel();
        gameBoardPanel.setOnPawnClickListener(this::handlePawnClicked);
        // each player's card sits beside their own yard, outside the board
        // the die sits next to the current player's card; on your turn you click it to roll
        diceView = new DiceView(mainFrame);
        diceView.setOnLanded(this::flushAfterDice);
        boardArea = new BoardArea(mainFrame, gameBoardPanel, diceView);
        notices = new GameNotices(gameBoardPanel, playerColors, this::isMe);
        mainContent.add(boardArea, BorderLayout.CENTER);

        // the sidebar is just the chat, full height; its width follows the window
        JPanel chatBox = UiTheme.card(new JPanel(new BorderLayout(0, 8)), 10, 12);
        chatBox.setPreferredSize(new Dimension(SIDEBAR_MIN, 400));

        chatArea = new ChatView();
        chatBox.add(chatArea.inScrollPane(), BorderLayout.CENTER);

        chatInput = new ChatInputRow(mainFrame, 38, 160, 72, 6);
        chatBox.add(chatInput, BorderLayout.SOUTH);

        mainContent.add(chatBox, BorderLayout.EAST);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                int width = Math.max(SIDEBAR_MIN, Math.min(SIDEBAR_MAX, (int) (getWidth() * SIDEBAR_SHARE)));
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
        actionMap.put("roll", ChatInputRow.action(() -> {
            if (!ChatInputRow.isTyping()) {
                diceView.requestRoll();
            }
        }));
        actionMap.put("rollAlways", ChatInputRow.action(diceView::requestRoll));

        for (int i = 0; i < PAWNS_PER_PLAYER; i++) {
            int pawnIndex = i;
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_1 + i, 0), "pawn" + i);
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD1 + i, 0), "pawn" + i);
            actionMap.put("pawn" + i, ChatInputRow.action(() -> {
                if (!ChatInputRow.isTyping()) {
                    movePawnByNumber(pawnIndex);
                }
            }));
        }

        // Esc hands focus to the board so Space and the letter shortcuts work again
        chatInput.installFocusKeys(this, gameBoardPanel::requestFocusInWindow);
        gameBoardPanel.setFocusable(true);
        // clicking the board takes focus out of the chat box
        gameBoardPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                gameBoardPanel.requestFocusInWindow();
            }
        });
    }

    // pawn number as drawn on the board (1-4) -> our pawn id, if it's a legal move right now
    private void movePawnByNumber(int pawnIndex) {
        if (!myTurn || movePending) {
            return;
        }
        PlayerColor myColor = null;
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (isMe(entry.getKey())) {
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
        cancelAutoMove();
        // a rematch can start while someone still has the last game's dialog open
        if (gameOverDialog != null) {
            gameOverDialog.dismiss();
            gameOverDialog = null;
        }
        playerColors.clear();
        playerColors.putAll(assignments);
        pawnSteps.clear();

        for (PlayerColor c : playerColors.values()) {
            for (int i = 0; i < PAWNS_PER_PLAYER; i++) {
                pawnSteps.put(c.name() + "-" + i, 0);
            }
        }

        matchActive = true;
        afterLanding.clear();
        leftPlayers.clear();
        places.clear();
        header.hideTestDice(); // TEST_DICE follows GAME_STARTED when it applies
        lastTurnNick = "";
        gameBoardPanel.clearToasts();
        header.setRoomCode(mainFrame.getCurrentRoomCode());

        gameBoardPanel.setupGame(assignments);
        boardArea.setupPlayers(assignments);

        boolean spectating = isSpectating();
        header.setSpectating(spectating);
        diceView.onMatchStarted(spectating);

        header.applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        header.applyVoiceStatus(mainFrame.getVoiceStatus());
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
            int finished = finishedCount(color);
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
        return playerColors.keySet().stream().noneMatch(this::isMe);
    }

    private void recountFinished() {
        for (PlayerColor color : playerColors.values()) {
            boardArea.setFinished(color, finishedCount(color));
        }
    }

    private int finishedCount(PlayerColor color) {
        int finished = 0;
        for (int i = 0; i < PAWNS_PER_PLAYER; i++) {
            Integer s = pawnSteps.get(color.name() + "-" + i);
            if (s != null && s >= BoardGeometry.STEPS_TO_FINISH) {
                finished++;
            }
        }
        return finished;
    }

    // the pawn to move for the player: on their own turn, with no move already sent, when exactly one pawn can move
    static String autoMovePawn(boolean myTurn, boolean movePending, List<String> validPawnIds) {
        return myTurn && !movePending && validPawnIds.size() == 1 ? validPawnIds.get(0) : null;
    }

    private void cancelAutoMove() {
        if (autoMoveTimer != null) {
            autoMoveTimer.stop();
            autoMoveTimer = null;
        }
    }

    private void handlePawnClicked(String pawnId) {
        cancelAutoMove();
        movePending = true;
        mainFrame.send(Protocol.CMD_MOVE_PAWN + Protocol.SEPARATOR + pawnId);
    }

    private void leaveGame() {
        cancelAutoMove();
        if (ConfirmDialog.ask(this, "Leave the match?",
                "You'll leave the room too. The others keep playing without you.", "Leave", true)) {
            boardArea.stopTimer();
            mainFrame.send(Protocol.CMD_LEAVE);
            mainFrame.showCard(MainFrame.CARD_LOBBY);
        }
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
        header.showTestDice(value);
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
        cancelAutoMove();
        PlayerColor c = playerColors.get(currentTurnNick);
        boolean isMe = isMe(currentTurnNick);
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
        cancelAutoMove();
        lastValidMoves = new ArrayList<>(validPawnIds);
        // empty list = nothing to move; the turn passes right away, so say so.
        // (an empty list after a 6 is the three-6s forfeit, which has its own message)
        if (validPawnIds.isEmpty() && lastRoll != 6 && !lastRoller.isEmpty()) {
            gameBoardPanel.showToast((isMe(lastRoller) ? "You" : lastRoller) + " rolled a " + lastRoll + ": no moves", UiTheme.TEXT_MUTED, false);
        }
        // VALID_MOVES goes to everyone, but only the current player may click
        gameBoardPanel.setValidMoves(validPawnIds, myTurn);

        String onlyPawnId = autoMovePawn(myTurn, movePending, validPawnIds);
        if (onlyPawnId != null) {
            int delayMs = ClientPrefs.isReduceMotion() ? UiTheme.AUTO_MOVE_DELAY_REDUCED_MS : UiTheme.AUTO_MOVE_DELAY_MS;
            autoMoveTimer = new Timer(delayMs, e -> {
                if (myTurn && !movePending && lastValidMoves.contains(onlyPawnId)) {
                    gameBoardPanel.clearValidMoves();
                    handlePawnClicked(onlyPawnId);
                }
            });
            autoMoveTimer.setRepeats(false);
            autoMoveTimer.start();
        }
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
        notices.capture(capturedPawnId, byPawnId);
        SoundEffects.play(SoundEffects.Sound.CAPTURE);
        pawnSteps.put(capturedPawnId, 0);
        gameBoardPanel.capturePawn(capturedPawnId);
    }

    @Override
    public void onGameOver(String winnerNickname) {
        afterDice(() -> applyGameOver(winnerNickname));
    }

    private void applyGameOver(String winnerNickname) {
        cancelAutoMove();
        matchActive = false;
        gameBoardPanel.clearToasts();
        boardArea.stopTimer();
        gameBoardPanel.setTurnColor(null);
        diceView.onGameOver();
        gameBoardPanel.clearValidMoves();
        myTurn = false;

        boolean isMe = isMe(winnerNickname);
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
        chatArea.appendChat(sender, timestamp, text, isMe(sender), colorOf(sender));
    }

    @Override
    public void onVoiceStatusChanged(VoiceClient.Status status) {
        header.applyVoiceStatus(status);
    }

    @Override
    public void onMotionChanged(boolean reduceMotion) {
        header.applyMotionState(reduceMotion);
        gameBoardPanel.setReduceMotion(reduceMotion);
        diceView.onReduceMotionChanged();
    }

    @Override
    public void onSoundChanged(boolean soundOn) {
        header.applySoundState(soundOn);
    }

    @Override
    public void onVoiceStateChanged(boolean micOn, boolean deafened) {
        header.applyVoiceState(micOn, deafened);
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
            notices.fromSystem(message);
        }
    }

    private boolean isMe(String nickname) {
        return nickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
    }

    // seat color in the current match, or null for spectators (grey avatar in the chat)
    private PlayerColor colorOf(String nickname) {
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(nickname)) {
                return entry.getValue();
            }
        }
        return null;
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
