package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.BoardGeometry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rankings: a player who gets all 4 pawns home takes the next place and sits out;
 * the game continues until one player is left, who takes the last place.
 */
public class GameRankingTest {

    private GameRoom game;
    private Room room;
    private final List<String> broadcast = new CopyOnWriteArrayList<>(); // what the first player received
    private final List<ClientHandler> handlers = new ArrayList<>();

    @AfterEach
    public void tearDown() {
        if (game != null) {
            game.stop();
        }
    }

    private ClientHandler handler(String name, List<String> sink) {
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return name;
            }

            @Override
            public synchronized void sendMessage(String msg) {
                if (sink != null) {
                    sink.add(msg);
                }
            }
        };
    }

    private void start(String... names) {
        for (int i = 0; i < names.length; i++) {
            handlers.add(handler(names[i], i == 0 ? broadcast : null));
        }
        room = new Room("RANK01", 8, handlers.get(0));
        handlers.forEach(room::addMember);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.startMatch();
    }

    private ClientHandler h(String name) {
        return handlers.stream().filter(x -> x.getNickname().equals(name)).findFirst().orElseThrow();
    }

    private Player player(String name) {
        return game.getPlayers().stream().filter(p -> p.getNickname().equals(name)).findFirst().orElseThrow();
    }

    // three pawns home and the last one a step away; with a fixed roll of 1 its only move finishes it
    private void finishNow(String name) {
        Player p = player(name);
        assertEquals(name, game.getCurrentPlayer().getNickname(), "test setup: it must be " + name + "'s turn");
        for (int i = 0; i < 3; i++) {
            p.getPawns().get(i).setSteps(BoardGeometry.STEPS_TO_FINISH);
        }
        Pawn last = p.getPawns().get(3);
        last.setSteps(BoardGeometry.STEPS_TO_FINISH - 1);
        game.getDice().setFixedRoll(1);
        game.handleRoll(h(name));
        game.handleMove(h(name), last.getId());
    }

    // a 3 with everyone else in the yard has no legal move, so the turn passes
    private String passTurn() {
        String current = game.getCurrentPlayer().getNickname();
        game.getDice().setFixedRoll(3);
        game.handleRoll(h(current));
        return game.getCurrentPlayer().getNickname();
    }

    private boolean sent(String message) {
        return broadcast.contains(message);
    }

    @Test
    @DisplayName("With 3 players the game continues after 1st place, and the finished player is skipped")
    public void testFirstPlaceThenGameContinues() {
        start("alice", "bob", "carol");
        finishNow("alice");

        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|alice|1"));
        assertFalse(game.isGameOver());
        assertEquals("bob", game.getCurrentPlayer().getNickname(), "no extra turn once finished");
        assertEquals("carol", passTurn());
        assertEquals("bob", passTurn(), "alice is skipped from now on");
    }

    @Test
    @DisplayName("When only one player is left they get the last place and the game ends")
    public void testLastPlayerGetsLastPlace() {
        start("alice", "bob", "carol");
        finishNow("alice");
        finishNow("bob");

        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|bob|2"));
        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|carol|3"));
        assertTrue(sent(Protocol.CMD_GAME_OVER + "|alice"));
        assertTrue(game.isGameOver());
        assertEquals(List.of("alice", "bob", "carol"), game.getFinishOrder());
    }

    @Test
    @DisplayName("With 2 players the game ends when the first one finishes")
    public void testTwoPlayersEndAtFirstFinish() {
        start("alice", "bob");
        finishNow("alice");

        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|alice|1"));
        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|bob|2"));
        assertTrue(sent(Protocol.CMD_GAME_OVER + "|alice"));
        assertTrue(game.isGameOver());
    }

    @Test
    @DisplayName("If players leave until one is still playing, that player is ranked and the game ends")
    public void testLeaverEndsRanking() {
        start("alice", "bob", "carol");
        finishNow("alice");          // alice 1st, bob to play
        game.handlePlayerLeft("bob"); // only carol still playing

        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|carol|2"));
        assertTrue(sent(Protocol.CMD_GAME_OVER + "|alice"));
        assertEquals(List.of("alice", "carol"), game.getFinishOrder());
    }

    @Test
    @DisplayName("Everyone else leaving before anyone finishes makes the last player 1st")
    public void testEveryoneLeavesBeforeAFinish() {
        start("alice", "bob");
        game.handlePlayerLeft("bob");

        assertTrue(sent(Protocol.CMD_PLAYER_FINISHED + "|alice|1"));
        assertTrue(sent(Protocol.CMD_GAME_OVER + "|alice"));
    }

    @Test
    @DisplayName("GAME_STATE lists the places decided so far")
    public void testStateIncludesPlaces() {
        start("alice", "bob", "carol");
        finishNow("alice");

        String[] parts = game.buildStateMessage().split(Protocol.SEPARATOR_REGEX, -1);
        assertEquals(7, parts.length);
        assertEquals("alice:1", parts[6]);
    }
}
