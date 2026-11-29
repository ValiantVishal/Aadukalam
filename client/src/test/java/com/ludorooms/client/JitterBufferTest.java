package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JitterBufferTest {

    private static final long FRAME_NANOS = JitterBuffer.FRAME_MS * 1_000_000L;
    private static final int PCM_BYTES = 320;

    // a 20 ms PCM frame whose samples all equal id (so frames can be told apart)
    private static byte[] frame(int id) {
        byte[] pcm = new byte[PCM_BYTES];
        for (int i = 0; i < PCM_BYTES; i += 2) {
            pcm[i] = (byte) id;
            pcm[i + 1] = (byte) (id >> 8);
        }
        return pcm;
    }

    private static int id(byte[] pcm) {
        return (short) ((pcm[0] & 0xFF) | (pcm[1] << 8));
    }

    @Test
    @DisplayName("A talk spurt starts after 40 ms of frames")
    void startsAtFortyMs() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        assertNull(jb.poll(), "one frame: still buffering");
        jb.offer(2, frame(2), FRAME_NANOS);
        assertEquals(1, id(jb.poll()));
        assertEquals(2, id(jb.poll()));
    }

    @Test
    @DisplayName("Frames that arrive out of order are played in order")
    void reordersFrames() {
        JitterBuffer jb = new JitterBuffer();
        assertTrue(jb.offer(1, frame(1), 0));
        assertTrue(jb.offer(3, frame(3), FRAME_NANOS));
        assertTrue(jb.offer(2, frame(2), FRAME_NANOS + 1)); // late, but before its turn
        assertEquals(1, id(jb.poll()));
        assertEquals(2, id(jb.poll()));
        assertEquals(3, id(jb.poll()));
    }

    @Test
    @DisplayName("Only a frame whose turn has passed is dropped; duplicates too")
    void dropsTrulyLateFrames() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        jb.offer(2, frame(2), FRAME_NANOS);
        jb.offer(4, frame(4), 3 * FRAME_NANOS);
        jb.poll();
        jb.poll();
        jb.poll(); // 3 is missing: concealed, its turn is over
        assertFalse(jb.offer(3, frame(3), 4 * FRAME_NANOS), "too late");
        assertFalse(jb.offer(4, frame(4), 4 * FRAME_NANOS), "duplicate");
        jb.poll(); // the late frame moved playing one frame later
        assertEquals(4, id(jb.poll()));
    }

    @Test
    @DisplayName("A frame that just misses its turn moves playing later, so the next ones are in time")
    void lateFrameMovesPlayingLater() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1), 0);
        jb.offer(2, frame(2), FRAME_NANOS);
        jb.poll();
        jb.poll();
        int before = jb.target();
        jb.poll(); // 3 hasn't come: concealed, its turn passes
        assertFalse(jb.offer(3, frame(3), 3 * FRAME_NANOS), "3 is too late");
        assertEquals(before + 1, jb.target(), "a bigger target");
        jb.offer(4, frame(4), 3 * FRAME_NANOS);
        assertNull(jb.poll(), "holds one frame (the fade was already played)");
        assertEquals(4, id(jb.poll()), "then 4 plays, one frame later than before");
    }

    @Test
    @DisplayName("A missing frame: the last one repeats once, fading out; then silence")
    void concealsLoss() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(1, frame(1000), 0);
        jb.offer(2, frame(1000), FRAME_NANOS);
        jb.offer(5, frame(5), 4 * FRAME_NANOS);
        jb.poll();
        jb.poll();

        byte[] concealed = jb.poll(); // 3 missing
        assertNotNull(concealed);
        assertEquals(1000, id(concealed), "starts at the last frame's level");
        int lastSample = (short) ((concealed[PCM_BYTES - 2] & 0xFF) | (concealed[PCM_BYTES - 1] << 8));
        assertTrue(Math.abs(lastSample) < 20, "fades to silence, ends at " + lastSample);

        assertNull(jb.poll(), "4 missing too: silence, not the same sound again");
        assertTrue(jb.isPlaying(), "still playing: 5 is waiting");
        assertEquals(5, id(jb.poll()));
        assertEquals(2, jb.takeConcealed());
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
            jb.poll();
        }
        assertFalse(jb.isPlaying());
        jb.offer(50, frame(50), 50 * FRAME_NANOS);
        assertNull(jb.poll(), "new spurt: buffering");
    }

    @Test
    @DisplayName("A sender that restarts its numbering is followed, not dropped as late")
    void senderRestart() {
        JitterBuffer jb = new JitterBuffer();
        jb.offer(50_000, frame(1), 0);
        jb.offer(50_001, frame(2), FRAME_NANOS);
        jb.poll();
        assertTrue(jb.offer(1, frame(7), 2 * FRAME_NANOS), "seq went back to 1: a restart");
        jb.offer(2, frame(8), 3 * FRAME_NANOS);
        assertEquals(7, id(jb.poll()));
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
        assertEquals(12 - jb.depth(), id(next), "the oldest were dropped, the newest kept");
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
        assertEquals(1, id(jb.poll()));
        assertEquals(0, jb.takeDropped());
    }

    @Test
    @DisplayName("The target grows with jitter (max 120 ms) and comes back down after 2 s of calm")
    void adaptiveTarget() {
        assertEquals(JitterBuffer.MIN_TARGET, JitterBuffer.targetFor(0.5));
        assertEquals(JitterBuffer.MIN_TARGET, JitterBuffer.targetFor(12));
        assertEquals(3, JitterBuffer.targetFor(20));
        assertEquals(JitterBuffer.MAX_TARGET, JitterBuffer.targetFor(200));

        JitterBuffer jb = new JitterBuffer();
        long t = 0;
        // arrivals alternating 0 and 40 ms apart: about 20 ms of jitter
        for (int seq = 1; seq <= 60; seq++) {
            t += (seq % 2 == 0) ? 2 * FRAME_NANOS : 0;
            jb.offer(seq, frame(seq), t);
        }
        assertTrue(jb.target() >= 3, "target " + jb.target());
        int grown = jb.target();

        // then steady arrivals: the jitter estimate decays, the target shrinks slowly
        for (int seq = 61; seq <= 600; seq++) {
            t += FRAME_NANOS;
            jb.offer(seq, frame(seq), t);
            jb.poll();
        }
        assertTrue(jb.target() < grown, "shrunk from " + grown + " to " + jb.target());
        assertTrue(jb.target() >= JitterBuffer.MIN_TARGET);
    }
}
