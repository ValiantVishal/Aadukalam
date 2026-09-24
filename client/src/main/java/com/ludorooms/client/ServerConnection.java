package com.ludorooms.client;

import com.ludorooms.shared.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Manages the client TCP connection to the server.
 * Spawns a dedicated thread to read incoming messages and render clean terminal output,
 * plus a background ping thread for periodic server heartbeats.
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

    @FunctionalInterface
    public interface ResponseListener {
        void onResponse(String line);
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
                    renderServerMessage(line);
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
     * Renders incoming server protocol messages into human-readable terminal lines.
     */
    public static void renderServerMessage(String line) {
        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String command = parts[0];

        switch (command) {
            case Protocol.CMD_OK -> System.out.println("[Server] " + (parts.length > 1 ? parts[1] : "OK"));
            case Protocol.CMD_ERR -> System.out.println("[Error] " + (parts.length > 1 ? parts[1] : "Unknown error"));
            case Protocol.CMD_ROOM_CREATED -> System.out.println("[Room] Room created! Code: " + parts[1] + " (Capacity: " + parts[2] + ")");
            case Protocol.CMD_ROOM_JOINED -> {
                String code = parts.length > 1 ? parts[1] : "";
                String hostName = parts.length > 2 ? parts[2] : "";
                String members = parts.length > 3 ? parts[3] : "";
                System.out.println("[Room] Joined room: " + code + " | Host: " + hostName + " | Members: [" + members + "]");
            }
            case Protocol.CMD_MEMBER_JOINED -> System.out.println("[Room] " + parts[1] + " joined the room.");
            case Protocol.CMD_MEMBER_LEFT -> System.out.println("[Room] " + parts[1] + " left the room.");
            case Protocol.CMD_HOST_CHANGED -> System.out.println("[Room] Room host is now " + parts[1] + ".");
            case Protocol.CMD_MEMBERS -> System.out.println("[Room] Members: " + (parts.length > 1 ? parts[1] : ""));
            case Protocol.CMD_CHAT -> {
                // CHAT|<nickname>|<timestamp>|<text>
                String sender = parts.length > 1 ? parts[1] : "Unknown";
                String time = parts.length > 2 ? parts[2] : "";
                String text = parts.length > 3 ? parts[3] : "";
                System.out.println("[" + time + "] " + sender + ": " + text);
            }
            case Protocol.CMD_KICKED -> {
                String reason = parts.length > 1 ? parts[1] : "Kicked by host";
                System.out.println("[System] You were kicked: " + reason);
            }
            case Protocol.CMD_SYSTEM -> System.out.println("[System] " + (parts.length > 1 ? parts[1] : ""));
            case Protocol.CMD_PONG -> {
                // Ignore heartbeat response silently
                return;
            }
            default -> System.out.println("[" + command + "] " + line);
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
    }
}
