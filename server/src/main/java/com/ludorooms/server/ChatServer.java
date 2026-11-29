package com.ludorooms.server;

import com.ludorooms.server.game.Dice;
import com.ludorooms.server.game.GameTimers;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Discovery;
import com.ludorooms.shared.LanAddresses;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Server entry point. Accepts TCP clients (one virtual thread each), runs the
 * UDP voice relay, and drops clients that stop pinging.
 */
public class ChatServer {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private static final Logger logger = LoggerFactory.getLogger(ChatServer.class);

    private final int tcpPort;
    private final RoomManager roomManager;
    private final Map<String, ClientHandler> nicknameMap;
    private final VoiceRelay voiceRelay;
    private final ScheduledExecutorService cleanupExecutor;
    // one turn-timer thread for every game on this server
    private final ScheduledExecutorService gameTimers = GameTimers.create("game-timers");
    private final ServerLimits limits;
    private final JoinAttemptLimiter joinLimiter;
    // every open connection, with or without a nickname
    private final Set<ClientHandler> connections = ConcurrentHashMap.newKeySet();
    private volatile boolean running = true;
    private volatile ServerSocket serverSocket;
    private volatile boolean printBanner = true;
    // LAN discovery: tells this server's answers (one per network adapter) apart from other games
    private final String serverId = Long.toHexString(new java.security.SecureRandom().nextLong());
    private static final long BEST_IP_REFRESH_MS = 10_000;
    private volatile String cachedBestIp = "";
    private volatile long bestIpCheckedAt = Long.MIN_VALUE / 2;

    // how often the sweeper looks for silent clients and sockets that never sent NICK
    public static final int DEFAULT_TCP_PORT = 5000;
    public static final int DEFAULT_UDP_PORT = 5001;

    private static final int SWEEP_INTERVAL_SECONDS = 1;
    // a refused client gets this long, and this many bytes, to finish sending before we close
    private static final int REFUSE_DRAIN_TIMEOUT_MS = 1000;
    private static final int REFUSE_DRAIN_MAX_BYTES = 4096;
    private static final int RELAY_BIND_TIMEOUT_SECONDS = 2;

    private final CountDownLatch listening = new CountDownLatch(1);

    public ChatServer(int tcpPort, int udpPort) {
        this(tcpPort, udpPort, ServerLimits.fromConfig());
    }

