package com.ludorooms.client;

/**
 * Keeps background hiss off the network: a mic frame quieter than the threshold isn't sent,
 * unless speech was heard less than {@link #HANGOVER_FRAMES} frames ago (so word endings and
 * short pauses aren't cut). Opens at once on the first loud frame. Capture thread only.
 */
public final class NoiseGate {

    public static final double DEFAULT_THRESHOLD_DBFS = -48; // room noise is ~-60..-50, speech ~-35..-15
    public static final double OFF_DBFS = -90;
    static final int HANGOVER_FRAMES = 15; // 300 ms

    private final double thresholdRms;
    private int hangover = 0;

    public NoiseGate(double thresholdDbfs) {
        this.thresholdRms = thresholdDbfs <= OFF_DBFS ? 0 : Pcm.rmsFor(thresholdDbfs);
    }

    // true: send this frame
    public boolean allow(byte[] pcm) {
        if (thresholdRms == 0 || Pcm.rms(pcm) >= thresholdRms) {
            hangover = HANGOVER_FRAMES;
            return true;
        }
        if (hangover > 0) {
            hangover--;
            return true;
        }
        return false;
    }

    // push-to-talk released: the next press starts closed
    public void reset() {
        hangover = 0;
    }
}
