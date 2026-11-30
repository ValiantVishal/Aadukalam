package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundEffectsTest {

    @Test
    @DisplayName("Every sound has a readable WAV in /sounds/")
    void everySoundHasAWav() {
        for (SoundEffects.Sound sound : SoundEffects.Sound.values()) {
            SoundEffects.Decoded decoded = SoundEffects.decode(sound.resource());
            assertNotNull(decoded, sound.resource() + " missing or unreadable");
            assertTrue(decoded.data().length > 0, sound.resource() + " is empty");
        }
    }

    @Test
    @DisplayName("A missing file gives null, so the generated tones are used")
    void missingFileFallsBack() {
        assertNull(SoundEffects.decode("/sounds/does-not-exist.wav"));
    }
}
