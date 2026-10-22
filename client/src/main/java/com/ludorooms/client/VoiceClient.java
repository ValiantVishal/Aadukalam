package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.MuLawCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Handles client UDP voice sending, receiving, and terminal speaking state notices.
 * Relies on AudioCapture for microphone recording and AudioPlayback for speaker output.
 */
public class VoiceClient {

    private static final Logger logger = LoggerFactory.getLogger(VoiceClient.class);

    private final String serverHost;
    private final boolean muLawEnabled;
    private final AtomicBoolean active = new AtomicBoolean(false);
    private final AtomicInteger seqCounter = new AtomicInteger(1);

    private int voiceToken = 0;
    private int serverUdpPort = 5001;
    private InetAddress serverAddress;
    private DatagramSocket udpSocket;

    private AudioCapture audioCapture;
    private AudioPlayback audioPlayback;
    private Thread captureThread;
    private Thread playbackThread;
    private Thread receiveThread;
    private ScheduledExecutorService speakingDetectorExecutor;

    // Token to nickname mapping received from server VOICE_USERS updates
    private final Map<Integer, String> tokenToNickname = new ConcurrentHashMap<>();
    // Muted nicknames
    private final Set<String> mutedNicknames = Collections.newSetFromMap(new ConcurrentHashMap<>());

    // Speaking indicator state tracking
    private final Map<Integer, Long> lastSpokenTimestamps = new ConcurrentHashMap<>();
    private final Set<Integer> activeSpeakers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public interface SpeakingListener {
        void onSpeakingChanged(String nickname, boolean speaking);
    }

    private volatile SpeakingListener speakingListener;
    private volatile String localNickname;

    public void setSpeakingListener(SpeakingListener listener) {
        this.speakingListener = listener;
    }

    public void setLocalNickname(String localNickname) {
        this.localNickname = localNickname;
    }

    public VoiceClient(String serverHost) {
        this.serverHost = serverHost;
        this.muLawEnabled = ConfigLoader.getBoolean("audio.mulaw.enabled", false);
    }

