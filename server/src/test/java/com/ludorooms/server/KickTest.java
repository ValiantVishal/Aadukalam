package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class KickTest {

    private static final int TCP_PORT = 5564;
    private static final int UDP_PORT = 5565;
    private static final int ROUNDS = 30;

    private ChatServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @DisplayName("onKicked does nothing once the target has left that room")
    void kickAfterLeaveIsANoOp() {
        List<String> sent = new ArrayList<>();
        ClientHandler target = new ClientHandler(new Socket(), null, new RoomManager(), new java.util.concurrent.ConcurrentHashMap<>()) {
            @Override
            public void sendMessage(String msg) {
                sent.add(msg);
            }
        };
        Room room = new Room("TEST01", 4, target);

        assertFalse(target.onKicked(room, "host"), "target was never in this room");
        assertTrue(sent.stream().noneMatch(m -> m.startsWith(Protocol.CMD_KICKED)));
    }

    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("KICK racing the target's own LEAVE: exactly one wins, the room stays consistent")
    void kickRacingLeave() throws Exception {
        server = new ChatServer(TCP_PORT, UDP_PORT);
        new Thread(server::start, "kick-server").start();
        assertTrue(server.awaitListening(5, TimeUnit.SECONDS));

        for (int round = 0; round < ROUNDS; round++) {
            try (TestClient host = new TestClient(TCP_PORT); TestClient bob = new TestClient(TCP_PORT)) {
                host.nick("host");
                bob.nick("bob");
                String code = host.create(4);
                bob.join(code);
                host.readUntil(Protocol.CMD_MEMBER_JOINED);

                host.send(Protocol.CMD_KICK + Protocol.SEPARATOR + "bob");
                bob.send(Protocol.CMD_LEAVE);

                // bob sees exactly one way out: KICKED, or the OK for his own leave
                String out = bob.readUntilAny(Protocol.CMD_KICKED, Protocol.CMD_OK);
                bob.send(Protocol.CMD_LIST); // ERR "not in a room" marks the end
                String next;
                while (!(next = bob.readLine()).startsWith(Protocol.CMD_ERR)) {
                    assertFalse(next.startsWith(Protocol.CMD_KICKED) || next.startsWith(Protocol.CMD_OK + "|Left"),
                            "round " + round + ": bob left twice: " + out + " then " + next);
                }
                assertFalse(next.contains("Internal"), "round " + round + ": " + next);

                host.send(Protocol.CMD_LIST);
                assertEquals(Protocol.CMD_MEMBERS + "|host", host.readUntil(Protocol.CMD_MEMBERS), "round " + round);
            }
            int r = round;
            TestClient.await(() -> server.getNicknameMap().isEmpty(), Duration.ofSeconds(5), "round " + r + ": cleanup stuck");
        }
    }
}
