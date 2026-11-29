package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Reads 20 ms frames from the mic (16 kHz 16-bit mono = 640 bytes: wideband, much clearer than
 * the old 8 kHz phone sound). Frames only get passed on while transmitting is on (push-to-talk).
 * Bandwidth per talking player: 16000 x 2 bytes = 256 kbit/s of audio, about 270 kbit/s with
 * UDP/IP headers (50 packets a second); half that with audio.mulaw.enabled.
 */
public class AudioCapture implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(AudioCapture.class);

    public static final AudioFormat AUDIO_FORMAT = new AudioFormat(
            ConfigLoader.getFloat("audio.sample.rate", 16000.0f),
            ConfigLoader.getInt("audio.sample.size.bits", 16),
            ConfigLoader.getInt("audio.channels", 1),
            ConfigLoader.getBoolean("audio.signed", true),
            ConfigLoader.getBoolean("audio.big.endian", false)
    );

    // 20 ms of audio in the format above (640 bytes at 16 kHz)
    public static final int FRAME_SIZE_BYTES = (int) (AUDIO_FORMAT.getFrameRate() / 50) * AUDIO_FORMAT.getFrameSize();

    private final AtomicBoolean transmitting = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Consumer<byte[]> frameConsumer;

    private TargetDataLine targetLine;
    private boolean audioAvailable = false;
    private final VoiceStats stats;
    // background hiss isn't sent (audio.noise.gate.dbfs, -90 = off)
    private final NoiseGate gate = new NoiseGate(
            ConfigLoader.getInt("audio.noise.gate.dbfs", (int) NoiseGate.DEFAULT_THRESHOLD_DBFS));
    private final TalkFades fades = new TalkFades();

    public AudioCapture(Consumer<byte[]> frameConsumer) {
        this(frameConsumer, new VoiceStats());
    }

    public AudioCapture(Consumer<byte[]> frameConsumer, VoiceStats stats) {
        this.frameConsumer = frameConsumer;
        this.stats = stats;
        initAudioLine();
    }

    private void initAudioLine() {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, AUDIO_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            logger.warn("Microphone doesn't support {}", AUDIO_FORMAT);
            return;
        }

        try {
            targetLine = (TargetDataLine) AudioSystem.getLine(info);
            targetLine.open(AUDIO_FORMAT, FRAME_SIZE_BYTES * 4);
            targetLine.start();
            audioAvailable = true;
            stats.captureBuffer(targetLine.getBufferSize()); // what the driver really gave us
            logger.debug("Microphone open: {}", AUDIO_FORMAT);
        } catch (LineUnavailableException | SecurityException e) {
            logger.warn("Microphone line unavailable: {}", e.getMessage());
        }
    }

    public boolean isAudioAvailable() {
        return audioAvailable;
    }

    public void setTransmitting(boolean enable) {
        transmitting.set(enable);
    }

    public boolean isTransmitting() {
        return transmitting.get();
    }

    @Override
    public void run() {
        if (!audioAvailable || targetLine == null) {
            return;
        }

        byte[] buffer = new byte[FRAME_SIZE_BYTES];

        while (running.get()) {
            try {
                int bytesRead = 0;
                while (bytesRead < FRAME_SIZE_BYTES && running.get()) {
                    int read = targetLine.read(buffer, bytesRead, FRAME_SIZE_BYTES - bytesRead);
                    if (read > 0) {
                        bytesRead += read;
                    } else {
                        break;
                    }
                }

                if (bytesRead == FRAME_SIZE_BYTES) {
                    boolean talking = transmitting.get();
                    boolean send = talking && gate.allow(buffer);
                    if (!talking) {
                        gate.reset();
                    }
                    // fades in the first frame and sends one fading out after the last: no clicks
                    byte[] frame = fades.next(buffer, send);
                    if (frame != null) {
                        frameConsumer.accept(frame);
                    }
                }
            } catch (Exception e) {
                if (running.get()) {
                    logger.debug("Error during audio capture: {}", e.getMessage());
                }
            }
        }

        close();
    }

    public void stop() {
        running.set(false);
        transmitting.set(false);
    }

    public void close() {
        running.set(false);
        if (targetLine != null) {
            try {
                targetLine.stop();
                targetLine.close();
            } catch (Exception ignored) {
            }
        }
    }
}
