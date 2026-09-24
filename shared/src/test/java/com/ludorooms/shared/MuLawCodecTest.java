package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MuLawCodecTest {

    @Test
    @DisplayName("Mu-Law round-trip encode and decode should maintain high audio fidelity")
    void testMuLawRoundTrip() {
        short[] testSamples = {0, 100, -100, 1000, -1000, 16000, -16000, 30000, -30000};

        for (short original : testSamples) {
            byte encoded = MuLawCodec.encodeSample(original);
            short decoded = MuLawCodec.decodeSample(encoded);

            // Mu-Law is lossy compression; difference should be within small logarithmic tolerance
            double error = Math.abs(original - decoded);
            double relativeError = original == 0 ? error : error / Math.abs((double) original);
            
            assertTrue(relativeError < 0.1 || error < 50,
                    "Excessive error for sample " + original + ": decoded=" + decoded);
        }
    }

    @Test
    @DisplayName("Mu-Law buffer encoding should reduce byte size by exactly 50%")
    void testBufferEncodingLength() {
        // 320 bytes = 160 samples of 16-bit PCM
        byte[] pcmBytes = new byte[320];
        for (int i = 0; i < pcmBytes.length; i++) {
            pcmBytes[i] = (byte) (i % 256);
        }

        byte[] encoded = MuLawCodec.encode(pcmBytes, 0, pcmBytes.length);
        assertEquals(160, encoded.length);

        byte[] decoded = MuLawCodec.decode(encoded, 0, encoded.length);
        assertEquals(320, decoded.length);
    }
}
