package com.ludorooms.server;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A real server on free ports (TCP and UDP port 0), started and stopped by tests.
 * Several test classes can run side by side, and a running dev server doesn't get in the way.
 */
final class TestServer implements AutoCloseable {

    private static final long START_TIMEOUT_SECONDS = 5;
    // if the server is stuck (a deadlock), stop() would block too; give up on it after this
    private static final long STOP_TIMEOUT_MS = 5000;

    final ChatServer server;

    TestServer() {
        this(ServerLimits.fromConfig());
    }

    TestServer(ServerLimits limits) {
        server = new ChatServer(0, 0, limits);
        Thread thread = new Thread(server::start, "test-server");
        thread.setDaemon(true);
        thread.start();
        try {
            assertTrue(server.awaitListening(START_TIMEOUT_SECONDS, TimeUnit.SECONDS), "server did not start");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    int port() {
        return server.getTcpPort();
    }

    TestClient connect() throws java.io.IOException {
        return new TestClient(port());
    }

    @Override
    public void close() {
        Thread stopper = new Thread(server::stop, "test-server-stop");
        stopper.setDaemon(true);
        stopper.start();
        try {
            stopper.join(STOP_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
