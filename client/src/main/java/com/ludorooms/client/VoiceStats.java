package com.ludorooms.client;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;

/**
 * Live voice numbers for the F3 overlay. The capture, playback and receive threads only bump
 * counters here (no locks, no Swing); the overlay takes a snapshot() on the EDT twice a second.
 */
public final class VoiceStats {

    // frame and line facts, set when the lines open
    private volatile double frameMs = 20;
    private volatile double bytesPerMs = 16;
    private volatile int captureBufferBytes = -1;  // -1 = no line
    private volatile int playbackBufferBytes = -1;
    private volatile int jitterTargetFrames = 0;

    // updated by the threads
    private final LongAdder sent = new LongAdder();
    private final LongAdder received = new LongAdder();
    private final LongAdder expected = new LongAdder();   // received + gaps seen in the sequence numbers
    private final LongAdder late = new LongAdder();       // dropped: older than what was already played
    private final LongAdder underruns = new LongAdder();  // the speaker line ran dry: a click
    private final LongAdder missing = new LongAdder();    // frames concealed or silent mid-spurt
    private final LongAdder queueDrops = new LongAdder(); // dropped because the queue was full
    private final AtomicLong jitterMicros = new AtomicLong(); // RFC 3550 style, smoothed
    private final AtomicLong queuedFrames = new AtomicLong();  // all speakers, after the last mix
    private final AtomicLong playbackFillBytes = new AtomicLong(); // waiting in the speaker line
    private final AtomicLongArray lastTick = new AtomicLongArray(6); // counters at the last snapshot
    private volatile long lastTickNanos = System.nanoTime();

    public void lineFormat(double frameMs, double bytesPerMs) {
        this.frameMs = frameMs;
        this.bytesPerMs = bytesPerMs;
    }

    public void captureBuffer(int bytes) {
        captureBufferBytes = bytes;
    }

    public void playbackBuffer(int bytes) {
        playbackBufferBytes = bytes;
    }

    public void jitterTarget(int frames) {
        jitterTargetFrames = frames;
    }

    public void packetSent() {
        sent.increment();
    }

    // a voice packet with the highest number so far arrived; gap = frames skipped before it
    public void packetReceived(int gap) {
        received.increment();
        expected.add(1 + Math.max(0, gap));
    }

    // an out-of-order packet arrived in time and fills one of those gaps
    public void gapFilled() {
        received.increment();
    }

    public void missingFrame() {
        missing.increment();
    }

    public void latePacket() {
        late.increment();
    }

    public void underrun() {
        underruns.increment();
    }

    public void queueDrop() {
        queueDrops.increment();
    }

    public void jitter(long micros) {
        jitterMicros.set(micros);
    }

    public void queued(long frames) {
        queuedFrames.set(frames);
    }

    public void playbackFill(long bytes) {
        playbackFillBytes.set(bytes);
    }

    /** What the overlay shows. Rates are per second since the previous snapshot. */
    public record Snapshot(double estimatedDelayMs, double lossPercent, double jitterMs, double jitterBufferMs,
                           int jitterTargetMs, long queuedFrames, double captureBufferMs, double playbackBufferMs,
                           double playbackFillMs, double underrunsPerSecond, double missingPerSecond,
                           double queueDropsPerSecond, double sentPerSecond, double receivedPerSecond) {
    }

    public Snapshot snapshot() {
        long now = System.nanoTime();
        double seconds = Math.max(0.001, (now - lastTickNanos) / 1e9);
        lastTickNanos = now;
        long s = sent.sum();
        long r = received.sum();
        long e = expected.sum();
        long u = underruns.sum();
        long d = queueDrops.sum();
        long ds = s - lastTick.getAndSet(0, s);
        long dr = r - lastTick.getAndSet(1, r);
        long de = e - lastTick.getAndSet(2, e);
        long du = u - lastTick.getAndSet(3, u);
        long dd = d - lastTick.getAndSet(4, d);
        long mi = missing.sum();
        long dm = mi - lastTick.getAndSet(5, mi);

        double loss = de > 0 ? 100.0 * (de - dr) / de : 0;
        double queueMs = queuedFrames.get() * frameMs;
        double fillMs = playbackFillBytes.get() / bytesPerMs;
        // what this side adds: one frame being captured + the jitter queue + the speaker line.
        // The sender's mic line and the network aren't visible from here (different clocks).
        double delay = frameMs + queueMs + fillMs;
        return new Snapshot(delay, Math.max(0, loss), jitterMicros.get() / 1000.0, queueMs,
                (int) Math.round(jitterTargetFrames * frameMs), queuedFrames.get(),
                captureBufferBytes < 0 ? -1 : captureBufferBytes / bytesPerMs,
                playbackBufferBytes < 0 ? -1 : playbackBufferBytes / bytesPerMs,
                fillMs, du / seconds, dm / seconds, dd / seconds, ds / seconds, dr / seconds);
    }
}
