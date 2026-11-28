package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The fixed-dice debug setting: off in the shipped config, and announced to every player when on.
 */
public class TestDiceTest {

    private static final String KEY = "game.dice.fixed.value";
    private GameRoom game;

    @AfterEach
    public void tearDown() {
        System.clearProperty(KEY);
        if (game != null) {
            game.stop();
        }
    }

    private List<String> startGame() {
        List<String> sink = new CopyOnWriteArrayList<>();
        ClientHandler alice = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "alice";
            }

            @Override
            public synchronized void sendMessage(String msg) {
                sink.add(msg);
            }
        };
        ClientHandler bob = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "bob";
            }
        };
        Room room = new Room("DICE01", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.startMatch();
        return sink;
    }

    @Test
    public void testShippedConfigHasRandomDice() throws Exception {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("..", "config.properties"))) {
            props.load(in);
        }
        assertEquals("0", props.getProperty(KEY));
    }

    @Test
    public void testNoBadgeWithRandomDice() {
        System.clearProperty(KEY);
        assertEquals(0, Dice.configuredFixedValue());
        assertNull(GameRoom.testDiceMessage());
        assertTrue(startGame().stream().noneMatch(m -> m.startsWith(Protocol.CMD_TEST_DICE)));
    }

    @Test
    public void testFixedDiceAnnouncedToPlayers() {
        System.setProperty(KEY, "6");
        assertEquals(6, Dice.configuredFixedValue());
        assertEquals(6, new Dice().roll());

        List<String> sink = startGame();
        int started = sink.indexOf(sink.stream().filter(m -> m.startsWith(Protocol.CMD_GAME_STARTED)).findFirst().orElseThrow());
        assertEquals(Protocol.CMD_TEST_DICE + "|6", sink.get(started + 1), "TEST_DICE follows GAME_STARTED");
    }

    @Test
    public void testOutOfRangeValueMeansRandom() {
        System.setProperty(KEY, "9");
        assertEquals(0, Dice.configuredFixedValue());
        assertNull(GameRoom.testDiceMessage());
    }
}
