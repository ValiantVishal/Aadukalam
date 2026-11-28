package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Seats by player count (two players sit diagonally opposite) and clockwise turn order.
 */
public class GameSeatingTest {

    private GameRoom game;

    @AfterEach
    public void tearDown() {
        if (game != null) {
            game.stop();
        }
    }

    private static ClientHandler handler(String name) {
        List<String> sink = new CopyOnWriteArrayList<>();
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return name;
            }

            @Override
            public synchronized void sendMessage(String msg) {
                sink.add(msg);
            }
        };
    }

    private List<ClientHandler> startGame(String... names) {
        List<ClientHandler> handlers = new ArrayList<>();
        for (String n : names) {
            handlers.add(handler(n));
        }
        Room room = new Room("SEAT01", 8, handlers.get(0));
        handlers.forEach(room::addMember);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.startMatch();
        return handlers;
    }

    private List<PlayerColor> seats() {
        return game.getPlayers().stream().map(Player::getColor).toList();
    }

    // rolling a 3 with everyone in the yard has no legal move, so the turn auto-passes
    private String passTurn(List<ClientHandler> handlers) {
        String current = game.getCurrentPlayer().getNickname();
        ClientHandler h = handlers.stream().filter(x -> x.getNickname().equals(current)).findFirst().orElseThrow();
        game.getDice().setFixedRoll(3);
        game.handleRoll(h);
        return game.getCurrentPlayer().getNickname();
    }

    @Test
    @DisplayName("Two players sit diagonally opposite: red and yellow")
    public void testTwoPlayersAreRedAndYellow() {
        List<ClientHandler> h = startGame("alice", "bob");
        assertEquals(List.of(PlayerColor.RED, PlayerColor.YELLOW), seats());
        assertEquals("alice", game.getCurrentPlayer().getNickname());
        assertEquals("bob", passTurn(h));
        assertEquals("alice", passTurn(h));
    }

    @Test
    @DisplayName("Three players are red, green, yellow, turns clockwise")
    public void testThreePlayersSkipBlue() {
        List<ClientHandler> h = startGame("alice", "bob", "carol");
        assertEquals(List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW), seats());
        assertEquals("bob", passTurn(h));
        assertEquals("carol", passTurn(h));
        assertEquals("alice", passTurn(h));
    }

    @Test
    @DisplayName("Four players use all colors, turns clockwise red, green, yellow, blue")
    public void testFourPlayersClockwise() {
        List<ClientHandler> h = startGame("alice", "bob", "carol", "dave");
        assertEquals(List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE), seats());
        assertEquals("bob", passTurn(h));
        assertEquals("carol", passTurn(h));
        assertEquals("dave", passTurn(h));
        assertEquals("alice", passTurn(h));
    }

    @Test
    @DisplayName("Members after the 4th don't get a seat")
    public void testFifthMemberWatches() {
        startGame("alice", "bob", "carol", "dave", "erin");
        assertEquals(4, game.getPlayers().size());
        assertTrue(game.getPlayers().stream().noneMatch(p -> p.getNickname().equals("erin")));
    }
}
