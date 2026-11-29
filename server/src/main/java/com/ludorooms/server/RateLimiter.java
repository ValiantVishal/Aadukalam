package com.ludorooms.server;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Sliding window chat limiter: at most maxRequests per window.
 */
public class RateLimiter {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private final int maxRequests;
    private final long windowMillis;
    private final Deque<Long> timestamps = new ArrayDeque<>();

    public RateLimiter(int maxRequests, long windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000L;
    }

    public boolean allowRequest() {
        lock.lock();
        try {
            long now = System.currentTimeMillis();

            // drop timestamps that fell out of the window
            while (!timestamps.isEmpty() && (now - timestamps.peekFirst()) > windowMillis) {
                timestamps.removeFirst();
            }

            if (timestamps.size() < maxRequests) {
                timestamps.addLast(now);
                return true;
            }

            return false;
        } finally {
            lock.unlock();
        }
    }
}
