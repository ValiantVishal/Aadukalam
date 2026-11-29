package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JitterBufferTest {

    private static final long FRAME_NANOS = JitterBuffer.FRAME_MS * 1_000_000L;

    private static byte[] frame(int id) {
        return new byte[]{(byte) id};
    }

    @Test
    @DisplayName("A talk spurt starts after 40 ms of frames, not 60")
    void startsAtFortyMs() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        assertNull(jb.poll(), "one frame: still buffering");
        jb.offer(2, frame(2), FRAME_NANOS);
        assertEquals(1, jb.poll()[0]);
        assertEquals(2, jb.poll()[0]);
        assertEquals(JitterBuffer.MIN_TARGET * JitterBuffer.FRAME_MS, 40);
    }

    @Test
    @DisplayName("One missing frame mid-spurt doesn't restart the buffering")
    void gapDoesNotRebuffer() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        jb.offer(2, frame(2), FRAME_NANOS);
        jb.poll();
        jb.poll();
        assertNull(jb.poll(), "frame 3 is late");
        assertTrue(jb.isPlaying(), "still playing");
        jb.offer(3, frame(3), 3 * FRAME_NANOS);
        assertEquals(3, jb.poll()[0], "played as soon as it's there, no 40 ms refill");
    }

    @Test
    @DisplayName("After 100 ms without frames the spurt is over; the next one buffers again")
    void endOfSpurt() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        jb.offer(2, frame(2), FRAME_NANOS);
        jb.poll();
        jb.poll();
        for (int i = 0; i < JitterBuffer.END_OF_SPURT_FRAMES; i++) {
            assertNull(jb.poll());
        }
        assertFalse(jb.isPlaying());
        jb.offer(50, frame(50), 50 * FRAME_NANOS);
        assertNull(jb.poll(), "new spurt: buffering");
    }

    @Test
    @DisplayName("A burst of late frames is trimmed back to the target, so the delay comes down")
    void trimsABacklog() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        jb.offer(2, frame(2), FRAME_NANOS);
        jb.poll();
        // ten frames land at once (they were stuck somewhere on the way)
        for (int seq = 3; seq <= 12; seq++) {
            jb.offer(seq, frame(seq), 2 * FRAME_NANOS);
        }
        byte[] next = jb.poll();
        assertTrue(jb.depth() <= jb.target(), "depth " + jb.depth());
        assertEquals(12 - jb.depth(), next[0], "the oldest were dropped, the newest kept");
        assertTrue(jb.takeDropped() > 0);
        assertEquals(0, jb.takeDropped(), "counted once");
    }

    @Test
    @DisplayName("A queue within the limit is left alone")
    void smallQueueKept() {
        JitterBuffer jb = new JitterBuffer();
        for (int seq = 1; seq <= JitterBuffer.TRIM_AT_LEAST; seq++) {
            jb.offer(seq, frame(seq), seq * FRAME_NANOS);
        }
        assertEquals(1, jb.poll()[0]);
        assertEquals(0, jb.takeDropped());
    }

    @Test
    @DisplayName("The target grows with jitter (max 120 ms) and comes back down after 2 s of calm")
    void adaptiveTarget() {
        assertEquals(JitterBuffer.MIN_TARGET, JitterBuffer.targetFor(0.5));
        assertEquals(4, JitterBuffer.targetFor(20));
        assertEquals(JitterBuffer.MAX_TARGET, JitterBuffer.targetFor(200));

        JitterBuffer jb = new JitterBuffer();
        long t = 0;
        // arrivals alternating 0 and 40 ms apart: 20 ms of jitter
        for (int seq = 1; seq <= 60; seq++) {
            t += (seq % 2 == 0) ? 2 * FRAME_NANOS : 0;
            jb.offer(seq, frame(seq), t);
        }
        assertTrue(jb.target() >= 3, "target " + jb.target());
        int grown = jb.target();

        // then steady arrivals: the jitter estimate decays, the target shrinks slowly
        JitterBuffer calm = jb;
        for (int seq = 61; seq <= 600; seq++) {
            t += FRAME_NANOS;
            calm.offer(seq, frame(seq), t);
            calm.poll();
        }
        assertTrue(calm.target() < grown, "shrunk from " + grown + " to " + calm.target());
        assertTrue(calm.target() >= JitterBuffer.MIN_TARGET);
    }
}
