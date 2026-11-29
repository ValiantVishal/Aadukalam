package com.ludorooms.server;

import com.ludorooms.server.game.GameRoom;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * One per TCP connection. Reads commands on its own virtual thread; writes on a second one.
 *
 * sendMessage only puts the line on this client's queue, so it never blocks and never takes
 * this handler's lock. That matters because rooms and games send while holding their own
 * locks: a blocking send there used to deadlock two clients leaving at the same time.
 * One queue per client keeps each client's messages in the order they were sent.
 */
public class ClientHandler implements Runnable {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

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


    private volatile String nickname;
    private volatile Room currentRoom;
    private volatile int voiceToken = 0; // secret, only sent to this client; 0 = not registered for voice
    private volatile int speakerId = 0; // public id other members see in VOICE_USERS and on audio packets
    private volatile boolean running = true;
    private volatile long lastActiveTime = System.currentTimeMillis();
    private final long connectedAt = System.currentTimeMillis();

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

    public int getSpeakerId() {
        return speakerId;
    }

    // IP of the TCP connection; the voice relay only learns UDP addresses from this host
    public InetAddress getRemoteAddress() {
        return socket.getInetAddress();
    }

    public long getLastActiveTime() {
        return lastActiveTime;
    }

    public long getConnectedAt() {
        return connectedAt;
    }

    @Override
    public void run() {
        readerThread = Thread.currentThread();
        try {
            BoundedLineReader reader = new BoundedLineReader(socket.getInputStream(), Protocol.MAX_LINE_BYTES);
            Writer out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            writerThread = Thread.ofVirtual().name("client-out-", 1).start(() -> writeLoop(out));

            logger.info("Client connected from {}", socket.getRemoteSocketAddress());

            while (running) {
                String line;
                try {
                    line = reader.readLine();
                } catch (BoundedLineReader.LineTooLongException e) {
                    lastActiveTime = System.currentTimeMillis();
                    sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Message too long (max " + Protocol.MAX_LINE_BYTES + " bytes).");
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
                    finishOutput();
                } finally {
                    if (server != null) {
                        server.connectionClosed(this);
                    }
                }
            }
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
    // Rooms, games and kicks compare nicknames ignoring case, so uniqueness must too:
    // otherwise "Alice" and "alice" could both join and act for each other.
    static String nicknameKey(String nickname) {
        return nickname.toLowerCase(Locale.ROOT);
    }

    // package-private so tests can drive a handler without a socket
    void processCommandLine(String line) {
        if (line.isEmpty()) {
            return;
        }

        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0].toUpperCase(Locale.ROOT);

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

    private void handleNick(String[] parts) {
        lock.lock();
        try {
            if (parts.length < 2) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: NICK|<nickname>");
                return;
            }

            // rooms and games know players by nickname; renaming mid-room would break turns and kicks
            if (currentRoom != null) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You can't change your nickname while in a room.");
                return;
            }

            String targetNick = parts[1].trim();

            if (!RoomCodeUtil.isValidNickname(targetNick)) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Nicknames are 2-16 letters, digits, _ or -.");
                return;
            }

            if (nicknameMap.putIfAbsent(nicknameKey(targetNick), this) != null) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Nickname '" + targetNick + "' is already taken.");
                return;
            }

            // renaming, free up the old name
            if (nickname != null) {
                nicknameMap.remove(nicknameKey(nickname), this);
            }

