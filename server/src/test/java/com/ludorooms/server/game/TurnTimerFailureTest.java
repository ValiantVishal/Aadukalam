package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class TurnTimerFailureTest {

    private GameRoom game;

    @AfterEach
    void tearDown() {
        if (game != null) {
            game.stop();
        }
    }

    @Test
    @DisplayName("If the turn timeout throws, the error is caught and the turn still moves on")
    void timeoutErrorPassesTheTurn() {
        List<String> sentToBob = new CopyOnWriteArrayList<>();
        AtomicBoolean failOnce = new AtomicBoolean(true);
        ClientHandler alice = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "alice";
            }

            @Override
            public void sendMessage(String msg) {
                // blow up in the middle of handleTurnTimeout, once
                if (msg.contains("timed out") && failOnce.getAndSet(false)) {
                    throw new IllegalStateException("simulated failure");
                }
            }
        };
        ClientHandler bob = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "bob";
            }

            @Override
            public void sendMessage(String msg) {
                sentToBob.add(msg);
            }
        };
        Room room = new Room("TEST01", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        game.startMatch();
        assertEquals("alice", game.getCurrentPlayer().getNickname());
        sentToBob.clear();

        assertDoesNotThrow(() -> game.onTurnTimer(game.getTurnSerial()));

        assertFalse(failOnce.get(), "the simulated failure happened");
        assertEquals("bob", game.getCurrentPlayer().getNickname());
        assertTrue(sentToBob.stream().anyMatch(m -> m.startsWith(Protocol.CMD_TURN_CHANGED + "|bob|")),
                "everyone hears about the next turn: " + sentToBob);
    }

    @Test
    @DisplayName("A timer error for an old turn doesn't skip the current one")
    void staleTimerErrorDoesNothing() {
        ClientHandler alice = quiet("alice");
        ClientHandler bob = quiet("bob");
        Room room = new Room("TEST01", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        game.startMatch();
        long oldTurn = game.getTurnSerial();
        game.getDice().setFixedRoll(3); // all pawns in the yard: no move, turn passes to bob
        game.handleRoll(alice);
        assertEquals("bob", game.getCurrentPlayer().getNickname());

        game.onTurnTimer(oldTurn);

        assertEquals("bob", game.getCurrentPlayer().getNickname());
    }

    private static ClientHandler quiet(String nick) {
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return nick;
            }

            @Override
            public void sendMessage(String msg) {
            }
        };
    }
}
