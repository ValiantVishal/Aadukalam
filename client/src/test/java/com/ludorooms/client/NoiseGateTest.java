package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NoiseGateTest {

    // a 20 ms 16 kHz frame of a 440 Hz tone at this level (dBFS, RMS)
    private static byte[] tone(double dbfs) {
        byte[] pcm = new byte[640];
        double amplitude = Pcm.rmsFor(dbfs) * Math.sqrt(2);
        for (int i = 0; i < 320; i++) {
            Pcm.setSample(pcm, i, (int) Math.round(amplitude * Math.sin(2 * Math.PI * 440 * i / 16000.0)));
        }
        return pcm;
    }

    @Test
    @DisplayName("Hiss stays home, speech goes out")
    void quietBlockedLoudSent() {
        NoiseGate gate = new NoiseGate(NoiseGate.DEFAULT_THRESHOLD_DBFS);
        assertFalse(gate.allow(tone(-60)), "room noise");
        assertFalse(gate.allow(new byte[640]), "silence");
        assertTrue(gate.allow(tone(-25)), "speech");
        assertEquals(-25, 20 * Math.log10(Pcm.rms(tone(-25)) / Short.MAX_VALUE), 0.1);
    }

    @Test
    @DisplayName("After speech the gate stays open 300 ms, then closes")
    void hangover() {
        NoiseGate gate = new NoiseGate(NoiseGate.DEFAULT_THRESHOLD_DBFS);
        gate.allow(tone(-25));
        for (int i = 0; i < NoiseGate.HANGOVER_FRAMES; i++) {
            assertTrue(gate.allow(tone(-60)), "word ending / short pause " + i);
        }
        assertFalse(gate.allow(tone(-60)));
        assertTrue(gate.allow(tone(-25)), "opens again at once");
        gate.reset();
        assertFalse(gate.allow(tone(-60)), "a new push-to-talk starts closed");
    }

    @Test
    @DisplayName("-90 dBFS or lower turns the gate off")
    void off() {
        NoiseGate gate = new NoiseGate(NoiseGate.OFF_DBFS);
        assertTrue(gate.allow(new byte[640]));
    }
}
