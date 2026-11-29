package com.ludorooms.shared;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Room codes and nickname rules shared by the server and both clients.
 */
public final class RoomCodeUtil {

    // no 0/O/1/I so codes are easy to read out to someone
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final Pattern NICKNAME_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9_-]{" + Protocol.NICK_MIN_LENGTH + "," + Protocol.NICK_MAX_LENGTH + "}$");
    private static final Pattern ROOM_CODE_PATTERN = Pattern.compile("^[2-9A-HJ-NP-Z]{6}$");

    private RoomCodeUtil() {
    }

    public static boolean isValidNickname(String nickname) {
        if (nickname == null) {
            return false;
        }
        return NICKNAME_PATTERN.matcher(nickname).matches();
    }

    public static boolean isValidRoomCode(String roomCode) {
        if (roomCode == null) {
            return false;
        }
        return ROOM_CODE_PATTERN.matcher(roomCode.toUpperCase(Locale.ROOT)).matches();
    }

    // Not checked for uniqueness here, RoomManager retries on a clash.
    public static String generateRoomCode() {
        StringBuilder sb = new StringBuilder(Protocol.ROOM_CODE_LENGTH);
        for (int i = 0; i < Protocol.ROOM_CODE_LENGTH; i++) {
            int index = RANDOM.nextInt(CODE_ALPHABET.length());
            sb.append(CODE_ALPHABET.charAt(index));
        }
        return sb.toString();
    }
}
