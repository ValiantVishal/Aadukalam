package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Captures microphone audio using javax.sound.sampled.
 * Generates 20 ms PCM frames (8000 Hz, 16-bit, mono, signed, little-endian = 320 bytes per frame).
 * Supports push-to-talk gating with an AtomicBoolean flag.
 */
public class AudioCapture implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(AudioCapture.class);

    public static final AudioFormat AUDIO_FORMAT = new AudioFormat(
            ConfigLoader.getFloat("audio.sample.rate", 8000.0f),
            ConfigLoader.getInt("audio.sample.size.bits", 16),
            ConfigLoader.getInt("audio.channels", 1),
            ConfigLoader.getBoolean("audio.signed", true),
            ConfigLoader.getBoolean("audio.big.endian", false)
    );

    public static final int FRAME_SIZE_BYTES = ConfigLoader.getInt("audio.frame.bytes", 320); // 20 ms frame

    private final AtomicBoolean transmitting = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Consumer<byte[]> frameConsumer;

    private TargetDataLine targetLine;
    private boolean audioAvailable = false;

    public AudioCapture(Consumer<byte[]> frameConsumer) {
        this.frameConsumer = frameConsumer;
        initAudioLine();
    }

    private void initAudioLine() {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, AUDIO_FORMAT);
        if (!AudioSystem.isLineSupported(info)) {
            System.out.println("[VOICE-DEBUG:Client] Microphone audio format not supported by system: " + AUDIO_FORMAT);
            return;
        }

        try {
            targetLine = (TargetDataLine) AudioSystem.getLine(info);
            targetLine.open(AUDIO_FORMAT, FRAME_SIZE_BYTES * 4);
            targetLine.start();
            audioAvailable = true;
            System.out.println("[VOICE-DEBUG:Client] AudioCapture initialized: format=" + AUDIO_FORMAT 
                    + ", isOpen=" + targetLine.isOpen() + ", isRunning=" + targetLine.isRunning());
        } catch (LineUnavailableException | SecurityException e) {
            System.out.println("[VOICE-DEBUG:Client] Microphone not accessible (" + e.getMessage() + ").");
            logger.warn("Microphone line unavailable: {}", e.getMessage());
        }
    }

    public boolean isAudioAvailable() {
        return audioAvailable;
    }

    public void setTransmitting(boolean enable) {
        transmitting.set(enable);
        System.out.println("[VOICE-DEBUG:Client] AudioCapture.setTransmitting: " + enable + " (mic lineRunning=" + (targetLine != null && targetLine.isRunning()) + ")");
    }

    public boolean isTransmitting() {
        return transmitting.get();
    }

    private long captureCount = 0;

    @Override
    public void run() {
        if (!audioAvailable || targetLine == null) {
            System.out.println("[VOICE-DEBUG:Client] AudioCapture cannot run: audioAvailable=" + audioAvailable);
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

                if (bytesRead == FRAME_SIZE_BYTES && transmitting.get()) {
                    byte[] frame = new byte[FRAME_SIZE_BYTES];
                    System.arraycopy(buffer, 0, frame, 0, FRAME_SIZE_BYTES);
                    captureCount++;
                    if (captureCount == 1 || captureCount % 50 == 0) {
                        System.out.println("[VOICE-DEBUG:Client] AudioCapture read frame #" + captureCount + " (" + FRAME_SIZE_BYTES + " bytes) from mic");
                    }
                    frameConsumer.accept(frame);
                }
            } catch (Exception e) {
                if (running.get()) {
                    System.err.println("[VOICE-DEBUG:Client] Error during audio capture: " + e.getMessage());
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
