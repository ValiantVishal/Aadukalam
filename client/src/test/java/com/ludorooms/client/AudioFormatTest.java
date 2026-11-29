package com.ludorooms.client;

import com.ludorooms.shared.MuLawCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AudioFormatTest {

    @Test
    @DisplayName("Voice is 16 kHz 16-bit mono in 20 ms frames of 640 bytes; µ-law halves it")
    void wideband() {
        assertEquals(16000f, AudioCapture.AUDIO_FORMAT.getSampleRate());
        assertEquals(16, AudioCapture.AUDIO_FORMAT.getSampleSizeInBits());
        assertEquals(1, AudioCapture.AUDIO_FORMAT.getChannels());
        assertEquals(640, AudioCapture.FRAME_SIZE_BYTES);
        assertEquals(AudioCapture.FRAME_SIZE_BYTES / 2,
                MuLawCodec.encode(new byte[AudioCapture.FRAME_SIZE_BYTES], 0, AudioCapture.FRAME_SIZE_BYTES).length,
                "a µ-law frame is half a PCM frame, which is how the receiver tells them apart");
    }
}
