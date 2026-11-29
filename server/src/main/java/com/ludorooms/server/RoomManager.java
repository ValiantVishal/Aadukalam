package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.server.game.GameTimers;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import com.ludorooms.shared.RoomSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

/**
 * All open rooms by code. Creates rooms with unique codes and deletes them once empty.
 */
public class RoomManager {

    private static final Logger logger = LoggerFactory.getLogger(RoomManager.class);
    private final Map<String, Room> activeRooms = new ConcurrentHashMap<>();
    private final ScheduledExecutorService gameTimers;

    public RoomManager() {
        this(GameTimers.fallback());
    }

    // gameTimers: the server's one turn-timer scheduler, shared by every room's games
    public RoomManager(ScheduledExecutorService gameTimers) {
        this.gameTimers = gameTimers;
    }

    // Capacity gets clamped to 2..8. The host is already a member when the room becomes
    // findable, so a joiner can't slip in first. putIfAbsent claims the code in one step:
    // two creates drawing the same code can't overwrite each other.
    public Room createRoom(ClientHandler host, int requestedMax) {
        int capacity = Math.max(Protocol.MIN_ROOM_CAPACITY,
                       Math.min(Protocol.MAX_ROOM_CAPACITY, requestedMax));

        Room room;
        do {
            room = new Room(RoomCodeUtil.generateRoomCode(), capacity, host, gameTimers);
            room.addMember(host);
        } while (activeRooms.putIfAbsent(room.getRoomCode(), room) != null);

        String code = room.getRoomCode();
        logger.info("Created room {} with capacity {} (Host: {})", code, capacity, host.getNickname());
        return room;
    }

    public Room getRoom(String code) {
        if (code == null) {
            return null;
        }
        return activeRooms.get(code.toUpperCase(Locale.ROOT));
    }

    public void removeRoom(String code) {
        if (code != null) {
            Room removed = activeRooms.remove(code.toUpperCase(Locale.ROOT));
            if (removed != null) {
                logger.info("Removed empty room {}", code);
            }
        }
    }

    // server shutdown: end every running match so no timer fires into a closing server
    public void stopAllGames() {
        for (Room room : activeRooms.values()) {
            GameRoom game = room.getActiveGame();
            if (game != null) {
                game.stop();
            }
        }
    }

    // what ROOMS lists, oldest code first so every client sees the same order
    public List<RoomSummary> summaries() {
        List<RoomSummary> list = new ArrayList<>();
        for (Room room : activeRooms.values()) {
            GameRoom game = room.getActiveGame();
            ClientHandler host = room.getHost();
            if (host == null || host.getNickname() == null) {
                continue;
            }
            list.add(new RoomSummary(room.getRoomCode(), host.getNickname(), room.getMembers().size(),
                    room.getMaxMembers(), game != null && !game.isGameOver()));
        }
        list.sort(Comparator.comparing(RoomSummary::code));
        return list;
    }

    public int getActiveRoomCount() {
        return activeRooms.size();
    }
}
