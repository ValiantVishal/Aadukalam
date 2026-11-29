package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One Ludo match in a room. The server is the source of truth for turns, dice and moves.
 */
public class GameRoom {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private static final Logger logger = LoggerFactory.getLogger(GameRoom.class);

    // seconds per turn unless config.properties says otherwise (game.turn.timeout.seconds)
    public static final int DEFAULT_TURN_TIMEOUT_SECONDS = 15;
    public static final int MIN_PLAYERS = 2;
    // rolling this many sixes in a row forfeits the turn
    static final int MAX_SIXES_IN_A_ROW = 3;
    // A turn that ends without a move (no legal move, three 6s, time up) stays on screen this
    // long before the next one starts (game.nomove.hold.ms), so everyone sees the die and the
    // message. After a roll the die's animation comes first (game.dice.animation.ms, the same
    // as the client's UiTheme.DICE_ROLL_MS). The next player's timer starts only after that.
    public static final int DEFAULT_NO_MOVE_HOLD_MS = 2000;
    public static final int DEFAULT_DICE_ANIMATION_MS = 1400;

    private final Room room;
    private final List<Player> players = new ArrayList<>();
    // players in the order they got all 4 pawns home: index 0 = 1st place
    private final List<Player> finishOrder = new ArrayList<>();
    private final RuleEngine ruleEngine = new RuleEngine();
    private final Dice dice = new Dice();

    // shared with every other game on this server (GameTimers); never shut down from here
    private final ScheduledExecutorService timerExecutor;

    private int currentTurnIndex = 0;
    private int consecutiveSixes = 0;
    private int lastRoll = 0;
    private boolean hasRolled = false;
    private List<Pawn> legalMoves = new ArrayList<>();
    private ScheduledFuture<?> turnTimer;
    // counts turns; a timeout that fires just as a player moves must not act on the next turn
    private long turnSerial = 0;
    private long turnDeadline = 0; // server clock, only used to work out time left for GAME_STATE
    private volatile boolean gameOver = false;
    // the turn is over and will pass after the hold: nobody may roll or move meanwhile
    private boolean turnEnding = false;
    private ScheduledFuture<?> passTimer;

    private final int turnTimeoutSeconds;
    private long diceAnimationMs;
    private long noMoveHoldMs;

    public GameRoom(Room room) {
        this(room, room.getGameTimers());
    }

    public GameRoom(Room room, ScheduledExecutorService timerExecutor) {
        this.room = room;
        this.timerExecutor = timerExecutor;
        this.turnTimeoutSeconds = ConfigLoader.getInt("game.turn.timeout.seconds", DEFAULT_TURN_TIMEOUT_SECONDS);
        this.diceAnimationMs = Math.max(0, ConfigLoader.getInt("game.dice.animation.ms", DEFAULT_DICE_ANIMATION_MS));
        this.noMoveHoldMs = Math.max(0, ConfigLoader.getInt("game.nomove.hold.ms", DEFAULT_NO_MOVE_HOLD_MS));
    }

    // tests: short holds
    void setPassHold(long diceAnimationMs, long noMoveHoldMs) {
        lock.lock();
        try {
            this.diceAnimationMs = diceAnimationMs;
            this.noMoveHoldMs = noMoveHoldMs;
        } finally {
            lock.unlock();
        }
    }

    public Dice getDice() {
        return dice;
    }

    public List<Player> getPlayers() {
        return Collections.unmodifiableList(players);
    }

    public Player getCurrentPlayer() {
        if (players.isEmpty()) {
            return null;
        }
        return players.get(currentTurnIndex);
    }

    public boolean isGameOver() {
        return gameOver;
    }

    // The first 4 members play, in join order. Seats depend on the count (see PlayerColor.seatsFor):
    // two players sit diagonally opposite. The players list is in seat order, so turns go clockwise.
    public void startMatch() {
        lock.lock();
        try {
            List<ClientHandler> members = room.getMembers();
            if (members.size() < MIN_PLAYERS) {
                room.broadcast(Protocol.CMD_ERR + Protocol.SEPARATOR + "Need at least " + MIN_PLAYERS + " players to start.");
                return;
            }

            List<PlayerColor> seats = PlayerColor.seatsFor(Math.min(members.size(), PlayerColor.values().length));
            players.clear();

            List<String> assignmentPairs = new ArrayList<>();
            for (int i = 0; i < seats.size(); i++) {
                ClientHandler member = members.get(i);
                PlayerColor color = seats.get(i);
                Player player = new Player(member.getNickname(), color);
                players.add(player);
                assignmentPairs.add(member.getNickname() + ":" + color.name());
            }

            String assignmentsCsv = String.join(",", assignmentPairs);
            logger.info("Match started in room {}: {}", room.getRoomCode(), assignmentsCsv);
            room.broadcast(Protocol.CMD_GAME_STARTED + Protocol.SEPARATOR + assignmentsCsv);
            String testDice = testDiceMessage();
            if (testDice != null) {
                room.broadcast(testDice); // everyone sees a "Test dice" badge
            }

            currentTurnIndex = 0;
            consecutiveSixes = 0;
            startTurn();
        } finally {
            lock.unlock();
        }
    }

