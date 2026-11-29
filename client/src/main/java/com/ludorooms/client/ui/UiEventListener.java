package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.RoomSummary;
import com.ludorooms.shared.game.PlayerColor;

import java.util.List;
import java.util.Map;

/**
 * Server and voice events for the GUI. Always called on the EDT (see UiEventBus).
 */
public interface UiEventListener {

    default void onDisconnected(String reason) {}

    default void onOk(String message) {}

    default void onError(String errorMessage) {}

    default void onRoomCreated(String roomCode, int capacity) {}

    // ROOMS reply: the open rooms on the server we just connected to
    default void onRooms(List<RoomSummary> rooms) {}

    default void onRoomJoined(String roomCode, String hostName, List<String> members, int capacity) {}

    default void onMemberJoined(String nickname) {}

    default void onMemberLeft(String nickname) {}

    default void onHostChanged(String newHost) {}

    default void onKicked(String reason) {}

    default void onLeftRoom() {}

    default void onChatMessage(String sender, String timestamp, String text) {}

    default void onSystemMessage(String message) {}

    default void onVoiceReady(int voiceToken, int udpPort) {}

    default void onVoiceUsersUpdate(String usersMapStr) {}

    default void onSpeakingChanged(String nickname, boolean speaking) {}

    // local mic/deafen state changed (posted by MainFrame, not the server)
    default void onVoiceStateChanged(boolean micOn, boolean deafened) {}

    // game sounds switched on or off (posted by MainFrame)
    default void onSoundChanged(boolean soundOn) {}

    // Reduce motion switched on or off (posted by MainFrame)
    default void onMotionChanged(boolean reduceMotion) {}

    // voice connection / audio device status (posted by MainFrame)
    default void onVoiceStatusChanged(VoiceClient.Status status) {}

    // game
    default void onGameStarted(Map<String, PlayerColor> playerColors) {}

    // deadline is on the local clock (see ServerConnection)
    default void onTurnChanged(String currentTurnNickname, long localDeadlineMillis) {}

    default void onDiceResult(String rollerNickname, int diceValue) {}

    default void onValidMoves(List<String> validPawnIds) {}

    default void onPawnMoved(String pawnId, int newSteps) {}

    default void onPawnCaptured(String capturedPawnId, String byPawnId) {}

    default void onGameOver(String winnerNickname) {}

    // joined while a match was running: full board snapshot, we watch until the next match
    default void onGameState(Map<String, PlayerColor> playerColors, Map<String, Integer> pawnSteps,
                             String currentTurnNickname, long localDeadlineMillis, int lastRoll,
                             Map<String, Integer> places) {}

    // the server's dice are fixed to this value (debug setting): show a "Test dice" badge
    default void onTestDice(int value) {}

    // a player got all 4 pawns home (or was the last one left) and took this place, 1 = 1st
    default void onPlayerFinished(String nickname, int place) {}
}
