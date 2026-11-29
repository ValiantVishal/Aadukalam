package com.ludorooms.client;

import com.ludorooms.client.ui.UiEventBus;
import com.ludorooms.client.ui.UiEventListener;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomSummary;
import com.ludorooms.shared.game.PlayerColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * TCP connection to the server. A reader thread turns server lines into events
 * (UiEventBus for the GUI, console output for the CLI). Pings every 10s.
 */
public class ServerConnection {

    private static final Logger logger = LoggerFactory.getLogger(ServerConnection.class);
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final long DEFAULT_TURN_MS = 15000L; // the server's default, if TURN_CHANGED has no time

    private final String host;
    private final int port;
    private Socket socket;
    private BufferedReader reader;
    private PrintWriter writer;
    private Thread readerThread;
    private ScheduledExecutorService pingExecutor;
    private volatile boolean connected = false;
    // the terminal client prints every event; the GUI shows them instead
    private volatile boolean consoleOutput = false;

    // when set, gets raw lines instead of the normal handling (CLI nickname prompt)
    private volatile ResponseListener responseListener;

    private volatile RoomEventListener roomEventListener;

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

    public void setConsoleOutput(boolean consoleOutput) {
        this.consoleOutput = consoleOutput;
    }

    // one event line for the terminal client, followed by its prompt again
    private void console(String text) {
        if (consoleOutput) {
            System.out.println("\n" + text);
            System.out.print("> ");
            System.out.flush();
        }
    }

