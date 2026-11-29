package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bob keeps sending room commands while the host keeps kicking him. A command that checks
 * currentRoom and then reads it again could hit null in between ("Internal server error").
 */
class KickRaceTest {

    private static final int TCP_PORT = 5566;
    private static final int UDP_PORT = 5567;
    private static final int ROUNDS = 150;
    private static final String[] COMMANDS = {
            Protocol.CMD_CHAT + "|hi", Protocol.CMD_LIST, Protocol.CMD_ROLL_DICE, Protocol.CMD_MOVE_PAWN + "|RED-0"};

    private ChatServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("Commands racing a kick never cause an internal error")
    void commandsRacingKick() throws Exception {
        server = new ChatServer(TCP_PORT, UDP_PORT);
        new Thread(server::start, "kick-race-server").start();
        assertTrue(server.awaitListening(5, TimeUnit.SECONDS));

        try (TestClient host = new TestClient(TCP_PORT); TestClient bob = new TestClient(TCP_PORT)) {
            host.nick("host");
            bob.nick("bob");
            String code = host.create(4);
            for (int round = 0; round < ROUNDS; round++) {
                bob.join(code);
                host.readUntil(Protocol.CMD_MEMBER_JOINED);
                // a burst of commands, with the kick landing somewhere among them
                for (int i = 0; i < 4; i++) {
                    bob.send(COMMANDS[(round + i) % COMMANDS.length]);
                }
                host.send(Protocol.CMD_KICK + Protocol.SEPARATOR + "bob");
                for (int i = 0; i < 4; i++) {
                    bob.send(COMMANDS[(round + i) % COMMANDS.length]);
                }
                host.readUntil(Protocol.CMD_MEMBER_LEFT);
                // LIST after the kick answers "not in a room": everything before it has arrived
                bob.send(Protocol.CMD_LIST);
                String line;
                while (!(line = bob.readLine()).equals(Protocol.CMD_ERR + "|You are not in a room.")) {
                    assertFalse(line.contains("Internal server error"), "round " + round + ": " + line);
                }
            }
        }
    }
}
