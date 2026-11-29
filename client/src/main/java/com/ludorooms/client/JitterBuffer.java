package com.ludorooms.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One speaker's jitter buffer. The receive thread offers frames as they arrive; the playback
 * thread polls one per 20 ms frame.
 * <ul>
 *   <li>A talk spurt starts playing once {@link #target()} frames are queued (40 ms at first).</li>
 *   <li>The target follows the measured jitter: it grows at once when arrivals get uneven
 *       (up to 120 ms) and shrinks a frame at a time after 2 s of calm.</li>
 *   <li>A missing frame while playing doesn't restart the buffering: poll() returns null for
 *       that frame and playing goes on. Only after {@link #END_OF_SPURT_FRAMES} empty frames is
 *       the spurt over, and the next one buffers up again.</li>
 *   <li>The delay can't build up: when more than {@link #trimLimit()} frames wait (a burst of
 *       late packets), the oldest are dropped down to the target.</li>
 * </ul>
 */
public final class JitterBuffer {

    public static final int FRAME_MS = 20;
    public static final int MIN_TARGET = 2;   // 40 ms
    public static final int MAX_TARGET = 6;   // 120 ms
    static final int END_OF_SPURT_FRAMES = 5; // 100 ms without frames: they stopped talking
    static final int SHRINK_AFTER_FRAMES = 100; // 2 s of low jitter before the target comes down
    static final int TRIM_SLACK = 2;            // frames over the target we let pass
    static final int TRIM_AT_LEAST = 5;         // never trim below 100 ms of queue

    private final ReentrantLock lock = new ReentrantLock();
    private final Deque<byte[]> frames = new ArrayDeque<>();
    private int target = MIN_TARGET;
    private boolean playing = false;
    private int emptyPolls = 0;
    private int calmPolls = 0;
    private int dropped = 0; // trimmed since the last takeDropped()

    // arrival jitter (RFC 3550 style), from arrival times against the 20 ms frame spacing
    private long lastArrivalNanos;
    private int lastArrivalSeq = -1;
    private double jitterMs = 0;

    public void offer(int seq, byte[] frame, long arrivalNanos) {
        lock.lock();
        try {
            if (lastArrivalSeq >= 0 && seq > lastArrivalSeq) {
                double expected = (seq - lastArrivalSeq) * (double) FRAME_MS;
                double d = Math.abs((arrivalNanos - lastArrivalNanos) / 1e6 - expected);
                jitterMs += (d - jitterMs) / 16;
                int needed = targetFor(jitterMs);
                if (needed > target) {
                    target = needed; // grow at once: late frames would be audible
                    calmPolls = 0;
                }
            }
            lastArrivalNanos = arrivalNanos;
            lastArrivalSeq = seq;
            frames.addLast(frame);
        } finally {
            lock.unlock();
        }
    }

    // the frame to play now, or null (still buffering, a gap, or nobody talking)
    public byte[] poll() {
        lock.lock();
        try {
            adaptDown();
            if (!playing) {
                if (frames.size() < target) {
                    return null;
                }
                playing = true;
            }
            trim();
            byte[] frame = frames.pollFirst();
            if (frame == null) {
                if (++emptyPolls >= END_OF_SPURT_FRAMES) {
                    playing = false; // the next talk spurt buffers up again
                    emptyPolls = 0;
                }
                return null;
            }
            emptyPolls = 0;
            return frame;
        } finally {
            lock.unlock();
        }
    }

    // true while a talk spurt is playing and this frame had nothing: an audible gap
    public boolean isPlaying() {
        lock.lock();
        try {
            return playing;
        } finally {
            lock.unlock();
        }
    }

    public int depth() {
        lock.lock();
        try {
            return frames.size();
        } finally {
            lock.unlock();
        }
    }

    public int target() {
        lock.lock();
        try {
            return target;
        } finally {
            lock.unlock();
        }
    }

    public double jitterMs() {
        lock.lock();
        try {
            return jitterMs;
        } finally {
            lock.unlock();
        }
    }

    // how many frames may wait before the oldest are dropped
    int trimLimit() {
        return Math.max(target + TRIM_SLACK, TRIM_AT_LEAST);
    }

    private void trim() {
        if (frames.size() > trimLimit()) {
            while (frames.size() > target) {
                frames.pollFirst();
                dropped++;
            }
        }
    }

    // frames dropped by trimming since the last call (for the stats)
    public int takeDropped() {
        lock.lock();
        try {
            int d = dropped;
            dropped = 0;
            return d;
        } finally {
            lock.unlock();
        }
    }

    // enough room for about three times the jitter, one frame extra; 40..120 ms
    static int targetFor(double jitterMs) {
        int frames = 1 + (int) Math.ceil(3 * jitterMs / FRAME_MS);
        return Math.max(MIN_TARGET, Math.min(MAX_TARGET, frames));
    }

    private void adaptDown() {
        if (targetFor(jitterMs) < target) {
            if (++calmPolls >= SHRINK_AFTER_FRAMES) {
                target--;
                calmPolls = 0;
            }
        } else {
            calmPolls = 0;
        }
    }
}
