package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Discovery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.BindException;
import java.net.SocketException;
import java.util.concurrent.TimeUnit;

/**
 * A server running inside the app for "Host a Game": the chat/game server, the voice relay and
 * the LAN discovery responder on background threads. If the usual ports are taken (another
 * server on this PC), it tries the next pairs: 5010/5011, 5020/5021... and says which ports it
 * got. Discovery has one fixed port (5002, what Join a Game asks); when that's taken the game
 * still works, friends just type the address. stop() closes every connection and frees the
 * ports; nothing keeps running after it.
 */
public final class LanHost {

    private static final Logger logger = LoggerFactory.getLogger(LanHost.class);

    public static final int PORT_STEP = 10;      // 5000/5001, then 5010/5011, ...
    public static final int DEFAULT_ATTEMPTS = 5;
    private static final long STOP_WAIT_MS = 3000;

    private final ChatServer server;
    private final Thread acceptThread;
    private final DiscoveryResponder discovery;
    private final String discoveryProblem; // null when discovery answers

    private LanHost(ChatServer server, Thread acceptThread, DiscoveryResponder discovery, String discoveryProblem) {
        this.server = server;
        this.acceptThread = acceptThread;
        this.discovery = discovery;
        this.discoveryProblem = discoveryProblem;
    }

    public static LanHost start(int tcpPort, int udpPort, int attempts) throws IOException {
        return start(tcpPort, udpPort, ConfigLoader.getInt("server.discovery.port", Discovery.PORT), attempts);
    }

    /**
     * Starts on tcpPort/udpPort, or the next free pair (up to attempts pairs), and answers
     * discovery on discoveryPort (0 = any, for tests). Throws BindException with a message for
     * people when no pair is free.
     */
    public static LanHost start(int tcpPort, int udpPort, int discoveryPort, int attempts) throws IOException {
        BindException last = null;
        for (int i = 0; i < Math.max(1, attempts); i++) {
            int tcp = tcpPort == 0 ? 0 : tcpPort + i * PORT_STEP;
            int udp = udpPort == 0 ? 0 : udpPort + i * PORT_STEP;
            ChatServer server = new ChatServer(tcp, udp);
            server.setPrintBanner(false);
            try {
                server.bind();
            } catch (BindException e) {
                logger.info("Ports {}/{} not free: {}", tcp, udp, e.getMessage());
                last = e;
                continue;
            }
            Thread accept = new Thread(server::start, "lan-host-accept");
            accept.setDaemon(true);
            accept.start();
            try {
                server.awaitListening(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            logger.info("Hosting on TCP {} / UDP {}", server.getTcpPort(), server.getVoiceRelay().getUdpPort());
            String name = ChatServer.defaultGameName();
            DiscoveryResponder discovery = new DiscoveryResponder(discoveryPort, () -> server.discoveryInfo(name));
            String problem = null;
            try {
                discovery.bind();
                Thread t = new Thread(discovery, "lan-discovery");
                t.setDaemon(true);
                t.start();
            } catch (SocketException e) {
                logger.warn("LAN discovery is off, UDP port {} is in use: {}", discoveryPort, e.getMessage());
                problem = "Friends won't see this game in their list (UDP port " + discoveryPort
                        + " is in use), but they can join by typing the address.";
            }
            return new LanHost(server, accept, discovery, problem);
        }
        throw new BindException("Ports " + tcpPort + "-" + (tcpPort + (attempts - 1) * PORT_STEP + 1)
                + " are all in use. Is another Ludo Rooms server running on this PC? ("
                + (last != null ? last.getMessage() : "") + ")");
    }

    public ChatServer server() {
        return server;
    }

    public int tcpPort() {
        return server.getTcpPort();
    }

    public int udpPort() {
        return server.getVoiceRelay().getUdpPort();
    }

    // open connections, the host's own included
    public int connectionCount() {
        return server.getConnectionCount();
    }

    public boolean isRunning() {
        return server.isRunning();
    }

    // null when friends can find the game in their list
    public String discoveryProblem() {
        return discoveryProblem;
    }

    public int discoveryPort() {
        return discovery.getPort();
    }

    // disconnects everyone, frees every port and waits (briefly) for the accept thread to end
    public void stop() {
        discovery.stop();
        server.stop();
        try {
            acceptThread.join(STOP_WAIT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
