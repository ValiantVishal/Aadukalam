package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * A private room: code, capacity, host, members in join order and the running game, if any.
 */
public class Room {

    private final String roomCode;
    private final int maxMembers;
    private volatile ClientHandler host;
    // join order matters: members.get(0) becomes host when the host leaves
    private final List<ClientHandler> members = new CopyOnWriteArrayList<>();
    private volatile GameRoom activeGame;

    public Room(String roomCode, int maxMembers, ClientHandler host) {
        this.roomCode = roomCode;
        this.maxMembers = maxMembers;
        this.host = host;
    }

    public GameRoom getActiveGame() {
        return activeGame;
    }

    public void setActiveGame(GameRoom activeGame) {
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

    // synchronized so two joins can't both take the last slot
    public synchronized boolean addMember(ClientHandler client) {
        if (members.size() >= maxMembers || members.contains(client)) {
            return false;
        }
        members.add(client);
        return true;
    }

    // Returns the new host if the host left and someone is still here, otherwise null.
    public synchronized ClientHandler removeMember(ClientHandler client) {
        boolean removed = members.remove(client);
        if (!removed) {
            return null;
        }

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

    // exclude can be null
    public void broadcast(String message, ClientHandler exclude) {
        for (ClientHandler member : members) {
            if (exclude == null || !member.equals(exclude)) {
                member.sendMessage(message);
            }
        }
    }

    public void broadcast(String message) {
        broadcast(message, null);
    }

    public String getMemberListString() {
        return members.stream()
                .map(ClientHandler::getNickname)
                .collect(Collectors.joining(","));
    }

    // token:nickname for members that registered voice
    public String getVoiceUsersMapString() {
        return members.stream()
                .filter(m -> m.getVoiceToken() != 0)
                .map(m -> m.getVoiceToken() + ":" + m.getNickname())
                .collect(Collectors.joining(","));
    }
}
