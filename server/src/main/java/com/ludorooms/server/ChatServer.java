package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Main TCP & UDP Server class for Ludo Rooms.
 * Listens for incoming TCP client connections and launches a virtual thread per client connection.
 * Runs a VoiceRelay thread for UDP voice audio forwarding and a cleanup task for silent connections.
 */
public class ChatServer {

    private static final Logger logger = LoggerFactory.getLogger(ChatServer.class);

    private final int tcpPort;
    private final int udpPort;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final VoiceRelay voiceRelay;
    private final ScheduledExecutorService cleanupExecutor;
    private volatile boolean running = true;
    private ServerSocket serverSocket;

    public ChatServer(int tcpPort, int udpPort) {
        this.tcpPort = tcpPort;
        this.udpPort = udpPort;
        this.roomManager = new RoomManager();
        this.nicknameMap = new ConcurrentHashMap<>();
        this.voiceRelay = new VoiceRelay(udpPort);
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "server-cleanup-task");
            t.setDaemon(true);
            return t;
        });
    }

    public ChatServer(int tcpPort) {
        this(tcpPort, ConfigLoader.getInt("server.udp.port", 5001));
    }

    public RoomManager getRoomManager() {
        return roomManager;
    }

    public Map<String, ClientHandler> getNicknameMap() {
        return nicknameMap;
    }

    public VoiceRelay getVoiceRelay() {
        return voiceRelay;
    }

    /**
     * Starts listening for client TCP connections and initializes the UDP VoiceRelay listener.
     */
    public void start() {
        try {
            serverSocket = new ServerSocket(tcpPort);
            logger.info("Ludo Rooms Server successfully listening on TCP port {}", tcpPort);

            // Start UDP Voice Relay thread
            Thread voiceThread = new Thread(voiceRelay, "voice-relay-thread");
            voiceThread.start();

            // Print server IP and port instructions for local network devices
            printServerInfo();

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
     * Prints the server's network addresses so devices on the local network can easily connect.
     */
    private void printServerInfo() {
        System.out.println();
        System.out.println("==================================================");
        System.out.println("        Ludo Rooms Server Started!");
        System.out.println("==================================================");
        System.out.println("  TCP Port (Chat & Rooms) : " + tcpPort);
        System.out.println("  UDP Port (Live Voice)   : " + udpPort);
        System.out.println();
        System.out.println("Connect from THIS computer:");
        System.out.println("  Server Host: 127.0.0.1 (or localhost)");
        System.out.println();

        Map<String, String> localIps = getLocalIpAddresses();
        if (!localIps.isEmpty()) {
            System.out.println("Connect from OTHER devices on your local network / Wi-Fi:");
            for (Map.Entry<String, String> entry : localIps.entrySet()) {
                System.out.printf("  Server Host: %-16s [%s]%n", entry.getKey(), entry.getValue());
            }
            System.out.println();
            System.out.println("Type one of the IP addresses above on the other device");
            System.out.println("when prompted for 'Enter server host'.");
        } else {
            System.out.println("(No external network interfaces detected. Only local loopback connections available.)");
        }
        System.out.println("==================================================");
        System.out.println();
    }

    /**
     * Discovers all active, non-loopback IPv4 addresses across network interfaces.
     */
    public static Map<String, String> getLocalIpAddresses() {
        Map<String, String> ipToIface = new LinkedHashMap<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        String name = iface.getDisplayName();
                        if (name == null || name.isBlank()) {
                            name = iface.getName();
                        }
                        ipToIface.put(addr.getHostAddress(), name);
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        return ipToIface;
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
        voiceRelay.stop();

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
        int udpPort = ConfigLoader.getInt("server.udp.port", 5001);
        ChatServer server = new ChatServer(tcpPort, udpPort);
        server.start();
    }
}
