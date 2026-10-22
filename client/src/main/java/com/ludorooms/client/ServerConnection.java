package com.ludorooms.client;

import com.ludorooms.client.ui.UiEventBus;
import com.ludorooms.client.ui.UiEventListener;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Manages the client TCP connection to the server.
 * Spawns a dedicated thread to read incoming messages, dispatch room/voice events,
 * and maintain heartbeat pings to the server.
 */
public class ServerConnection {

    private static final Logger logger = LoggerFactory.getLogger(ServerConnection.class);

    private final String host;
    private final int port;
    private Socket socket;
    private BufferedReader reader;
    private PrintWriter writer;
    private Thread readerThread;
    private ScheduledExecutorService pingExecutor;
    private volatile boolean connected = false;

    // Response listener for sync operations like nickname negotiation
    private volatile ResponseListener responseListener;

    // Listener for room & voice events
    private volatile RoomEventListener roomEventListener;

    // Event bus for Swing UI and decoupled event subscribers
    private final UiEventBus eventBus = new UiEventBus();

    public UiEventBus getEventBus() {
        return eventBus;
    }

    @FunctionalInterface
    public interface ResponseListener {
        void onResponse(String line);
    }

    public interface RoomEventListener {
        void onJoinedRoom(String roomCode);
        void onLeftRoom();
        void onVoiceReady(int voiceToken, int udpPort);
        void onVoiceUsersUpdate(String usersMapStr);
    }

