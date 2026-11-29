package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.Socket;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHandlerOutboxTest {

    @Test
    @Timeout(5)
    @DisplayName("sendMessage never blocks, even when the client stops reading and the queue is full")
    void sendMessageNeverBlocks() {
        // no writer thread runs for this handler, so nothing ever leaves the queue
        Socket socket = new Socket();
        ClientHandler handler = new ClientHandler(socket, null, null, null);

        for (int i = 0; i < ClientConnection.OUTBOX_CAPACITY * 2; i++) {
            handler.sendMessage("SYSTEM|line " + i);
        }

        assertTrue(socket.isClosed(), "a client that falls a full queue behind is dropped");
    }
}
