package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages active room instances on the server.
 * Handles room creation with unique code generation and room lookup.
 */
public class RoomManager {

    private static final Logger logger = LoggerFactory.getLogger(RoomManager.class);
    private final Map<String, Room> activeRooms = new ConcurrentHashMap<>();

    /**
     * Creates a new private room with a generated unique 6-character room code.
     *
     * @param host creator of the room
     * @param requestedMax requested maximum capacity (clamped between MIN and MAX)
     * @return created Room instance
     */
    public Room createRoom(ClientHandler host, int requestedMax) {
        int capacity = Math.max(Protocol.MIN_ROOM_CAPACITY,
                       Math.min(Protocol.MAX_ROOM_CAPACITY, requestedMax));

        String code;
        // Keep generating until a unique active code is found
        do {
            code = RoomCodeUtil.generateRoomCode();
        } while (activeRooms.containsKey(code));

        Room room = new Room(code, capacity, host);
        activeRooms.put(code, room);
        logger.info("Created room {} with capacity {} (Host: {})", code, capacity, host.getNickname());
        return room;
    }

    /**
     * Look up an active room by code (case-insensitive).
     *
     * @param code 6-character room code
     * @return Room instance or null if not found
     */
    public Room getRoom(String code) {
        if (code == null) {
            return null;
        }
        return activeRooms.get(code.toUpperCase());
    }

    /**
     * Removes an empty room from active rooms map.
     *
     * @param code room code
     */
    public void removeRoom(String code) {
        if (code != null) {
            Room removed = activeRooms.remove(code.toUpperCase());
            if (removed != null) {
                logger.info("Removed empty room {}", code);
            }
        }
    }

    /**
     * Returns total count of active rooms.
     */
    public int getActiveRoomCount() {
        return activeRooms.size();
    }
}
