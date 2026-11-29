package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionLimitsTest {

    private static final Duration START_TIMEOUT = Duration.ofSeconds(5);

    private TestServer testServer;
    private ChatServer server;

    private void start(ServerLimits limits) {
        testServer = new TestServer(limits);
        server = testServer.server;
    }

    @AfterEach
    void stop() {
        if (testServer != null) {
            testServer.close();
        }
    }

    @Test
    @DisplayName("Refusal rules: total cap, per-IP cap, loopback exempt from the per-IP cap")
    void refusalRules() throws IOException {
        ServerLimits limits = new ServerLimits(10, 2, 10);
        InetAddress lan = InetAddress.getByName("192.168.1.20");

        assertNull(ChatServer.refusalReason(limits, 3, 1, lan));
        assertNotNull(ChatServer.refusalReason(limits, 3, 2, lan), "per-IP cap");
        assertNotNull(ChatServer.refusalReason(limits, 10, 0, lan), "total cap");

        assertNull(ChatServer.refusalReason(limits, 9, 9, InetAddress.getByName("127.0.0.1")), "loopback v4 exempt");
        assertNull(ChatServer.refusalReason(limits, 9, 9, InetAddress.getByName("::1")), "loopback v6 exempt");
        assertNotNull(ChatServer.refusalReason(limits, 10, 0, InetAddress.getByName("127.0.0.1")),
                "loopback still counts toward the total");
    }

    @Test
    @DisplayName("Over max connections: the new socket gets ERR and is closed, the others keep working")
    void totalCapRefuses() throws IOException {
        start(new ServerLimits(2, 8, 10));
        try (TestClient a = testServer.connect(); TestClient b = testServer.connect()) {
            a.nick("alice");
            b.nick("bob");
            try (TestClient c = testServer.connect()) {
                // like the GUI: NICK goes out before anything is read; the ERR must still arrive
                c.send(Protocol.CMD_NICK + Protocol.SEPARATOR + "carol");
                String reply = c.readLine();
                assertTrue(reply.startsWith(Protocol.CMD_ERR) && reply.contains("full"), reply);
                assertNull(c.readLine(), "refused socket is closed");
            }
            a.send(Protocol.CMD_PING);
            assertEquals(Protocol.CMD_PONG, a.readLine());
        }
    }

    @Test
    @DisplayName("A socket that never sends NICK is closed after the NICK timeout")
    void noNickTimesOut() throws IOException {
        start(new ServerLimits(64, 8, 1));
        try (TestClient idle = testServer.connect()) {
            // the server closes it after ~1-2 s; TestClient fails if nothing happens within 5 s
            assertNull(idle.readLine());
        }
        TestClient.await(() -> server.getConnectionCount() == 0, START_TIMEOUT, "slot not freed");
    }
}
