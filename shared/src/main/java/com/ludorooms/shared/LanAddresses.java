package com.ludorooms.shared;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * This PC's IPv4 addresses that friends on the same network can reach, best first: real
 * Wi-Fi/Ethernet adapters on a home-network range. Virtual and VPN adapters (VirtualBox,
 * Hyper-V, WSL, Docker, Tailscale, ZeroTier, Radmin...) are left out, unless they are all
 * there is.
 */
public final class LanAddresses {

    private LanAddresses() {
    }

    /** One address and the adapter it belongs to. */
    public record Address(String ip, String adapter) {
    }

    private static final String[] VIRTUAL_ADAPTERS = {
            "virtualbox", "vmware", "hyper-v", "vethernet", "wsl", "docker", "host-only",
            "tailscale", "zerotier", "radmin", "hamachi", "wireguard", "openvpn", "vpn",
            "tap-", "tap ", "tun", "npcap", "loopback", "bluetooth", "teredo", "isatap", "virtual"
    };

    // every up, non-loopback IPv4 address of this PC, ranked
    public static List<Address> find() {
        List<Address> all = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                String name = iface.getDisplayName();
                if (name == null || name.isBlank()) {
                    name = iface.getName();
                }
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        all.add(new Address(addr.getHostAddress(), name));
                    }
                }
            }
        } catch (SocketException e) {
            return List.of();
        }
        return rank(all);
    }

    // real LAN adapters only (all of them if every one looks virtual), best first
    public static List<Address> rank(List<Address> all) {
        List<Address> real = new ArrayList<>();
        for (Address a : all) {
            if (!isVirtual(a)) {
                real.add(a);
            }
        }
        List<Address> ranked = new ArrayList<>(real.isEmpty() ? all : real);
        ranked.sort(Comparator.comparingInt(LanAddresses::score).reversed()); // stable: keeps OS order on ties
        return ranked;
    }

    static boolean isVirtual(Address a) {
        String name = a.adapter() == null ? "" : a.adapter().toLowerCase(Locale.ROOT);
        for (String word : VIRTUAL_ADAPTERS) {
            if (name.contains(word)) {
                return true;
            }
        }
        return isCarrierGradeNat(a.ip()); // 100.64.0.0/10: Tailscale and other VPNs
    }

    // home routers mostly use 192.168.x.x, then 10.x.x.x, then 172.16-31.x.x
    static int score(Address a) {
        int[] o = octets(a.ip());
        if (o == null) {
            return 0;
        }
        if (o[0] == 192 && o[1] == 168) {
            return 3;
        }
        if (o[0] == 10) {
            return 2;
        }
        if (o[0] == 172 && o[1] >= 16 && o[1] <= 31) {
            return 1;
        }
        return 0;
    }

    // a home, office or hotspot network address: 10/8, 172.16/12, 192.168/16, 169.254/16
    // (link-local), or this PC itself
    public static boolean isPrivate(InetAddress address) {
        return address.isSiteLocalAddress() || address.isLinkLocalAddress() || address.isLoopbackAddress();
    }

    private static boolean isCarrierGradeNat(String ip) {
        int[] o = octets(ip);
        return o != null && o[0] == 100 && o[1] >= 64 && o[1] <= 127;
    }

    private static int[] octets(String ip) {
        String[] parts = ip.split("\\.");
        if (parts.length != 4) {
            return null;
        }
        int[] o = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                o[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return o;
    }
}
