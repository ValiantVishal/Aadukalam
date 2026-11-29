package com.ludorooms.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Plays incoming voice. Each speaker gets a small jitter buffer; every frame we take one frame
 * from each speaker and sum them (clamped to 16-bit).
 * <p>
 * The speaker sets the pace: a frame (silence when nobody talks) is written every round, and
 * write() blocks until the line has room for it, so we play exactly as fast as the sound card
 * does. No sleep: Thread.sleep(20) overshoots on Windows, the loop fell behind the 50 frames a
 * second coming in, and the queue filled up (delay) until frames were dropped (breaks).
 */
public class AudioPlayback implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(AudioPlayback.class);

    private static final int SAMPLES_PER_FRAME = AudioCapture.FRAME_SIZE_BYTES / 2; // 160 samples per 20 ms frame
    private static final int JITTER_FRAMES = 3; // ~60 ms buffer delay
    // The speaker line is kept full (write() blocks), so its size is delay: 3 frames = 60 ms.
    // Smaller underruns when the thread is late (GC, a busy PC); bigger only adds delay.
    static final int SPEAKER_LINE_FRAMES = Integer.getInteger("voice.speaker.frames", 3);

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicBoolean deafened = new AtomicBoolean(false);

    private final Map<Integer, SpeakerStream> speakerStreams = new ConcurrentHashMap<>();

    private SourceDataLine sourceLine;
    private boolean audioAvailable = false;
    private final VoiceStats stats;

    private static class SpeakerStream {
        int highestSeq = -1;
        final Queue<byte[]> frameQueue = new ConcurrentLinkedQueue<>();
        boolean buffering = true;
        volatile long lastFrameTime = System.currentTimeMillis();
        // jitter (stats only): arrival time of the last packet, and the smoothed estimate
        long lastArrivalNanos = 0;
        int lastArrivalSeq = -1;
        double jitterMicros = 0;
    }

    public AudioPlayback() {
        this(new VoiceStats());
    }

    public AudioPlayback(VoiceStats stats) {
        this.stats = stats;
        AudioFormat f = AudioCapture.AUDIO_FORMAT;
        double bytesPerMs = f.getFrameRate() * f.getFrameSize() / 1000.0;
        stats.lineFormat(AudioCapture.FRAME_SIZE_BYTES / bytesPerMs, bytesPerMs);
        stats.jitterTarget(JITTER_FRAMES);
        initAudioLine();
    }

    private void initAudioLine() {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, AudioCapture.AUDIO_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            logger.warn("Speaker doesn't support {}", AudioCapture.AUDIO_FORMAT);
            return;
        }

        try {
            sourceLine = (SourceDataLine) AudioSystem.getLine(info);
            sourceLine.open(AudioCapture.AUDIO_FORMAT, AudioCapture.FRAME_SIZE_BYTES * SPEAKER_LINE_FRAMES);
            sourceLine.start();
            audioAvailable = true;
            stats.playbackBuffer(sourceLine.getBufferSize()); // what the driver really gave us
            logger.debug("Speaker open: {}", AudioCapture.AUDIO_FORMAT);
        } catch (LineUnavailableException | SecurityException e) {
            logger.warn("Speaker line unavailable: {}", e.getMessage());
        }
    }

    public boolean isAudioAvailable() {
        return audioAvailable;
    }

    public void setDeafened(boolean deafen) {
        deafened.set(deafen);
    }

    public boolean isDeafened() {
        return deafened.get();
    }

    public void enqueueFrame(int token, int seq, byte[] pcmFrame) {
        if (deafened.get()) {
            return;
        }

        SpeakerStream stream = speakerStreams.computeIfAbsent(token, k -> new SpeakerStream());

        // drop late or duplicate packets (a big backwards jump means the sender restarted, so let it through)
        if (stream.highestSeq != -1 && seq <= stream.highestSeq && (stream.highestSeq - seq < 10000)) {
            logger.debug("Late packet from {}: seq {} <= {}", token, seq, stream.highestSeq);
            stats.latePacket();
            return;
        }
        int gap = stream.highestSeq == -1 || seq < stream.highestSeq ? 0 : seq - stream.highestSeq - 1;
        stats.packetReceived(gap);
        trackJitter(stream, seq);
        stream.highestSeq = seq;
        stream.lastFrameTime = System.currentTimeMillis();
        stream.frameQueue.offer(pcmFrame);

        // cap at ~200ms, drop the oldest
        while (stream.frameQueue.size() > 10) {
            stream.frameQueue.poll();
            stats.queueDrop();
        }
    }

    // RFC 3550 interarrival jitter: how far arrivals stray from one frame apart, smoothed over 16
    private void trackJitter(SpeakerStream stream, int seq) {
        long now = System.nanoTime();
        if (stream.lastArrivalSeq >= 0 && seq > stream.lastArrivalSeq) {
            double expectedMicros = (seq - stream.lastArrivalSeq) * 20_000.0;
            double d = Math.abs((now - stream.lastArrivalNanos) / 1000.0 - expectedMicros);
            stream.jitterMicros += (d - stream.jitterMicros) / 16;
            stats.jitter(Math.round(stream.jitterMicros));
        }
        stream.lastArrivalNanos = now;
        stream.lastArrivalSeq = seq;
    }

    @Override
    public void run() {
        if (!audioAvailable || sourceLine == null) {
            return;
        }

        byte[] mixedBuffer = new byte[AudioCapture.FRAME_SIZE_BYTES];
        int[] sampleSum = new int[SAMPLES_PER_FRAME];

        while (running.get()) {
            try {
                Arrays.fill(sampleSum, 0);
                if (deafened.get()) {
                    speakerStreams.clear(); // keep writing silence: the line keeps the pace
                }

                boolean hasAudio = false;

                for (SpeakerStream stream : speakerStreams.values()) {
                    // wait for a few frames before playing a speaker
                    if (stream.buffering) {
                        if (stream.frameQueue.size() >= JITTER_FRAMES) {
                            stream.buffering = false;
                        } else {
                            continue;
                        }
                    }

                    byte[] frame = stream.frameQueue.poll();
                    if (frame != null && frame.length >= AudioCapture.FRAME_SIZE_BYTES) {
                        hasAudio = true;
                        for (int i = 0; i < SAMPLES_PER_FRAME; i++) {
                            int pcmIndex = i * 2;
                            short sample = (short) ((frame[pcmIndex] & 0xFF) | (frame[pcmIndex + 1] << 8));
                            sampleSum[i] += sample;
                        }
                    } else {
                        // ran dry, buffer up again
                        stream.buffering = true;
                        stats.underrun();
                    }
                }
                long queued = 0;
                for (SpeakerStream stream : speakerStreams.values()) {
                    queued += stream.frameQueue.size();
                }
                stats.queued(queued);
                stats.playbackFill(sourceLine.getBufferSize() - sourceLine.available());

                // clamp to 16-bit (all zeros = silence when nobody talks)
                for (int i = 0; i < SAMPLES_PER_FRAME; i++) {
                    int mixed = Math.max(-32768, Math.min(32767, sampleSum[i]));
                    int pcmIndex = i * 2;
                    mixedBuffer[pcmIndex] = (byte) (mixed & 0xFF);
                    mixedBuffer[pcmIndex + 1] = (byte) ((mixed >> 8) & 0xFF);
                }
                // the line ran empty before this write: a gap you can hear (we were late)
                if (sourceLine.available() >= sourceLine.getBufferSize()) {
                    stats.underrun();
                }
                // blocks until the speaker has room: this is the 20 ms clock
                sourceLine.write(mixedBuffer, 0, AudioCapture.FRAME_SIZE_BYTES);

                if (!hasAudio) {
                    // forget speakers that have been quiet for 2s
                    long now = System.currentTimeMillis();
                    speakerStreams.entrySet().removeIf(e -> e.getValue().frameQueue.isEmpty()
                            && (now - e.getValue().lastFrameTime > 2000));
                }
            } catch (Exception e) {
                if (running.get()) {
                    logger.debug("Error during audio playback: {}", e.getMessage());
                }
            }
        }

        close();
    }

    public void stop() {
        running.set(false);
    }

    public void close() {
        running.set(false);
        if (sourceLine != null) {
            try {
                sourceLine.drain();
                sourceLine.stop();
                sourceLine.close();
            } catch (Exception ignored) {
            }
        }
    }
}
