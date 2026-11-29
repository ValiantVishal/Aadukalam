package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class NicknameTest {

    private static ClientHandler handler(Map<String, ClientHandler> nicknames, List<String> sent) {
        return new ClientHandler(new Socket(), null, new RoomManager(), nicknames) {
            @Override
            public void sendMessage(String msg) {
                sent.add(msg);
            }
        };
    }

    @Test
    @DisplayName("Nicknames are unique ignoring case; the chosen case is kept for display")
    void uniqueIgnoringCase() {
        Map<String, ClientHandler> nicknames = new ConcurrentHashMap<>();
        List<String> sentToFirst = new CopyOnWriteArrayList<>();
        List<String> sentToSecond = new CopyOnWriteArrayList<>();
        ClientHandler first = handler(nicknames, sentToFirst);
        ClientHandler second = handler(nicknames, sentToSecond);

        first.processCommandLine("NICK|Alice");
        second.processCommandLine("NICK|alice");

        assertEquals("Alice", first.getNickname());
        assertNull(second.getNickname());
        assertTrue(sentToSecond.get(0).startsWith(Protocol.CMD_ERR) && sentToSecond.get(0).contains("taken"),
                sentToSecond.toString());

        // once Alice is gone the name is free again, in any case
        first.disconnect();
        second.processCommandLine("NICK|ALICE");
        assertEquals("ALICE", second.getNickname());
    }
}
