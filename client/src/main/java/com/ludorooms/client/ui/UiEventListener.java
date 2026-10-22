package com.ludorooms.client.ui;

import java.util.List;

/**
 * Listener interface for receiving server and voice events in the Swing UI layer.
 * All callbacks dispatched through UiEventBus are guaranteed to execute on the
 * Swing Event Dispatch Thread (EDT).
 */
public interface UiEventListener {

    default void onConnected() {}

    default void onDisconnected(String reason) {}

    default void onOk(String message) {}

    default void onError(String errorMessage) {}

    default void onRoomCreated(String roomCode, int capacity) {}

    default void onRoomJoined(String roomCode, String hostName, List<String> members) {}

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

    // Ludo Gameplay Events
    default void onGameStarted(java.util.Map<String, com.ludorooms.shared.game.PlayerColor> playerColors) {}

    default void onTurnChanged(String currentTurnNickname, long deadlineEpochMillis) {}

    default void onDiceResult(String rollerNickname, int diceValue) {}

    default void onValidMoves(List<String> validPawnIds) {}

    default void onPawnMoved(String pawnId, int newSteps) {}

    default void onPawnCaptured(String capturedPawnId, String byPawnId) {}

    default void onGameOver(String winnerNickname) {}
}
