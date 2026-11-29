package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The host starts a game at the same moment someone joins. Whichever wins, the joiner must
 * get ROOM_JOINED first and then exactly one way into the game: GAME_STARTED (joined first)
 * or GAME_STATE (joined after), never both and never game messages before ROOM_JOINED.
 */
class JoinOrderTest {

    private static final int ROUNDS = 40;
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private TestServer testServer;
    private ChatServer server;

    @BeforeEach
    void startServer() {
        testServer = new TestServer();
        server = testServer.server;
    }

    @AfterEach
    void stopServer() {
        testServer.close();
    }

    @Test
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("JOIN racing START_GAME: joiner gets ROOM_JOINED first, then GAME_STARTED or GAME_STATE once")
    void joinRacingStartGameKeepsOrder() throws IOException {
        for (int round = 0; round < ROUNDS; round++) {
            try (TestClient host = testServer.connect();
                 TestClient other = testServer.connect();
                 TestClient joiner = testServer.connect()) {
                host.nick("host");
                other.nick("other");
                joiner.nick("joiner");
                String code = host.create(4);
                other.join(code);
                host.readUntil(Protocol.CMD_MEMBER_JOINED);

                // fire both without waiting for either
                joiner.send(Protocol.CMD_JOIN + Protocol.SEPARATOR + code);
                host.send(Protocol.CMD_START_GAME);

                assertTrue(joiner.readLine().startsWith(Protocol.CMD_ROOM_JOINED),
                        "round " + round + ": first line to the joiner must be ROOM_JOINED");

                String first;
                do {
                    first = joiner.readLine();
                } while (!isGameEntry(first));

                // LIST's reply marks the end: anything queued before it has arrived by then
                joiner.send(Protocol.CMD_LIST);
                List<String> lines = new ArrayList<>();
                String line;
                while (!(line = joiner.readLine()).startsWith(Protocol.CMD_MEMBERS)) {
                    lines.add(line);
                }
                long extra = lines.stream().filter(JoinOrderTest::isGameEntry).count();
                assertEquals(0, extra, "round " + round + ": after " + first + " also got " + lines);
            }
            TestClient.await(() -> server.getNicknameMap().isEmpty(), TIMEOUT, "round " + round + ": cleanup stuck");
        }
    }

    private static boolean isGameEntry(String line) {
        return line.startsWith(Protocol.CMD_GAME_STARTED) || line.startsWith(Protocol.CMD_GAME_STATE);
    }
}
