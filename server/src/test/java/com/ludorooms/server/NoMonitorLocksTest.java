package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The server targets Java 21, where a virtual thread waiting on a monitor (synchronized)
 * pins its carrier thread. Client threads are virtual, so these classes use ReentrantLock.
 * (JDK 24+ no longer pins, which is why this can't be seen on a newer dev JDK.)
 */
class NoMonitorLocksTest {

    @Test
    @DisplayName("Classes used by client threads have no synchronized methods")
    void noSynchronizedMethods() {
        List<String> found = Stream.of(ClientHandler.class, Room.class, GameRoom.class,
                        RateLimiter.class, VoiceRelay.class, ChatServer.class, RoomManager.class)
                .flatMap(c -> Arrays.stream(c.getDeclaredMethods()))
                .filter(m -> Modifier.isSynchronized(m.getModifiers()))
                .map(Method::toString)
                .toList();
        assertEquals(List.of(), found);
    }
}
