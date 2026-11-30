package com.ludorooms.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Short game sounds. Each one is a WAV in /sounds/ (client/src/main/resources/sounds), loaded
 * once at startup into a few open Clips, so it plays at once and the same sound can overlap.
 * A sound whose file is missing, or that can't be opened (no audio device), falls back to the
 * old generated sine tones. Voice playback uses its own line, so the two never block each other.
 */
public final class SoundEffects {

    private static final Logger logger = LoggerFactory.getLogger(SoundEffects.class);

    // open Clips per sound: the same sound can play this many times at once
    static final int CLIPS_PER_SOUND = 3;

    // fallback tones
    private static final float SAMPLE_RATE = 22050f;
    private static final AudioFormat TONE_FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private static final double VOLUME = 0.22;
    private static final int FADE_MS = 6; // fade in/out so tones don't click

    // the WAV file, and the tones used without it: {frequency Hz (0 = silence), length ms}
    public enum Sound {
        DICE("dice.wav", new int[][]{{950, 25}, {0, 25}, {1150, 25}, {0, 25}, {1350, 30}}),
        YOUR_TURN("turn.wav", new int[][]{{660, 90}, {880, 130}}),
        CAPTURE("capture.wav", new int[][]{{440, 70}, {330, 70}, {220, 110}}),
        PAWN_HOME("home.wav", new int[][]{{784, 70}, {988, 70}, {1175, 120}}),
        WIN("win.wav", new int[][]{{523, 100}, {659, 100}, {784, 100}, {1047, 240}}),
        MEMBER_JOINED("join.wav", new int[][]{{700, 60}, {0, 20}, {900, 80}}),
        TIME_LOW("tick.wav", new int[][]{{1250, 35}});

        private final String file;
        private final int[][] tones;

        Sound(String file, int[][] tones) {
            this.file = file;
            this.tones = tones;
        }

        String resource() {
            return "/sounds/" + file;
        }
    }

    /** A decoded WAV: the format and the raw sample bytes. */
    record Decoded(AudioFormat format, byte[] data) {
    }

    // Clips start and return at once; this thread only loads them, picks one and starts it
    private static final ExecutorService player = daemon("sound-effects");
    // fallback tones block while they play, so they get their own thread and never hold up a Clip
    private static final ExecutorService tonePlayer = daemon("sound-effects-tones");

    // written once by the loading task on the player thread, read only there
    private static final Map<Sound, ClipPool> pools = new EnumMap<>(Sound.class);

    private static volatile boolean enabled = ClientPrefs.isSoundOn();

    static {
        // load at startup, off the EDT; play() runs on the same thread, so it always comes after
        player.execute(SoundEffects::loadAll);
    }

    private SoundEffects() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
        ClientPrefs.setSoundOn(on);
        if (!on) {
            player.execute(() -> pools.values().forEach(ClipPool::stopAll)); // e.g. a long win fanfare
        }
    }

    public static void play(Sound sound) {
        if (!enabled || sound == null) {
            return;
        }
        player.execute(() -> {
            ClipPool pool = pools.get(sound);
            if (pool == null || !pool.play()) {
                tonePlayer.execute(() -> playTones(sound));
            }
        });
    }

    private static ExecutorService daemon(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }

    private static void loadAll() {
        for (Sound sound : Sound.values()) {
            Decoded decoded = decode(sound.resource());
            if (decoded == null) {
                logger.info("No {} found, using generated tones for {}", sound.resource(), sound);
                continue;
            }
            ClipPool pool = ClipPool.open(decoded, CLIPS_PER_SOUND);
            if (pool != null) {
                pools.put(sound, pool);
            }
        }
    }

    // the whole file as PCM bytes, or null when it's missing or not a readable WAV
    static Decoded decode(String resource) {
        InputStream raw = SoundEffects.class.getResourceAsStream(resource);
        if (raw == null) {
            return null;
        }
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new BufferedInputStream(raw))) {
            return new Decoded(in.getFormat(), in.readAllBytes());
        } catch (UnsupportedAudioFileException | IOException e) {
            logger.warn("Can't read sound {}: {}", resource, e.getMessage());
            return null;
        }
    }

    // a few open Clips of one sound, used in turn
    private static final class ClipPool {
        private final Clip[] clips;
        private int next = 0;

        private ClipPool(Clip[] clips) {
            this.clips = clips;
        }

        // null when no Clip can be opened (no audio device): the tones take over
        static ClipPool open(Decoded sound, int size) {
            Clip[] clips = new Clip[size];
            try {
                for (int i = 0; i < size; i++) {
                    clips[i] = AudioSystem.getClip();
                    clips[i].open(sound.format(), sound.data(), 0, sound.data().length);
                }
                return new ClipPool(clips);
            } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
                logger.debug("Sound clip unavailable: {}", e.getMessage());
                for (Clip clip : clips) {
                    if (clip != null) {
                        clip.close();
                    }
                }
                return null;
            }
        }

        // a free Clip, or the one that started longest ago, from the beginning
        boolean play() {
            Clip clip = null;
            for (int i = 0; i < clips.length && clip == null; i++) {
                Clip candidate = clips[(next + i) % clips.length];
                if (!candidate.isRunning()) {
                    clip = candidate;
                }
            }
            if (clip == null) {
                clip = clips[next];
            }
            next = (next + 1) % clips.length;
            try {
                clip.stop();
                clip.setFramePosition(0);
                clip.start();
                return true;
            } catch (RuntimeException e) {
                logger.debug("Sound clip failed: {}", e.getMessage());
                return false;
            }
        }

        void stopAll() {
            for (Clip clip : clips) {
                clip.stop();
            }
        }
    }

    private static void playTones(Sound sound) {
        byte[] pcm = synthesize(sound.tones);
        try (SourceDataLine line = AudioSystem.getSourceDataLine(TONE_FORMAT)) {
            line.open(TONE_FORMAT);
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
