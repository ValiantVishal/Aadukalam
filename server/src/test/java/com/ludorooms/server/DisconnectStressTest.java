package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Four players of a running game drop at the same moment, many times over.
 * Before the outbound-queue fix this hung the server (lock-ordering deadlock).
 */
class DisconnectStressTest {

    private static final int TCP_PORT = 5558;
    private static final int UDP_PORT = 5559;
    private static final int ROUNDS = 50;
    private static final int PLAYERS = 4;
    private static final Duration CLEANUP_TIMEOUT = Duration.ofSeconds(5);

    private ChatServer server;

    @BeforeEach
    void startServer() {
        server = new ChatServer(TCP_PORT, UDP_PORT);
        new Thread(server::start, "stress-server").start();
        TestClient.await(DisconnectStressTest::canConnect, CLEANUP_TIMEOUT, "server did not start");
    }

    // on a daemon thread with a limit: if the server is deadlocked, stop() blocks too
    @AfterEach
    void stopServer() throws InterruptedException {
        Thread stopper = new Thread(server::stop, "stress-stop");
        stopper.setDaemon(true);
        stopper.start();
        stopper.join(CLEANUP_TIMEOUT.toMillis());
    }

    @Test
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("4 players disconnecting at once mid-game, 50 times: server cleans up and still serves")
    void simultaneousDisconnectsDoNotHang() throws Exception {
        try (ExecutorService closers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int round = 0; round < ROUNDS; round++) {
                List<TestClient> clients = startFourPlayerGame();

                CountDownLatch go = new CountDownLatch(1);
                for (TestClient c : clients) {
                    closers.submit(() -> {
                        go.await();
                        c.close();
                        return null;
                    });
                }
                go.countDown();

                int r = round;
                // a deadlocked disconnect never frees its nickname or the room
                TestClient.await(() -> server.getNicknameMap().isEmpty()
                                && server.getRoomManager().getActiveRoomCount() == 0,
                        CLEANUP_TIMEOUT, "round " + r + ": disconnects did not finish (server stuck?)");
            }
        }

        try (TestClient fresh = new TestClient(TCP_PORT)) {
            fresh.nick("fresh");
            String code = fresh.create(4);
            assertTrue(code.length() == Protocol.ROOM_CODE_LENGTH);
        }
    }

    // same nicknames every round, so a leftover from the last round fails NICK
    private List<TestClient> startFourPlayerGame() throws IOException {
        List<TestClient> clients = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) {
            TestClient c = new TestClient(TCP_PORT);
            c.nick("p" + i);
            clients.add(c);
        }
        String code = clients.get(0).create(PLAYERS);
        for (int i = 1; i < PLAYERS; i++) {
            clients.get(i).join(code);
        }
        clients.get(0).send(Protocol.CMD_START_GAME);
        for (TestClient c : clients) {
            c.readUntil(Protocol.CMD_TURN_CHANGED);
        }
        return clients;
    }

    private static boolean canConnect() {
        try (Socket ignored = new Socket("127.0.0.1", TCP_PORT)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
