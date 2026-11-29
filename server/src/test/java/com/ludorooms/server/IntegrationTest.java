package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class IntegrationTest {

    private ChatServer server;
    private int port = 5556;

    @BeforeEach
    void startServer() throws Exception {
        server = new ChatServer(port);
        Thread serverThread = new Thread(server::start, "test-server-thread");
        serverThread.start();
        Thread.sleep(200); // Allow server socket to bind
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @DisplayName("TCP Integration: Client should connect, set nickname, create room, and receive room code")
    void testTcpCreateRoomFlow() throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            out.println("NICK|alice");
            String nickResp = in.readLine();
            assertTrue(nickResp.startsWith(Protocol.CMD_OK));

            out.println("CREATE|8");
            String createdResp = in.readLine();
            assertTrue(createdResp.startsWith(Protocol.CMD_ROOM_CREATED));

            String[] createdParts = createdResp.split(Protocol.SEPARATOR_REGEX);
            String roomCode = createdParts[1];
            assertEquals(Protocol.ROOM_CODE_LENGTH, roomCode.length());

            String joinedResp = in.readLine();
            assertTrue(joinedResp.startsWith(Protocol.CMD_ROOM_JOINED));
            // ROOM_JOINED|code|host|members|capacity
            String[] joinedParts = joinedResp.split(Protocol.SEPARATOR_REGEX, -1);
            assertEquals(5, joinedParts.length);
            assertEquals("8", joinedParts[4]);
        }
    }

    @Test
    @DisplayName("TCP Integration: Two clients chat in room and host kicks second member")
    void testTcpChatAndKickFlow() throws IOException {
        try (Socket s1 = new Socket("127.0.0.1", port);
             PrintWriter out1 = new PrintWriter(s1.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in1 = new BufferedReader(new InputStreamReader(s1.getInputStream(), StandardCharsets.UTF_8));
             Socket s2 = new Socket("127.0.0.1", port);
             PrintWriter out2 = new PrintWriter(s2.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in2 = new BufferedReader(new InputStreamReader(s2.getInputStream(), StandardCharsets.UTF_8))) {

            // Host Alice joins and creates room
            out1.println("NICK|alice");
            in1.readLine(); // OK
            out1.println("CREATE|4");
            String createdResp = in1.readLine();
            String code = createdResp.split(Protocol.SEPARATOR_REGEX)[1];
            in1.readLine(); // ROOM_JOINED

            // Bob joins room
            out2.println("NICK|bob");
            in2.readLine(); // OK
            out2.println("JOIN|" + code);

            in1.readLine(); // MEMBER_JOINED|bob
            in1.readLine(); // SYSTEM|bob joined...
            in2.readLine(); // ROOM_JOINED

            // Bob sends chat message
            out2.println("CHAT|Hello Alice!");

            // Both receive chat broadcast
            String chatForAlice = in1.readLine();
            assertTrue(chatForAlice.startsWith(Protocol.CMD_CHAT));
            assertTrue(chatForAlice.contains("Hello Alice!"));

            String chatForBob = in2.readLine();
            assertTrue(chatForBob.startsWith(Protocol.CMD_CHAT));
            assertTrue(chatForBob.contains("Hello Alice!"));

            // Alice kicks Bob
            out1.println("KICK|bob");
            String kickedMsgForBob = in2.readLine();
            assertTrue(kickedMsgForBob.startsWith(Protocol.CMD_KICKED));
        }
    }

    @Test
    @DisplayName("TCP Integration: START_GAME is rejected while a game is running")
    void testStartGameRejectedWhileGameRunning() throws IOException {
        try (Socket s1 = new Socket("127.0.0.1", port);
             PrintWriter out1 = new PrintWriter(s1.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in1 = new BufferedReader(new InputStreamReader(s1.getInputStream(), StandardCharsets.UTF_8));
             Socket s2 = new Socket("127.0.0.1", port);
             PrintWriter out2 = new PrintWriter(s2.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in2 = new BufferedReader(new InputStreamReader(s2.getInputStream(), StandardCharsets.UTF_8))) {
            s1.setSoTimeout(3000);
            s2.setSoTimeout(3000);

            out1.println("NICK|alice");
            in1.readLine(); // OK
            out1.println("CREATE|4");
            String code = in1.readLine().split(Protocol.SEPARATOR_REGEX)[1];
            in1.readLine(); // ROOM_JOINED

            out2.println("NICK|bob");
            in2.readLine(); // OK
            out2.println("JOIN|" + code);
            // start as soon as alice sees bob, while bob's join may still be sending
            readUntil(in1, Protocol.CMD_MEMBER_JOINED);

            out1.println(Protocol.CMD_START_GAME);
            readUntil(in1, Protocol.CMD_TURN_CHANGED);

            out1.println(Protocol.CMD_START_GAME);
            String err = readUntil(in1, Protocol.CMD_ERR);
            assertTrue(err.contains("already in progress"));
            // both sockets close together at the end of the try block, mid-game
        }
    }

    @Test
    @DisplayName("TCP Integration: Joining during a game sends a GAME_STATE snapshot")
    void testJoinDuringGameSendsGameState() throws IOException {
        try (Socket s1 = new Socket("127.0.0.1", port);
             PrintWriter out1 = new PrintWriter(s1.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in1 = new BufferedReader(new InputStreamReader(s1.getInputStream(), StandardCharsets.UTF_8));
             Socket s2 = new Socket("127.0.0.1", port);
             PrintWriter out2 = new PrintWriter(s2.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in2 = new BufferedReader(new InputStreamReader(s2.getInputStream(), StandardCharsets.UTF_8));
             Socket s3 = new Socket("127.0.0.1", port);
             PrintWriter out3 = new PrintWriter(s3.getOutputStream(), true, StandardCharsets.UTF_8);
             BufferedReader in3 = new BufferedReader(new InputStreamReader(s3.getInputStream(), StandardCharsets.UTF_8))) {
            s1.setSoTimeout(3000);
            s2.setSoTimeout(3000);
            s3.setSoTimeout(3000);

            out1.println("NICK|alice");
            in1.readLine(); // OK
            out1.println("CREATE|4");
            String code = in1.readLine().split(Protocol.SEPARATOR_REGEX)[1];

            out2.println("NICK|bob");
            in2.readLine(); // OK
            out2.println("JOIN|" + code);
            readUntil(in1, Protocol.CMD_MEMBER_JOINED);

            out1.println(Protocol.CMD_START_GAME);
            readUntil(in1, Protocol.CMD_TURN_CHANGED);

            out3.println("NICK|carol");
            in3.readLine(); // OK
            out3.println("JOIN|" + code);
            readUntil(in3, Protocol.CMD_ROOM_JOINED);
            String state = readUntil(in3, Protocol.CMD_GAME_STATE);
            String[] parts = state.split(Protocol.SEPARATOR_REGEX, -1);
            assertEquals(7, parts.length); // ...|lastRoll|places
            assertEquals("alice:RED,bob:YELLOW", parts[1]);
            assertEquals("alice", parts[3]);
            // all three sockets close together at the end of the try block
        }
    }

    @Test
    @DisplayName("TCP Integration: an over-long line gets ERR and the connection keeps working")
    void testOverLongLineRejected() throws IOException {
        try (TestClient c = new TestClient(port)) {
            c.send("CHAT|" + "x".repeat(100_000));
            assertTrue(c.readLine().contains("too long"));
            c.send(Protocol.CMD_PING);
            assertEquals(Protocol.CMD_PONG, c.readLine());
        }
    }

    @Test
    @DisplayName("TCP Integration: NICK is rejected while in a room, allowed again after leaving")
    void testNickRejectedInRoom() throws IOException {
        try (TestClient c = new TestClient(port)) {
            c.nick("alice");
            c.create(4);

            c.send("NICK|alice2");
            String err = c.readUntil(Protocol.CMD_ERR);
            assertTrue(err.contains("while in a room"), err);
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
        try (TestClient host = new TestClient(port); TestClient guesser = new TestClient(port)) {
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

    private static String readUntil(BufferedReader in, String prefix) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            if (line.startsWith(prefix)) {
                return line;
            }
        }
        fail("Connection closed before " + prefix);
        return null;
    }
}
