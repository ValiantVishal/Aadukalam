package com.ludorooms.client;

/**
 * No clicks when talking starts or stops (push-to-talk, or the noise gate opening and closing):
 * the first frame sent fades in, and one last frame fading out is sent after the last one.
 * Capture thread only.
 */
public final class TalkFades {

    private boolean sending = false;

    // the frame to send for this 20 ms, or null; wantToSend = transmitting and the gate is open
    public byte[] next(byte[] frame, boolean wantToSend) {
        if (wantToSend) {
            byte[] out = sending ? frame.clone() : Pcm.fadeIn(frame);
            sending = true;
            return out;
        }
        if (sending) {
            sending = false;
            return Pcm.fadeOut(frame);
        }
        return null;
    }
}
