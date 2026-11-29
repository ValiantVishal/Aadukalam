package com.ludorooms.shared;

/**
 * Wire protocol constants. Every TCP message is one UTF-8 line ending in '\n',
 * fields separated by '|', e.g. CHAT|alice|12:00:00|hi
 */
public final class Protocol {

    private Protocol() {
    }

    // limits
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
    public static final int MAX_PLAYERS = 4; // Ludo has 4 colors; members after the 4th watch

    // client pings every 10s, server drops anyone silent for 30s
    public static final int HEARTBEAT_INTERVAL_SECONDS = 10;
    public static final int CONNECTION_TIMEOUT_SECONDS = 30;

    // client -> server
    // NICK|nickname|appVersion: a client on another app version (AppVersion) gets
    // ERR|Version mismatch: host has X, you have Y and stays unregistered. Without a version
    // (test tools, old clients) the nickname is taken as before.
    public static final String CMD_NICK = "NICK";
    public static final String CMD_CREATE = "CREATE";
    public static final String CMD_JOIN = "JOIN";
    public static final String CMD_LEAVE = "LEAVE";
    public static final String CMD_CHAT = "CHAT";
    public static final String CMD_KICK = "KICK";
    public static final String CMD_VOICE_REGISTER = "VOICE_REGISTER";
    public static final String CMD_LIST = "LIST";
    // ROOMS (after NICK) -> ROOMS|code:host:members:capacity:playing,... (RoomSummary): every open
    // room, so "Join a Game" can go straight into the host's room without a code
    public static final String CMD_ROOMS = "ROOMS";
    public static final String CMD_PING = "PING";
    public static final String CMD_QUIT = "QUIT";

    // client -> server (game)
    public static final String CMD_START_GAME = "START_GAME";
    public static final String CMD_ROLL_DICE = "ROLL_DICE";
    public static final String CMD_MOVE_PAWN = "MOVE_PAWN";

    // server -> client
    public static final String CMD_OK = "OK";
    public static final String CMD_ERR = "ERR";
    public static final String CMD_ROOM_CREATED = "ROOM_CREATED";
    public static final String CMD_ROOM_JOINED = "ROOM_JOINED";
    public static final String CMD_MEMBER_JOINED = "MEMBER_JOINED";
    public static final String CMD_MEMBER_LEFT = "MEMBER_LEFT";
    public static final String CMD_HOST_CHANGED = "HOST_CHANGED";
    public static final String CMD_KICKED = "KICKED";
    public static final String CMD_SYSTEM = "SYSTEM";
    // VOICE_READY|secretToken|udpPort: only to the client that registered; it puts the token on its UDP packets
    public static final String CMD_VOICE_READY = "VOICE_READY";
    // VOICE_USERS|speakerId:nick,...: public ids; the relay puts the sender's speakerId on forwarded packets
    public static final String CMD_VOICE_USERS = "VOICE_USERS";
    public static final String CMD_MEMBERS = "MEMBERS";
    public static final String CMD_PONG = "PONG";

    // server -> client (game)
    public static final String CMD_GAME_STARTED = "GAME_STARTED";
    public static final String CMD_TURN_CHANGED = "TURN_CHANGED";
    public static final String CMD_DICE_RESULT = "DICE_RESULT";
    public static final String CMD_VALID_MOVES = "VALID_MOVES";
    public static final String CMD_PAWN_MOVED = "PAWN_MOVED";
    public static final String CMD_PAWN_CAPTURED = "PAWN_CAPTURED";
    // GAME_OVER|<1st place>; sent once every place is decided
    public static final String CMD_GAME_OVER = "GAME_OVER";
    // TEST_DICE|value: the server's dice are fixed (game.dice.fixed.value); sent after GAME_STARTED / GAME_STATE
    public static final String CMD_TEST_DICE = "TEST_DICE";
    // PLAYER_FINISHED|nick|place: all 4 pawns home (1 = 1st); the last player left also gets one
    public static final String CMD_PLAYER_FINISHED = "PLAYER_FINISHED";
    // snapshot for someone joining mid-game:
    // GAME_STATE|nick:COLOR,...|pawnId:steps,...|turnNick|millisLeft|lastRoll (0 = not rolled yet)|nick:place,...
    public static final String CMD_GAME_STATE = "GAME_STATE";

    // Strip '|' and newlines so user text can't add fields or extra messages.
    public static String sanitizeText(String text) {
        if (text == null) {
            return "";
        }
        String sanitized = text.replace("|", " ")
                               .replace("\r", "")
                               .replace("\n", " ")
                               .trim();
        if (sanitized.length() > MAX_CHAT_LENGTH) {
            sanitized = sanitized.substring(0, MAX_CHAT_LENGTH);
        }
        return sanitized;
    }
}
