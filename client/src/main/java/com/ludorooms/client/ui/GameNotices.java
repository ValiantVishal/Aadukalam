package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import java.util.Map;
import java.util.function.Predicate;

/**
 * Turns server notices (SYSTEM lines, captures) into short messages in the strip above the board.
 * The game chat only shows what players type, so nothing here goes to the chat.
 */
final class GameNotices {

    // the server's SYSTEM wording (ClientHandler / GameRoom)
    private static final String EXTRA_TURN = " earned an extra turn!";
    private static final String TIMED_OUT = "Time's up for ";
    private static final String SKIPPED = ", turn skipped.";
    private static final String FORFEITED = "Turn forfeited for ";
    private static final String JOINED = " joined the room.";
    private static final String LEFT_ROOM = " left the room.";
    private static final String HOST_CHANGED = "Room host changed to ";
    private static final String KICKED = " was kicked by host ";

    private final GameBoardPanel board;
    private final Map<String, PlayerColor> playerColors; // live view of this match's players
    private final Predicate<String> isMe;

    GameNotices(GameBoardPanel board, Map<String, PlayerColor> playerColors, Predicate<String> isMe) {
        this.board = board;
        this.playerColors = playerColors;
        this.isMe = isMe;
    }

    void fromSystem(String message) {
        if (message.contains(" captured ") && message.endsWith(")!")) {
            return; // captures get their own message from PAWN_CAPTURED
        } else if (message.endsWith(JOINED)) {
            String who = message.substring(0, message.length() - JOINED.length());
            board.showToast(who + " joined to watch", UiTheme.TEXT_MUTED, false);
        } else if (message.endsWith(LEFT_ROOM)) {
            String who = message.substring(0, message.length() - LEFT_ROOM.length());
            if (playerColors.keySet().stream().noneMatch(n -> n.equalsIgnoreCase(who))) {
                // players leaving already get "left the match"
                board.showToast(who + " left the room", UiTheme.TEXT_MUTED, false);
            }
        } else if (message.startsWith(HOST_CHANGED)) {
            board.showToast(message.substring(HOST_CHANGED.length()) + " is now the host", UiTheme.TEXT_MUTED, false);
        } else if (message.contains(KICKED)) {
            board.showToast(message.substring(0, message.indexOf(KICKED)) + " was removed by the host", UiTheme.GOLD, false);
        } else if (message.endsWith(EXTRA_TURN)) {
            String who = message.substring(0, message.length() - EXTRA_TURN.length());
            board.showToast(isMe.test(who) ? "Extra turn!" : who + " gets an extra turn", UiTheme.SUCCESS, false);
        } else if (message.startsWith(TIMED_OUT)) {
            String who = message.substring(TIMED_OUT.length());
            who = who.endsWith(SKIPPED) ? who.substring(0, who.length() - SKIPPED.length()) : stripDot(who);
            board.showToast(isMe.test(who) ? "Time's up, your turn is skipped" : "Time's up for " + who + ", turn skipped",
                    UiTheme.GOLD, false);
        } else if (message.contains(FORFEITED)) {
            String who = stripDot(message.substring(message.indexOf(FORFEITED) + FORFEITED.length()));
            board.showToast(isMe.test(who) ? "Three 6s: you lose the turn" : "Three 6s: " + who + " loses the turn", UiTheme.GOLD, false);
        } else {
            board.showToast(stripDot(message), UiTheme.TEXT_MUTED, false); // anything else, so nothing is lost
        }
    }

    void capture(String capturedPawnId, String byPawnId) {
        String victim = ownerOf(capturedPawnId);
        String hunter = ownerOf(byPawnId);
        if (victim == null || hunter == null) {
            return;
        }
        if (isMe.test(victim)) {
            board.showToast(hunter + " captured your pawn!", UiTheme.DANGER, false);
        } else if (isMe.test(hunter)) {
            board.showToast("You captured " + victim + "'s pawn!", UiTheme.SUCCESS, false);
        } else {
            board.showToast(hunter + " captured " + victim + "'s pawn", UiTheme.TEXT_MUTED, false);
        }
    }

    // "RED-2" -> the nickname playing red
    private String ownerOf(String pawnId) {
        int dash = pawnId.indexOf('-');
        PlayerColor color = PlayerColor.fromString(dash > 0 ? pawnId.substring(0, dash) : pawnId);
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            if (entry.getValue() == color) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static String stripDot(String s) {
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }
}
