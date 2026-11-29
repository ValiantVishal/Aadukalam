package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

// A turn that ends without a move is held on screen before TURN_CHANGED goes out.
class GameHoldTest {

    private static final long DICE_MS = 40;
    private static final long HOLD_MS = 120;
    private static final long WAIT_LIMIT_MS = 3000;

    private final List<String> sentToAlice = new CopyOnWriteArrayList<>();
    private final List<String> sentToBob = new CopyOnWriteArrayList<>();
    private ClientHandler alice;
    private GameRoom game;

    private static ClientHandler player(String nick, List<String> inbox) {
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return nick;
            }

            @Override
            public void sendMessage(String msg) {
                inbox.add(msg);
            }
        };
    }

    @BeforeEach
    void setUp() {
        alice = player("alice", sentToAlice);
        ClientHandler bob = player("bob", sentToBob);
        Room room = new Room("TEST01", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.setPassHold(DICE_MS, HOLD_MS);
    }

    @AfterEach
    void tearDown() {
        game.stop();
    }

    // waits (with a limit) until it's bob's turn; returns how long that took
    private long msUntilBobsTurn(long startNanos) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_LIMIT_MS);
        while (!"bob".equals(game.getCurrentPlayer().getNickname())) {
            assertTrue(System.nanoTime() < deadline, "the turn never passed");
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(2));
        }
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private boolean bobsTurnAnnounced() {
        return sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob|"));
    }

    @Test
    @DisplayName("No legal move: the turn passes only after the die animation and the hold")
    void noMoveHoldsTheTurn() {
        game.getDice().setFixedRoll(3); // all pawns in the yard: no move
        game.startMatch();
        sentToBob.clear();
        long start = System.nanoTime();
        game.handleRoll(alice);

        assertTrue(sentToBob.contains(Protocol.CMD_VALID_MOVES + Protocol.SEPARATOR), "no moves is shown at once");
        assertEquals("alice", game.getCurrentPlayer().getNickname(), "the die stays with alice for now");
        assertFalse(bobsTurnAnnounced());

        // alice can't act during the hold
        sentToAlice.clear();
        game.handleRoll(alice);
        assertTrue(sentToAlice.contains(Protocol.CMD_ERR + Protocol.SEPARATOR + "Your turn is over."), "got " + sentToAlice);

        long took = msUntilBobsTurn(start);
        assertTrue(took >= DICE_MS + HOLD_MS, "passed after " + took + " ms");
        assertTrue(bobsTurnAnnounced());
        // bob's timer starts now, with the full time
        String turn = sentToBob.stream().filter(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob|")).findFirst().orElseThrow();
        assertEquals(GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS * 1000L, Long.parseLong(turn.split(Protocol.SEPARATOR_REGEX)[2]));
    }

    @Test
    @DisplayName("Three 6s: the forfeit is held the same way")
    void threeSixesHeld() {
        game.getDice().setFixedRoll(6);
        game.startMatch();
        game.handleRoll(alice);
        game.handleMove(alice, "RED-0");
        game.handleRoll(alice);
        game.handleMove(alice, "RED-0");
        sentToBob.clear();
        long start = System.nanoTime();
        game.handleRoll(alice); // the third 6

        assertTrue(sentToBob.stream().anyMatch(m -> m.contains("Three consecutive 6s")));
        assertEquals("alice", game.getCurrentPlayer().getNickname());
        assertTrue(msUntilBobsTurn(start) >= DICE_MS + HOLD_MS);
    }

    @Test
    @DisplayName("Time's up: the skip is held, without the die animation")
    void timeoutHeld() {
        game.startMatch();
        sentToBob.clear();
        long start = System.nanoTime();
        game.handleTurnTimeout(game.getTurnSerial());

        assertTrue(sentToBob.contains(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Time's up for alice, turn skipped."));
        assertEquals("alice", game.getCurrentPlayer().getNickname());
        long took = msUntilBobsTurn(start);
        assertTrue(took >= HOLD_MS, "passed after " + took + " ms");
    }

    @Test
    @DisplayName("A hold that outlives its turn (the game stopped) does nothing")
    void staleHoldIgnored() {
        game.getDice().setFixedRoll(3);
        game.startMatch();
        game.handleRoll(alice);
        long serial = game.getTurnSerial();
        game.stop();
        sentToBob.clear();
        game.onPassTimer(serial);
        assertFalse(bobsTurnAnnounced());
    }
}
