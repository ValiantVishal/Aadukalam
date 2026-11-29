package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.server.game.GameTimers;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ShutdownTest {

    private static final int TCP_PORT = 5568;
    private static final int UDP_PORT = 5569;

    private static long liveThreadsNamed(String prefix) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.isAlive() && t.getName().startsWith(prefix))
                .count();
    }

    private static ClientHandler quiet(String nick) {
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return nick;
            }

            @Override
            public void sendMessage(String msg) {
            }
        };
    }

    @Test
    @DisplayName("20 games in a row share one timer thread; a stopped game leaves no timer behind")
    void gamesShareOneTimerThread() {
        ScheduledExecutorService timers = GameTimers.create("test-game-timers");
        try {
            long before = liveThreadsNamed("test-game-timers");
            List<GameRoom> games = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                ClientHandler a = quiet("a" + i);
                ClientHandler b = quiet("b" + i);
                Room room = new Room("ROOM" + i, 4, a, timers);
                room.addMember(a);
                room.addMember(b);
                assertNull(room.startGame(a));
                games.add(room.getActiveGame());
            }
            assertTrue(liveThreadsNamed("test-game-timers") - before <= 1, "one shared thread, not one per game");
            assertEquals(20, ((ScheduledThreadPoolExecutor) timers).getQueue().size(), "one turn timer per running game");

            games.forEach(GameRoom::stop);
            assertEquals(0, ((ScheduledThreadPoolExecutor) timers).getQueue().size(), "stopped games leave no timers");
        } finally {
            timers.shutdownNow();
        }
    }

    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("stop() closes sockets that never sent NICK and ends running games")
    void stopClosesEverything() throws Exception {
        ChatServer server = new ChatServer(TCP_PORT, UDP_PORT);
        new Thread(server::start, "shutdown-server").start();
        assertTrue(server.awaitListening(5, TimeUnit.SECONDS));

        try (TestClient silent = new TestClient(TCP_PORT);
             TestClient host = new TestClient(TCP_PORT);
             TestClient bob = new TestClient(TCP_PORT)) {
            host.nick("host");
            bob.nick("bob");
            String code = host.create(4);
            bob.join(code);
            host.send(Protocol.CMD_START_GAME);
            host.readUntil(Protocol.CMD_TURN_CHANGED);
            GameRoom game = server.getRoomManager().getRoom(code).getActiveGame();
            TestClient.await(() -> server.getConnectionCount() == 3, java.time.Duration.ofSeconds(5), "3 connections");

            server.stop();

            assertNull(silent.readLine(), "the socket without a nickname is closed too");
            assertTrue(game.isGameOver(), "running game stopped");
        }
    }
}
