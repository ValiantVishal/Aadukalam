package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AppVersionTest {

    @Test
    @DisplayName("The build fills in the project version")
    void versionComesFromTheBuild() {
        assertTrue(AppVersion.current().matches("\\d+\\.\\d+\\.\\d+.*"), AppVersion.current());
    }

    @Test
    @DisplayName("Versions match exactly, ignoring -SNAPSHOT")
    void compatible() {
        assertTrue(AppVersion.compatible("1.2.0", "1.2.0-SNAPSHOT"));
        assertFalse(AppVersion.compatible("1.2.0", "1.2.1"));
        assertFalse(AppVersion.compatible(null, "1.2.0"));
        assertEquals("1.2.0", AppVersion.display("1.2.0-SNAPSHOT"));
    }
}
