package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

public class GameRoomTest {

    private Room room;
    private GameRoom gameRoom;
    private ClientHandler aliceHandler;
    private ClientHandler bobHandler;
    // written by the game timer thread too, so a thread-safe list
    private final List<String> sentToAlice = new CopyOnWriteArrayList<>();
    private final List<String> sentToBob = new CopyOnWriteArrayList<>();

    @BeforeEach
    public void setUp() {
        aliceHandler = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "alice";
            }
            @Override
            public synchronized void sendMessage(String msg) {
                sentToAlice.add(msg);
            }
        };

        bobHandler = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "bob";
            }
            @Override
            public synchronized void sendMessage(String msg) {
                sentToBob.add(msg);
            }
        };

        room = new Room("TEST01", 4, aliceHandler);
        room.addMember(aliceHandler);
        room.addMember(bobHandler);

        gameRoom = new GameRoom(room);
        room.setActiveGame(gameRoom);
    }

    @AfterEach
    public void tearDown() {
        if (gameRoom != null) {
            gameRoom.stop();
        }
    }

    @Test
    public void testStartMatchAssignsColorsAndStartsTurn() {
        gameRoom.startMatch();

        assertEquals(2, gameRoom.getPlayers().size());
        Player p1 = gameRoom.getPlayers().get(0);
        Player p2 = gameRoom.getPlayers().get(1);

        assertEquals("alice", p1.getNickname());
        assertEquals("bob", p2.getNickname());
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());

        // Verify GAME_STARTED broadcast
        assertTrue(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_GAME_STARTED)));
        assertTrue(sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_GAME_STARTED)));

        // Verify TURN_CHANGED broadcast
        assertTrue(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|alice")));
    }

    @Test
    public void testBuildStateMessage() {
        gameRoom.startMatch();
        gameRoom.getDice().setFixedRoll(6);
        gameRoom.handleRoll(aliceHandler);
        gameRoom.handleMove(aliceHandler, "RED-0");

        // GAME_STATE|assignments|pawnSteps|turnNick|millisLeft|lastRoll
        String[] parts = gameRoom.buildStateMessage().split(Protocol.SEPARATOR_REGEX, -1);
        assertEquals(Protocol.CMD_GAME_STATE, parts[0]);
        assertEquals("alice:RED,bob:YELLOW", parts[1]);
        assertTrue(parts[2].contains("RED-0:1"));
        assertTrue(parts[2].contains("YELLOW-3:0"));
        assertEquals("alice", parts[3]); // a 6 gives an extra turn
        assertTrue(Long.parseLong(parts[4]) > 0);
        assertEquals("0", parts[5]); // new turn, not rolled yet
    }

    @Test
    public void testStaleTimeoutDoesNotPlayTheNextTurn() {
        gameRoom.startMatch(); // alice to play
        long aliceTurn = gameRoom.getTurnSerial();
        // alice rolls a 3 with everything in the yard: no move, the turn passes to bob
        gameRoom.getDice().setFixedRoll(3);
        gameRoom.handleRoll(aliceHandler);
        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        sentToAlice.clear();

        // alice's timer fired at the same moment and only gets the lock now
        gameRoom.handleTurnTimeout(aliceTurn);

        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToAlice.isEmpty(), "a timeout from an earlier turn must do nothing, got " + sentToAlice);
    }

    @Test
    public void testTimeoutThirdSixAnnouncesForfeit() throws InterruptedException {
        // a fresh game with a 1 second turn timer
        System.setProperty("game.turn.timeout.seconds", "1");
        GameRoom fastGame;
        try {
            fastGame = new GameRoom(room);
        } finally {
            System.clearProperty("game.turn.timeout.seconds");
        }
        gameRoom.stop();
        gameRoom = fastGame; // tearDown stops it
        room.setActiveGame(fastGame);

        fastGame.getDice().setFixedRoll(6);
        fastGame.startMatch();
        // two 6s by hand (each 6 gives an extra turn), then let the timer roll the third
        fastGame.handleRoll(aliceHandler);
        fastGame.handleMove(aliceHandler, "RED-0");
        fastGame.handleRoll(aliceHandler);
        fastGame.handleMove(aliceHandler, "RED-0");
        sentToAlice.clear();

        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline
                && sentToAlice.stream().noneMatch(m -> m.contains("Three consecutive 6s"))) {
            Thread.sleep(50);
        }

        assertTrue(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_SYSTEM) && m.contains("Three consecutive 6s")));
        assertEquals("bob", fastGame.getCurrentPlayer().getNickname());
    }

    @Test
    public void testTurnChangedSendsRemainingMillis() {
        gameRoom.startMatch();

        String turnMsg = sentToAlice.stream()
                .filter(m -> m.startsWith(Protocol.CMD_TURN_CHANGED))
                .findFirst()
                .orElseThrow();
        String[] parts = turnMsg.split(Protocol.SEPARATOR_REGEX, -1);
        assertEquals(3, parts.length);
        long expected = ConfigLoader.getInt("game.turn.timeout.seconds", GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS) * 1000L;
        assertEquals(expected, Long.parseLong(parts[2]));
    }

    @Test
    public void testDefaultTurnIsFifteenSeconds() throws Exception {
        assertEquals(15, GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS);

        // the shipped config.properties (repo root) agrees with the code default
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("..", "config.properties"))) {
            props.load(in);
        }
        assertEquals("15", props.getProperty("game.turn.timeout.seconds"));
    }

    @Test
    public void testNoLegalMovesAutoPassesTurn() {
        gameRoom.startMatch();
        sentToAlice.clear();
        sentToBob.clear();

        // Alice's turn. Force dice roll to 3 (all pawns in yard, no legal move)
        gameRoom.getDice().setFixedRoll(3);
        gameRoom.handleRoll(aliceHandler);

        // Turn should have auto-passed to Bob!
        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob")));
    }

    @Test
    public void testThreeSixesForfeitsTurn() {
        gameRoom.startMatch();
        gameRoom.getDice().setFixedRoll(6);

        // Alice roll 1 (rolls 6) -> legal moves available (can exit yard)
        gameRoom.handleRoll(aliceHandler);
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());
        // Alice executes move with RED-0
        gameRoom.handleMove(aliceHandler, "RED-0");
        // Extra turn granted! Alice still active
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());

        // Alice roll 2 (rolls 6) -> moves RED-0 again
        gameRoom.handleRoll(aliceHandler);
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());
        gameRoom.handleMove(aliceHandler, "RED-0");
        // Extra turn granted! Alice still active
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());

        // Alice roll 3 (rolls 6 for 3rd consecutive time) -> forfeited!
        sentToAlice.clear();
        sentToBob.clear();
        gameRoom.handleRoll(aliceHandler);

        // Turn must pass to Bob!
        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToAlice.stream().anyMatch(m -> m.contains("Three consecutive 6s")));
        assertTrue(sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob")));
    }
}
