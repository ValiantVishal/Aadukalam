package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RoomCodeUtilTest {

    @Test
    @DisplayName("Should generate valid room code matching character requirements")
    void testRoomCodeGeneration() {
        String code = RoomCodeUtil.generateRoomCode();
        assertNotNull(code);
        assertEquals(Protocol.ROOM_CODE_LENGTH, code.length());
        assertTrue(RoomCodeUtil.isValidRoomCode(code));

        // Ensure ambiguous characters (0, O, 1, I) are never generated
        assertFalse(code.contains("0"));
        assertFalse(code.contains("O"));
        assertFalse(code.contains("1"));
        assertFalse(code.contains("I"));
    }

    @Test
    @DisplayName("Should generate unique room codes across multiple calls")
    void testRoomCodeUniqueness() {
        Set<String> generatedCodes = new HashSet<>();
        int count = 1000;
        for (int i = 0; i < count; i++) {
            String code = RoomCodeUtil.generateRoomCode();
            assertTrue(generatedCodes.add(code), "Duplicate room code generated: " + code);
        }
    }

    @Test
    @DisplayName("Should correctly validate nicknames")
    void testNicknameValidation() {
        assertTrue(RoomCodeUtil.isValidNickname("alice"));
        assertTrue(RoomCodeUtil.isValidNickname("user_123"));
        assertTrue(RoomCodeUtil.isValidNickname("bob-builder"));

        assertFalse(RoomCodeUtil.isValidNickname("a")); // Too short (< 2)
        assertFalse(RoomCodeUtil.isValidNickname("this_nickname_is_too_long_for_server")); // Too long (> 16)
        assertFalse(RoomCodeUtil.isValidNickname("user@name")); // Invalid char '@'
        assertFalse(RoomCodeUtil.isValidNickname("user name")); // Space not allowed
        assertFalse(RoomCodeUtil.isValidNickname(null));
    }
}
