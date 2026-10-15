package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProtocolTest {

    @Test
    @DisplayName("Should sanitize text by removing delimiters and newlines")
    void testTextSanitization() {
        String dirtyInput = "Hello|World\r\nThis|is|a|test\n";
        String sanitized = Protocol.sanitizeText(dirtyInput);

        assertFalse(sanitized.contains("|"), "Sanitized text must not contain pipe '|'");
        assertFalse(sanitized.contains("\r"), "Sanitized text must not contain carriage return '\\r'");
        assertFalse(sanitized.contains("\n"), "Sanitized text must not contain newline '\\n'");
        assertEquals("Hello World This is a test", sanitized);
    }

    @Test
    @DisplayName("Should truncate chat text exceeding MAX_CHAT_LENGTH (200 chars)")
    void testChatLengthLimit() {
        String longText = "a".repeat(300);
        String sanitized = Protocol.sanitizeText(longText);

        assertEquals(Protocol.MAX_CHAT_LENGTH, sanitized.length());
    }

    @Test
    @DisplayName("Should validate line length limit (512 bytes UTF-8)")
    void testLineLengthValidation() {
        String validLine = "CHAT|alice|12:00:00|Hello world!";
        assertTrue(Protocol.isValidLineLength(validLine));

        String hugeLine = "a".repeat(513);
        assertFalse(Protocol.isValidLineLength(hugeLine));
        assertFalse(Protocol.isValidLineLength(null));
    }
}
