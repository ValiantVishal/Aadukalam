package com.ludorooms.client;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One speaker's jitter buffer, ordered by sequence number. The receive thread offers frames as
 * they arrive (in any order); the playback thread polls one per 20 ms frame.
 * <ul>
 *   <li>A talk spurt starts playing once {@link #target()} frames are queued (40 ms at first).</li>
 *   <li>Frames play in sequence order. One that arrives late or out of order still plays if its
 *       turn hasn't come yet; only frames whose turn has passed are dropped (offer returns false).</li>
 *   <li>A missing frame is concealed: the last frame is repeated once, fading out, then silence.
 *       Playing goes on; only after {@link #END_OF_SPURT_FRAMES} empty frames is the spurt over,
 *       and the next one buffers up again.</li>
 *   <li>The target follows the measured jitter: it grows at once when arrivals get uneven (up to
 *       120 ms) and shrinks a frame at a time after 2 s of calm. A frame that misses its turn by
 *       a little also grows it, and playing holds for one frame (the last one, fading), so the
 *       play timing moves to where frames really arrive instead of staying where the first,
 *       lucky frames of the spurt put it.</li>
 *   <li>The delay can't build up: when more than {@link #trimLimit()} frames wait, the oldest are
 *       dropped down to the target.</li>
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
    static final int RESTART_JUMP = 1000;       // a sequence jump this big: the sender restarted
    static final int JUST_LATE_FRAMES = 3;      // late by up to this many frames: play later from now on

    private final ReentrantLock lock = new ReentrantLock();
    private final TreeMap<Integer, byte[]> frames = new TreeMap<>();
    private int target = MIN_TARGET;
    private boolean playing = false;
    private int nextSeq;             // the frame to play next, while playing
    private byte[] lastPlayed;       // for concealment
    private boolean concealedLast = false;
    private boolean holdPending = false;   // play one frame later from now on
    private int emptyPolls = 0;
    private int calmPolls = 0;
    private int dropped = 0;         // trimmed since the last takeDropped()
    private int concealed = 0;       // missing frames since the last takeConcealed()

    // arrival jitter (RFC 3550 style), from in-order arrivals against the 20 ms frame spacing
    private long lastArrivalNanos;
    private int lastArrivalSeq = -1;
    private double jitterMs = 0;

    // false: too late (its turn has passed) or a duplicate, so it's not played
    public boolean offer(int seq, byte[] frame, long arrivalNanos) {
        lock.lock();
        try {
            if (playing && Math.abs(seq - nextSeq) > RESTART_JUMP) {
                reset(); // the sender restarted its numbering
            }
            if (lastArrivalSeq >= 0 && Math.abs(seq - lastArrivalSeq) > RESTART_JUMP) {
                lastArrivalSeq = -1;
            }
            trackJitter(seq, arrivalNanos);
            if (playing && seq < nextSeq) {
                if (nextSeq - seq <= JUST_LATE_FRAMES && target < MAX_TARGET) {
                    target++;          // frames come later than we play them
                    holdPending = true;
                    calmPolls = 0;
                }
                return false;
            }
            if (frames.containsKey(seq)) {
                return false;
            }
            frames.put(seq, frame);
            return true;
        } finally {
            lock.unlock();
        }
    }

    // the frame to play now (real or concealed), or null (buffering, silence, nobody talking)
    public byte[] poll() {
        lock.lock();
        try {
            adaptDown();
            if (!playing) {
                if (frames.size() < target) {
                    return null;
                }
                playing = true;
                nextSeq = frames.firstKey();
                emptyPolls = 0;
            }
            trim();
            if (holdPending) {
                // play this frame's slot with the last sound, fading, and keep nextSeq waiting
                holdPending = false;
                if (lastPlayed != null && !concealedLast) {
                    concealedLast = true;
                    return fadeOut(lastPlayed);
                }
                return null;
            }
            byte[] frame = frames.remove(nextSeq);
            if (frame != null) {
                nextSeq++;
                emptyPolls = 0;
                lastPlayed = frame;
                concealedLast = false;
                return frame;
            }
            // this frame is missing: skip it (if it shows up later it's too late) and conceal
            nextSeq++;
            concealed++;
            if (frames.isEmpty() && ++emptyPolls >= END_OF_SPURT_FRAMES) {
                playing = false; // the next talk spurt buffers up again
                lastPlayed = null;
                return null;
            }
            if (!frames.isEmpty()) {
                emptyPolls = 0;
            }
            holdPending = false;
            if (lastPlayed != null && !concealedLast) {
                concealedLast = true;
                return fadeOut(lastPlayed);
            }
            return null;
        } finally {
            lock.unlock();
        }
    }

    // the last frame again, fading from full to silent: no click, no gap you notice
    static byte[] fadeOut(byte[] pcm) {
        byte[] out = new byte[pcm.length];
        int samples = pcm.length / 2;
        for (int i = 0; i < samples; i++) {
            short s = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
            int faded = (int) (s * (1.0 - (double) i / samples));
            out[2 * i] = (byte) faded;
            out[2 * i + 1] = (byte) (faded >> 8);
        }
        return out;
    }

    // true while a talk spurt is playing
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

    // missing frames (concealed or silent) since the last call (for the stats)
    public int takeConcealed() {
        lock.lock();
        try {
            int c = concealed;
            concealed = 0;
            return c;
        } finally {
            lock.unlock();
        }
    }

    // how many frames may wait before the oldest are dropped
    int trimLimit() {
        return Math.max(target + TRIM_SLACK, TRIM_AT_LEAST);
    }

    // enough room for about twice the jitter, plus one frame; 40..120 ms
    static int targetFor(double jitterMs) {
        int frames = 1 + (int) Math.round(2 * jitterMs / FRAME_MS);
        return Math.max(MIN_TARGET, Math.min(MAX_TARGET, frames));
    }

    private void trackJitter(int seq, long arrivalNanos) {
        if (lastArrivalSeq >= 0 && seq <= lastArrivalSeq) {
            return; // out of order: its timing says nothing about the spacing
        }
        if (lastArrivalSeq >= 0) {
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
    }

    private void trim() {
        if (frames.size() > trimLimit()) {
            while (frames.size() > target) {
                frames.pollFirstEntry();
                dropped++;
            }
            nextSeq = frames.firstKey();
        }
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

    private void reset() {
        frames.clear();
        playing = false;
        holdPending = false;
        lastPlayed = null;
        concealedLast = false;
        emptyPolls = 0;
    }

    // tests: the frames waiting, in play order
    Map<Integer, byte[]> waiting() {
        lock.lock();
        try {
            return new TreeMap<>(frames);
        } finally {
            lock.unlock();
        }
    }
}