            this.nickname = targetNick;
            logger.info("Client registered nickname: {}", nickname);
            sendMessage(Protocol.CMD_OK + Protocol.SEPARATOR + "Welcome " + nickname);
        } finally {
            lock.unlock();
        }
    }

    private void handleCreate(String[] parts) {
        lock.lock();
        try {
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

            Room room = roomManager.createRoom(this, maxCapacity); // we're already its first member
            this.currentRoom = room;

            sendMessage(Protocol.CMD_ROOM_CREATED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getMaxMembers());
            sendMessage(Protocol.CMD_ROOM_JOINED + Protocol.SEPARATOR + room.getRoomCode() + Protocol.SEPARATOR + room.getHost().getNickname() + Protocol.SEPARATOR + room.getMemberListString() + Protocol.SEPARATOR + room.getMaxMembers());
        } finally {
            lock.unlock();
        }
    }

    private void handleJoin(String[] parts) {
        lock.lock();
        try {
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

            // checked before the lookup, so while blocked even a right code gives nothing away
            JoinAttemptLimiter limiter = server != null ? server.getJoinLimiter() : null;
            InetAddress ip = getRemoteAddress();
            long now = System.currentTimeMillis();
            if (limiter != null && ip != null && !limiter.allowed(ip, now)) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Too many wrong room codes, wait a moment and try again.");
                return;
            }

            String code = parts[1].trim().toUpperCase(Locale.ROOT);
            Room room = RoomCodeUtil.isValidRoomCode(code) ? roomManager.getRoom(code) : null;

            if (room == null) {
                if (limiter != null && ip != null) {
                    limiter.recordFailure(ip, now);
                }
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Room code '" + code + "' does not exist.");
                return;
            }

            if (room.isFull()) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Room '" + code + "' is full.");
                return;
            }

            // sends our ROOM_JOINED (and GAME_STATE mid-match) before any room message can reach us
            if (!room.join(this)) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Failed to join room.");
                return;
            }

            this.currentRoom = room;

            room.broadcast(Protocol.CMD_MEMBER_JOINED + Protocol.SEPARATOR + nickname, this);
            room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + nickname + " joined the room.", this);
            logger.info("User {} joined room {}", nickname, room.getRoomCode());
        } finally {
            lock.unlock();
        }
    }

    private void handleLeave() {
        lock.lock();
        try {
            if (currentRoom == null) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in any room.");
                return;
            }

            Room room = currentRoom;
            this.currentRoom = null;

            unregisterVoice();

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
        } finally {
            lock.unlock();
        }
    }

    private void handleVoiceRegister() {
        lock.lock();
        try {
            if (currentRoom == null) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Join a room first.");
                return;
            }

            VoiceRelay relay = server != null ? server.getVoiceRelay() : null;
            if (relay == null || !relay.isAvailable()) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Voice is not available.");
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
            currentRoom.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + currentRoom.getVoiceUsersMapString(), null);
            logger.info("Client {} registered voice (speaker {})", nickname, speakerId);
        } finally {
            lock.unlock();
        }
    }

    // currentRoom read once: a kick on the host's thread can clear it between two reads
    private Room roomOrError() {
        Room room = currentRoom;
        if (room == null) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "You are not in a room.");
        }
        return room;
    }

    private void handleChat(String[] parts) {
        Room room = roomOrError();
        if (room == null) {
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

        room.broadcast(wireChat, null);
    }

    // Takes no lock of its own: the host must not hold its lock while the target's is taken
    // (onKicked), or two handlers could wait on each other.
    private void handleKick(String[] parts) {
        Room room = roomOrError();
        if (room == null) {
            return;
        }
        if (!this.equals(room.getHost())) {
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
        for (ClientHandler member : room.getMembers()) {
            if (member.getNickname() != null && member.getNickname().equalsIgnoreCase(targetNick)) {
                targetClient = member;
                break;
            }
        }

        // also false when the target left on its own a moment ago
        if (targetClient == null || !targetClient.onKicked(room, nickname)) {
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "User '" + targetNick + "' is not in this room.");
            return;
        }

        room.broadcast(Protocol.CMD_MEMBER_LEFT + Protocol.SEPARATOR + targetClient.getNickname(), null);
        room.broadcast(Protocol.CMD_SYSTEM + Protocol.SEPARATOR + targetClient.getNickname() + " was kicked by host " + nickname, null);
        room.broadcast(Protocol.CMD_VOICE_USERS + Protocol.SEPARATOR + room.getVoiceUsersMapString(), null);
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

    private void handleList() {
        Room room = roomOrError();
        if (room != null) {
            sendMessage(Protocol.CMD_MEMBERS + Protocol.SEPARATOR + room.getMemberListString());
        }
    }

    private void handleStartGame() {
        lock.lock();
        try {
            Room room = roomOrError();
            if (room == null) {
                return;
            }
            String error = room.startGame(this);
            if (error != null) {
                sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + error);
            }
        } finally {
            lock.unlock();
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
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Usage: MOVE_PAWN|<pawnId>");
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
            sendMessage(Protocol.CMD_ERR + Protocol.SEPARATOR + "Game has not started yet.");
        }
        return game;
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
                    logger.info("Unregistered nickname: {}", nickname);
                }
                // called by the sweeper or on shutdown: close now so the reader thread wakes up;
                // the reader thread itself closes after the queue drains (finishOutput)
                if (Thread.currentThread() != readerThread) {
                    closeSocket();
                }
            }
        } finally {
            lock.unlock();
        }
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
}