    public ChatServer(int tcpPort, int udpPort, ServerLimits limits) {
        this.tcpPort = tcpPort;
        this.limits = limits;
        this.joinLimiter = new JoinAttemptLimiter(limits.maxJoinFailures(), limits.joinFailureWindowSeconds());
        this.roomManager = new RoomManager(gameTimers);
        this.nicknameMap = new ConcurrentHashMap<>();
        this.voiceRelay = new VoiceRelay(udpPort);
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "server-cleanup-task");
            t.setDaemon(true);
            return t;
        });
    }

    public RoomManager getRoomManager() {
        return roomManager;
    }

    // keyed by lowercase nickname (ClientHandler.nicknameKey); values keep the chosen case
    public Map<String, ClientHandler> getNicknameMap() {
        return nicknameMap;
    }

    ServerLimits getLimits() {
        return limits;
    }

    JoinAttemptLimiter getJoinLimiter() {
        return joinLimiter;
    }

    public VoiceRelay getVoiceRelay() {
        return voiceRelay;
    }

    // Binds the TCP port and starts the voice relay, without accepting yet. Throws when either
    // port is taken, so a hosting app can say so or try other ports; the server is stopped then.
    public void bind() throws IOException {
        lock.lock();
        try {
            if (serverSocket != null) {
                return;
            }
            if (!running) {
                throw new IOException("The server was stopped.");
            }
            try {
                serverSocket = new ServerSocket(tcpPort);
            } catch (IOException e) {
                stop();
                throw new BindException("TCP port " + tcpPort + " is in use (" + e.getMessage() + ")");
            }
            logger.info("Ludo Rooms Server listening on TCP port {}", getTcpPort());

            // voice is forwarded on its own thread and socket, apart from TCP and the game: it takes
            // no room or game lock and never waits on a client's outbound queue. High priority so
            // a busy host (it plays too) doesn't hold up everyone's voice.
            Thread voiceThread = new Thread(voiceRelay, "voice-relay-thread");
            voiceThread.setDaemon(true);
            voiceThread.setPriority(Thread.MAX_PRIORITY - 1);
            voiceThread.start();
            // know whether voice works before the first client can ask for it
            try {
                if (!voiceRelay.awaitBound(RELAY_BIND_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    logger.warn("Voice relay is still starting after {} s", RELAY_BIND_TIMEOUT_SECONDS);
                } else if (!voiceRelay.isAvailable()) {
                    stop();
                    throw new BindException("UDP port " + voiceRelay.getUdpPort() + " (voice) is in use");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stop();
                throw new IOException("Interrupted while starting the voice relay", e);
            }
        } finally {
            lock.unlock();
        }
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        try {
            bind();
            listening.countDown();

            if (printBanner) {
                printBanner();
            }

            cleanupExecutor.scheduleAtFixedRate(this::dropSilentClients,
                    SWEEP_INTERVAL_SECONDS, SWEEP_INTERVAL_SECONDS, TimeUnit.SECONDS);

            while (running) {
                try {
                    Socket socket = serverSocket.accept();
                    String refusal = refusalFor(socket.getInetAddress());
                    if (refusal != null) {
                        refuse(socket, refusal);
                        continue;
                    }
                    ClientHandler handler = new ClientHandler(socket, this, roomManager, nicknameMap);
                    connections.add(handler);

                    Thread.ofVirtual()
                          .name("client-vt-", 1)
                          .start(handler);

                } catch (IOException e) {
                    if (!running) {
                        break; // closed by stop()
                    }
                    logger.warn("Error accepting a client connection", e);
                }
            }
        } catch (IOException e) {
            if (running || serverSocket == null) {
                logger.error("Could not start the server: {}", e.getMessage());
            }
        } finally {
            stop();
        }
    }

    // the console banner; off when the server runs inside the app or its window
    public void setPrintBanner(boolean printBanner) {
        this.printBanner = printBanner;
    }

    // The startup banner: the only System.out output of the server (everything else is logged).
    private void printBanner() {
        System.out.println();
        System.out.println("==================================================");
        System.out.println("        Ludo Rooms Server Started!");
        System.out.println("==================================================");
        System.out.println("  TCP Port (Chat & Rooms) : " + getTcpPort());
        System.out.println("  UDP Port (Live Voice)   : " + voiceRelay.getUdpPort());
        System.out.println();
        System.out.println("Connect from THIS computer:");
        System.out.println("  Server Host: 127.0.0.1 (or localhost)");
        System.out.println();

        List<LanAddresses.Address> localIps = LanAddresses.find();
        if (!localIps.isEmpty()) {
            System.out.println("Connect from OTHER devices on your local network / Wi-Fi:");
            for (LanAddresses.Address address : localIps) {
                System.out.printf("  Server Host: %-16s [%s]%n", address.ip(), address.adapter());
            }
            System.out.println();
            System.out.println("Type one of the IP addresses above on the other device");
            System.out.println("when prompted for 'Enter server host'.");
        } else {
            System.out.println("(No external network interfaces detected. Only local loopback connections available.)");
        }
        System.out.println("==================================================");
        System.out.println();

        // a fixed die is a test setting; make it impossible to miss
        int fixed = Dice.configuredFixedValue();
        if (fixed > 0) {
            String text = "DEBUG: dice fixed to " + fixed + ", not for real games (game.dice.fixed.value)";
            logger.warn(text);
            System.out.println("WARNING: " + text);
            System.out.println();
        }
    }

    // only called from the accept thread, so the counts can't race with another accept
    private String refusalFor(InetAddress address) {
        long fromSameHost = connections.stream()
                .filter(c -> address.equals(c.getRemoteAddress()))
                .count();
        return refusalReason(limits, connections.size(), fromSameHost, address);
    }

    // null when the connection may stay; loopback is exempt from the per-IP cap
    static String refusalReason(ServerLimits limits, int open, long fromSameHost, InetAddress address) {
        if (open >= limits.maxConnections()) {
            return "Server is full, try again later.";
        }
        if (!address.isLoopbackAddress() && fromSameHost >= limits.maxConnectionsPerIp()) {
            return "Too many connections from your address.";
        }
        return null;
    }

    // Off the accept thread. Reads what the client already sent (e.g. its NICK) before closing:
    // closing with unread input makes the OS reset the connection, and the ERR would be lost.
    private void refuse(Socket socket, String reason) {
        logger.warn("Refused connection from {}: {}", socket.getRemoteSocketAddress(), reason);
        Thread.ofVirtual().name("refuse-", 1).start(() -> {
            try (socket) {
                socket.setSoTimeout(REFUSE_DRAIN_TIMEOUT_MS);
                socket.getOutputStream().write((Protocol.CMD_ERR + Protocol.SEPARATOR + reason + "\n")
                        .getBytes(StandardCharsets.UTF_8));
                socket.shutdownOutput();
                InputStream in = socket.getInputStream();
                byte[] sink = new byte[Protocol.MAX_LINE_BYTES];
                int drained = 0;
                int n;
                while (drained < REFUSE_DRAIN_MAX_BYTES && (n = in.read(sink)) != -1) {
                    drained += n;
                }
            } catch (IOException e) {
                logger.debug("Refused socket {}: {}", socket.getRemoteSocketAddress(), e.getMessage());
            }
        });
    }

    // the bound port: differs from the configured one when that was 0 (tests)
    public int getTcpPort() {
        ServerSocket s = serverSocket;
        return s != null ? s.getLocalPort() : tcpPort;
    }

    // true once the TCP socket is bound and accepting (start() runs on its own thread)
    public boolean awaitListening(long timeout, TimeUnit unit) throws InterruptedException {
        return listening.await(timeout, unit);
    }

    // what LAN discovery says about this server: the first room's host and players, or
    // fallbackName while nobody has opened a room yet
    public Discovery.GameInfo discoveryInfo(String fallbackName) {
        List<RoomSummary> rooms = roomManager.summaries();
        String bestIp = bestLanIp();
        if (rooms.isEmpty()) {
            return new Discovery.GameInfo(fallbackName, AppVersion.current(), getTcpPort(), 0,
                    Protocol.MAX_PLAYERS, false, serverId, bestIp);
        }
        RoomSummary room = rooms.get(0);
        return new Discovery.GameInfo(room.host() + "'s game", AppVersion.current(), getTcpPort(),
                room.members(), room.capacity(), room.playing(), serverId, bestIp);
    }

    // listing adapters is slow on Windows, so it's looked up at most every few seconds
    private String bestLanIp() {
        long now = System.currentTimeMillis();
        if (now - bestIpCheckedAt > BEST_IP_REFRESH_MS) {
            List<LanAddresses.Address> addresses = LanAddresses.find();
            cachedBestIp = addresses.isEmpty() ? "" : addresses.get(0).ip();
            bestIpCheckedAt = now;
        }
        return cachedBestIp;
    }

    // "Aadukalam on DESKTOP-1234": the name until someone opens a room
    public static String defaultGameName() {
        String pc = System.getenv("COMPUTERNAME");
        if (pc == null || pc.isBlank()) {
            pc = System.getenv("HOSTNAME");
        }
        return "Aadukalam on " + (pc == null || pc.isBlank() ? "this PC" : pc);
    }

    public int getConnectionCount() {
        return connections.size();
    }

    // a handler's thread is done; frees its slot
    void connectionClosed(ClientHandler handler) {
        connections.remove(handler);
    }

    // Clients ping every 10s, so 30s of silence means they're gone. A socket that hasn't
    // sent NICK within the NICK timeout is dropped too, or it could hold a slot forever.
    // Runs on a ScheduledExecutorService: an exception escaping it would cancel every later
    // sweep without a word, so each client is handled on its own and errors are logged.
    private void dropSilentClients() {
        long now = System.currentTimeMillis();
        sweep(connections, now);
        try {
            joinLimiter.prune(now);
        } catch (RuntimeException e) {
            logger.error("Pruning wrong-room-code counts failed", e);
        }
    }

    void sweep(Iterable<ClientHandler> clients, long now) {
        long silentMillis = Protocol.CONNECTION_TIMEOUT_SECONDS * 1000L;
        long nickMillis = limits.nickTimeoutSeconds() * 1000L;

        for (ClientHandler handler : clients) {
            try {
                if (handler.getNickname() == null) {
                    if (now - handler.getConnectedAt() > nickMillis) {
                        logger.info("Dropping {}: no NICK within {} s", handler.getRemoteAddress(), limits.nickTimeoutSeconds());
                        handler.disconnect();
                    }
                } else if (now - handler.getLastActiveTime() > silentMillis) {
                    logger.info("Disconnecting client {}: silent for more than {} s",
                            handler.getNickname(), Protocol.CONNECTION_TIMEOUT_SECONDS);
                    handler.disconnect();
                }
            } catch (RuntimeException e) {
                logger.error("Sweep failed for a client, continuing with the rest", e);
            }
        }
    }

    public void stop() {
        lock.lock();
        try {
            if (!running) {
                return;
            }
            running = false;
            logger.info("Stopping Ludo Rooms Server...");

            cleanupExecutor.shutdownNow();
            roomManager.stopAllGames();
            gameTimers.shutdownNow();
            voiceRelay.stop();

            try {
                if (serverSocket != null && !serverSocket.isClosed()) {
                    serverSocket.close();
                }
            } catch (IOException e) {
                logger.debug("Error closing server socket: {}", e.getMessage());
            }

            // every connection, also those that never sent NICK
            for (ClientHandler handler : connections) {
                try {
                    handler.disconnect();
                } catch (RuntimeException e) {
                    logger.error("Error closing a connection during shutdown", e);
                }
            }
            nicknameMap.clear();
            logger.info("Server stopped.");
        } finally {
            lock.unlock();
        }
    }

    // the window unless --nogui, or there's no screen to show it on
    static boolean wantsWindow(String[] args, boolean headless) {
        if (headless) {
            return false;
        }
        for (String arg : args) {
            if (arg.equalsIgnoreCase("--nogui") || arg.equalsIgnoreCase("--console")) {
                return false;
            }
        }
        return true;
    }

    // Dedicated server: a small window (ServerWindow) with a display, otherwise or with --nogui
    // the console as before. Either way LAN games can find it.
    public static void main(String[] args) {
        int tcpPort = ConfigLoader.getInt("server.tcp.port", DEFAULT_TCP_PORT);
        int udpPort = ConfigLoader.getInt("server.udp.port", DEFAULT_UDP_PORT);
        if (wantsWindow(args, GraphicsEnvironment.isHeadless())) {
            ServerWindow.open(tcpPort, udpPort);
            return;
        }
        ChatServer server = new ChatServer(tcpPort, udpPort);
        DiscoveryResponder discovery = new DiscoveryResponder(
                ConfigLoader.getInt("server.discovery.port", Discovery.PORT), () -> server.discoveryInfo(defaultGameName()));
        try {
            discovery.bind();
            Thread t = new Thread(discovery, "lan-discovery");
            t.setDaemon(true);
            t.start();
        } catch (SocketException e) {
            logger.warn("LAN discovery is off (UDP port in use): {}", e.getMessage());
        }
        // here, not in start(): a server started many times (tests) would pile up hooks
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            discovery.stop();
            server.stop();
        }, "server-shutdown-hook"));
        server.start();
    }
}
