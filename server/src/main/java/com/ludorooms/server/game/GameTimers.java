package com.ludorooms.server.game;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/**
 * Turn timers for all games run on one scheduler thread, instead of a thread per game
 * (a finished game used to keep its thread until the room closed). The server owns its
 * scheduler and shuts it down in stop().
 */
public final class GameTimers {

    private GameTimers() {
    }

    // one daemon thread; cancelled timers are removed right away instead of piling up
    public static ScheduledExecutorService create(String threadName) {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(r, threadName);
            t.setDaemon(true);
            return t;
        });
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    // for rooms and games built without a server (unit tests): shared, daemon, lives with the JVM
    public static ScheduledExecutorService fallback() {
        return Fallback.INSTANCE;
    }

    private static final class Fallback {
        static final ScheduledExecutorService INSTANCE = create("game-timers-fallback");
    }
}
