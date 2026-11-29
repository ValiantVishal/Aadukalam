package com.ludorooms.client;

import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.Discovery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The games "Join a Game" has heard from, one entry per server (serverId) even when it answers
 * through several network adapters; the address shown is the one the host itself gives out
 * (bestIp) when we heard from it there. A game that hasn't answered for TIMEOUT_MS (a few
 * missed broadcasts) drops off the list.
 * Updated from the discovery thread, read from the EDT.
 */
public final class GameList {

    public static final long TIMEOUT_MS = 6000;

    /** One game on the network, as last heard. */
    public record FoundGame(String host, Discovery.GameInfo info, long lastSeen) {

        public String address() {
            return host + ":" + info.tcpPort();
        }

        // false: another app version, joining would be refused
        public boolean compatible() {
            return AppVersion.compatible(info.version(), AppVersion.current());
        }
    }

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, FoundGame> games = new LinkedHashMap<>();

    public void update(String host, Discovery.GameInfo info, long now) {
        String key = info.serverId() == null || info.serverId().isBlank() ? host + ":" + info.tcpPort() : info.serverId();
        lock.lock();
        try {
            FoundGame known = games.get(key);
            // keep the address we have unless this answer came from the host's own best one
            String address = known != null && !host.equals(info.bestIp()) ? known.host() : host;
            games.put(key, new FoundGame(address, info, now));
        } finally {
            lock.unlock();
        }
    }

    // the games still answering, by name; stale ones are removed
    public List<FoundGame> current(long now) {
        lock.lock();
        try {
            games.values().removeIf(g -> now - g.lastSeen() > TIMEOUT_MS);
            List<FoundGame> list = new ArrayList<>(games.values());
            list.sort(Comparator.comparing((FoundGame g) -> g.info().name().toLowerCase())
                    .thenComparing(FoundGame::address));
            return list;
        } finally {
            lock.unlock();
        }
    }

    public void clear() {
        lock.lock();
        try {
            games.clear();
        } finally {
            lock.unlock();
        }
    }
}