    private void startTurn() {
        assert lock.isHeldByCurrentThread();
        if (gameOver || players.isEmpty()) {
            return;
        }

        hasRolled = false;
        lastRoll = 0;
        legalMoves.clear();
        turnEnding = false;
        if (passTimer != null) {
            passTimer.cancel(false);
            passTimer = null;
        }

        Player current = players.get(currentTurnIndex);
        long turnMillis = turnTimeoutSeconds * 1000L;
        turnDeadline = System.currentTimeMillis() + turnMillis;

        // send time left, not a deadline: client and server clocks may not agree
        room.broadcast(Protocol.CMD_TURN_CHANGED + Protocol.SEPARATOR + current.getNickname() + Protocol.SEPARATOR + turnMillis);

        if (turnTimer != null) {
            turnTimer.cancel(false);
        }
        long serial = ++turnSerial;
        turnTimer = timerExecutor.schedule(() -> onTurnTimer(serial), turnTimeoutSeconds, TimeUnit.SECONDS);
    }

    // everything a late joiner needs to draw the board and the turn
    public String buildStateMessage() {
        lock.lock();
        try {
            String assignments = players.stream()
                    .map(p -> p.getNickname() + ":" + p.getColor().name())
                    .collect(Collectors.joining(","));
            String pawnSteps = players.stream()
                    .flatMap(p -> p.getPawns().stream())
                    .map(pawn -> pawn.getId() + ":" + pawn.getSteps())
                    .collect(Collectors.joining(","));
            Player current = getCurrentPlayer();
            String turnNick = current != null ? current.getNickname() : "";
            long millisLeft = Math.max(0, turnDeadline - System.currentTimeMillis());
            int roll = hasRolled ? lastRoll : 0;

            String places = finishOrder.stream()
                    .map(p -> p.getNickname() + ":" + (finishOrder.indexOf(p) + 1))
                    .collect(Collectors.joining(","));

            return Protocol.CMD_GAME_STATE + Protocol.SEPARATOR + assignments
                    + Protocol.SEPARATOR + pawnSteps
                    + Protocol.SEPARATOR + turnNick
                    + Protocol.SEPARATOR + millisLeft
                    + Protocol.SEPARATOR + roll
                    + Protocol.SEPARATOR + places;
        } finally {
            lock.unlock();
        }
    }

    // runs action while holding this game's lock: no game message goes out meanwhile (Room.join)
    public void runLocked(Runnable action) {
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }

    // TEST_DICE|value when the dice are fixed by config, otherwise null
    public static String testDiceMessage() {
        int fixed = Dice.configuredFixedValue();
        return fixed > 0 ? Protocol.CMD_TEST_DICE + Protocol.SEPARATOR + fixed : null;
    }

    long getTurnSerial() {
        lock.lock();
        try {
            return turnSerial;
        } finally {
            lock.unlock();
        }
    }

    public List<String> getFinishOrder() {
        lock.lock();
        try {
            return finishOrder.stream().map(Player::getNickname).toList();
        } finally {
            lock.unlock();
        }
    }

    // still playing: not finished (players who left are removed from the list)
    private boolean isActive(Player p) {
        return !finishOrder.contains(p);
    }

    private long activeCount() {
        return players.stream().filter(this::isActive).count();
    }

    private void recordFinish(Player p) {
        finishOrder.add(p);
        room.broadcast(Protocol.CMD_PLAYER_FINISHED + Protocol.SEPARATOR + p.getNickname() + Protocol.SEPARATOR + finishOrder.size());
        logger.info("Room {}: {} finished in place {}", room.getRoomCode(), p.getNickname(), finishOrder.size());
    }

    // only one (or no) player still playing: they take the last place and the game ends
    private void endWithRanking() {
        gameOver = true;
        if (turnTimer != null) {
            turnTimer.cancel(false);
        }
        for (Player p : players) {
            if (isActive(p)) {
                recordFinish(p);
            }
        }
        if (!finishOrder.isEmpty()) {
            String winner = finishOrder.get(0).getNickname();
            room.broadcast(Protocol.CMD_GAME_OVER + Protocol.SEPARATOR + winner);
            logger.info("Game over in room {}: {} won", room.getRoomCode(), winner);
        }
    }

    public void handleRoll(ClientHandler client) {
        lock.lock();
        try {
            if (gameOver) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "The game is over.");
                return;
            }

