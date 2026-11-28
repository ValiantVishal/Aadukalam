package com.ludorooms.server;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Sliding window chat limiter: at most maxRequests per window.
 */
public class RateLimiter {

    private final int maxRequests;
    private final long windowMillis;
    private final Deque<Long> timestamps = new ArrayDeque<>();

    public RateLimiter(int maxRequests, long windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000L;
    }

    public synchronized boolean allowRequest() {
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
    }
}
