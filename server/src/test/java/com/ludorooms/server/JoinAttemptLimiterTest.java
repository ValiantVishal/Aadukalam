package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.*;

class JoinAttemptLimiterTest {

    private static final int WINDOW_SECONDS = 30;
    private static final long WINDOW_MS = WINDOW_SECONDS * 1000L;

    @Test
    @DisplayName("5 wrong codes block that IP for the rest of the window, other IPs are not affected")
    void blocksAfterTooManyFailures() throws UnknownHostException {
        JoinAttemptLimiter limiter = new JoinAttemptLimiter(5, WINDOW_SECONDS);
        InetAddress guesser = InetAddress.getByName("10.0.0.5");
        InetAddress friend = InetAddress.getByName("10.0.0.6");
        long t = 1_000_000;

        for (int i = 0; i < 4; i++) {
            limiter.recordFailure(guesser, t + i);
        }
        assertTrue(limiter.allowed(guesser, t + 10), "4 failures: still allowed");
        limiter.recordFailure(guesser, t + 10);
        assertFalse(limiter.allowed(guesser, t + 11), "5th failure blocks");
        assertTrue(limiter.allowed(friend, t + 11));

        // the oldest failure leaves the window: one more try is allowed
        assertTrue(limiter.allowed(guesser, t + WINDOW_MS));
    }

    @Test
    @DisplayName("prune forgets IPs whose failures are all older than the window")
    void pruneForgetsOldEntries() throws UnknownHostException {
        JoinAttemptLimiter limiter = new JoinAttemptLimiter(5, WINDOW_SECONDS);
        limiter.recordFailure(InetAddress.getByName("10.0.0.5"), 0);
        limiter.recordFailure(InetAddress.getByName("10.0.0.6"), WINDOW_MS);

        limiter.prune(WINDOW_MS + 1);

        assertEquals(1, limiter.trackedAddresses());
    }
}
