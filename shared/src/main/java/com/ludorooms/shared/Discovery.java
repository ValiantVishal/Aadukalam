package com.ludorooms.shared;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * LAN discovery over UDP port 5002. "Join a Game" broadcasts a query every 2 s; every hosting
 * server answers the sender directly with one line:
 * <pre>
 *   query: AADUKALAM_DISCOVER|1
 *   reply: AADUKALAM_GAME|1|name|version|tcpPort|players|capacity|inProgress(0/1)|serverId|bestIp
 * </pre>
 * A PC with several adapters (Wi-Fi plus VirtualBox, say) can answer through more than one of
 * them; serverId tells those answers apart from another game, and bestIp is the address the
 * host itself would give out, so the list shows that one.
 * Anything else, too long or malformed, is ignored by both sides.
 */
public final class Discovery {

    private Discovery() {
    }

    public static final int PORT = 5002;
    public static final int MAX_PACKET_BYTES = 512;
    public static final int MAX_NAME_LENGTH = 40;
    private static final String FORMAT = "1";
    private static final String QUERY = "AADUKALAM_DISCOVER";
    private static final String REPLY = "AADUKALAM_GAME";

    /** What a hosting server says about itself. */
    public record GameInfo(String name, String version, int tcpPort, int players, int capacity, boolean inProgress,
                           String serverId, String bestIp) {
    }

    public static byte[] query() {
        return (QUERY + Protocol.SEPARATOR + FORMAT).getBytes(StandardCharsets.UTF_8);
    }

    public static boolean isQuery(byte[] data, int length) {
        return length > 0 && length <= MAX_PACKET_BYTES
                && (QUERY + Protocol.SEPARATOR + FORMAT).equals(new String(data, 0, length, StandardCharsets.UTF_8).trim());
    }

    public static byte[] encode(GameInfo info) {
        String name = Protocol.sanitizeText(info.name());
        if (name.length() > MAX_NAME_LENGTH) {
            name = name.substring(0, MAX_NAME_LENGTH);
        }
        String line = String.join(Protocol.SEPARATOR, REPLY, FORMAT, name, Protocol.sanitizeText(info.version()),
                String.valueOf(info.tcpPort()), String.valueOf(info.players()), String.valueOf(info.capacity()),
                info.inProgress() ? "1" : "0", Protocol.sanitizeText(info.serverId()), Protocol.sanitizeText(info.bestIp()));
        return line.getBytes(StandardCharsets.UTF_8);
    }

    public static Optional<GameInfo> decode(byte[] data, int length) {
        if (data == null || length <= 0 || length > MAX_PACKET_BYTES) {
            return Optional.empty();
        }
        String[] f = new String(data, 0, length, StandardCharsets.UTF_8).trim().split(Protocol.SEPARATOR_REGEX, -1);
        if (f.length != 10 || !REPLY.equals(f[0]) || !FORMAT.equals(f[1]) || f[2].isBlank()) {
            return Optional.empty();
        }
        try {
            int port = Integer.parseInt(f[4]);
            int players = Integer.parseInt(f[5]);
            int capacity = Integer.parseInt(f[6]);
            if (port < 1 || port > 65535 || players < 0 || capacity < 1 || capacity > Protocol.MAX_ROOM_CAPACITY) {
                return Optional.empty();
            }
            String name = f[2].length() > MAX_NAME_LENGTH ? f[2].substring(0, MAX_NAME_LENGTH) : f[2];
            return Optional.of(new GameInfo(name, f[3], port, players, capacity, "1".equals(f[7]), f[8], f[9]));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
