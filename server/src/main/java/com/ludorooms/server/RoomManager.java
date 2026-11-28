package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * All open rooms by code. Creates rooms with unique codes and deletes them once empty.
 */
public class RoomManager {

    private static final Logger logger = LoggerFactory.getLogger(RoomManager.class);
    private final Map<String, Room> activeRooms = new ConcurrentHashMap<>();

    // capacity gets clamped to 2..8
    public Room createRoom(ClientHandler host, int requestedMax) {
        int capacity = Math.max(Protocol.MIN_ROOM_CAPACITY,
                       Math.min(Protocol.MAX_ROOM_CAPACITY, requestedMax));

        String code;
        // retry if the code is already taken
        do {
            code = RoomCodeUtil.generateRoomCode();
        } while (activeRooms.containsKey(code));

        Room room = new Room(code, capacity, host);
        activeRooms.put(code, room);
        logger.info("Created room {} with capacity {} (Host: {})", code, capacity, host.getNickname());
        return room;
    }

    public Room getRoom(String code) {
        if (code == null) {
            return null;
        }
        return activeRooms.get(code.toUpperCase());
    }

    public void removeRoom(String code) {
        if (code != null) {
            Room removed = activeRooms.remove(code.toUpperCase());
            if (removed != null) {
                logger.info("Removed empty room {}", code);
            }
        }
    }

    public int getActiveRoomCount() {
        return activeRooms.size();
    }
}
