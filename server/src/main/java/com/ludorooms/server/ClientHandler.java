package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Handles communication for a single connected client.
 * Runs on a dedicated Java 21 Virtual Thread.
 */
public class ClientHandler implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Socket socket;
    private final ChatServer server;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final RateLimiter rateLimiter = new RateLimiter(5, 10); // 5 msgs per 10s

    private BufferedReader reader;
    private PrintWriter writer;
    
    private volatile String nickname;
    private volatile Room currentRoom;
    private volatile int voiceToken = 0; // 0 means not registered for voice
    private volatile boolean running = true;
    private volatile long lastActiveTime = System.currentTimeMillis();

    public ClientHandler(Socket socket, ChatServer server, RoomManager roomManager, Map<String, ClientHandler> nicknameMap) {
        this.socket = socket;
        this.server = server;
        this.roomManager = roomManager;
        this.nicknameMap = nicknameMap;
    }

    public String getNickname() {
        return nickname;
    }

    public Room getCurrentRoom() {
        return currentRoom;
    }

    public int getVoiceToken() {
        return voiceToken;
    }

    public long getLastActiveTime() {
        return lastActiveTime;
    }

    @Override
    public void run() {
        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);

            logger.info("Client connected from {}", socket.getRemoteSocketAddress());

            String line;
            while (running && (line = reader.readLine()) != null) {
                lastActiveTime = System.currentTimeMillis();
                if (!Protocol.isValidLineLength(line)) {
                    sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Message exceeds maximum length of 512 bytes.");
                    continue;
                }
                processCommandLine(line.trim());
            }
        } catch (IOException e) {
            logger.debug("Client socket exception for {}: {}", nickname != null ? nickname : socket.getRemoteSocketAddress(), e.getMessage());
        } finally {
            disconnect();
        }
    }

    /**
     * Parses and dispatches incoming protocol command lines.
     * Format: COMMAND|ARG1|ARG2...
     */
    private void processCommandLine(String line) {
        if (line.isEmpty()) {
            return;
        }

        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0].toUpperCase();

        try {
            switch (command) {
                case Protocol.CMD_NICK -> handleNick(parts);
                case Protocol.CMD_CREATE -> handleCreate(parts);
                case Protocol.CMD_JOIN -> handleJoin(parts);
                case Protocol.CMD_LEAVE -> handleLeave();
                case Protocol.CMD_CHAT -> handleChat(parts);
                case Protocol.CMD_KICK -> handleKick(parts);
                case Protocol.CMD_VOICE_REGISTER -> handleVoiceRegister();
                case Protocol.CMD_LIST -> handleList();
                case Protocol.CMD_START_GAME -> handleStartGame();
                case Protocol.CMD_ROLL_DICE -> handleRollDice();
                case Protocol.CMD_MOVE_PAWN -> handleMovePawn(parts);
                case Protocol.CMD_PING -> sendMessage(Protocol.CMD_PONG);
                case Protocol.CMD_QUIT -> disconnect();
                default -> sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Unknown command: " + command);
            }
        } catch (Exception e) {
            logger.error("Error processing command from {}: {}", nickname, line, e);
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Internal server error.");
        }
    }

    /**
     * Handles NICK|<nickname> command.
     */
    private synchronized void handleNick(String[] parts) {
        if (parts.length < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: NICK|<nickname>");
            return;
        }

        String targetNick = parts[1].trim();

        if (!RoomCodeUtil.isValidNickname(targetNick)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Invalid nickname. Must be 2-16 characters (alphanumeric, '_', '-').");
            return;
        }

        // Check nickname uniqueness on server
        if (nicknameMap.putIfAbsent(targetNick, this) != null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Nickname '" + targetNick + "' is already taken.");
            return;
        }

        // If nickname was previously set, unregister old nickname
        if (nickname != null) {
            nicknameMap.remove(nickname);
        }

        this.nickname = targetNick;
        logger.info("Client registered nickname: {}", nickname);
        sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Welcome " + nickname);
    }

    /**
     * Handles CREATE|<maxMembers> command.
     */
    private synchronized void handleCreate(String[] parts) {
        if (nickname == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Must set a nickname first.");
            return;
        }
        if (currentRoom != null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are already in a room.");
            return;
        }

        int maxCapacity = Protocol.DEFAULT_ROOM_CAPACITY;
        if (parts.length >= 2 && !parts[1].isBlank()) {
            try {
                maxCapacity = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException e) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Invalid max members count.");
                return;
            }
        }

        Room room = roomManager.createRoom(this, maxCapacity);
        room.addMember(this);
        this.currentRoom = room;

        sendMessage(Protocol.CMD_ROOM_CREATED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getMaxMembers());
        sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getHost().getNickname() + Protocol.SEPARATOR + room.getMemberListString());
    }

    /**
     * Handles JOIN|<roomCode> command.
     */
    private synchronized void handleJoin(String[] parts) {
        if (nickname == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Must set a nickname first.");
            return;
        }
        if (currentRoom != null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are already in a room.");
            return;
        }
        if (parts.length < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: JOIN|<roomCode>");
            return;
        }

        String code = parts[1].trim().toUpperCase();
        Room room = roomManager.getRoom(code);

        if (room == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Room code '" + code + "' does not exist.");
            return;
        }

        if (room.isFull()) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Room '" + code + "' is full.");
            return;
        }

        if (!room.addMember(this)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Failed to join room.");
            return;
        }

        this.currentRoom = room;

        // Notify existing members
        room.broadcast(Protocol.CMD_MEMBER_JOINED + Protocol.SEPARATOR + nickname, this);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " joined the room.", this);

        // Send confirmation to the joining member
        sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getHost().getNickname() + Protocol.SEPARATOR + room.getMemberListString());
        logger.info("User {} joined room {}", nickname, room.getRoomCode());
    }

    /**
     * Handles LEAVE command.
     */
    private synchronized void handleLeave() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in any room.");
            return;
        }

        Room room = currentRoom;
        this.currentRoom = null;

        // Unregister voice if active
        if (voiceToken != 0) {
            if (server != null && server.getVoiceRelay() != null) {
                server.getVoiceRelay().unregisterClient(voiceToken);
            }
            voiceToken = 0;
        }

        ClientHandler newHost = room.removeMember(this);
        logger.info("User {} left room {}", nickname, room.getRoomCode());

        sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Left room " + room.getRoomCode());

        if (room.isEmpty()) {
            roomManager.removeRoom(room.getRoomCode());
        } else {
            // Notify members
            room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + nickname, null);
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " left the room.", null);

            if (newHost != null) {
                room.broadcast(Protocol.CMD_HOST_CHANGED + Protocol.SEPARATOR + newHost.getNickname(), null);
                room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Room host changed to " + newHost.getNickname(), null);
                logger.info("Host of room {} changed to {}", room.getRoomCode(), newHost.getNickname());
            }

            // Broadcast updated voice users list
            room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString(), null);
        }
    }

    /**
     * Handles VOICE_REGISTER command.
     */
    private synchronized void handleVoiceRegister() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Must join a room before registering voice.");
            return;
        }

        if (voiceToken == 0) {
            // Generate a random 32-bit positive integer voice token
            voiceToken = 10000000 + RANDOM.nextInt(89999999);
        }

        int udpPort = (server != null && server.getVoiceRelay() != null) ? server.getVoiceRelay().getUdpPort() : 5001;

        if (server != null && server.getVoiceRelay() != null) {
            server.getVoiceRelay().registerClient(voiceToken, this);
        }

        System.out.println("[VOICE-DEBUG:Server] Handled VOICE_REGISTER for client " + nickname + ": assigned voiceToken=" + voiceToken + ", udpPort=" + udpPort);
        sendMessage(Protocol.CMD_VOICE_READY + Protocol.SEPARATOR + voiceToken + Protocol.SEPARATOR + udpPort);

        // Broadcast updated VOICE_USERS map to room members
        currentRoom.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + currentRoom.getVoiceUsersMapString(), null);
        logger.info("Client {} registered voice token {}", nickname, voiceToken);
    }

    /**
     * Handles CHAT|<text> command with rate limiting and sanitization.
     */
    private void handleChat(String[] parts) {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (parts.length < 2 || parts[1].isBlank()) {
            return;
        }

        if (!rateLimiter.allowRequest()) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Rate limit exceeded (max 5 messages per 10 seconds). Please wait.");
            return;
        }

        String rawText = parts[1];
        String sanitized = Protocol.sanitizeText(rawText);
        if (sanitized.isEmpty()) {
            return;
        }

        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        String wireChat = Protocol.CMD_CHAT + Protocol.SEPARATOR + nickname + Protocol.SEPARATOR + timestamp + Protocol.SEPARATOR + sanitized;

        // Broadcast to all room members
        currentRoom.broadcast(wireChat, null);
    }

    /**
     * Handles KICK|<nickname> host command.
     */
    private synchronized void handleKick(String[] parts) {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (!this.equals(currentRoom.getHost())) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Only the room host can kick members.");
            return;
        }
        if (parts.length < 2 || parts[1].isBlank()) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: /kick <nickname>");
            return;
        }

        String targetNick = parts[1].trim();
        if (targetNick.equalsIgnoreCase(nickname)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You cannot kick yourself.");
            return;
        }

        ClientHandler targetClient = null;
        for (ClientHandler member : currentRoom.getMembers()) {
            if (member.getNickname() != null && member.getNickname().equalsIgnoreCase(targetNick)) {
                targetClient = member;
                break;
            }
        }

        if (targetClient == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "User '" + targetNick + "' is not in this room.");
            return;
        }

        Room room = currentRoom;

        // Unregister target voice if active
        if (targetClient.getVoiceToken() != 0 && server != null && server.getVoiceRelay() != null) {
            server.getVoiceRelay().unregisterClient(targetClient.getVoiceToken());
            targetClient.voiceToken = 0;
        }

        targetClient.sendMessage(Protocol.CMD_KICKED + Protocol.SEPARATOR + "Kicked by room host " + nickname);
        targetClient.currentRoom = null;
        room.removeMember(targetClient);

        // Notify remaining members
        room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + targetClient.getNickname(), null);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + targetClient.getNickname() + " was kicked by host " + nickname, null);
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString(), null);
        logger.info("User {} was kicked from room {} by host {}", targetNick, room.getRoomCode(), nickname);
    }

    /**
     * Handles LIST / MEMBERS command.
     */
    private void handleList() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        sendMessage(Protocol.CMD_MEMBERS + Protocol.SEPARATOR + currentRoom.getMemberListString());
    }

    /**
     * Handles START_GAME command (room host only).
     */
    private synchronized void handleStartGame() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (!currentRoom.getHost().equals(this)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Only the room host can start the game.");
            return;
        }
        if (currentRoom.getMemberCount() < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Need at least 2 members to start the game.");
            return;
        }
        com.ludorooms.server.game.GameRoom game = new com.ludorooms.server.game.GameRoom(currentRoom);
        currentRoom.setActiveGame(game);
        game.startMatch();
    }

    /**
     * Handles ROLL_DICE command from the active player.
     */
    private void handleRollDice() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        com.ludorooms.server.game.GameRoom game = currentRoom.getActiveGame();
        if (game == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Game has not started yet.");
            return;
        }
        game.handleRoll(this);
    }

    /**
     * Handles MOVE_PAWN|<pawnId> command from the active player.
     */
    private void handleMovePawn(String[] parts) {
        if (parts.length < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: MOVE_PAWN|<pawnId>");
            return;
        }
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        com.ludorooms.server.game.GameRoom game = currentRoom.getActiveGame();
        if (game == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Game has not started yet.");
            return;
        }
        game.handleMove(this, parts[1].trim());
    }

    /**
     * Sends a thread-safe single line message to the client.
     */
    public synchronized void sendMessage(String message) {
        if (writer != null && !socket.isClosed()) {
            writer.println(message);
        }
    }

    /**
     * Cleans up client socket and room membership upon disconnection.
     */
    public synchronized void disconnect() {
        if (!running) {
            return;
        }
        running = false;

        if (currentRoom != null) {
            handleLeave();
        }

        if (nickname != null) {
            nicknameMap.remove(nickname);
            logger.info("Unregistered nickname: {}", nickname);
        }

        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException e) {
            logger.debug("Error closing socket for {}: {}", nickname, e.getMessage());
        }
    }
}
