package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles audio playback, jitter buffering, packet ordering, and multi-speaker mixing.
 * Sums 16-bit PCM samples with clipping protection (-32768 to 32767) to prevent audio distortion.
 */
public class AudioPlayback implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(AudioPlayback.class);

    private static final int SAMPLES_PER_FRAME = AudioCapture.FRAME_SIZE_BYTES / 2; // 160 samples per 20 ms frame
    private static final int JITTER_BUFFER_TARGET_FRAMES = 3; // ~60 ms buffer delay

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicBoolean deafened = new AtomicBoolean(false);
    private final Set<Integer> mutedTokens = Collections.newSetFromMap(new ConcurrentHashMap<>());

    // Per-speaker incoming frame queue & sequence tracker
    private final Map<Integer, SpeakerStream> speakerStreams = new ConcurrentHashMap<>();

    private SourceDataLine sourceLine;
    private boolean audioAvailable = false;

    private static class SpeakerStream {
        int highestSeq = -1;
        final Queue<byte[]> frameQueue = new ConcurrentLinkedQueue<>();
        boolean buffering = true;
        volatile long lastFrameTime = System.currentTimeMillis();
    }

    public AudioPlayback() {
        initAudioLine();
    }

    private void initAudioLine() {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, AudioCapture.AUDIO_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            System.out.println("[VOICE-DEBUG:Client] Speaker audio format not supported by system: " + AudioCapture.AUDIO_FORMAT);
            return;
        }

        try {
            sourceLine = (SourceDataLine) AudioSystem.getLine(info);
            // Buffer size of ~100 ms
            sourceLine.open(AudioCapture.AUDIO_FORMAT, AudioCapture.FRAME_SIZE_BYTES * 5);
            sourceLine.start();
            audioAvailable = true;
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback initialized: format=" + AudioCapture.AUDIO_FORMAT 
                    + ", isOpen=" + sourceLine.isOpen() + ", isRunning=" + sourceLine.isRunning());
        } catch (LineUnavailableException | SecurityException e) {
            System.out.println("[VOICE-DEBUG:Client] Speaker device not accessible (" + e.getMessage() + "). Audio playback disabled.");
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

    public void muteToken(int token) {
        mutedTokens.add(token);
    }

    public void unmuteToken(int token) {
        mutedTokens.remove(token);
    }

    public boolean isTokenMuted(int token) {
        return mutedTokens.contains(token);
    }

    private final java.util.concurrent.atomic.AtomicLong enqueuedCounter = new java.util.concurrent.atomic.AtomicLong(0);

    /**
     * Enqueues an incoming audio frame for a given speaker token with sequence ordering check.
     */
    public void enqueueFrame(int token, int seq, byte[] pcmFrame) {
        if (deafened.get()) {
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback dropped packet: client is deafened");
            return;
        }
        if (mutedTokens.contains(token)) {
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback dropped packet: token " + token + " is muted");
            return;
        }

        SpeakerStream stream = speakerStreams.computeIfAbsent(token, k -> new SpeakerStream());

        // Drop out-of-order or duplicate packets
        if (stream.highestSeq != -1 && seq <= stream.highestSeq && (stream.highestSeq - seq < 10000)) {
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback DROPPED packet (too late): token=" + token + ", seq=" + seq + " <= highestSeq=" + stream.highestSeq);
            return;
        }
        stream.highestSeq = seq;
        stream.lastFrameTime = System.currentTimeMillis();
        stream.frameQueue.offer(pcmFrame);

        long eqCount = enqueuedCounter.incrementAndGet();
        if (eqCount == 1 || eqCount % 50 == 0) {
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback enqueued frame #" + eqCount + " (token=" + token + ", seq=" + seq + ", qSize=" + stream.frameQueue.size() + ", buffering=" + stream.buffering + ")");
        }

        // Keep buffer bounded (drop oldest if growing beyond ~200 ms)
        while (stream.frameQueue.size() > 10) {
            stream.frameQueue.poll();
        }
    }

    private final java.util.concurrent.atomic.AtomicLong writeCounter = new java.util.concurrent.atomic.AtomicLong(0);

    @Override
    public void run() {
        if (!audioAvailable || sourceLine == null) {
            System.out.println("[VOICE-DEBUG:Client] AudioPlayback cannot run: audioAvailable=" + audioAvailable);
            return;
        }

        byte[] mixedBuffer = new byte[AudioCapture.FRAME_SIZE_BYTES];
        int[] sampleSum = new int[SAMPLES_PER_FRAME];

        while (running.get()) {
            try {
                long frameStartTime = System.currentTimeMillis();

                if (deafened.get()) {
                    speakerStreams.clear();
                    Thread.sleep(20);
                    continue;
                }

                Arrays.fill(sampleSum, 0);
                boolean hasAudio = false;

                // Collect and sum one frame from each active unmuted speaker
                for (Map.Entry<Integer, SpeakerStream> entry : speakerStreams.entrySet()) {
                    int token = entry.getKey();
                    if (mutedTokens.contains(token)) {
                        continue;
                    }

                    SpeakerStream stream = entry.getValue();

                    // Jitter buffer initial buffering phase
                    if (stream.buffering) {
                        if (stream.frameQueue.size() >= JITTER_BUFFER_TARGET_FRAMES) {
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
                        // Queue starved; re-enable buffering
                        stream.buffering = true;
                    }
                }

                if (hasAudio) {
                    // Clip-protect summed samples into 16-bit signed PCM
                    for (int i = 0; i < SAMPLES_PER_FRAME; i++) {
                        int mixed = Math.max(-32768, Math.min(32767, sampleSum[i]));
                        int pcmIndex = i * 2;
                        mixedBuffer[pcmIndex] = (byte) (mixed & 0xFF);
                        mixedBuffer[pcmIndex + 1] = (byte) ((mixed >> 8) & 0xFF);
                    }
                    sourceLine.write(mixedBuffer, 0, AudioCapture.FRAME_SIZE_BYTES);
                    long w = writeCounter.incrementAndGet();
                    if (w == 1 || w % 50 == 0) {
                        System.out.println("[VOICE-DEBUG:Client] AudioPlayback wrote frame #" + w + " (320 bytes) to speaker SourceDataLine");
                    }
                } else {
                    // Clean streams idle for more than 2 seconds
                    long now = System.currentTimeMillis();
                    speakerStreams.entrySet().removeIf(e -> e.getValue().frameQueue.isEmpty() 
                            && (now - e.getValue().lastFrameTime > 2000));
                }

                // Maintain 20 ms cadence
                long elapsed = System.currentTimeMillis() - frameStartTime;
                long sleepTime = 20 - elapsed;
                if (sleepTime > 0) {
                    Thread.sleep(sleepTime);
                }
            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                if (running.get()) {
                    System.err.println("[VOICE-DEBUG:Client] Error during audio playback write: " + e.getMessage());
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
