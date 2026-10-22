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

/**
 * Manages an active Ludo match for a private room.
 * Handles player color assignments, turn rotation, dice rolls,
 * move validation, turn deadlines, and game-over state.
 */
public class GameRoom {

    private static final Logger logger = LoggerFactory.getLogger(GameRoom.class);

    private final Room room;
    private final List<Player> players = new ArrayList<>();
    private final Map<String, ClientHandler> playerClients = new ConcurrentHashMap<>();
    private final RuleEngine ruleEngine = new RuleEngine();
    private final Dice dice = new Dice();

    private final ScheduledExecutorService timerExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "game-timer-thread");
        t.setDaemon(true);
        return t;
    });

    private int currentTurnIndex = 0;
    private int consecutiveSixes = 0;
    private int lastRoll = 0;
    private boolean rollDoneThisTurn = false;
    private List<Pawn> currentLegalMoves = new ArrayList<>();
    private long turnDeadlineEpochMillis = 0;
    private ScheduledFuture<?> turnTimeoutFuture;
    private volatile boolean gameOver = false;

    private final int turnTimeoutSeconds;

    public GameRoom(Room room) {
        this.room = room;
        this.turnTimeoutSeconds = ConfigLoader.getInt("game.turn.timeout.seconds", 20);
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

    /**
     * Initializes player color assignments and broadcasts GAME_STARTED to all room members.
     */
    public synchronized void startMatch() {
        List<ClientHandler> members = room.getMembers();
        if (members.size() < 2) {
            room.broadcast(Protocol.CMD_ERR + Protocol.SEPARATOR + "Need at least 2 members to start game.");
            return;
        }

        PlayerColor[] availableColors = PlayerColor.values();
        players.clear();
        playerClients.clear();

        List<String> assignmentPairs = new ArrayList<>();
        for (int i = 0; i < members.size() && i < availableColors.length; i++) {
            ClientHandler member = members.get(i);
            PlayerColor color = availableColors[i];
            Player player = new Player(member.getNickname(), color);
            players.add(player);
            playerClients.put(member.getNickname().toLowerCase(), member);
            assignmentPairs.add(member.getNickname() + ":" + color.name());
        }

        String assignmentsCsv = String.join(",", assignmentPairs);
        logger.info("Match started in room {}: {}", room.getRoomCode(), assignmentsCsv);
        room.broadcast(Protocol.CMD_GAME_STARTED + Protocol.SEPARATOR + assignmentsCsv);

        currentTurnIndex = 0;
        consecutiveSixes = 0;
        startTurn();
    }

    /**
     * Starts a turn for the player at currentTurnIndex.
     */
    private synchronized void startTurn() {
        if (gameOver || players.isEmpty()) {
            return;
        }

        rollDoneThisTurn = false;
        lastRoll = 0;
        currentLegalMoves.clear();

        Player current = players.get(currentTurnIndex);
        turnDeadlineEpochMillis = System.currentTimeMillis() + (turnTimeoutSeconds * 1000L);

        room.broadcast(Protocol.CMD_TURN_CHANGED + Protocol.SEPARATOR + current.getNickname() + Protocol.SEPARATOR + turnDeadlineEpochMillis);

        // Cancel any pending turn timeout and schedule new 20-second timer
        if (turnTimeoutFuture != null) {
            turnTimeoutFuture.cancel(false);
        }
        turnTimeoutFuture = timerExecutor.schedule(this::handleTurnTimeout, turnTimeoutSeconds, TimeUnit.SECONDS);
    }

    /**
     * Handles ROLL_DICE command from the active player.
     */
    public synchronized void handleRoll(ClientHandler client) {
        if (gameOver) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "The game has already ended.");
            return;
        }

        Player current = getCurrentPlayer();
        if (current == null || !current.getNickname().equalsIgnoreCase(client.getNickname())) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Not your turn to roll.");
            return;
        }

        if (rollDoneThisTurn) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You have already rolled this turn.");
            return;
        }

        int roll = dice.roll();
        lastRoll = roll;
        rollDoneThisTurn = true;

        room.broadcast(Protocol.CMD_DICE_RESULT + Protocol.SEPARATOR + current.getNickname() + Protocol.SEPARATOR + roll);

        if (roll == 6) {
            consecutiveSixes++;
            if (consecutiveSixes == 3) {
                // Three consecutive 6s forfeits the turn
                room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Three consecutive 6s rolled! Turn forfeited for " + current.getNickname() + ".");
                room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR);
                advanceTurn();
                return;
            }
        } else {
            consecutiveSixes = 0;
        }

        currentLegalMoves = ruleEngine.getLegalMoves(current, roll, players);

        if (currentLegalMoves.isEmpty()) {
            room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR);
            // No legal moves available: automatically pass turn to next player
            advanceTurn();
        } else {
            String movesCsv = currentLegalMoves.stream().map(Pawn::getId).collect(Collectors.joining(","));
            room.broadcast(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR + movesCsv);
            // Wait for player to send MOVE_PAWN (even if exactly 1 legal move, for consistent UI flow)
        }
    }

    /**
     * Handles MOVE_PAWN|<pawnId> command from the active player.
     */
    public synchronized void handleMove(ClientHandler client, String pawnId) {
        if (gameOver) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "The game has already ended.");
            return;
        }

        Player current = getCurrentPlayer();
        if (current == null || !current.getNickname().equalsIgnoreCase(client.getNickname())) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Not your turn to move.");
            return;
        }

        if (!rollDoneThisTurn) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You must roll the dice first.");
            return;
        }

        Pawn targetPawn = null;
        for (Pawn p : currentLegalMoves) {
            if (p.getId().equalsIgnoreCase(pawnId.trim())) {
                targetPawn = p;
                break;
            }
        }

        if (targetPawn == null) {
            client.sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Invalid move for pawn " + pawnId);
            return;
        }

        executeMoveInternal(current, targetPawn);
    }

    /**
     * Executes pawn movement, broadcasts state updates, and routes next turn or win.
     */
    private synchronized void executeMoveInternal(Player player, Pawn pawn) {
        if (turnTimeoutFuture != null) {
            turnTimeoutFuture.cancel(false);
        }

        RuleEngine.MoveResult result = ruleEngine.applyMove(player, pawn, lastRoll, players);

        room.broadcast(Protocol.CMD_PAWN_MOVED + Protocol.SEPARATOR + pawn.getId() + Protocol.SEPARATOR + result.getNewSteps());

        for (Pawn captured : result.getCapturedPawns()) {
            room.broadcast(Protocol.CMD_PAWN_CAPTURED + Protocol.SEPARATOR + captured.getId() + Protocol.SEPARATOR + pawn.getId());
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + player.getNickname() + " captured " + captured.getColor().getDisplayName() + "'s pawn (" + captured.getId() + ")!");
        }

        if (result.isGameWon()) {
            gameOver = true;
            room.broadcast(Protocol.CMD_GAME_OVER + Protocol.SEPARATOR + player.getNickname());
            logger.info("Game over in room {}: {} won!", room.getRoomCode(), player.getNickname());
            return;
        }

        if (result.isExtraTurn()) {
            if (lastRoll != 6) {
                consecutiveSixes = 0; // Reset streak if extra turn was from capture/finish
            }
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + player.getNickname() + " earned an extra turn!");
            startTurn(); // Same player rolls again
        } else {
            advanceTurn();
        }
    }

    /**
     * Advances to the next player's turn in circular order.
     */
    private synchronized void advanceTurn() {
        if (turnTimeoutFuture != null) {
            turnTimeoutFuture.cancel(false);
        }
        consecutiveSixes = 0;
        currentTurnIndex = (currentTurnIndex + 1) % players.size();
        startTurn();
    }

    /**
     * Handles turn expiration (20s timeout).
     * If the player hasn't rolled, auto-rolls. If moves exist, auto-picks the first legal move.
     */
    private synchronized void handleTurnTimeout() {
        if (gameOver || players.isEmpty()) {
            return;
        }

        Player current = getCurrentPlayer();
        logger.info("Turn timeout for player {} in room {}", current.getNickname(), room.getRoomCode());
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Turn timed out for " + current.getNickname() + ".");

        if (!rollDoneThisTurn) {
            // Auto-roll on timeout
            int roll = dice.roll();
            lastRoll = roll;
            rollDoneThisTurn = true;
            room.broadcast(Protocol.CMD_DICE_RESULT + Protocol.SEPARATOR + current.getNickname() + Protocol.SEPARATOR + roll);

            if (roll == 6) {
                consecutiveSixes++;
                if (consecutiveSixes == 3) {
                    advanceTurn();
                    return;
                }
            } else {
                consecutiveSixes = 0;
            }

            currentLegalMoves = ruleEngine.getLegalMoves(current, roll, players);
            if (currentLegalMoves.isEmpty()) {
                advanceTurn();
            } else {
                executeMoveInternal(current, currentLegalMoves.get(0));
            }
        } else if (!currentLegalMoves.isEmpty()) {
            // Auto-pick first legal move
            executeMoveInternal(current, currentLegalMoves.get(0));
        } else {
            advanceTurn();
        }
    }

    /**
     * Handles player leaving or disconnecting during an active game.
     */
    public synchronized void handlePlayerLeft(String nickname) {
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
            playerClients.remove(nickname.toLowerCase());

            if (players.size() < 2) {
                gameOver = true;
                if (turnTimeoutFuture != null) {
                    turnTimeoutFuture.cancel(false);
                }
                Player winner = !players.isEmpty() ? players.get(0) : null;
                if (winner != null) {
                    room.broadcast(Protocol.CMD_GAME_OVER + Protocol.SEPARATOR + winner.getNickname());
                }
                return;
            }

            if (isCurrentTurn) {
                currentTurnIndex = currentTurnIndex % players.size();
                startTurn();
            } else if (leavingIndex < currentTurnIndex) {
                currentTurnIndex--;
            }
        }
    }

    public void stop() {
        gameOver = true;
        if (turnTimeoutFuture != null) {
            turnTimeoutFuture.cancel(false);
        }
        timerExecutor.shutdownNow();
    }
}
