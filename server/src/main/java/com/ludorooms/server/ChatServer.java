package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Main TCP Server class for Ludo Rooms.
 * Listens for incoming TCP client connections and launches a virtual thread per client connection.
 * Also runs a background task to prune inactive/timed-out client connections.
 */
public class ChatServer {

    private static final Logger logger = LoggerFactory.getLogger(ChatServer.class);

    private final int tcpPort;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final ScheduledExecutorService cleanupExecutor;
    private volatile boolean running = true;
    private ServerSocket serverSocket;

    public ChatServer(int tcpPort) {
        this.tcpPort = tcpPort;
        this.roomManager = new RoomManager();
        this.nicknameMap = new ConcurrentHashMap<>();
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "server-cleanup-task");
            t.setDaemon(true);
            return t;
        });
    }

    public RoomManager getRoomManager() {
        return roomManager;
    }

    public Map<String, ClientHandler> getNicknameMap() {
        return nicknameMap;
    }

    /**
     * Starts listening for client TCP connections on the configured port.
     * Each connected socket is passed to a ClientHandler running on a Java 21 Virtual Thread.
     */
    public void start() {
        try {
            serverSocket = new ServerSocket(tcpPort);
            logger.info("Ludo Rooms Server successfully listening on TCP port {}", tcpPort);

            // Start heartbeat cleanup check every 10 seconds
            cleanupExecutor.scheduleAtFixedRate(this::cleanInactiveConnections, 10, 10, TimeUnit.SECONDS);

            // Register shutdown hook for graceful termination
            Runtime.getRuntime().addShutdownHook(new Thread(this::stop, "server-shutdown-hook"));

            while (running) {
                try {
                    Socket socket = serverSocket.accept();
                    ClientHandler handler = new ClientHandler(socket, this, roomManager, nicknameMap);

                    // Launch each client handler on a dedicated Java 21 Virtual Thread
                    Thread.ofVirtual()
                          .name("client-vt-", 1)
                          .start(handler);

                } catch (IOException e) {
                    if (!running) {
                        break; // Server socket closed normally on shutdown
                    }
                    logger.error("Error accepting client connection: {}", e.getMessage());
                }
            }
        } catch (IOException e) {
            logger.error("Could not bind ServerSocket on port {}: {}", tcpPort, e.getMessage());
        } finally {
            stop();
        }
    }

    /**
     * Periodically checks connected clients and disconnects those silent for > 30 seconds.
     */
    private void cleanInactiveConnections() {
        long now = System.currentTimeMillis();
        long timeoutMillis = Protocol.CONNECTION_TIMEOUT_SECONDS * 1000L;

        for (ClientHandler handler : nicknameMap.values()) {
            if (now - handler.getLastActiveTime() > timeoutMillis) {
                logger.warn("Disconnecting client {} due to inactivity timeout (>30s silent)", handler.getNickname());
                handler.disconnect();
            }
        }
    }

    /**
     * Gracefully stops the server and closes active sockets.
     */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        logger.info("Stopping Ludo Rooms Server...");

        cleanupExecutor.shutdownNow();

        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            logger.debug("Error closing server socket: {}", e.getMessage());
        }

        // Disconnect all connected clients
        for (ClientHandler handler : nicknameMap.values()) {
            handler.disconnect();
        }
        nicknameMap.clear();
        logger.info("Server stopped.");
    }

    public static void main(String[] args) {
        int tcpPort = ConfigLoader.getInt("server.tcp.port", 5000);
        ChatServer server = new ChatServer(tcpPort);
        server.start();
    }
}
