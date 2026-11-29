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
            public void sendMessage(String msg) {
                sentToAlice.add(msg);
            }
        };

        bobHandler = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "bob";
            }
            @Override
            public void sendMessage(String msg) {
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
    public void testTimeoutBeforeRollingSkipsTheTurn() {
        gameRoom.getDice().setFixedRoll(6); // a roll would bring a pawn out: none must happen
        gameRoom.startMatch();
        sentToBob.clear();

        // what the turn timer runs when it fires (called directly: no waiting for the clock)
        gameRoom.onTurnTimer(gameRoom.getTurnSerial());

        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertNoRollOrMove(sentToBob);
        assertTrue(sentToBob.contains(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Time's up for alice, turn skipped."), "got " + sentToBob);
        assertTrue(gameRoom.getPlayers().get(0).getPawns().stream().allMatch(Pawn::isInYard));
    }

    @Test
    public void testTimeoutAfterRollingSkipsTheMoveAndTheExtraTurn() {
        gameRoom.getDice().setFixedRoll(6);
        gameRoom.startMatch();
        gameRoom.handleRoll(aliceHandler); // a 6: four pawns could come out, alice doesn't pick
        sentToBob.clear();

        gameRoom.onTurnTimer(gameRoom.getTurnSerial());

        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname(), "the 6's extra turn is lost");
        assertNoRollOrMove(sentToBob);
        assertTrue(gameRoom.getPlayers().get(0).getPawns().stream().allMatch(Pawn::isInYard));
        // a late MOVE_PAWN from alice is refused
        sentToAlice.clear();
        gameRoom.handleMove(aliceHandler, "RED-0");
        assertTrue(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_ERR)));
    }

    @Test
    public void testTimeoutClearsTheSixesInARow() {
        gameRoom.getDice().setFixedRoll(6);
        gameRoom.startMatch();
        // two 6s by hand, each with its extra turn, then alice runs out of time
        gameRoom.handleRoll(aliceHandler);
        gameRoom.handleMove(aliceHandler, "RED-0");
        gameRoom.handleRoll(aliceHandler);
        gameRoom.handleMove(aliceHandler, "RED-0");
        gameRoom.onTurnTimer(gameRoom.getTurnSerial());
        gameRoom.onTurnTimer(gameRoom.getTurnSerial()); // bob too
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());
        sentToAlice.clear();

        gameRoom.handleRoll(aliceHandler); // a fresh first 6, not a third

        assertFalse(sentToAlice.stream().anyMatch(m -> m.contains("Three consecutive 6s")), "got " + sentToAlice);
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());
    }

    private static void assertNoRollOrMove(List<String> sent) {
        assertFalse(sent.stream().anyMatch(m -> m.startsWith(Protocol.CMD_DICE_RESULT)
                || m.startsWith(Protocol.CMD_PAWN_MOVED)), "a timeout never rolls or moves, got " + sent);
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

    @Test
    public void testSingleBoardPawnAutoMovesWhenValid() {
        gameRoom.startMatch();
        Player alice = gameRoom.getPlayers().get(0);
        Pawn pawn = alice.getPawns().get(0);
        pawn.setSteps(5); // only RED-0 is on the board; RED-1..3 in yard

        sentToAlice.clear();
        sentToBob.clear();
        gameRoom.getDice().setFixedRoll(4);
        gameRoom.handleRoll(aliceHandler);

        assertEquals(9, pawn.getSteps());
        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToAlice.stream().anyMatch(m -> m.equals(Protocol.CMD_PAWN_MOVED + "|RED-0|9")));
        assertFalse(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_VALID_MOVES)));
        assertTrue(sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob")));
    }

    @Test
    public void testSingleBoardPawnInvalidMovePassesTurn() {
        gameRoom.startMatch();
        Player alice = gameRoom.getPlayers().get(0);
        Pawn pawn = alice.getPawns().get(0);
        pawn.setSteps(56); // needs 2 to finish; other 3 in yard

        sentToAlice.clear();
        sentToBob.clear();
        gameRoom.getDice().setFixedRoll(4);
        gameRoom.handleRoll(aliceHandler);

        assertEquals(56, pawn.getSteps());
        assertEquals("bob", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToAlice.contains(Protocol.CMD_VALID_MOVES + "|"));
        assertFalse(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_PAWN_MOVED)));
    }

    @Test
    public void testSingleBoardPawnWithYardPawnsDoesNotAutoMoveOnSix() {
        gameRoom.startMatch();
        Player alice = gameRoom.getPlayers().get(0);
        Pawn pawn = alice.getPawns().get(0);
        pawn.setSteps(5); // RED-1..3 still in yard

        sentToAlice.clear();
        gameRoom.getDice().setFixedRoll(6);
        gameRoom.handleRoll(aliceHandler);

        assertEquals(5, pawn.getSteps());
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname());
        assertTrue(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_VALID_MOVES + "|RED-0,RED-1")));
        assertFalse(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_PAWN_MOVED)));
    }

    @Test
    public void testSingleBoardPawnAutoMovesOnSixWhenOthersFinished() {
        gameRoom.startMatch();
        Player alice = gameRoom.getPlayers().get(0);
        alice.getPawns().get(0).setSteps(58);
        alice.getPawns().get(1).setSteps(58);
        alice.getPawns().get(2).setSteps(58);
        Pawn last = alice.getPawns().get(3);
        last.setSteps(10); // only active pawn on the board

        sentToAlice.clear();
        gameRoom.getDice().setFixedRoll(6);
        gameRoom.handleRoll(aliceHandler);

        assertEquals(16, last.getSteps());
        assertEquals("alice", gameRoom.getCurrentPlayer().getNickname()); // extra turn from 6
        assertTrue(sentToAlice.stream().anyMatch(m -> m.equals(Protocol.CMD_PAWN_MOVED + "|RED-3|16")));
    }

    @Test
    public void testMultipleBoardPawnsDoNotAutoMoveEvenWithOneLegalMove() {
        gameRoom.startMatch();
        Player alice = gameRoom.getPlayers().get(0);
        alice.getPawns().get(0).setSteps(6);
        alice.getPawns().get(1).setSteps(4); // blocked from moving by 2 onto RED-0

        sentToAlice.clear();
        gameRoom.getDice().setFixedRoll(2);
        gameRoom.handleRoll(aliceHandler);

        assertEquals(6, alice.getPawns().get(0).getSteps());
        assertEquals(4, alice.getPawns().get(1).getSteps());
        assertTrue(sentToAlice.contains(Protocol.CMD_VALID_MOVES + "|RED-0"));
        assertFalse(sentToAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_PAWN_MOVED)));
    }
}
