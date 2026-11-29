package com.ludorooms.shared;

import com.ludorooms.shared.LanAddresses.Address;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LanAddressesTest {

    @Test
    @DisplayName("Virtual and VPN adapters are left out; the Wi-Fi address stays")
    void skipsVirtualAndVpnAdapters() {
        List<Address> all = List.of(
                new Address("192.168.56.1", "VirtualBox Host-Only Ethernet Adapter"),
                new Address("100.89.49.52", "Tailscale Tunnel"),
                new Address("172.22.80.1", "vEthernet (WSL)"),
                new Address("10.58.14.23", "Realtek RTL8852BE WiFi 6 802.11ax PCIe Adapter"));
        assertEquals(List.of(all.get(3)), LanAddresses.rank(all));
    }

    @Test
    @DisplayName("Best first: 192.168.x before 10.x before 172.16-31.x")
    void homeRangesFirst() {
        Address ten = new Address("10.0.0.5", "Ethernet");
        Address home = new Address("192.168.1.20", "Wi-Fi");
        Address office = new Address("172.20.1.9", "Ethernet 2");
        assertEquals(List.of(home, ten, office), LanAddresses.rank(List.of(office, ten, home)));
    }

    @Test
    @DisplayName("Only virtual adapters: show them rather than nothing")
    void allVirtualFallsBack() {
        Address vpn = new Address("100.70.1.2", "Tailscale Tunnel");
        assertEquals(List.of(vpn), LanAddresses.rank(List.of(vpn)));
    }

    @Test
    @DisplayName("Private sources: home ranges, link-local and loopback, not the internet or CGNAT")
    void privateAddresses() throws Exception {
        assertTrue(LanAddresses.isPrivate(InetAddress.getByName("192.168.1.4")));
        assertTrue(LanAddresses.isPrivate(InetAddress.getByName("10.1.2.3")));
        assertTrue(LanAddresses.isPrivate(InetAddress.getByName("172.16.0.1")));
        assertTrue(LanAddresses.isPrivate(InetAddress.getByName("169.254.10.10")));
        assertTrue(LanAddresses.isPrivate(InetAddress.getByName("127.0.0.1")));
        assertFalse(LanAddresses.isPrivate(InetAddress.getByName("8.8.8.8")));
        assertFalse(LanAddresses.isPrivate(InetAddress.getByName("100.89.49.52")));
    }
}
