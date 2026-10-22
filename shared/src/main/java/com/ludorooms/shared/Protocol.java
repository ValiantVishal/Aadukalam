package com.ludorooms.shared;

/**
 * Defines text-based protocol constants, separators, command types,
 * and text sanitization helpers for the Ludo Rooms network application.
 *
 * All TCP messages are sent as single UTF-8 encoded lines terminated by '\n'.
 * Fields within a message line are delimited by '|'.
 */
public final class Protocol {

    private Protocol() {
        // Utility class, prevent instantiation
    }

    // Protocol Delimiters and Limits
    public static final String SEPARATOR = "|";
    public static final String SEPARATOR_REGEX = "\\|";
    public static final int MAX_LINE_BYTES = 512;
    public static final int MAX_CHAT_LENGTH = 200;
    public static final int ROOM_CODE_LENGTH = 6;
    public static final int NICK_MIN_LENGTH = 2;
    public static final int NICK_MAX_LENGTH = 16;
    public static final int DEFAULT_ROOM_CAPACITY = 8;
    public static final int MIN_ROOM_CAPACITY = 2;
    public static final int MAX_ROOM_CAPACITY = 8;

    // Heartbeat configuration
    public static final int HEARTBEAT_INTERVAL_SECONDS = 10;
    public static final int CONNECTION_TIMEOUT_SECONDS = 30;

    // Client-to-Server Command Constants
    public static final String CMD_NICK = "NICK";
    public static final String CMD_CREATE = "CREATE";
    public static final String CMD_JOIN = "JOIN";
    public static final String CMD_LEAVE = "LEAVE";
    public static final String CMD_CHAT = "CHAT";
    public static final String CMD_KICK = "KICK";
    public static final String CMD_VOICE_REGISTER = "VOICE_REGISTER";
    public static final String CMD_LIST = "LIST";
    public static final String CMD_PING = "PING";
    public static final String CMD_QUIT = "QUIT";

    // Ludo Gameplay Commands (Client to Server)
    public static final String CMD_START_GAME = "START_GAME";
    public static final String CMD_ROLL_DICE = "ROLL_DICE";
    public static final String CMD_MOVE_PAWN = "MOVE_PAWN";

    // Server-to-Client Command Constants
    public static final String CMD_OK = "OK";
    public static final String CMD_ERR = "ERR";
    public static final String CMD_ROOM_CREATED = "ROOM_CREATED";
    public static final String CMD_ROOM_JOINED = "ROOM_JOINED";
    public static final String CMD_MEMBER_JOINED = "MEMBER_JOINED";
    public static final String CMD_MEMBER_LEFT = "MEMBER_LEFT";
    public static final String CMD_HOST_CHANGED = "HOST_CHANGED";
    public static final String CMD_KICKED = "KICKED";
    public static final String CMD_SYSTEM = "SYSTEM";
    public static final String CMD_VOICE_READY = "VOICE_READY";
    public static final String CMD_VOICE_USERS = "VOICE_USERS";
    public static final String CMD_MEMBERS = "MEMBERS";
    public static final String CMD_PONG = "PONG";

    // Ludo Gameplay Events (Server to Client)
    public static final String CMD_GAME_STARTED = "GAME_STARTED";
    public static final String CMD_TURN_CHANGED = "TURN_CHANGED";
    public static final String CMD_DICE_RESULT = "DICE_RESULT";
    public static final String CMD_VALID_MOVES = "VALID_MOVES";
    public static final String CMD_PAWN_MOVED = "PAWN_MOVED";
    public static final String CMD_PAWN_CAPTURED = "PAWN_CAPTURED";
    public static final String CMD_GAME_OVER = "GAME_OVER";

    /**
     * Sanitizes user input text by removing vertical bars '|' and newline characters
     * to prevent line-based protocol injection.
     *
     * @param text raw user input string
     * @return sanitized string safe to transmit over the protocol
     */
    public static String sanitizeText(String text) {
        if (text == null) {
            return "";
        }
        // Replace '|', '\r', '\n' with spaces or empty strings
        String sanitized = text.replace("|", " ")
                               .replace("\r", "")
                               .replace("\n", " ")
                               .trim();
        if (sanitized.length() > MAX_CHAT_LENGTH) {
            sanitized = sanitized.substring(0, MAX_CHAT_LENGTH);
        }
        return sanitized;
    }

    /**
     * Checks if a raw command line exceeds maximum protocol line length limit.
     *
     * @param line UTF-8 line string
     * @return true if valid line length, false if exceeds 512 bytes limit
     */
    public static boolean isValidLineLength(String line) {
        if (line == null) {
            return false;
        }
        return line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= MAX_LINE_BYTES;
    }
}
