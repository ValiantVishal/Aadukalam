package com.ludorooms.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;

import static org.junit.jupiter.api.Assertions.*;

class RoomManagerTest {

    private RoomManager roomManager;
    private MockClientHandler client1;
    private MockClientHandler client2;
    private MockClientHandler client3;

    // Helper subclass to mock ClientHandler for unit testing without real network sockets
    private static class MockClientHandler extends ClientHandler {
        private final String mockNick;

        public MockClientHandler(String nick) {
            super(new Socket(), null, null, null);
            this.mockNick = nick;
        }

        @Override
        public String getNickname() {
            return mockNick;
        }

        @Override
        public void sendMessage(String message) {
            // No-op for mock testing
        }
    }

    @BeforeEach
    void setUp() {
        roomManager = new RoomManager();
        client1 = new MockClientHandler("alice");
        client2 = new MockClientHandler("bob");
        client3 = new MockClientHandler("charlie");
    }

    @Test
    @DisplayName("Should create room with requested capacity and assigned host")
    void testCreateRoom() {
        Room room = roomManager.createRoom(client1, 4);
        assertNotNull(room);
        assertEquals(4, room.getMaxMembers());
        assertEquals(client1, room.getHost());
        assertNotNull(roomManager.getRoom(room.getRoomCode()));
    }

    @Test
    @DisplayName("Should enforce capacity limit and reject additional members when full")
    void testRoomCapacityLimit() {
        Room room = roomManager.createRoom(client1, 2);
        assertTrue(room.addMember(client1));
        assertTrue(room.addMember(client2));

        assertTrue(room.isFull());
        assertFalse(room.addMember(client3), "Should reject 3rd member when max capacity is 2");
    }

    @Test
    @DisplayName("Should transfer host role to longest-present member when host leaves")
    void testHostTransfer() {
        Room room = roomManager.createRoom(client1, 4);
        room.addMember(client1);
        room.addMember(client2);
        room.addMember(client3);

        assertEquals(client1, room.getHost());

        // Alice (host) leaves
        ClientHandler newHost = room.removeMember(client1);
        assertEquals(client2, newHost, "Host should transfer to bob (client2)");
        assertEquals(client2, room.getHost());
    }

    @Test
    @DisplayName("Should remove room when last member leaves")
    void testEmptyRoomRemoval() {
        Room room = roomManager.createRoom(client1, 4);
        room.addMember(client1);

        room.removeMember(client1);
        assertTrue(room.isEmpty());

        if (room.isEmpty()) {
            roomManager.removeRoom(room.getRoomCode());
        }

        assertNull(roomManager.getRoom(room.getRoomCode()), "Room should be removed when empty");
    }
}
