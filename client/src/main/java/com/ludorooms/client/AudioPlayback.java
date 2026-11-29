package com.ludorooms.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Plays incoming voice. Each speaker gets an adaptive {@link JitterBuffer}; every frame we take
 * one frame from each speaker and sum them (clamped to 16-bit).
 * <p>
 * The speaker sets the pace: a frame (silence when nobody talks) is written every round, and
 * write() blocks until the line has room for it, so we play exactly as fast as the sound card
 * does. No sleep: Thread.sleep(20) overshoots on Windows, the loop fell behind the 50 frames a
 * second coming in, and the queue filled up (delay) until frames were dropped (breaks).
 */
public class AudioPlayback implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(AudioPlayback.class);

    private static final int SAMPLES_PER_FRAME = AudioCapture.FRAME_SIZE_BYTES / 2; // 320 samples per 20 ms at 16 kHz
    // The speaker line is kept full (write() blocks), so its size is delay: 2 frames = 40 ms.
    // Smaller underruns when the thread is late (GC, a busy PC); bigger only adds delay.
    // -Dvoice.speaker.frames=3 if a slow PC crackles (the F3 overlay counts line underruns).
    static final int SPEAKER_LINE_FRAMES = Integer.getInteger("voice.speaker.frames", 2);
    private static final long FORGET_QUIET_SPEAKER_MS = 2000;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicBoolean deafened = new AtomicBoolean(false);

    private final Map<Integer, SpeakerStream> speakerStreams = new ConcurrentHashMap<>();

    private SourceDataLine sourceLine;
    private boolean audioAvailable = false;
    private final VoiceStats stats;

    private static class SpeakerStream {
        int highestSeq = -1;  // receive thread only, for the loss numbers
        final JitterBuffer buffer = new JitterBuffer();
        volatile long lastFrameTime = System.currentTimeMillis();
    }

    public AudioPlayback() {
        this(new VoiceStats());
    }

    public AudioPlayback(VoiceStats stats) {
        this.stats = stats;
        AudioFormat f = AudioCapture.AUDIO_FORMAT;
        double bytesPerMs = f.getFrameRate() * f.getFrameSize() / 1000.0;
        stats.lineFormat(AudioCapture.FRAME_SIZE_BYTES / bytesPerMs, bytesPerMs);
        stats.jitterTarget(JitterBuffer.MIN_TARGET);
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

    // receive thread
    public void enqueueFrame(int token, int seq, byte[] pcmFrame) {
        if (deafened.get()) {
            return;
        }

        SpeakerStream stream = speakerStreams.computeIfAbsent(token, k -> new SpeakerStream());

        // a big backwards jump: the sender restarted its numbering
        if (stream.highestSeq != -1 && stream.highestSeq - seq > JitterBuffer.RESTART_JUMP) {
            stream.highestSeq = -1;
        }
        // frames missing before this one count as lost until they turn up (out of order)
        int gap = stream.highestSeq == -1 || seq <= stream.highestSeq ? 0 : seq - stream.highestSeq - 1;
        stream.lastFrameTime = System.currentTimeMillis();
        // the buffer plays out-of-order frames that are still in time; too late or a duplicate: dropped
        boolean newest = seq > stream.highestSeq || stream.highestSeq == -1;
        if (stream.buffer.offer(seq, pcmFrame, System.nanoTime())) {
            if (newest) {
                stats.packetReceived(gap);
            } else {
                stats.gapFilled();
            }
        } else {
            logger.debug("Too late from {}: seq {}", token, seq);
            stats.latePacket();
        }
        if (newest) {
            stream.highestSeq = seq;
        }
        stats.jitter(Math.round(stream.buffer.jitterMs() * 1000));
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

                long queued = 0;
                int target = JitterBuffer.MIN_TARGET;
                for (SpeakerStream stream : speakerStreams.values()) {
                    byte[] frame = stream.buffer.poll();
                    if (frame != null && frame.length >= AudioCapture.FRAME_SIZE_BYTES) {
                        for (int i = 0; i < SAMPLES_PER_FRAME; i++) {
                            int pcmIndex = i * 2;
                            short sample = (short) ((frame[pcmIndex] & 0xFF) | (frame[pcmIndex + 1] << 8));
                            sampleSum[i] += sample;
                        }
                    }
                    // a frame missing in the middle of someone talking (concealed, then silence)
                    for (int c = stream.buffer.takeConcealed(); c > 0; c--) {
                        stats.missingFrame();
                    }
                    for (int d = stream.buffer.takeDropped(); d > 0; d--) {
                        stats.queueDrop();
                    }
                    queued += stream.buffer.depth();
                    target = Math.max(target, stream.buffer.target());
                }
                stats.queued(queued);
                stats.jitterTarget(target);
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

                // forget speakers that have been quiet for a while
                long now = System.currentTimeMillis();
                speakerStreams.entrySet().removeIf(e -> e.getValue().buffer.depth() == 0
                        && !e.getValue().buffer.isPlaying()
                        && now - e.getValue().lastFrameTime > FORGET_QUIET_SPEAKER_MS);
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