    /**
     * Initializes voice client with credentials received from server VOICE_READY.
     */
    public synchronized void start(int voiceToken, int serverUdpPort) {
        if (active.get() && this.voiceToken == voiceToken && this.serverUdpPort == serverUdpPort && udpSocket != null && !udpSocket.isClosed()) {
            return;
        }
        if (active.get()) {
            stop();
        }

        this.voiceToken = voiceToken;
        this.serverUdpPort = serverUdpPort;

        try {
            this.serverAddress = InetAddress.getByName(serverHost);
            this.udpSocket = new DatagramSocket();
            this.active.set(true);

            System.out.println("[VOICE-DEBUG:Client] VoiceClient.start: stored token=" + voiceToken 
                    + ", target server=" + serverHost + " (" + serverAddress + "):" + serverUdpPort 
                    + ", localPort=" + udpSocket.getLocalPort());

            // Send initial UDP "hello" packet so server learns client's UDP port: [4 bytes token][4 bytes seq 0]
            sendHelloPacket();

            // Initialize capture & playback components
            this.audioPlayback = new AudioPlayback();
            this.playbackThread = new Thread(audioPlayback, "client-voice-playback");
            this.playbackThread.setDaemon(true);
            this.playbackThread.start();

            this.audioCapture = new AudioCapture(this::sendAudioFrame);
            this.captureThread = new Thread(audioCapture, "client-voice-capture");
            this.captureThread.setDaemon(true);
            this.captureThread.start();

            // Start UDP receiver thread
            this.receiveThread = new Thread(this::receiveLoop, "client-voice-receiver");
            this.receiveThread.setDaemon(true);
            this.receiveThread.start();

            // Start speaking silence detector (checks every 250 ms for 1 second of silence)
            this.speakingDetectorExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "speaking-detector");
                t.setDaemon(true);
                return t;
            });
            this.speakingDetectorExecutor.scheduleAtFixedRate(this::checkSpeakingSilence, 250, 250, TimeUnit.MILLISECONDS);

            logger.info("VoiceClient started (token: {}, server UDP: {}:{})", voiceToken, serverHost, serverUdpPort);
        } catch (Exception e) {
            System.out.println("[Warning] Failed to initialize voice client: " + e.getMessage());
            logger.warn("VoiceClient init failure: {}", e.getMessage());
        }
    }

    private void sendHelloPacket() {
        try {
            byte[] hello = new byte[8];
            ByteBuffer.wrap(hello).putInt(voiceToken).putInt(0);
            DatagramPacket packet = new DatagramPacket(hello, hello.length, serverAddress, serverUdpPort);
            udpSocket.send(packet);
            System.out.println("[VOICE-DEBUG:Client] Sent UDP HELLO packet: token=" + voiceToken + " to " + serverAddress + ":" + serverUdpPort);
        } catch (IOException e) {
            System.err.println("[VOICE-DEBUG:Client] Failed to send UDP hello: " + e.getMessage());
            logger.debug("Failed to send UDP hello: {}", e.getMessage());
        }
    }

    private final java.util.concurrent.atomic.AtomicLong sentPacketCounter = new java.util.concurrent.atomic.AtomicLong(0);
    private final java.util.concurrent.atomic.AtomicLong recvPacketCounter = new java.util.concurrent.atomic.AtomicLong(0);

    /**
     * Sends an encoded 20 ms audio frame to the UDP VoiceRelay.
     */
    private void sendAudioFrame(byte[] pcmBytes) {
        if (!active.get() || udpSocket == null || udpSocket.isClosed()) {
            return;
        }

        try {
            byte[] payload = pcmBytes;
            if (muLawEnabled) {
                payload = MuLawCodec.encode(pcmBytes, 0, pcmBytes.length);
            }

            int seq = seqCounter.getAndIncrement();
            byte[] packetData = new byte[8 + payload.length];
            ByteBuffer buffer = ByteBuffer.wrap(packetData);
            buffer.putInt(voiceToken);
            buffer.putInt(seq);
            buffer.put(payload);

            DatagramPacket packet = new DatagramPacket(packetData, packetData.length, serverAddress, serverUdpPort);
            udpSocket.send(packet);

            long count = sentPacketCounter.incrementAndGet();
            if (count == 1 || count % 50 == 0) {
                System.out.println("[VOICE-DEBUG:Client] Transmitted audio frame #" + count + " (seq=" + seq + ", token=" + voiceToken + ", len=" + packetData.length + " bytes) to " + serverAddress + ":" + serverUdpPort);
            }
        } catch (Exception e) {
            System.err.println("[VOICE-DEBUG:Client] Error transmitting voice frame: " + e.getMessage());
            logger.debug("Error transmitting voice frame: {}", e.getMessage());
        }
    }

    /**
     * Receives forwarded audio packets from the server.
     */
    private void receiveLoop() {
        byte[] receiveBuf = new byte[1024];

        while (active.get() && udpSocket != null && !udpSocket.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(receiveBuf, receiveBuf.length);
                udpSocket.receive(packet);

                int length = packet.getLength();
                if (length < 8) {
                    continue;
                }

                ByteBuffer bb = ByteBuffer.wrap(packet.getData(), packet.getOffset(), length);
                int senderToken = bb.getInt();
                int seq = bb.getInt();

                int payloadLen = length - 8;
                byte[] payload = new byte[payloadLen];
                bb.get(payload);

                long count = recvPacketCounter.incrementAndGet();
                if (count == 1 || count % 50 == 0) {
                    System.out.println("[VOICE-DEBUG:Client] Received UDP audio packet #" + count + " (senderToken=" + senderToken + ", seq=" + seq + ", payloadLen=" + payloadLen + " bytes)");
                }

                // Handle mute check
                String senderNick = tokenToNickname.get(senderToken);
                if (senderNick != null && mutedNicknames.contains(senderNick.toLowerCase())) {
                    continue;
                }

                // Decode MuLaw if applicable
                byte[] pcmData = payload;
                if (payloadLen == 160) {
                    pcmData = MuLawCodec.decode(payload, 0, payloadLen);
                }

                // Pass to AudioPlayback
                if (audioPlayback != null) {
                    audioPlayback.enqueueFrame(senderToken, seq, pcmData);
                }

                // Track speaking status
                handleSpeakingNotice(senderToken);

            } catch (IOException e) {
                if (active.get()) {
                    System.err.println("[VOICE-DEBUG:Client] UDP voice receive error: " + e.getMessage());
                    logger.debug("UDP voice receive error: {}", e.getMessage());
                }
            }
        }
    }

    private void handleSpeakingNotice(int senderToken) {
        long now = System.currentTimeMillis();
        lastSpokenTimestamps.put(senderToken, now);

        if (activeSpeakers.add(senderToken)) {
            String name = tokenToNickname.getOrDefault(senderToken, "User#" + senderToken);
            System.out.println("\n[voice] " + name + " is speaking");
            System.out.print("> ");
            System.out.flush();
            SpeakingListener listener = this.speakingListener;
            if (listener != null) {
                listener.onSpeakingChanged(name, true);
            }
        }
    }

    private void checkSpeakingSilence() {
        long now = System.currentTimeMillis();

        for (Integer token : new ArrayList<>(activeSpeakers)) {
            Long lastTime = lastSpokenTimestamps.get(token);
            if (lastTime == null || (now - lastTime) >= 1000) {
                activeSpeakers.remove(token);
                String name = tokenToNickname.getOrDefault(token, "User#" + token);
                System.out.println("\n[voice] " + name + " stopped");
                System.out.print("> ");
                System.out.flush();
                SpeakingListener listener = this.speakingListener;
                if (listener != null) {
                    listener.onSpeakingChanged(name, false);
                }
            }
        }
    }

    /**
     * Updates the local mapping of tokens to nicknames from server VOICE_USERS message.
     */
    public void updateVoiceUsers(String voiceUsersStr) {
        tokenToNickname.clear();
        if (voiceUsersStr == null || voiceUsersStr.isBlank()) {
            return;
        }

        String[] pairs = voiceUsersStr.split(",");
        for (String pair : pairs) {
            String[] kv = pair.split(":", 2);
            if (kv.length == 2) {
                try {
                    int token = Integer.parseInt(kv[0].trim());
                    String name = kv[1].trim();
                    tokenToNickname.put(token, name);
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    public void setTransmitting(boolean enable) {
        if (audioCapture != null) {
            audioCapture.setTransmitting(enable);
        }
        SpeakingListener listener = this.speakingListener;
        if (listener != null && localNickname != null) {
            listener.onSpeakingChanged(localNickname, enable);
        }
    }

    public boolean isTransmitting() {
        return audioCapture != null && audioCapture.isTransmitting();
    }

    public boolean toggleDeafen() {
        if (audioPlayback != null) {
            boolean newState = !audioPlayback.isDeafened();
            audioPlayback.setDeafened(newState);
            return newState;
        }
        return false;
    }

    public boolean isDeafened() {
        return audioPlayback != null && audioPlayback.isDeafened();
    }

    public void muteUser(String nickname) {
        if (nickname != null) {
            mutedNicknames.add(nickname.trim().toLowerCase());
        }
    }

    public void unmuteUser(String nickname) {
        if (nickname != null) {
            mutedNicknames.remove(nickname.trim().toLowerCase());
        }
    }

    public boolean isUserMuted(String nickname) {
        return nickname != null && mutedNicknames.contains(nickname.trim().toLowerCase());
    }

    public synchronized void stop() {
        if (!active.get()) {
            return;
        }
        active.set(false);

        if (speakingDetectorExecutor != null) {
            speakingDetectorExecutor.shutdownNow();
        }
        if (audioCapture != null) {
            audioCapture.stop();
        }
        if (audioPlayback != null) {
            audioPlayback.stop();
        }
        if (udpSocket != null && !udpSocket.isClosed()) {
            udpSocket.close();
        }

        activeSpeakers.clear();
        lastSpokenTimestamps.clear();
        logger.info("VoiceClient stopped.");
    }
}
