package com.ludorooms.server;

import com.ludorooms.shared.Discovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DiscoveryResponderTest {

    private static final int REPLY_WAIT_MS = 2000;
    private static final int NOTHING_ARRIVES_MS = 300;
    private final Discovery.GameInfo info = new Discovery.GameInfo("Ann's game", "1.0.0", 5000, 1, 4, false, "s1", "192.168.1.5");
    private DiscoveryResponder responder;

    @BeforeEach
    void start() throws Exception {
        responder = new DiscoveryResponder(0, () -> info);
        responder.bind();
        Thread t = new Thread(responder, "test-discovery");
        t.setDaemon(true);
        t.start();
    }

    @AfterEach
    void stop() {
        responder.stop();
    }

    private void send(DatagramSocket socket, byte[] data) throws Exception {
        socket.send(new DatagramPacket(data, data.length, InetAddress.getLoopbackAddress(), responder.getPort()));
    }

    @Test
    @DisplayName("A query gets this server's details back")
    void answersQueries() throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(REPLY_WAIT_MS);
            send(socket, Discovery.query());
            byte[] buf = new byte[600];
            DatagramPacket reply = new DatagramPacket(buf, buf.length);
            socket.receive(reply);
            assertEquals(info, Discovery.decode(reply.getData(), reply.getLength()).orElseThrow());
        }
    }

    @Test
    @DisplayName("Malformed packets get no answer")
    void ignoresMalformed() throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(NOTHING_ARRIVES_MS);
            send(socket, "GET / HTTP/1.1".getBytes(StandardCharsets.UTF_8));
            send(socket, new byte[1000]);
            assertThrows(SocketTimeoutException.class, () -> socket.receive(new DatagramPacket(new byte[600], 600)));
        }
    }

    @Test
    @DisplayName("Replies are rate-limited per address and in total")
    void rateLimited() throws Exception {
        InetAddress a = InetAddress.getByName("192.168.1.10");
        DiscoveryResponder limiter = new DiscoveryResponder(0, () -> info);
        int allowed = 0;
        for (int i = 0; i < 20; i++) {
            if (limiter.allowReply(a, 1000)) {
                allowed++;
            }
        }
        assertEquals(DiscoveryResponder.MAX_REPLIES_PER_ADDRESS, allowed, "one address, one second");
        assertTrue(limiter.allowReply(a, 2000), "the next second it may ask again");

        int total = 0;
        for (int i = 0; i < 200; i++) {
            if (limiter.allowReply(InetAddress.getByName("10.0." + (i / 200) + "." + (i % 200 + 1)), 5000)) {
                total++;
            }
        }
        assertEquals(DiscoveryResponder.MAX_REPLIES_PER_SECOND, total, "everyone together");
    }
}
