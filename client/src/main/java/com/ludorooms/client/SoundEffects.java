package com.ludorooms.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Short game sounds made from plain sine tones, no audio files. Played one at a time on
 * a background thread through their own output line (separate from voice playback).
 */
public final class SoundEffects {

    private static final Logger logger = LoggerFactory.getLogger(SoundEffects.class);

    private static final float SAMPLE_RATE = 22050f;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private static final double VOLUME = 0.22;
    private static final int FADE_MS = 6; // fade in/out so tones don't click

    // each sound is a list of {frequency Hz (0 = silence), length ms}
    public enum Sound {
        DICE(new int[][]{{950, 25}, {0, 25}, {1150, 25}, {0, 25}, {1350, 30}}),
        YOUR_TURN(new int[][]{{660, 90}, {880, 130}}),
        CAPTURE(new int[][]{{440, 70}, {330, 70}, {220, 110}}),
        PAWN_HOME(new int[][]{{784, 70}, {988, 70}, {1175, 120}}),
        WIN(new int[][]{{523, 100}, {659, 100}, {784, 100}, {1047, 240}}),
        MEMBER_JOINED(new int[][]{{700, 60}, {0, 20}, {900, 80}}),
        TIME_LOW(new int[][]{{1250, 35}});

        private final int[][] tones;

        Sound(int[][] tones) {
            this.tones = tones;
        }
    }

    private static final ExecutorService player = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sound-effects");
        t.setDaemon(true);
        return t;
    });

    private static volatile boolean enabled = ClientPrefs.isSoundOn();

    private SoundEffects() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
        ClientPrefs.setSoundOn(on);
    }

    public static void play(Sound sound) {
        if (!enabled || sound == null) {
            return;
        }
        player.execute(() -> render(sound));
    }

    private static void render(Sound sound) {
        byte[] pcm = synthesize(sound.tones);
        try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
            line.open(FORMAT);
            line.start();
            line.write(pcm, 0, pcm.length);
            line.drain();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            logger.debug("Sound effect skipped: {}", e.getMessage());
        }
    }

    private static byte[] synthesize(int[][] tones) {
        int totalSamples = 0;
        for (int[] tone : tones) {
            totalSamples += samplesFor(tone[1]);
        }

        byte[] pcm = new byte[totalSamples * 2];
        int fadeSamples = samplesFor(FADE_MS);
        int pos = 0;
        for (int[] tone : tones) {
            int count = samplesFor(tone[1]);
            for (int i = 0; i < count; i++) {
                double sample = 0;
                if (tone[0] > 0) {
                    double envelope = Math.min(1.0, Math.min(i, count - 1 - i) / (double) Math.max(1, fadeSamples));
                    sample = Math.sin(2 * Math.PI * tone[0] * i / SAMPLE_RATE) * VOLUME * envelope;
                }
                short value = (short) (sample * Short.MAX_VALUE);
                pcm[pos++] = (byte) (value & 0xFF);
                pcm[pos++] = (byte) ((value >> 8) & 0xFF);
            }
        }
        return pcm;
    }

    private static int samplesFor(int millis) {
        return (int) (SAMPLE_RATE * millis / 1000);
    }
}
