package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cleanup must finish even when leaving the room blows up.
 */
class ClientHandlerFailureTest {

    // every room it creates throws when someone leaves
    private static final class BrokenRoomManager extends RoomManager {
        @Override
        public Room createRoom(ClientHandler host, int requestedMax) {
            return new Room("BROKEN", requestedMax, host) {
                @Override
                public synchronized ClientHandler removeMember(ClientHandler client) {
                    throw new IllegalStateException("simulated failure in removeMember");
                }
            };
        }
    }

    @Test
    @DisplayName("disconnect frees the nickname and closes the socket even if leaving the room throws")
    void disconnectSurvivesLeaveFailure() {
        Map<String, ClientHandler> nicknames = new ConcurrentHashMap<>();
        Socket socket = new Socket();
        ClientHandler handler = new ClientHandler(socket, null, new BrokenRoomManager(), nicknames);

        handler.processCommandLine("NICK|alice");
        handler.processCommandLine("CREATE|4");
        assertNotNull(handler.getCurrentRoom());
        assertSame(handler, nicknames.get("alice"));

        assertDoesNotThrow(handler::disconnect);

        assertTrue(nicknames.isEmpty(), "nickname must be free for the next login");
        assertTrue(socket.isClosed());
    }

    @Test
    @DisplayName("disconnect only removes its own nickname entry")
    void disconnectKeepsOtherHandlersEntry() {
        Map<String, ClientHandler> nicknames = new ConcurrentHashMap<>();
        ClientHandler first = new ClientHandler(new Socket(), null, new RoomManager(), nicknames);
        first.processCommandLine("NICK|alice");
        // a different handler now holds the name (e.g. it was re-registered after a timeout)
        ClientHandler other = new ClientHandler(new Socket(), null, new RoomManager(), nicknames);
        nicknames.put("alice", other);

        first.disconnect();

        assertSame(other, nicknames.get("alice"));
    }
}
