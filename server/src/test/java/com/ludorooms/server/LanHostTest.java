package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.BindException;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LanHostTest {

    private static final Set<String> SERVER_THREADS = Set.of(
            "lan-host-accept", "voice-relay-thread", "server-cleanup-task", "game-timers", "lan-discovery");

    private static long serverThreads() {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .filter(t -> SERVER_THREADS.contains(t.getName()))
                .count();
    }

    // a taken TCP port low enough that the next pairs (+10, +20, ...) are still valid port numbers;
    // the OS can hand out free ports right up to 65535
    private static ServerSocket takenPortWithRoom(int attempts) throws IOException {
        while (true) {
            ServerSocket socket = new ServerSocket(0);
            if (socket.getLocalPort() + attempts * LanHost.PORT_STEP + 1 <= 65535) {
                return socket;
            }
            socket.close();
        }
    }

    // reads until the server closes the socket (end of stream or a reset)
    private static boolean closedByServer(TestClient client) {
        try {
            while (client.readLine() != null) {
                // skip whatever was still queued
            }
            return true;
        } catch (IOException e) {
            return true;
        }
    }

    @Test
    @DisplayName("Hosting accepts players, and stop frees both ports and ends its threads")
    void stopFreesPortsAndThreads() throws IOException {
        long before = serverThreads();
        LanHost host = LanHost.start(0, 0, 0, 1);
        int tcp = host.tcpPort();
        int udp = host.udpPort();
        assertTrue(tcp > 0 && udp > 0);

        try (TestClient alice = new TestClient(tcp)) {
            alice.nick("alice");
            TestClient.await(() -> host.connectionCount() == 1, Duration.ofSeconds(2), "alice is counted");
            host.stop();
            assertFalse(host.isRunning());
            assertTrue(closedByServer(alice), "players are disconnected");
        }

        // the ports are free again
        try (ServerSocket again = new ServerSocket(tcp); DatagramSocket voice = new DatagramSocket(udp)) {
            assertEquals(tcp, again.getLocalPort());
            assertEquals(udp, voice.getLocalPort());
        }
        TestClient.await(() -> serverThreads() <= before, Duration.ofSeconds(3), "no server thread left running");
    }

    @Test
    @DisplayName("A busy TCP port: hosting moves on to the next pair of ports")
    void busyPortUsesTheNextPair() throws IOException {
        try (ServerSocket taken = takenPortWithRoom(3)) {
            int port = taken.getLocalPort();
            LanHost host = LanHost.start(port, port + 1, 0, 3);
            try {
                assertNotEquals(port, host.tcpPort());
                assertEquals(0, (host.tcpPort() - port) % LanHost.PORT_STEP);
                assertEquals(host.tcpPort() + 1, host.udpPort());
            } finally {
                host.stop();
            }
        }
    }

    @Test
    @DisplayName("Every pair busy: a clear error and nothing left running")
    void allPortsBusyGivesAClearError() throws IOException {
        long before = serverThreads();
        try (ServerSocket taken = takenPortWithRoom(1)) {
            int port = taken.getLocalPort();
            BindException e = assertThrows(BindException.class, () -> LanHost.start(port, port + 1, 0, 1));
            assertTrue(e.getMessage().contains("in use"), e.getMessage());
        }
        TestClient.await(() -> serverThreads() <= before, Duration.ofSeconds(3), "no server thread left running");
    }
}
