package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class SweeperTest {

    private static final long LONG_AGO = 0; // connected/active at epoch 0: timed out for any "now"

    @Test
    @DisplayName("One client throwing during the sweep doesn't stop the others from being dropped")
    void sweepSurvivesAFailingClient() {
        ChatServer server = new ChatServer(0, 0, new ServerLimits(64, 8, 10)); // not started
        ClientHandler broken = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                throw new IllegalStateException("simulated failure");
            }
        };
        AtomicBoolean dropped = new AtomicBoolean();
        ClientHandler silent = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public long getConnectedAt() {
                return LONG_AGO;
            }

            @Override
            public synchronized void disconnect() {
                dropped.set(true);
            }
        };

        assertDoesNotThrow(() -> server.sweep(List.of(broken, silent), System.currentTimeMillis()));
        assertTrue(dropped.get(), "the client after the failing one was still checked");
    }
}
