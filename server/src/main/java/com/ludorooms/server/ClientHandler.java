package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import com.ludorooms.shared.RoomSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One client session: nickname, room, voice registration and the commands it sends.
 * Runs on its own virtual thread; the socket side (reading, the outbound queue and its
 * writer thread) is in ClientConnection.
 *
 * Lock order is always this handler, then its room, then the room's game. sendMessage takes
 * no lock, so rooms and games can send while holding theirs.
 */
public class ClientHandler implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private final ClientConnection connection;
    private final ChatServer server;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final ServerLimits limits;
    private final RateLimiter chatLimiter;

    private volatile Thread readerThread;
    private volatile String nickname;
    private volatile Room currentRoom;
    private volatile int voiceToken = 0; // secret, only sent to this client; 0 = not registered for voice
    private volatile int speakerId = 0; // public id other members see in VOICE_USERS and on audio packets
    private volatile boolean running = true;
    private volatile long lastActiveTime = System.currentTimeMillis();
    private final long connectedAt = System.currentTimeMillis();

    public ClientHandler(Socket socket, ChatServer server, RoomManager roomManager, Map<String, ClientHandler> nicknameMap) {
        this.connection = new ClientConnection(socket, this::describe);
        this.server = server;
        this.roomManager = roomManager;
        this.nicknameMap = nicknameMap;
        this.limits = server != null ? server.getLimits() : ServerLimits.defaults();
        this.chatLimiter = new RateLimiter(limits.chatMaxMessages(), limits.chatWindowSeconds());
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

    public int getSpeakerId() {
        return speakerId;
    }

    // IP of the TCP connection; the voice relay only learns UDP addresses from this host
    public InetAddress getRemoteAddress() {
        return connection.remoteAddress();
    }

    public long getLastActiveTime() {
        return lastActiveTime;
    }

    public long getConnectedAt() {
        return connectedAt;
    }

    // Rooms, games and kicks compare nicknames ignoring case, so uniqueness must too:
    // otherwise "Alice" and "alice" could both join and act for each other.
    static String nicknameKey(String nickname) {
        return nickname.toLowerCase(Locale.ROOT);
    }

    @Override
    public void run() {
        readerThread = Thread.currentThread();
        try {
            connection.open();
            logger.info("Client connected from {}", connection.remoteSocketAddress());

            while (running) {
                String line;
                try {
                    line = connection.readLine();
                } catch (BoundedLineReader.LineTooLongException e) {
                    lastActiveTime = System.currentTimeMillis();
                    sendError("Message too long (max " + Protocol.MAX_LINE_BYTES + " bytes).");
                    continue;
                }
                if (line == null) {
                    break;
                }
                lastActiveTime = System.currentTimeMillis();
                processCommandLine(line.trim());
            }
        } catch (IOException e) {
            logger.debug("Client socket exception for {}: {}", describe(), e.getMessage());
        } catch (RuntimeException e) {
            logger.error("Unexpected error for {}, closing the connection", describe(), e);
        } finally {
            // each step runs even if the one before it throws: a skipped step leaks a nickname,
            // an open socket or a connection slot
            try {
                disconnect();
            } finally {
                try {
                    connection.finish();
                } finally {
                    if (server != null) {
                        server.connectionClosed(this);
                    }
                    logger.info("Client {} disconnected", describe());
                }
            }
        }
    }

    // Lines look like COMMAND|arg1|arg2. Package-private so tests can drive a handler without a socket.
    void processCommandLine(String line) {
        if (line.isEmpty()) {
            return;
        }

        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0].toUpperCase(Locale.ROOT);

        try {
            switch (command) {
                // these change this client's nickname/room/voice state: run under its lock
                case Protocol.CMD_NICK -> locked(() -> handleNick(parts));
                case Protocol.CMD_CREATE -> locked(() -> handleCreate(parts));
                case Protocol.CMD_JOIN -> locked(() -> handleJoin(parts));
                case Protocol.CMD_LEAVE -> locked(this::handleLeave);
                case Protocol.CMD_CHAT -> handleChat(parts);
                case Protocol.CMD_KICK -> handleKick(parts);
                case Protocol.CMD_VOICE_REGISTER -> locked(this::handleVoiceRegister);
                case Protocol.CMD_LIST -> handleList();
                case Protocol.CMD_ROOMS -> handleRooms();
                case Protocol.CMD_START_GAME -> locked(this::handleStartGame);
                case Protocol.CMD_ROLL_DICE -> handleRollDice();
                case Protocol.CMD_MOVE_PAWN -> handleMovePawn(parts);
                case Protocol.CMD_PING -> sendMessage(Protocol.CMD_PONG);
                case Protocol.CMD_QUIT -> disconnect();
                default -> sendError("Unknown command: " + command);
            }
        } catch (RuntimeException e) {
            logger.error("Error processing command from {}: {}", describe(), line, e);
            sendError("Internal server error.");
        }
    }

    private void locked(Runnable command) {
        lock.lock();
        try {
            command.run();
        } finally {
            lock.unlock();
        }
    }

    // Never blocks and takes no lock, so it's safe to call while holding a Room or GameRoom lock.
    public void sendMessage(String message) {
        connection.send(message);
    }

    private void sendError(String text) {
        sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + text);
    }

    private String describe() {
        return nickname != null ? nickname : String.valueOf(connection.remoteSocketAddress());
    }

    // ---- nickname and rooms ----
    // handleNick, handleCreate, handleJoin, handleLeave, handleVoiceRegister and handleStartGame
    // run under this handler's lock (processCommandLine, or disconnect for handleLeave).

    private void handleNick(String[] parts) {
        if (parts.length < 2) {
            sendError("Usage: NICK|<nickname>");
            return;
        }
        // rooms and games know players by nickname; renaming mid-room would break turns and kicks
        if (currentRoom != null) {
            sendError("You can't change your nickname while in a room.");
            return;
        }

        if (parts.length >= 3 && !parts[2].isBlank() && !AppVersion.compatible(parts[2].trim(), AppVersion.current())) {
            sendError(versionMismatch(AppVersion.current(), parts[2].trim()));
            return;
        }

        String targetNick = parts[1].trim();
        if (!RoomCodeUtil.isValidNickname(targetNick)) {
            sendError("Nicknames are " + Protocol.NICK_MIN_LENGTH + "-" + Protocol.NICK_MAX_LENGTH
                    + " letters, digits, _ or -.");
            return;
        }
        if (nicknameMap.putIfAbsent(nicknameKey(targetNick), this) != null) {
            sendError("Nickname '" + targetNick + "' is already taken.");
            return;
        }
        // renaming, free up the old name
        if (nickname != null) {
            nicknameMap.remove(nicknameKey(nickname), this);
        }

        this.nickname = targetNick;
        logger.info("Client registered nickname: {}", nickname);
        sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Welcome " + nickname);
    }

    static String versionMismatch(String hostVersion, String clientVersion) {
        return "Version mismatch: host has " + AppVersion.display(hostVersion) + ", you have "
                + AppVersion.display(clientVersion) + ". Install the same version to play together.";
    }

    private void handleCreate(String[] parts) {
        if (nickname == null) {
            sendError("Must set a nickname first.");
            return;
        }
        if (currentRoom != null) {
            sendError("You are already in a room.");
            return;
        }

        int maxCapacity = Protocol.DEFAULT_ROOM_CAPACITY;
        if (parts.length >= 2 && !parts[1].isBlank()) {
            try {
                maxCapacity = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException e) {
                sendError("Invalid max members count.");
                return;
            }
        }

        Room room = roomManager.createRoom(this, maxCapacity); // we're already its first member
        this.currentRoom = room;

        sendMessage(Protocol.CMD_ROOM_CREATED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getMaxMembers());
        sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode()
                + Protocol.SEPARATOR + room.getHost().getNickname()
                + Protocol.SEPARATOR + room.getMemberListString()
                + Protocol.SEPARATOR + room.getMaxMembers());
    }

    private void handleJoin(String[] parts) {
        if (nickname == null) {
            sendError("Must set a nickname first.");
            return;
        }
        if (currentRoom != null) {
            sendError("You are already in a room.");
            return;
        }
        if (parts.length < 2) {
            sendError("Usage: JOIN|<roomCode>");
            return;
        }

        // checked before the lookup, so while blocked even a right code gives nothing away
        JoinAttemptLimiter limiter = server != null ? server.getJoinLimiter() : null;
        InetAddress ip = getRemoteAddress();
        long now = System.currentTimeMillis();
        if (limiter != null && ip != null && !limiter.allowed(ip, now)) {
            sendError("Too many wrong room codes, wait a moment and try again.");
            return;
        }

        String code = parts[1].trim().toUpperCase(Locale.ROOT);
        Room room = RoomCodeUtil.isValidRoomCode(code) ? roomManager.getRoom(code) : null;
        if (room == null) {
            if (limiter != null && ip != null) {
                limiter.recordFailure(ip, now);
            }
            sendError("Room code '" + code + "' does not exist.");
            return;
        }
        if (room.isFull()) {
            sendError("Room '" + code + "' is full.");
            return;
        }
        // sends our ROOM_JOINED (and GAME_STATE mid-match) before any room message can reach us
        if (!room.join(this)) {
            sendError("Failed to join room.");
            return;
        }

        this.currentRoom = room;
        room.broadcast(Protocol.CMD_MEMBER_JOINED + Protocol.SEPARATOR + nickname, this);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " joined the room.", this);
        logger.info("User {} joined room {}", nickname, room.getRoomCode());
    }

    private void handleLeave() {
        Room room = currentRoom;
        if (room == null) {
            sendError("You are not in any room.");
            return;
        }
        this.currentRoom = null;
        unregisterVoice();

        ClientHandler newHost = room.removeMember(this);
        logger.info("User {} left room {}", nickname, room.getRoomCode());
        sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Left room " + room.getRoomCode());

        if (room.isEmpty()) {
            roomManager.removeRoom(room.getRoomCode());
            return;
        }
        room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + nickname);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " left the room.");
        if (newHost != null) {
            room.broadcast(Protocol.CMD_HOST_CHANGED + Protocol.SEPARATOR + newHost.getNickname());
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + "Room host changed to " + newHost.getNickname());
            logger.info("Host of room {} changed to {}", room.getRoomCode(), newHost.getNickname());
        }
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString());
    }

    // currentRoom read once: a kick on the host's thread can clear it between two reads
    private Room roomOrError() {
        Room room = currentRoom;
        if (room == null) {
            sendError("You are not in a room.");
        }
        return room;
    }

    private void handleChat(String[] parts) {
        Room room = roomOrError();
        if (room == null || parts.length < 2 || parts[1].isBlank()) {
            return;
        }
        if (!chatLimiter.allowRequest()) {
            sendError("Slow down, max " + limits.chatMaxMessages() + " messages per "
                    + limits.chatWindowSeconds() + " seconds.");
            return;
        }
        String text = Protocol.sanitizeText(parts[1]);
        if (text.isEmpty()) {
            return;
        }
        String timestamp = LocalTime.now().format(TIME_FORMATTER);
        room.broadcast(Protocol.CMD_CHAT + Protocol.SEPARATOR + nickname + Protocol.SEPARATOR + timestamp + Protocol.SEPARATOR + text);
    }

    private void handleRooms() {
        if (nickname == null) {
            sendError("Must set a nickname first.");
            return;
        }
        sendMessage(Protocol.CMD_ROOMS + Protocol.SEPARATOR + RoomSummary.encodeList(roomManager.summaries()));
    }

    private void handleList() {
        Room room = roomOrError();
        if (room != null) {
            sendMessage(Protocol.CMD_MEMBERS + Protocol.SEPARATOR + room.getMemberListString());
        }
    }

    // Takes no lock of its own: the host must not hold its lock while the target's is taken
    // (onKicked), or two handlers could wait on each other.
    private void handleKick(String[] parts) {
        Room room = roomOrError();
        if (room == null) {
            return;
        }
        if (!this.equals(room.getHost())) {
            sendError("Only the host can kick people.");
            return;
        }
        if (parts.length < 2 || parts[1].isBlank()) {
            sendError("Usage: /kick <nickname>");
            return;
        }
        String targetNick = parts[1].trim();
        if (targetNick.equalsIgnoreCase(nickname)) {
            sendError("You cannot kick yourself.");
            return;
        }

        ClientHandler target = null;
        for (ClientHandler member : room.getMembers()) {
            if (member.getNickname() != null && member.getNickname().equalsIgnoreCase(targetNick)) {
                target = member;
                break;
            }
        }
        // also false when the target left on its own a moment ago
        if (target == null || !target.onKicked(room, nickname)) {
            sendError("User '" + targetNick + "' is not in this room.");
            return;
        }

        room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + target.getNickname());
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + target.getNickname() + " was kicked by host " + nickname);
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString());
        logger.info("User {} was kicked from room {} by host {}", targetNick, room.getRoomCode(), nickname);
    }

    // The host's thread calls this on the target. The target's fields change under the
    // target's own lock, in the same order as its own leave (handler, then room), so a kick
    // and a LEAVE at the same moment can't both act. False if it is no longer in that room.
    boolean onKicked(Room room, String byHost) {
        lock.lock();
        try {
            if (currentRoom != room) {
                return false;
            }
            currentRoom = null;
            unregisterVoice();
            sendMessage(Protocol.CMD_KICKED + Protocol.SEPARATOR + "Kicked by room host " + byHost);
            room.removeMember(this);
            return true;
        } finally {
            lock.unlock();
        }
    }

    // ---- voice ----

    private void handleVoiceRegister() {
        Room room = currentRoom;
        if (room == null) {
            sendError("Join a room first.");
            return;
        }
        VoiceRelay relay = server != null ? server.getVoiceRelay() : null;
        if (relay == null || !relay.isAvailable()) {
            sendError("Voice is not available.");
            return;
        }

        if (voiceToken == 0) {
            VoiceRelay.Registration registration = relay.register(this); // unique token
            voiceToken = registration.token();
            speakerId = registration.speakerId();
        } else {
            speakerId = relay.registerClient(voiceToken, this);
        }

        // the token goes to this client only; the room sees the public speaker id
        sendMessage(Protocol.CMD_VOICE_READY + Protocol.SEPARATOR + voiceToken + Protocol.SEPARATOR + relay.getUdpPort());
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString());
        logger.debug("Client {} registered voice (speaker {})", nickname, speakerId);
    }

    private void unregisterVoice() {
        if (voiceToken != 0) {
            if (server != null && server.getVoiceRelay() != null) {
                server.getVoiceRelay().unregisterClient(voiceToken);
            }
            voiceToken = 0;
            speakerId = 0;
        }
    }

    // ---- game ----

    private void handleStartGame() {
        Room room = roomOrError();
        if (room == null) {
            return;
        }
        String error = room.startGame(this);
        if (error != null) {
            sendError(error);
        }
    }

    private void handleRollDice() {
        GameRoom game = gameOrError();
        if (game != null) {
            game.handleRoll(this);
        }
    }

    private void handleMovePawn(String[] parts) {
        if (parts.length < 2) {
            sendError("Usage: MOVE_PAWN|<pawnId>");
            return;
        }
        GameRoom game = gameOrError();
        if (game != null) {
            game.handleMove(this, parts[1].trim());
        }
    }

    private GameRoom gameOrError() {
        Room room = roomOrError();
        if (room == null) {
            return null;
        }
        GameRoom game = room.getActiveGame();
        if (game == null) {
            sendError("Game has not started yet.");
        }
        return game;
    }

    // ---- disconnect ----

    public void disconnect() {
        lock.lock();
        try {
            if (!running) {
                return;
            }
            running = false;

            try {
                if (currentRoom != null) {
                    handleLeave();
                }
            } catch (RuntimeException e) {
                logger.error("Error while {} was leaving the room", describe(), e);
                unregisterVoice(); // handleLeave may have thrown before getting to it
            } finally {
                if (nickname != null) {
                    nicknameMap.remove(nicknameKey(nickname), this);
                }
                // called by the sweeper or on shutdown: close now so the reader thread wakes up;
                // the reader thread itself closes after the queue drains (ClientConnection.finish)
                if (Thread.currentThread() != readerThread) {
                    connection.close();
                }
            }
        } finally {
            lock.unlock();
        }
    }
}
