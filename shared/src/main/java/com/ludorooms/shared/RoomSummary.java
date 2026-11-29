package com.ludorooms.shared;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * One open room as the ROOMS reply lists it: code:host:members:capacity:playing (1 = a match
 * is running). Nicknames and codes never contain ':' or ',', so they need no escaping.
 * "Join a Game" uses it to go straight into the host's room, no code to type.
 */
public record RoomSummary(String code, String host, int members, int capacity, boolean playing) {

    public boolean hasSpace() {
        return members < capacity;
    }

    public String encode() {
        return code + ":" + host + ":" + members + ":" + capacity + ":" + (playing ? 1 : 0);
    }

    public static String encodeList(List<RoomSummary> rooms) {
        List<String> parts = new ArrayList<>();
        for (RoomSummary room : rooms) {
            parts.add(room.encode());
        }
        return String.join(",", parts);
    }

    // malformed entries are skipped
    public static List<RoomSummary> decodeList(String csv) {
        List<RoomSummary> rooms = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return rooms;
        }
        for (String entry : csv.split(",")) {
            String[] f = entry.split(":", -1);
            if (f.length != 5 || f[0].isBlank()) {
                continue;
            }
            try {
                rooms.add(new RoomSummary(f[0], f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]), "1".equals(f[4])));
            } catch (NumberFormatException ignored) {
                // skip it
            }
        }
        return rooms;
    }

    // the room a joiner goes into: one with space, a room still waiting before one mid-match
    // (mid-match you only watch); empty when every room is full
    public static Optional<RoomSummary> pickToJoin(List<RoomSummary> rooms) {
        return rooms.stream()
                .filter(RoomSummary::hasSpace)
                .min(Comparator.comparing(RoomSummary::playing));
    }
}
