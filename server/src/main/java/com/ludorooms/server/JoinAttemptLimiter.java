package com.ludorooms.server;

import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts wrong room codes per IP so codes can't be guessed by brute force. Per IP rather than
 * per connection, so reconnecting doesn't reset it. Only failures count: joining a real room
 * is never slowed down.
 */
final class JoinAttemptLimiter {

    private final int maxFailures;
    private final long windowMillis;
    private final Map<InetAddress, Deque<Long>> failures = new ConcurrentHashMap<>();

    JoinAttemptLimiter(int maxFailures, int windowSeconds) {
        this.maxFailures = maxFailures;
        this.windowMillis = windowSeconds * 1000L;
    }

    // All changes go through compute*, which is atomic per key, so a prune can't drop a
    // deque that a failure is being added to.

    // false while this IP has had too many wrong codes within the window
    boolean allowed(InetAddress ip, long now) {
        boolean[] allowed = {true};
        failures.computeIfPresent(ip, (k, times) -> {
            dropOld(times, now);
            allowed[0] = times.size() < maxFailures;
            return times.isEmpty() ? null : times;
        });
        return allowed[0];
    }

    void recordFailure(InetAddress ip, long now) {
        failures.compute(ip, (k, times) -> {
            Deque<Long> t = times != null ? times : new ArrayDeque<>();
            dropOld(t, now);
            t.addLast(now);
            return t;
        });
    }

    // called by the sweeper so IPs that stopped trying don't stay in the map
    void prune(long now) {
        for (InetAddress ip : failures.keySet()) {
            failures.computeIfPresent(ip, (k, times) -> {
                dropOld(times, now);
                return times.isEmpty() ? null : times;
            });
        }
    }

    int trackedAddresses() {
        return failures.size();
    }

    private void dropOld(Deque<Long> times, long now) {
        while (!times.isEmpty() && now - times.peekFirst() >= windowMillis) {
            times.removeFirst();
        }
    }
}
