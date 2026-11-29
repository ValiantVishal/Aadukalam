package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoomSummaryTest {

    @Test
    @DisplayName("ROOMS lists round-trip, and broken entries are skipped")
    void encodeDecode() {
        List<RoomSummary> rooms = List.of(
                new RoomSummary("ABC123", "alice", 2, 4, false),
                new RoomSummary("XYZ789", "bob", 4, 4, true));
        String csv = RoomSummary.encodeList(rooms);
        assertEquals("ABC123:alice:2:4:0,XYZ789:bob:4:4:1", csv);
        assertEquals(rooms, RoomSummary.decodeList(csv));

        assertEquals(List.of(rooms.get(0)), RoomSummary.decodeList("ABC123:alice:2:4:0,bad,X:y:z:4:0,:a:1:4:0"));
        assertTrue(RoomSummary.decodeList("").isEmpty());
        assertTrue(RoomSummary.decodeList(null).isEmpty());
    }

    @Test
    @DisplayName("A joiner goes into a room with space, one still waiting before one mid-match")
    void pickToJoin() {
        RoomSummary playing = new RoomSummary("AAAAAA", "alice", 2, 4, true);
        RoomSummary waiting = new RoomSummary("BBBBBB", "bob", 3, 4, false);
        RoomSummary full = new RoomSummary("CCCCCC", "carol", 4, 4, false);

        assertEquals(waiting, RoomSummary.pickToJoin(List.of(playing, full, waiting)).orElseThrow());
        assertEquals(playing, RoomSummary.pickToJoin(List.of(full, playing)).orElseThrow());
        assertTrue(RoomSummary.pickToJoin(List.of(full)).isEmpty());
        assertTrue(RoomSummary.pickToJoin(List.of()).isEmpty());
    }
}
