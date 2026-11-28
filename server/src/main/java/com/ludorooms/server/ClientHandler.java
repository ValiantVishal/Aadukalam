package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One per TCP connection. Reads commands on its own virtual thread; writes on a second one.
 *
 * sendMessage only puts the line on this client's queue, so it never blocks and never takes
 * this handler's lock. That matters because rooms and games send while holding their own
 * locks: a blocking send there used to deadlock two clients leaving at the same time.
 * One queue per client keeps each client's messages in the order they were sent.
 */
public class ClientHandler implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final SecureRandom RANDOM = new SecureRandom();

    // a client that falls this far behind is dropped instead of holding up the room
    static final int OUTBOX_CAPACITY = 1024;
    // on a normal disconnect, how long the writer gets to send what's still queued
    private static final long DRAIN_TIMEOUT_MS = 2000;
    // compared by identity: tells the writer to flush and stop
    private static final String END_OF_OUTPUT = new String("END_OF_OUTPUT");

    private final Socket socket;
    private final ChatServer server;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final RateLimiter rateLimiter = new RateLimiter(5, 10); // 5 msgs per 10s

    private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>(OUTBOX_CAPACITY);
    private final AtomicBoolean outputClosed = new AtomicBoolean(false);
    private volatile Thread readerThread;
    private volatile Thread writerThread;

    private BufferedReader reader;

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
        readerThread = Thread.currentThread();
        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Writer out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            writerThread = Thread.ofVirtual().name("client-out-", 1).start(() -> writeLoop(out));

            logger.info("Client connected from {}", socket.getRemoteSocketAddress());

            String line;
            while (running && (line = reader.readLine()) != null) {
                lastActiveTime = System.currentTimeMillis();
                if (!Protocol.isValidLineLength(line)) {
                    sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Message too long (max 512 bytes).");
                    continue;
                }
                processCommandLine(line.trim());
            }
        } catch (IOException e) {
            logger.debug("Client socket exception for {}: {}", nickname != null ? nickname : socket.getRemoteSocketAddress(), e.getMessage());
        } finally {
            disconnect();
            finishOutput();
        }
    }

    // writer thread: send queued lines, flush whenever the queue runs dry
    private void writeLoop(Writer out) {
        try {
            while (true) {
                String message = outbox.take();
                if (message == END_OF_OUTPUT) {
                    break;
                }
                out.write(message);
                out.write('\n');
                if (outbox.isEmpty()) {
                    out.flush();
                }
            }
            out.flush();
        } catch (IOException e) {
            logger.debug("Write failed for {}: {}", describe(), e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            outputClosed.set(true);
            closeSocket(); // also ends the reader if the write side died first
        }
    }

    // reader thread, after disconnect: let the writer send what's queued (e.g. "OK|Left room"), then close
    private void finishOutput() {
        if (!outputClosed.get() && !outbox.offer(END_OF_OUTPUT)) {
            closeSocket(); // queue full: the client isn't reading anyway
        }
        outputClosed.set(true);
        Thread writer = writerThread;
        if (writer != null) {
            try {
                writer.join(DRAIN_TIMEOUT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        closeSocket();
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            logger.debug("Error closing socket for {}: {}", describe(), e.getMessage());
        }
    }

    private String describe() {
        return nickname != null ? nickname : String.valueOf(socket.getRemoteSocketAddress());
    }

    // Lines look like COMMAND|arg1|arg2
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

    private synchronized void handleNick(String[] parts) {
        if (parts.length < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: NICK|<nickname>");
            return;
        }

        String targetNick = parts[1].trim();

        if (!RoomCodeUtil.isValidNickname(targetNick)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Nicknames are 2-16 letters, digits, _ or -.");
            return;
        }

        if (nicknameMap.putIfAbsent(targetNick, this) != null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Nickname '" + targetNick + "' is already taken.");
            return;
        }

        // renaming, free up the old name
        if (nickname != null) {
            nicknameMap.remove(nickname);
        }

        this.nickname = targetNick;
        logger.info("Client registered nickname: {}", nickname);
        sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Welcome " + nickname);
    }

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
        sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getHost().getNickname() + Protocol.SEPARATOR + room.getMemberListString() + Protocol.SEPARATOR + room.getMaxMembers());
    }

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

        room.broadcast(Protocol.CMD_MEMBER_JOINED + Protocol.SEPARATOR + nickname, this);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " joined the room.", this);

        sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getHost().getNickname() + Protocol.SEPARATOR + room.getMemberListString() + Protocol.SEPARATOR + room.getMaxMembers());
        GameRoom game = room.getActiveGame();
        if (game != null && !game.isGameOver()) {
            // joining mid-game: you watch until the next match
            sendMessage(game.buildStateMessage());
            String testDice = GameRoom.testDiceMessage();
            if (testDice != null) {
                sendMessage(testDice);
            }
        }
        logger.info("User {} joined room {}", nickname, room.getRoomCode());
    }

    private synchronized void handleLeave() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in any room.");
            return;
        }

        Room room = currentRoom;
        this.currentRoom = null;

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
            room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + nickname, null);
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " left the room.", null);

            if (newHost != null) {
                room.broadcast(Protocol.CMD_HOST_CHANGED + Protocol.SEPARATOR + newHost.getNickname(), null);
                room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Room host changed to " + newHost.getNickname(), null);
                logger.info("Host of room {} changed to {}", room.getRoomCode(), newHost.getNickname());
            }

            room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString(), null);
        }
    }

    private synchronized void handleVoiceRegister() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Join a room first.");
            return;
        }

        if (voiceToken == 0) {
            // random 8 digit token
            voiceToken = 10000000 + RANDOM.nextInt(89999999);
        }

        int udpPort = (server != null && server.getVoiceRelay() != null) ? server.getVoiceRelay().getUdpPort() : 5001;

        if (server != null && server.getVoiceRelay() != null) {
            server.getVoiceRelay().registerClient(voiceToken, this);
        }

        sendMessage(Protocol.CMD_VOICE_READY + Protocol.SEPARATOR + voiceToken + Protocol.SEPARATOR + udpPort);

        // Broadcast updated VOICE_USERS map to room members
        currentRoom.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + currentRoom.getVoiceUsersMapString(), null);
        logger.info("Client {} registered voice token {}", nickname, voiceToken);
    }

    private void handleChat(String[] parts) {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (parts.length < 2 || parts[1].isBlank()) {
            return;
        }

        if (!rateLimiter.allowRequest()) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Slow down, max 5 messages per 10 seconds.");
            return;
        }

        String rawText = parts[1];
        String sanitized = Protocol.sanitizeText(rawText);
        if (sanitized.isEmpty()) {
            return;
        }

        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        String wireChat = Protocol.CMD_CHAT + Protocol.SEPARATOR + nickname + Protocol.SEPARATOR + timestamp + Protocol.SEPARATOR + sanitized;

        currentRoom.broadcast(wireChat, null);
    }

    private synchronized void handleKick(String[] parts) {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (!this.equals(currentRoom.getHost())) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Only the host can kick people.");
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

        if (targetClient.getVoiceToken() != 0 && server != null && server.getVoiceRelay() != null) {
            server.getVoiceRelay().unregisterClient(targetClient.getVoiceToken());
            targetClient.voiceToken = 0;
        }

        targetClient.sendMessage(Protocol.CMD_KICKED + Protocol.SEPARATOR + "Kicked by room host " + nickname);
        targetClient.currentRoom = null;
        room.removeMember(targetClient);

        room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + targetClient.getNickname(), null);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + targetClient.getNickname() + " was kicked by host " + nickname, null);
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString(), null);
        logger.info("User {} was kicked from room {} by host {}", targetNick, room.getRoomCode(), nickname);
    }

    private void handleList() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        sendMessage(Protocol.CMD_MEMBERS + Protocol.SEPARATOR + currentRoom.getMemberListString());
    }

    private synchronized void handleStartGame() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        if (!currentRoom.getHost().equals(this)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Only the host can start the game.");
            return;
        }
        if (currentRoom.getMemberCount() < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Need at least 2 players to start.");
            return;
        }
        GameRoom previous = currentRoom.getActiveGame();
        if (previous != null && !previous.isGameOver()) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "A game is already in progress.");
            return;
        }
        if (previous != null) {
            previous.stop(); // shuts down the finished game's timer thread
        }
        GameRoom game = new GameRoom(currentRoom);
        currentRoom.setActiveGame(game);
        game.startMatch();
    }

    private void handleRollDice() {
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        GameRoom game = currentRoom.getActiveGame();
        if (game == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Game has not started yet.");
            return;
        }
        game.handleRoll(this);
    }

    private void handleMovePawn(String[] parts) {
        if (parts.length < 2) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: MOVE_PAWN|<pawnId>");
            return;
        }
        if (currentRoom == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
            return;
        }
        GameRoom game = currentRoom.getActiveGame();
        if (game == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Game has not started yet.");
            return;
        }
        game.handleMove(this, parts[1].trim());
    }

    // Never blocks and takes no lock, so it's safe to call while holding a Room or GameRoom lock.
    public void sendMessage(String message) {
        if (outputClosed.get()) {
            return;
        }
        if (!outbox.offer(message)) {
            if (outputClosed.compareAndSet(false, true)) {
                logger.warn("Dropping {}: {} messages waiting, client is not reading", describe(), OUTBOX_CAPACITY);
                closeSocket();
            }
        }
    }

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

        // called by the sweeper or on shutdown: close now so the reader thread wakes up;
        // the reader thread itself closes after the queue drains (finishOutput)
        if (Thread.currentThread() != readerThread) {
            closeSocket();
        }
    }
}
