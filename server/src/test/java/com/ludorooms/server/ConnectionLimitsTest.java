package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionLimitsTest {

    private static final int TCP_PORT = 5562;
    private static final int UDP_PORT = 5563;
    private static final Duration START_TIMEOUT = Duration.ofSeconds(5);

    private ChatServer server;

    private void start(ServerLimits limits) throws InterruptedException {
        server = new ChatServer(TCP_PORT, UDP_PORT, limits);
        new Thread(server::start, "limits-server").start();
        assertTrue(server.awaitListening(START_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS), "server did not start");
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop();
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
    void totalCapRefuses() throws IOException, InterruptedException {
        start(new ServerLimits(2, 8, 10));
        try (TestClient a = new TestClient(TCP_PORT); TestClient b = new TestClient(TCP_PORT)) {
            a.nick("alice");
            b.nick("bob");
            try (TestClient c = new TestClient(TCP_PORT)) {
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
    void noNickTimesOut() throws IOException, InterruptedException {
        start(new ServerLimits(64, 8, 1));
        try (TestClient idle = new TestClient(TCP_PORT)) {
            // the server closes it after ~1-2 s; TestClient fails if nothing happens within 5 s
            assertNull(idle.readLine());
        }
        TestClient.await(() -> server.getConnectionCount() == 0, START_TIMEOUT, "slot not freed");
    }
}
