package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TalkFadesTest {

    private static byte[] loud() {
        byte[] pcm = new byte[640];
        for (int i = 0; i < 320; i++) {
            Pcm.setSample(pcm, i, 10000);
        }
        return pcm;
    }

    @Test
    @DisplayName("Talking starts with a fade in and ends with one extra frame fading out")
    void fadesAtStartAndEnd() {
        TalkFades fades = new TalkFades();
        assertNull(fades.next(loud(), false), "not talking: nothing sent");

        byte[] first = fades.next(loud(), true);
        assertEquals(0, Pcm.sample(first, 0), "starts silent");
        assertTrue(Pcm.sample(first, 319) > 9900, "ends near full");

        byte[] middle = fades.next(loud(), true);
        assertEquals(10000, Pcm.sample(middle, 0), "untouched while talking");

        byte[] last = fades.next(loud(), false);
        assertNotNull(last, "one frame after release");
        assertEquals(10000, Pcm.sample(last, 0));
        assertTrue(Math.abs(Pcm.sample(last, 319)) < 100, "fades to silence");

        assertNull(fades.next(loud(), false), "then nothing");
    }

    @Test
    @DisplayName("The frame passed in is never changed (it's the mic's reused buffer)")
    void doesNotTouchTheInput() {
        TalkFades fades = new TalkFades();
        byte[] input = loud();
        fades.next(input, true);
        fades.next(input, true);
        fades.next(input, false);
        assertEquals(10000, Pcm.sample(input, 0));
        assertEquals(10000, Pcm.sample(input, 319));
    }
}
