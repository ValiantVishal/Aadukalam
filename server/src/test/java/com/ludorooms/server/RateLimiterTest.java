package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterTest {

    @Test
    @DisplayName("Should allow up to 5 requests in 10s window and block 6th request")
    void testRateLimitEnforcement() {
        RateLimiter limiter = new RateLimiter(5, 10);

        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allowRequest(), "Request " + (i + 1) + " should be allowed");
        }

        assertFalse(limiter.allowRequest(), "6th request should be blocked by rate limiter");
    }
}
