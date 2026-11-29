package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real TCP against a server on a free port. Every wait is for a specific message, with the
 * TestClient read timeout as the limit; nothing sleeps.
 */
class IntegrationTest {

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
    @DisplayName("TCP Integration: Client should connect, set nickname, create room, and receive room code")
    void testTcpCreateRoomFlow() throws IOException {
        try (TestClient c = testServer.connect()) {
            c.nick("alice");

            c.send("CREATE|8");
            String created = c.readUntil(Protocol.CMD_ROOM_CREATED);
            assertEquals(Protocol.ROOM_CODE_LENGTH, created.split(Protocol.SEPARATOR_REGEX)[1].length());

            // ROOM_JOINED|code|host|members|capacity
            String[] joined = c.readUntil(Protocol.CMD_ROOM_JOINED).split(Protocol.SEPARATOR_REGEX, -1);
            assertEquals(5, joined.length);
            assertEquals("8", joined[4]);
        }
    }

    @Test
    @DisplayName("TCP Integration: Two clients chat in room and host kicks second member")
    void testTcpChatAndKickFlow() throws IOException {
        try (TestClient alice = testServer.connect(); TestClient bob = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);
            bob.nick("bob");
            bob.join(code);
            alice.readUntil(Protocol.CMD_MEMBER_JOINED);

            bob.send("CHAT|Hello Alice!");
            assertTrue(alice.readUntil(Protocol.CMD_CHAT).contains("Hello Alice!"));
            assertTrue(bob.readUntil(Protocol.CMD_CHAT).contains("Hello Alice!"));

            alice.send("KICK|bob");
            bob.readUntil(Protocol.CMD_KICKED);
            assertEquals(Protocol.CMD_MEMBER_LEFT + "|bob", alice.readUntil(Protocol.CMD_MEMBER_LEFT));
        }
    }

    @Test
    @DisplayName("TCP Integration: the server cuts chat to MAX_CHAT_LENGTH, whatever the client sends")
    void testServerCutsLongChat() throws IOException {
        try (TestClient alice = testServer.connect(); TestClient bob = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);
            bob.nick("bob");
            bob.join(code);
            alice.readUntil(Protocol.CMD_MEMBER_JOINED);

            // a raw client skips the UI's own limit; 300 chars still fits in one line
            bob.send("CHAT|" + "x".repeat(Protocol.MAX_CHAT_LENGTH + 100));
            String[] parts = alice.readUntil(Protocol.CMD_CHAT).split(Protocol.SEPARATOR_REGEX, -1);
            assertEquals(4, parts.length); // CHAT|nick|time|text
            assertEquals("x".repeat(Protocol.MAX_CHAT_LENGTH), parts[3]);
        }
    }

    @Test
    @DisplayName("TCP Integration: START_GAME is rejected while a game is running")
    void testStartGameRejectedWhileGameRunning() throws IOException {
        try (TestClient alice = testServer.connect(); TestClient bob = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);
            bob.nick("bob");
            bob.send("JOIN|" + code);
            // start as soon as alice sees bob, while bob's join may still be sending
            alice.readUntil(Protocol.CMD_MEMBER_JOINED);

            alice.send(Protocol.CMD_START_GAME);
            alice.readUntil(Protocol.CMD_TURN_CHANGED);

            alice.send(Protocol.CMD_START_GAME);
            assertTrue(alice.readUntil(Protocol.CMD_ERR).contains("already in progress"));
            // both sockets close together at the end of the try block, mid-game
        }
    }

    @Test
    @DisplayName("TCP Integration: Joining during a game sends a GAME_STATE snapshot")
    void testJoinDuringGameSendsGameState() throws IOException {
        try (TestClient alice = testServer.connect();
             TestClient bob = testServer.connect();
             TestClient carol = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);
            bob.nick("bob");
            bob.send("JOIN|" + code);
            alice.readUntil(Protocol.CMD_MEMBER_JOINED);

            alice.send(Protocol.CMD_START_GAME);
            alice.readUntil(Protocol.CMD_TURN_CHANGED);

            carol.nick("carol");
            carol.join(code);
            String[] parts = carol.readUntil(Protocol.CMD_GAME_STATE).split(Protocol.SEPARATOR_REGEX, -1);
            assertEquals(7, parts.length); // ...|lastRoll|places
            assertEquals("alice:RED,bob:YELLOW", parts[1]);
            assertEquals("alice", parts[3]);
            // all three sockets close together at the end of the try block
        }
    }

    @Test
    @DisplayName("TCP Integration: an over-long line gets ERR and the connection keeps working")
    void testOverLongLineRejected() throws IOException {
        try (TestClient c = testServer.connect()) {
            c.send("CHAT|" + "x".repeat(100_000));
            assertTrue(c.readLine().contains("too long"));
            c.send(Protocol.CMD_PING);
            assertEquals(Protocol.CMD_PONG, c.readLine());
        }
    }

    @Test
    @DisplayName("TCP Integration: NICK is rejected while in a room, allowed again after leaving")
    void testNickRejectedInRoom() throws IOException {
        try (TestClient c = testServer.connect()) {
            c.nick("alice");
            c.create(4);

            c.send("NICK|alice2");
            assertTrue(c.readUntil(Protocol.CMD_ERR).contains("while in a room"));
            c.send(Protocol.CMD_LIST);
            assertEquals(Protocol.CMD_MEMBERS + "|alice", c.readUntil(Protocol.CMD_MEMBERS));
            assertTrue(server.getNicknameMap().containsKey("alice"));
            assertFalse(server.getNicknameMap().containsKey("alice2"));

            c.send(Protocol.CMD_LEAVE);
            c.readUntil(Protocol.CMD_OK);
            c.nick("alice2");
        }
    }

    @Test
    @DisplayName("TCP Integration: after 5 wrong room codes even the right one is refused for a while")
    void testWrongRoomCodesAreLimited() throws IOException {
        try (TestClient host = testServer.connect(); TestClient guesser = testServer.connect()) {
            host.nick("host");
            String code = host.create(4);
            guesser.nick("guesser");
            for (int i = 0; i < ServerLimits.DEFAULT_MAX_JOIN_FAILURES; i++) {
                guesser.send("JOIN|ZZZZZ" + (char) ('A' + i));
                assertTrue(guesser.readUntil(Protocol.CMD_ERR).contains("does not exist"));
            }
            guesser.send("JOIN|" + code);
            String err = guesser.readUntil(Protocol.CMD_ERR);
            assertTrue(err.contains("Too many wrong room codes"), err);
            assertFalse(err.contains(code), "the reply gives nothing away about the real code");
        }
    }

    @Test
    @DisplayName("TCP Integration: leaving moves the host to the next member; the last one out deletes the room")
    void testLeaveMovesHostAndEmptyRoomIsDeleted() throws IOException {
        try (TestClient alice = testServer.connect(); TestClient bob = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);
            bob.nick("bob");
            bob.join(code);

            alice.send(Protocol.CMD_LEAVE);
            assertEquals(Protocol.CMD_HOST_CHANGED + "|bob", bob.readUntil(Protocol.CMD_HOST_CHANGED));

            bob.send(Protocol.CMD_LEAVE);
            bob.readUntil(Protocol.CMD_OK);
            assertNull(server.getRoomManager().getRoom(code));
        }
    }

    @Test
    @DisplayName("TCP Integration: VOICE_REGISTER gives the real UDP port and a speaker id, never the token")
    void testVoiceRegisterUsesBoundPort() throws IOException {
        try (TestClient alice = testServer.connect()) {
            alice.nick("alice");
            alice.create(4);
            alice.send(Protocol.CMD_VOICE_REGISTER);

            String[] ready = alice.readUntil(Protocol.CMD_VOICE_READY).split(Protocol.SEPARATOR_REGEX, -1);
            String token = ready[1];
            assertEquals(String.valueOf(server.getVoiceRelay().getUdpPort()), ready[2]);
            assertNotEquals("0", ready[2]);

            String users = alice.readUntil(Protocol.CMD_VOICE_USERS);
            assertTrue(users.endsWith(":alice"), users);
            assertFalse(users.contains(token), "VOICE_USERS must not leak the token");
        }
    }
}
