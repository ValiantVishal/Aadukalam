package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomSummary;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoomsCommandTest {

    private TestServer testServer;

    @BeforeEach
    void startServer() {
        testServer = new TestServer();
    }

    @AfterEach
    void stopServer() {
        testServer.close();
    }

    @Test
    @DisplayName("ROOMS lists the host's room so a joiner can go straight in")
    void roomsListsOpenRooms() throws IOException {
        try (TestClient alice = testServer.connect(); TestClient bob = testServer.connect()) {
            alice.nick("alice");
            String code = alice.create(4);

            bob.nick("bob");
            bob.send(Protocol.CMD_ROOMS);
            String reply = bob.readUntil(Protocol.CMD_ROOMS + Protocol.SEPARATOR);
            List<RoomSummary> rooms = RoomSummary.decodeList(reply.split(Protocol.SEPARATOR_REGEX, -1)[1]);
            assertEquals(List.of(new RoomSummary(code, "alice", 1, 4, false)), rooms);

            bob.join(RoomSummary.pickToJoin(rooms).orElseThrow().code());
            alice.readUntil(Protocol.CMD_MEMBER_JOINED);
        }
    }

    @Test
    @DisplayName("ROOMS on an empty server is an empty list; before NICK it is refused")
    void emptyServerAndNoNick() throws IOException {
        try (TestClient c = testServer.connect()) {
            c.send(Protocol.CMD_ROOMS);
            assertTrue(c.readUntil(Protocol.CMD_ERR).contains("nickname"));
            c.nick("carol");
            c.send(Protocol.CMD_ROOMS);
            assertEquals(Protocol.CMD_ROOMS + Protocol.SEPARATOR, c.readUntil(Protocol.CMD_ROOMS));
        }
    }
}
