package com.ludorooms.shared;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.StandardSocketOptions;

/**
 * Marks voice UDP packets DSCP 46 (EF, "expedited forwarding") so Wi-Fi access points and
 * routers that honor it (WMM voice queue) send them ahead of other traffic. Used on the client
 * socket and on the host's relay socket.
 * <p>
 * Windows ignores a DSCP value set by an app unless a QoS policy allows it (Group Policy:
 * Policy-based QoS, or the registry key DisableUserTOSSetting = 0); Linux and macOS apply it.
 * It never fails: without the mark the packets just go out as normal traffic.
 */
public final class VoiceQos {

    public static final int DSCP_EF = 46;
    public static final int TRAFFIC_CLASS = DSCP_EF << 2; // 0xB8: DSCP sits in the top 6 bits of the TOS byte

    private VoiceQos() {
    }

    // true if the OS kept the mark (read back); false when it ignores it, e.g. Windows without a policy
    public static boolean mark(DatagramSocket socket) {
        try {
            socket.setOption(StandardSocketOptions.IP_TOS, TRAFFIC_CLASS);
            return socket.getOption(StandardSocketOptions.IP_TOS) == TRAFFIC_CLASS;
        } catch (IOException | UnsupportedOperationException | IllegalArgumentException e) {
            return false;
        }
    }
}