            Player current = getCurrentPlayer();
            if (current == null || !current.getNickname().equalsIgnoreCase(client.getNickname())) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Not your turn to roll.");
                return;
            }

            if (turnEnding) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Your turn is over.");
                return;
            }

            if (hasRolled) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You already rolled.");
                return;
            }

            int roll = dice.roll();
            lastRoll = roll;
            hasRolled = true;

            room.broadcast(Protocol.CMD_DICE_RESULT + Protocol.SEPARATOR + current.getNickname() + Protocol.SEPARATOR + roll);

            if (roll == Dice.SIX) {
                consecutiveSixes++;
                if (consecutiveSixes == MAX_SIXES_IN_A_ROW) {
                    forfeitForThreeSixes(current);
                    return;
                }
            } else {
                consecutiveSixes = 0;
            }

            legalMoves = ruleEngine.getLegalMoves(current, roll, players);

            if (legalMoves.isEmpty()) {
                room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR);
                // nothing to move: everyone sees the die land and the result, then the turn passes
                passTurnAfterHold(true);
            } else if (shouldAutoMoveSingleBoardPawn(current, legalMoves)) {
                doMove(current, legalMoves.get(0));
            } else {
                String movesCsv = legalMoves.stream().map(Pawn::getId).collect(Collectors.joining(","));
                room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR + movesCsv);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Auto-move only when the player has a single active pawn on the board (steps 1..57)
     * and it is the sole legal move for the roll.
     */
    private boolean shouldAutoMoveSingleBoardPawn(Player player, List<Pawn> legalMoves) {
        if (legalMoves.size() != 1) {
            return false;
        }
        Pawn singleBoardPawn = null;
        for (Pawn pawn : player.getPawns()) {
            if (!pawn.isInYard() && !pawn.isFinished()) {
                if (singleBoardPawn != null) {
                    return false;
                }
                singleBoardPawn = pawn;
            }
        }
        return singleBoardPawn != null && legalMoves.get(0).equals(singleBoardPawn);
    }

    public void handleMove(ClientHandler client, String pawnId) {
        lock.lock();
        try {
            if (gameOver) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "The game is over.");
                return;
            }

            Player current = getCurrentPlayer();
            if (current == null || !current.getNickname().equalsIgnoreCase(client.getNickname())) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Not your turn to move.");
                return;
            }

            if (turnEnding) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Your turn is over.");
                return;
            }

            if (!hasRolled) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Roll the dice first.");
                return;
            }

            Pawn targetPawn = null;
            for (Pawn p : legalMoves) {
                if (p.getId().equalsIgnoreCase(pawnId.trim())) {
                    targetPawn = p;
                    break;
                }
            }

            if (targetPawn == null) {
                client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Can't move " + pawnId);
                return;
            }

            doMove(current, targetPawn);
        } finally {
            lock.unlock();
        }
    }

    private void doMove(Player player, Pawn pawn) {
        assert lock.isHeldByCurrentThread();
        if (turnTimer != null) {
            turnTimer.cancel(false);
        }

        RuleEngine.MoveResult result = ruleEngine.applyMove(player, pawn, lastRoll, players);

        room.broadcast(Protocol.CMD_PAWN_MOVED + Protocol.SEPARATOR + pawn.getId() + Protocol.SEPARATOR + result.getNewSteps());

        for (Pawn captured : result.getCapturedPawns()) {
            room.broadcast(Protocol.CMD_PAWN_CAPTURED + Protocol.SEPARATOR + captured.getId() + Protocol.SEPARATOR + pawn.getId());
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + player.getNickname() + " captured " + captured.getColor().getDisplayName() + "'s pawn (" + captured.getId() + ")!");
        }

        // all 4 home: they get a place and sit out from now on; the game goes on until one is left
        if (result.isGameWon() && isActive(player)) {
            recordFinish(player);
            if (activeCount() <= 1) {
                endWithRanking();
            } else {
                advanceTurn(); // no extra turn once you're finished
            }
            return;
        }

        if (result.isExtraTurn()) {
            if (lastRoll != Dice.SIX) {
                consecutiveSixes = 0; // extra turn came from a capture/finish, not a 6
            }
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + player.getNickname() + " earned an extra turn!");
            startTurn(); // same player goes again
        } else {
            advanceTurn();
        }
    }

    private void advanceTurn() {
        assert lock.isHeldByCurrentThread();
        if (turnTimer != null) {
            turnTimer.cancel(false);
        }
        consecutiveSixes = 0;
        // next player clockwise, skipping anyone who has already finished
        for (int i = 0; i < players.size(); i++) {
            currentTurnIndex = (currentTurnIndex + 1) % players.size();
            if (isActive(players.get(currentTurnIndex))) {
                break;
            }
        }
        startTurn();
    }

    // Three consecutive 6s forfeits the turn
    private void forfeitForThreeSixes(Player current) {
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Three consecutive 6s rolled! Turn forfeited for " + current.getNickname() + ".");
        room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR);
        passTurnAfterHold(true);
    }

    // The turn ends without a move. TURN_CHANGED goes out after the die has landed (afterRoll)
    // and the hold, so the next player's timer starts only when their turn really begins.
    private void passTurnAfterHold(boolean afterRoll) {
        assert lock.isHeldByCurrentThread();
        if (turnTimer != null) {
            turnTimer.cancel(false);
        }
        long delay = noMoveHoldMs + (afterRoll ? diceAnimationMs : 0);
        if (delay <= 0) {
            advanceTurn();
            return;
        }
        turnEnding = true;
        long serial = turnSerial;
        passTimer = timerExecutor.schedule(() -> onPassTimer(serial), delay, TimeUnit.MILLISECONDS);
    }

    // timer thread: pass the turn, unless it moved on meanwhile (a player left, the game ended)
    void onPassTimer(long serial) {
        lock.lock();
        try {
            if (gameOver || players.isEmpty() || serial != turnSerial) {
                return;
            }
            advanceTurn();
        } catch (RuntimeException e) {
            logger.error("Passing the turn after the hold failed in room {}", room.getRoomCode(), e);
        } finally {
            lock.unlock();
        }
    }

    // What the timer runs. An exception from a scheduled task is kept in its future, where
    // nobody looks: no log line, no next timer, and the match would hang on this turn.
    void onTurnTimer(long serial) {
        try {
            handleTurnTimeout(serial);
        } catch (RuntimeException e) {
            logger.error("Turn timeout failed in room {}, passing the turn on", room.getRoomCode(), e);
            try {
                passTurnAfterError(serial);
            } catch (RuntimeException again) {
                logger.error("Could not pass the turn in room {}", room.getRoomCode(), again);
            }
        }
    }

    // Only if that turn is still the current one; the failure may have come after the turn moved on.
    // Called from the timer thread without the lock held, so it takes it itself.
    private void passTurnAfterError(long serial) {
        lock.lock();
        try {
            if (gameOver || players.isEmpty() || serial != turnSerial) {
                return;
            }
            advanceTurn();
        } finally {
            lock.unlock();
        }
    }

    // Turn timer ran out: the turn is skipped. Nothing is rolled or moved for the player, and an
    // extra turn they had coming (from a 6) is lost; the next player goes.
    // cancel(false) can't stop a timeout that already started and is waiting for the lock,
    // so a timeout from an earlier turn is ignored here
    void handleTurnTimeout(long serial) {
        lock.lock();
        try {
            if (gameOver || players.isEmpty() || serial != turnSerial) {
                return;
            }

            Player current = getCurrentPlayer();
            logger.info("Turn timeout for player {} in room {}", current.getNickname(), room.getRoomCode());
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Time's up for " + current.getNickname() + ", turn skipped.");
            passTurnAfterHold(false); // advanceTurn also resets the 6s in a row
        } finally {
            lock.unlock();
        }
    }

    public void handlePlayerLeft(String nickname) {
        lock.lock();
        try {
            if (gameOver || players.isEmpty()) {
                return;
            }

            Player leavingPlayer = null;
            for (Player p : players) {
                if (p.getNickname().equalsIgnoreCase(nickname)) {
                    leavingPlayer = p;
                    break;
                }
            }

            if (leavingPlayer != null) {
                int leavingIndex = players.indexOf(leavingPlayer);
                boolean isCurrentTurn = (leavingIndex == currentTurnIndex);

                players.remove(leavingIndex);

                // one (or no) player still playing: rank them last and end
                if (activeCount() <= 1) {
                    endWithRanking();
                    return;
                }

                if (isCurrentTurn) {
                    // the next seat clockwise now has this index; skip it too if it's finished
                    currentTurnIndex = currentTurnIndex % players.size();
                    if (!isActive(players.get(currentTurnIndex))) {
                        currentTurnIndex = (currentTurnIndex - 1 + players.size()) % players.size();
                        advanceTurn();
                    } else {
                        startTurn();
                    }
                } else if (leavingIndex < currentTurnIndex) {
                    currentTurnIndex--;
                }
            }
        } finally {
            lock.unlock();
        }
    }

    // ends the match and cancels its timer; the shared scheduler keeps running for other games
    public void stop() {
        lock.lock();
        try {
            gameOver = true;
            if (turnTimer != null) {
                turnTimer.cancel(false);
            }
            if (passTimer != null) {
                passTimer.cancel(false);
            }
        } finally {
            lock.unlock();
        }
    }
}