    public void connect() throws IOException {
        // without a timeout a wrong LAN address hangs for ~20s on Windows
        socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        connected = true;

        readerThread = new Thread(this::listenLoop, "client-tcp-reader");
        readerThread.setDaemon(true);
        readerThread.start();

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

    private void listenLoop() {
        String reason = "The server closed the connection.";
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
                console("[System] Disconnected from server.");
            }
            reason = "Lost the connection to the server (" + e.getMessage() + ").";
        } finally {
            close(reason);
        }
    }

    private void processIncomingMessage(String line) {
        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0];

        switch (command) {
            case Protocol.CMD_OK -> {
                String msg = parts.length > 1 ? parts[1] : "OK";
                console("[Server] " + msg);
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
                console("[Error] " + errMsg);
                eventBus.post(l -> l.onError(errMsg));
            }
            case Protocol.CMD_ROOM_CREATED -> {
                String code = field(parts, 1, "");
                int cap = intField(parts, 2, Protocol.MAX_ROOM_CAPACITY);
                console("[Room] Room created! Code: " + code + " (Capacity: " + cap + ")");
                if (roomEventListener != null) {
                    roomEventListener.onJoinedRoom(code);
                }
                eventBus.post(l -> l.onRoomCreated(code, cap));
            }
            case Protocol.CMD_ROOM_JOINED -> {
                String code = field(parts, 1, "");
                String hostName = field(parts, 2, "");
                String members = field(parts, 3, "");
                int capacity = intField(parts, 4, Protocol.MAX_ROOM_CAPACITY);
                console("[Room] Joined room: " + code + " | Host: " + hostName + " | Members: [" + members + "]");
                // voice gets set up automatically in every room
                send(Protocol.CMD_VOICE_REGISTER);
                if (roomEventListener != null) {
                    roomEventListener.onJoinedRoom(code);
                }
                List<String> memberList = csv(members);
                eventBus.post(l -> l.onRoomJoined(code, hostName, memberList, capacity));
            }
            case Protocol.CMD_MEMBER_JOINED -> {
                String member = parts.length > 1 ? parts[1] : "";
                console("[Room] " + member + " joined the room.");
                eventBus.post(l -> l.onMemberJoined(member));
            }
            case Protocol.CMD_MEMBER_LEFT -> {
                String member = parts.length > 1 ? parts[1] : "";
                console("[Room] " + member + " left the room.");
                eventBus.post(l -> l.onMemberLeft(member));
            }
            case Protocol.CMD_HOST_CHANGED -> {
                String newHost = parts.length > 1 ? parts[1] : "";
                console("[Room] Room host is now " + newHost + ".");
                eventBus.post(l -> l.onHostChanged(newHost));
            }
            case Protocol.CMD_MEMBERS -> console("[Room] Members: " + (parts.length > 1 ? parts[1] : ""));
            case Protocol.CMD_ROOMS -> {
                // ROOMS|code:host:members:capacity:playing,...
                List<RoomSummary> rooms = RoomSummary.decodeList(field(parts, 1, ""));
                console("[Server] Rooms: " + rooms.size());
                eventBus.post(l -> l.onRooms(rooms));
            }
            case Protocol.CMD_CHAT -> {
                // CHAT|<nickname>|<timestamp>|<text>
                String sender = parts.length > 1 ? parts[1] : "Unknown";
                String time = parts.length > 2 ? parts[2] : "";
                String text = parts.length > 3 ? parts[3] : "";
                console("[" + time + "] " + sender + ": " + text);
                eventBus.post(l -> l.onChatMessage(sender, time, text));
            }
            case Protocol.CMD_KICKED -> {
                String reason = parts.length > 1 ? parts[1] : "Kicked by host";
                console("[System] You were kicked: " + reason);
                if (roomEventListener != null) {
                    roomEventListener.onLeftRoom();
                }
                eventBus.post(l -> l.onKicked(reason));
            }
            case Protocol.CMD_SYSTEM -> {
                String sysMsg = parts.length > 1 ? parts[1] : "";
                console("[System] " + sysMsg);
                eventBus.post(l -> l.onSystemMessage(sysMsg));
            }
            case Protocol.CMD_VOICE_READY -> {
                if (parts.length >= 3) {
                    try {
                        int token = Integer.parseInt(parts[1]);
                        int udpPort = Integer.parseInt(parts[2]);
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
                console("[Game] Match started! Assignments: " + assignments);
                Map<String, PlayerColor> colorMap = parseAssignments(assignments);
                eventBus.post(l -> l.onGameStarted(colorMap));
            }
            case Protocol.CMD_GAME_STATE -> {
                // GAME_STATE|nick:COLOR,...|pawnId:steps,...|turnNick|millisLeft|lastRoll|nick:place,...
                Map<String, PlayerColor> colorMap = parseAssignments(field(parts, 1, ""));
                Map<String, Integer> steps = intPairs(field(parts, 2, ""));
                String turnNick = field(parts, 3, "");
                long deadline = System.currentTimeMillis() + longField(parts, 4, 0);
                int roll = intField(parts, 5, 0);
                Map<String, Integer> places = intPairs(field(parts, 6, ""));
                console("[Game] A match is in progress. You're watching.");
                eventBus.post(l -> l.onGameState(colorMap, steps, turnNick, deadline, roll, places));
            }
            case Protocol.CMD_TEST_DICE -> {
                // TEST_DICE|value
                int value = intField(parts, 1, 0);
                console("[Game] Test dice: the server rolls " + value + " every time.");
                eventBus.post(l -> l.onTestDice(value));
            }
            case Protocol.CMD_PLAYER_FINISHED -> {
                // PLAYER_FINISHED|nick|place
                String who = field(parts, 1, "");
                int place = intField(parts, 2, 0);
                console("[Game] " + who + " finished in place " + place);
                eventBus.post(l -> l.onPlayerFinished(who, place));
            }
            case Protocol.CMD_TURN_CHANGED -> {
                // TURN_CHANGED|<nickname>|<millis left>, turned into a deadline on our own clock
                String turnNick = field(parts, 1, "");
                long deadline = System.currentTimeMillis() + longField(parts, 2, DEFAULT_TURN_MS);
                console("[Game] Turn changed to: " + turnNick);
                eventBus.post(l -> l.onTurnChanged(turnNick, deadline));
            }
            case Protocol.CMD_DICE_RESULT -> {
                String roller = field(parts, 1, "");
                int val = intField(parts, 2, 1);
                console("[Game] " + roller + " rolled a " + val + "!");
                eventBus.post(l -> l.onDiceResult(roller, val));
            }
            case Protocol.CMD_VALID_MOVES -> {
                List<String> validList = csv(field(parts, 1, ""));
                eventBus.post(l -> l.onValidMoves(validList));
            }
            case Protocol.CMD_PAWN_MOVED -> {
                String pawnId = field(parts, 1, "");
                int newSteps = intField(parts, 2, 0);
                console("[Game] Pawn " + pawnId + " moved to step " + newSteps);
                eventBus.post(l -> l.onPawnMoved(pawnId, newSteps));
            }
            case Protocol.CMD_PAWN_CAPTURED -> {
                String captured = parts.length > 1 ? parts[1] : "";
                String by = parts.length > 2 ? parts[2] : "";
                console("[Game] Pawn " + captured + " was captured by " + by + "!");
                eventBus.post(l -> l.onPawnCaptured(captured, by));
            }
            case Protocol.CMD_GAME_OVER -> {
                String winner = parts.length > 1 ? parts[1] : "";
                console("[Game] GAME OVER! Winner: " + winner);
                eventBus.post(l -> l.onGameOver(winner));
            }
            case Protocol.CMD_PONG -> {
                // heartbeat reply, nothing to show
            }
            default -> console("[" + command + "] " + line);
        }
    }

    // parts[index], or the fallback when the message is shorter
    private static String field(String[] parts, int index, String fallback) {
        return parts.length > index ? parts[index] : fallback;
    }

    private static int intField(String[] parts, int index, int fallback) {
        try {
            return parts.length > index ? Integer.parseInt(parts[index]) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long longField(String[] parts, int index, long fallback) {
        try {
            return parts.length > index ? Long.parseLong(parts[index]) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // "a, b,,c" -> [a, b, c]
    private static List<String> csv(String text) {
        List<String> items = new ArrayList<>();
        for (String item : text.split(",")) {
            if (!item.isBlank()) {
                items.add(item.trim());
            }
        }
        return items;
    }

    // "RED-0:12,RED-1:0" -> {RED-0=12, RED-1=0}, in order; malformed pairs are skipped
    private static Map<String, Integer> intPairs(String text) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (String pair : csv(text)) {
            String[] kv = pair.split(":");
            if (kv.length == 2) {
                try {
                    map.put(kv[0].trim(), Integer.parseInt(kv[1].trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return map;
    }

    // "alice:RED,bob:GREEN" in join order
    private static Map<String, PlayerColor> parseAssignments(String assignments) {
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
        return colorMap;
    }

    public synchronized void send(String message) {
        if (writer != null && connected) {
            writer.println(message);
        }
    }

    public void close() {
        close("Connection closed.");
    }

    // reason is shown to the user when the drop wasn't intentional
    private synchronized void close(String reason) {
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

        eventBus.post(l -> l.onDisconnected(reason));
    }
}
