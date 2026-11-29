package com.ludorooms.client;

/**
 * Small helpers for 16-bit little-endian mono PCM frames.
 */
public final class Pcm {

    private Pcm() {
    }

    public static short sample(byte[] pcm, int i) {
        return (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
    }

    public static void setSample(byte[] pcm, int i, int value) {
        int v = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
        pcm[2 * i] = (byte) v;
        pcm[2 * i + 1] = (byte) (v >> 8);
    }

    // root mean square level, 0..32767
    public static double rms(byte[] pcm) {
        int samples = pcm.length / 2;
        if (samples == 0) {
            return 0;
        }
        double sum = 0;
        for (int i = 0; i < samples; i++) {
            double s = sample(pcm, i);
            sum += s * s;
        }
        return Math.sqrt(sum / samples);
    }

    // a copy that ramps from silent to full over the frame
    public static byte[] fadeIn(byte[] pcm) {
        return ramp(pcm, true);
    }

    // a copy that ramps from full to silent over the frame
    public static byte[] fadeOut(byte[] pcm) {
        return ramp(pcm, false);
    }

    private static byte[] ramp(byte[] pcm, boolean up) {
        byte[] out = new byte[pcm.length];
        int samples = pcm.length / 2;
        for (int i = 0; i < samples; i++) {
            double gain = up ? (double) i / samples : 1.0 - (double) i / samples;
            setSample(out, i, (int) (sample(pcm, i) * gain));
        }
        return out;
    }

    // a level in dBFS (0 = full scale, -96 = silence) as an RMS value
    public static double rmsFor(double dbfs) {
        return Short.MAX_VALUE * Math.pow(10, dbfs / 20);
    }
}
