package com.ludorooms.server;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Represents a private room on the server.
 * Manages member membership, host designation, and room-level message broadcasting.
 */
public class Room {

    private final String roomCode;
    private final int maxMembers;
    private volatile ClientHandler host;
    // CopyOnWriteArrayList maintains join order thread-safely
    private final List<ClientHandler> members = new CopyOnWriteArrayList<>();
    private volatile com.ludorooms.server.game.GameRoom activeGame;

    public Room(String roomCode, int maxMembers, ClientHandler host) {
        this.roomCode = roomCode;
        this.maxMembers = maxMembers;
        this.host = host;
    }

    public com.ludorooms.server.game.GameRoom getActiveGame() {
        return activeGame;
    }

    public void setActiveGame(com.ludorooms.server.game.GameRoom activeGame) {
        this.activeGame = activeGame;
    }

    public String getRoomCode() {
        return roomCode;
    }

    public int getMaxMembers() {
        return maxMembers;
    }

    public ClientHandler getHost() {
        return host;
    }

    public void setHost(ClientHandler host) {
        this.host = host;
    }

    public List<ClientHandler> getMembers() {
        return Collections.unmodifiableList(members);
    }

    public int getMemberCount() {
        return members.size();
    }

    public boolean isFull() {
        return members.size() >= maxMembers;
    }

    public boolean isEmpty() {
        return members.isEmpty();
    }

    /**
     * Synchronized addition of a member to prevent race conditions on capacity.
     *
     * @param client client handler joining the room
     * @return true if successfully added, false if room is full or member already present
     */
    public synchronized boolean addMember(ClientHandler client) {
        if (members.size() >= maxMembers || members.contains(client)) {
            return false;
        }
        members.add(client);
        return true;
    }

    /**
     * Synchronized removal of a member. If the host leaves, transfers host role
     * to the longest-present remaining member (index 0).
     *
     * @param client client handler leaving the room
     * @return new host ClientHandler if host changed, null otherwise
     */
    public synchronized ClientHandler removeMember(ClientHandler client) {
        boolean removed = members.remove(client);
        if (!removed) {
            return null;
        }

        // Host transfer logic if host left and members remain
        if (client.equals(host)) {
            if (!members.isEmpty()) {
                this.host = members.get(0); // Longest-present member is at index 0
                if (activeGame != null) {
                    activeGame.handlePlayerLeft(client.getNickname());
                }
                return this.host;
            } else {
                this.host = null;
                if (activeGame != null) {
                    activeGame.stop();
                    activeGame = null;
                }
            }
        } else if (activeGame != null) {
            activeGame.handlePlayerLeft(client.getNickname());
        }
        return null;
    }

    /**
     * Broadcasts a protocol message to all members in the room,
     * optionally excluding a specific client (e.g. sender).
     *
     * @param message text line to send
     * @param exclude client handler to skip, or null to send to all
     */
    public void broadcast(String message, ClientHandler exclude) {
        for (ClientHandler member : members) {
            if (exclude == null || !member.equals(exclude)) {
                member.sendMessage(message);
            }
        }
    }

    /**
     * Broadcasts a protocol message to all members in the room.
     *
     * @param message text line to send
     */
    public void broadcast(String message) {
        broadcast(message, null);
    }

    /**
     * Returns a comma-separated list of member nicknames in the room.
     */
    public String getMemberListString() {
        return members.stream()
                .map(ClientHandler::getNickname)
                .collect(Collectors.joining(","));
    }

    /**
     * Returns a comma-separated list of token:nickname pairs for all voice-registered room members.
     */
    public String getVoiceUsersMapString() {
        return members.stream()
                .filter(m -> m.getVoiceToken() != 0)
                .map(m -> m.getVoiceToken() + ":" + m.getNickname())
                .collect(Collectors.joining(","));
    }
}
