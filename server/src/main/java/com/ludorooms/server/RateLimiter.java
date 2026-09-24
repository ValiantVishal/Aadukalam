package com.ludorooms.server;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Sliding-window rate limiter to prevent chat spam.
 * Restricts user to a maximum number of requests within a rolling time window (e.g. 5 messages per 10 seconds).
 */
public class RateLimiter {

    private final int maxRequests;
    private final long windowMillis;
    private final Deque<Long> timestamps = new ArrayDeque<>();

    public RateLimiter(int maxRequests, long windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000L;
    }

    /**
     * Checks if a request is allowed under the rate limit.
     *
     * @return true if allowed, false if rate limit exceeded
     */
    public synchronized boolean allowRequest() {
        long now = System.currentTimeMillis();

        // Evict timestamps older than the rolling window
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