    public ServerConnection(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public boolean isConnected() {
        return connected && socket != null && !socket.isClosed();
    }

    public void setResponseListener(ResponseListener listener) {
        this.responseListener = listener;
    }

    public void setRoomEventListener(RoomEventListener listener) {
        this.roomEventListener = listener;
    }

    /**
     * Connects to the remote server, starts the reader thread, and begins heartbeat pings.
     */
    public void connect() throws IOException {
        socket = new Socket(host, port);
        reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        connected = true;

        readerThread = new Thread(this::listenLoop, "client-tcp-reader");
        readerThread.setDaemon(true);
        readerThread.start();

        // Start periodic PING heartbeat thread (every 10 seconds)
        pingExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "client-ping-thread");
            t.setDaemon(true);
            return t;
        });
        pingExecutor.scheduleAtFixedRate(() -> {
            if (connected) {
                send(Protocol.CMD_PING);
            }
        }, 10, Protocol.HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Dedicated thread loop reading server lines.
     */
    private void listenLoop() {
        try {
            String line;
            while (connected && (line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }

                ResponseListener listener = this.responseListener;
                if (listener != null) {
                    listener.onResponse(line);
                } else {
                    processIncomingMessage(line);
                }
            }
        } catch (IOException e) {
            if (connected) {
                System.out.println("\n[System] Disconnected from server.");
            }
        } finally {
            close();
        }
    }

    /**
     * Processes server messages, handles voice event hooks, and renders terminal output.
     */
    private void processIncomingMessage(String line) {
        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0];

        switch (command) {
            case Protocol.CMD_OK -> {
                String msg = parts.length > 1 ? parts[1] : "OK";
                System.out.println("\n[Server] " + msg);
                if (msg.toLowerCase().contains("left room")) {
                    if (roomEventListener != null) {
                        roomEventListener.onLeftRoom();
                    }
                    eventBus.post(UiEventListener::onLeftRoom);
                }
                eventBus.post(l -> l.onOk(msg));
            }
            case Protocol.CMD_ERR -> {
                String errMsg = parts.length > 1 ? parts[1] : "Unknown error";
                System.out.println("\n[Error] " + errMsg);
                eventBus.post(l -> l.onError(errMsg));
            }
            case Protocol.CMD_ROOM_CREATED -> {
                String code = parts.length > 1 ? parts[1] : "";
                int cap = 8;
                if (parts.length > 2) {
                    try {
                        cap = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException ignored) {
                    }
                }
                System.out.println("\n[Room] Room created! Code: " + code + " (Capacity: " + cap + ")");
                if (roomEventListener != null) {
                    roomEventListener.onJoinedRoom(code);
                }
                int finalCap = cap;
                eventBus.post(l -> l.onRoomCreated(code, finalCap));
            }
            case Protocol.CMD_ROOM_JOINED -> {
                String code = parts.length > 1 ? parts[1] : "";
                String hostName = parts.length > 2 ? parts[2] : "";
                String members = parts.length > 3 ? parts[3] : "";
                System.out.println("\n[Room] Joined room: " + code + " | Host: " + hostName + " | Members: [" + members + "]");
                // Automatic voice registration flow on room join
                System.out.println("[VOICE-DEBUG:Client] Room joined. Sending VOICE_REGISTER to server...");
                send(Protocol.CMD_VOICE_REGISTER);
                if (roomEventListener != null) {
                    roomEventListener.onJoinedRoom(code);
                }
                List<String> memberList = new ArrayList<>();
                if (!members.isBlank()) {
                    for (String m : members.split(",")) {
                        if (!m.trim().isEmpty()) {
                            memberList.add(m.trim());
                        }
                    }
                }
                eventBus.post(l -> l.onRoomJoined(code, hostName, memberList));
            }
            case Protocol.CMD_MEMBER_JOINED -> {
                String member = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[Room] " + member + " joined the room.");
                eventBus.post(l -> l.onMemberJoined(member));
            }
            case Protocol.CMD_MEMBER_LEFT -> {
                String member = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[Room] " + member + " left the room.");
                eventBus.post(l -> l.onMemberLeft(member));
            }
            case Protocol.CMD_HOST_CHANGED -> {
                String newHost = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[Room] Room host is now " + newHost + ".");
                eventBus.post(l -> l.onHostChanged(newHost));
            }
            case Protocol.CMD_MEMBERS -> System.out.println("\n[Room] Members: " + (parts.length > 1 ? parts[1] : ""));
            case Protocol.CMD_CHAT -> {
                // CHAT|<nickname>|<timestamp>|<text>
                String sender = parts.length > 1 ? parts[1] : "Unknown";
                String time = parts.length > 2 ? parts[2] : "";
                String text = parts.length > 3 ? parts[3] : "";
                System.out.println("\n[" + time + "] " + sender + ": " + text);
                eventBus.post(l -> l.onChatMessage(sender, time, text));
            }
            case Protocol.CMD_KICKED -> {
                String reason = parts.length > 1 ? parts[1] : "Kicked by host";
                System.out.println("\n[System] You were kicked: " + reason);
                if (roomEventListener != null) {
                    roomEventListener.onLeftRoom();
                }
                eventBus.post(l -> l.onKicked(reason));
            }
            case Protocol.CMD_SYSTEM -> {
                String sysMsg = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[System] " + sysMsg);
                eventBus.post(l -> l.onSystemMessage(sysMsg));
            }
            case Protocol.CMD_VOICE_READY -> {
                if (parts.length >= 3) {
                    try {
                        int token = Integer.parseInt(parts[1]);
                        int udpPort = Integer.parseInt(parts[2]);
                        System.out.println("[VOICE-DEBUG:Client] Received VOICE_READY: token=" + token + ", udpPort=" + udpPort);
                        if (roomEventListener != null) {
                            roomEventListener.onVoiceReady(token, udpPort);
                        }
                        eventBus.post(l -> l.onVoiceReady(token, udpPort));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            case Protocol.CMD_VOICE_USERS -> {
                String users = parts.length > 1 ? parts[1] : "";
                if (roomEventListener != null) {
                    roomEventListener.onVoiceUsersUpdate(users);
                }
                eventBus.post(l -> l.onVoiceUsersUpdate(users));
            }
            case Protocol.CMD_GAME_STARTED -> {
                String assignments = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[Game] Match started! Assignments: " + assignments);
                Map<String, PlayerColor> colorMap = new LinkedHashMap<>();
                for (String pair : assignments.split(",")) {
                    String[] kv = pair.split(":");
                    if (kv.length == 2) {
                        PlayerColor c = PlayerColor.fromString(kv[1]);
                        if (c != null) {
                            colorMap.put(kv[0].trim(), c);
                        }
                    }
                }
                eventBus.post(l -> l.onGameStarted(colorMap));
            }
            case Protocol.CMD_TURN_CHANGED -> {
                String turnNick = parts.length > 1 ? parts[1] : "";
                long deadline = System.currentTimeMillis() + 20000L;
                if (parts.length > 2) {
                    try {
                        deadline = Long.parseLong(parts[2]);
                    } catch (NumberFormatException ignored) {
                    }
                }
                System.out.println("\n[Game] Turn changed to: " + turnNick);
                long finalDeadline = deadline;
                eventBus.post(l -> l.onTurnChanged(turnNick, finalDeadline));
            }
            case Protocol.CMD_DICE_RESULT -> {
                String roller = parts.length > 1 ? parts[1] : "";
                int val = 1;
                if (parts.length > 2) {
                    try {
                        val = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException ignored) {
                    }
                }
                System.out.println("\n[Game] " + roller + " rolled a " + val + "!");
                int finalVal = val;
                eventBus.post(l -> l.onDiceResult(roller, finalVal));
            }
            case Protocol.CMD_VALID_MOVES -> {
                String movesStr = parts.length > 1 ? parts[1] : "";
                List<String> validList = new ArrayList<>();
                if (!movesStr.isBlank()) {
                    for (String id : movesStr.split(",")) {
                        if (!id.trim().isEmpty()) {
                            validList.add(id.trim());
                        }
                    }
                }
                eventBus.post(l -> l.onValidMoves(validList));
            }
            case Protocol.CMD_PAWN_MOVED -> {
                String pawnId = parts.length > 1 ? parts[1] : "";
                int newSteps = 0;
                if (parts.length > 2) {
                    try {
                        newSteps = Integer.parseInt(parts[2]);
                    } catch (NumberFormatException ignored) {
                    }
                }
                System.out.println("\n[Game] Pawn " + pawnId + " moved to step " + newSteps);
                int finalSteps = newSteps;
                eventBus.post(l -> l.onPawnMoved(pawnId, finalSteps));
            }
            case Protocol.CMD_PAWN_CAPTURED -> {
                String captured = parts.length > 1 ? parts[1] : "";
                String by = parts.length > 2 ? parts[2] : "";
                System.out.println("\n[Game] Pawn " + captured + " was captured by " + by + "!");
                eventBus.post(l -> l.onPawnCaptured(captured, by));
            }
            case Protocol.CMD_GAME_OVER -> {
                String winner = parts.length > 1 ? parts[1] : "";
                System.out.println("\n[Game] GAME OVER! Winner: " + winner);
                eventBus.post(l -> l.onGameOver(winner));
            }
            case Protocol.CMD_PONG -> {
                // Silently drop heartbeat response
                return;
            }
            default -> System.out.println("\n[" + command + "] " + line);
        }
        System.out.print("> ");
        System.out.flush();
    }

    /**
     * Sends a raw protocol line to the server.
     */
    public synchronized void send(String message) {
        if (writer != null && connected) {
            writer.println(message);
        }
    }

    /**
     * Closes socket connection cleanly.
     */
    public synchronized void close() {
        if (!connected) {
            return;
        }
        connected = false;

        if (pingExecutor != null) {
            pingExecutor.shutdownNow();
        }

        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }

        eventBus.post(l -> l.onDisconnected("Connection closed"));
    }
}
