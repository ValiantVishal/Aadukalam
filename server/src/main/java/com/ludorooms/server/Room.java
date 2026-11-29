package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.server.game.GameTimers;
import com.ludorooms.shared.Protocol;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import java.util.concurrent.locks.ReentrantLock;

/**
 * A private room: code, capacity, host, members in join order and the running game, if any.
 */
public class Room {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private final String roomCode;
    private final int maxMembers;
    private volatile ClientHandler host;
    // join order matters: members.get(0) becomes host when the host leaves
    private final List<ClientHandler> members = new CopyOnWriteArrayList<>();
    private volatile GameRoom activeGame;
    private final ScheduledExecutorService gameTimers;

    public Room(String roomCode, int maxMembers, ClientHandler host) {
        this(roomCode, maxMembers, host, GameTimers.fallback());
    }

    public Room(String roomCode, int maxMembers, ClientHandler host, ScheduledExecutorService gameTimers) {
        this.roomCode = roomCode;
        this.maxMembers = maxMembers;
        this.host = host;
        this.gameTimers = gameTimers;
    }

    // the server's shared turn-timer scheduler, handed to each game in this room
    public ScheduledExecutorService getGameTimers() {
        return gameTimers;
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

    // under the lock so two joins can't both take the last slot
    public boolean addMember(ClientHandler client) {
        lock.lock();
        try {
            if (members.size() >= maxMembers || members.contains(client)) {
                return false;
            }
            members.add(client);
            return true;
        } finally {
            lock.unlock();
        }
    }

    // Adds a joiner and queues its ROOM_JOINED (plus GAME_STATE mid-match) in one step.
    // Under the room lock, so a START_GAME can't land in between, and under the game lock,
    // so no game message is sent between the snapshot and the add. The joiner is added last:
    // until then broadcasts skip it, so nothing reaches it before ROOM_JOINED.
    // Lock order is always room, then game (same as removeMember and startGame).
    public boolean join(ClientHandler client) {
        lock.lock();
        try {
            if (members.size() >= maxMembers || members.contains(client)) {
                return false;
            }
            GameRoom game = activeGame;
            Runnable add = () -> {
                client.sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + roomCode
                        + Protocol.SEPARATOR + host.getNickname()
                        + Protocol.SEPARATOR + memberListWith(client)
                        + Protocol.SEPARATOR + maxMembers);
                if (game != null && !game.isGameOver()) {
                    // joining mid-game: you watch until the next match
                    client.sendMessage(game.buildStateMessage());
                    String testDice = GameRoom.testDiceMessage();
                    if (testDice != null) {
                        client.sendMessage(testDice);
                    }
                }
                members.add(client);
            };
            if (game != null) {
                game.runLocked(add);
            } else {
                add.run();
            }
            return true;
        } finally {
            lock.unlock();
        }
    }

    // Starts a match; returns an error for the requester, or null when it started.
    // Under the room lock so a join can't see a half-started game.
    public String startGame(ClientHandler requester) {
        lock.lock();
        try {
            if (!requester.equals(host)) {
                return "Only the host can start the game.";
            }
            if (members.size() < 2) {
                return "Need at least 2 players to start.";
            }
            GameRoom previous = activeGame;
            if (previous != null && !previous.isGameOver()) {
                return "A game is already in progress.";
            }
            if (previous != null) {
                previous.stop(); // shuts down the finished game's timer thread
            }
            GameRoom game = new GameRoom(this);
            activeGame = game; // set first: a ROLL_DICE right after TURN_CHANGED must find this game
            game.startMatch();
            return null;
        } finally {
            lock.unlock();
        }
    }

    private String memberListWith(ClientHandler extra) {
        String others = getMemberListString();
        return others.isEmpty() ? extra.getNickname() : others + "," + extra.getNickname();
    }

    // Returns the new host if the host left and someone is still here, otherwise null.
    public ClientHandler removeMember(ClientHandler client) {
        lock.lock();
        try {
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
        } finally {
            lock.unlock();
        }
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

    // speakerId:nickname for members that registered voice. Public ids only: the secret
    // voice tokens must never go out here, or any member could send as someone else.
    public String getVoiceUsersMapString() {
        return members.stream()
                .filter(m -> m.getVoiceToken() != 0)
                .map(m -> m.getSpeakerId() + ":" + m.getNickname())
                .collect(Collectors.joining(","));
    }
}
