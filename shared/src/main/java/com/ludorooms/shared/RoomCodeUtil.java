package com.ludorooms.shared;

import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * Utility class for validating user nicknames and room codes,
 * as well as generating cryptographically secure unique room codes.
 */
public final class RoomCodeUtil {

    // Alphabet excluding ambiguous characters: '0', 'O', '1', 'I'
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();
    
    private static final Pattern NICKNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{2,16}$");
    private static final Pattern ROOM_CODE_PATTERN = Pattern.compile("^[2-9A-HJ-NP-Z]{6}$");

    private RoomCodeUtil() {
        // Utility class
    }

    /**
     * Validates if a nickname adheres to length (2-16) and character rules (alphanumeric, '_', '-').
     *
     * @param nickname string to check
     * @return true if valid, false otherwise
     */
    public static boolean isValidNickname(String nickname) {
        if (nickname == null) {
            return false;
        }
        return NICKNAME_PATTERN.matcher(nickname).matches();
    }

    /**
     * Validates if a room code adheres to the 6-character format (uppercase non-ambiguous chars/digits).
     *
     * @param roomCode string to check
     * @return true if valid format, false otherwise
     */
    public static boolean isValidRoomCode(String roomCode) {
        if (roomCode == null) {
            return false;
        }
        return ROOM_CODE_PATTERN.matcher(roomCode.toUpperCase()).matches();
    }

    /**
     * Generates a random 6-character room code using SecureRandom.
     *
     * @return a 6-character string containing unambiguous letters and numbers
     */
    public static String generateRoomCode() {
        StringBuilder sb = new StringBuilder(Protocol.ROOM_CODE_LENGTH);
        for (int i = 0; i < Protocol.ROOM_CODE_LENGTH; i++) {
            int index = RANDOM.nextInt(CODE_ALPHABET.length());
            sb.append(CODE_ALPHABET.charAt(index));
        }
        return sb.toString();
    }
}
