package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Discovery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Finds games on the LAN for "Join a Game": every 2 s a discovery query goes to the broadcast
 * address of every network adapter (and 255.255.255.255); answers land in a GameList.
 * Broadcasts don't cross routers or VPNs, so over Tailscale/Radmin people type the IP.
 * start() and stop() are called from the EDT; the sending and receiving run on their own threads.
 */
public final class DiscoveryBrowser {

    private static final Logger logger = LoggerFactory.getLogger(DiscoveryBrowser.class);
    public static final int QUERY_INTERVAL_MS = 2000;

    private final GameList games;
    private final int port;
    private final Set<InetAddress> extraTargets = new LinkedHashSet<>(); // tests: loopback
    private volatile DatagramSocket socket;
    private ScheduledExecutorService sender;

    public DiscoveryBrowser(GameList games) {
        this(games, ConfigLoader.getInt("server.discovery.port", Discovery.PORT));
    }

    // tests point it at a responder on another port
    public DiscoveryBrowser(GameList games, int port) {
        this.games = games;
        this.port = port;
    }

    // also ask this address directly (tests, where broadcasts may not loop back)
    public void addTarget(InetAddress address) {
        extraTargets.add(address);
    }

    public boolean isRunning() {
        DatagramSocket s = socket;
        return s != null && !s.isClosed();
    }

    public void start() throws SocketException {
        if (isRunning()) {
            return;
        }
        DatagramSocket s = new DatagramSocket();
        s.setBroadcast(true);
        socket = s;

        Thread receiver = new Thread(() -> receiveLoop(s), "lan-discovery-receive");
        receiver.setDaemon(true);
        receiver.start();

        sender = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "lan-discovery-send");
            t.setDaemon(true);
            return t;
        });
        sender.scheduleAtFixedRate(() -> sendQueries(s), 0, QUERY_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        if (sender != null) {
            sender.shutdownNow();
            sender = null;
        }
        DatagramSocket s = socket;
        socket = null;
        if (s != null) {
            s.close();
        }
    }

    private void sendQueries(DatagramSocket s) {
        byte[] query = Discovery.query();
        for (InetAddress target : targets()) {
            try {
                s.send(new DatagramPacket(query, query.length, target, port));
            } catch (IOException e) {
                // an adapter that can't broadcast (e.g. a VPN): the others still go out
                logger.debug("Discovery query to {} failed: {}", target, e.getMessage());
            }
        }
    }

    // 255.255.255.255 plus each adapter's own broadcast address: on Windows the general one
    // often leaves through one adapter only
    private Set<InetAddress> targets() {
        Set<InetAddress> targets = new LinkedHashSet<>(extraTargets);
        try {
            targets.add(InetAddress.getByName("255.255.255.255"));
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress address : iface.getInterfaceAddresses()) {
                    if (address.getBroadcast() != null) {
                        targets.add(address.getBroadcast());
                    }
                }
            }
        } catch (IOException e) {
            logger.debug("Could not list network adapters: {}", e.getMessage());
        }
        return targets;
    }

    private void receiveLoop(DatagramSocket s) {
        byte[] buffer = new byte[Discovery.MAX_PACKET_BYTES + 1];
        while (!s.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                s.receive(packet);
            } catch (IOException e) {
                if (s.isClosed()) {
                    break;
                }
                continue;
            }
            Optional<Discovery.GameInfo> info = Discovery.decode(packet.getData(), packet.getLength());
            info.ifPresent(i -> games.update(packet.getAddress().getHostAddress(), i, System.currentTimeMillis()));
        }
    }
}
