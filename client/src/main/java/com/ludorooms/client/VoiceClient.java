package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.MuLawCodec;
import com.ludorooms.shared.VoiceQos;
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
 * UDP side of voice chat: sends mic frames, plays other people's audio and tracks who's talking.
 */
public class VoiceClient {

    private static final Logger logger = LoggerFactory.getLogger(VoiceClient.class);

    private final String serverHost;
    private final boolean muLawEnabled;
    private final AtomicBoolean active = new AtomicBoolean(false);
    private final AtomicInteger seqCounter = new AtomicInteger(1);
    private final VoiceStats stats = new VoiceStats();

    private int voiceToken = 0;
    private int serverUdpPort = 5001;
    private InetAddress serverAddress;
    private DatagramSocket udpSocket;

    private AudioCapture audioCapture;
    private AudioPlayback audioPlayback;
    private Thread captureThread;
    private Thread playbackThread;
    private Thread receiveThread;
    private ScheduledExecutorService silenceChecker;

    // from VOICE_USERS
    private final Map<Integer, String> tokenToNickname = new ConcurrentHashMap<>();
    // lower-cased nicknames
    private final Set<String> mutedNicknames = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final Map<Integer, Long> lastHeard = new ConcurrentHashMap<>();
    private final Set<Integer> activeSpeakers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public interface SpeakingListener {
        void onSpeakingChanged(String nickname, boolean speaking);
    }

    public enum Status {
        OFF("Voice off", false),
        CONNECTING("Connecting voice...", false),
        READY("Voice connected", true),
        MIC_UNAVAILABLE("No microphone: you can listen but not talk", false),
        SPEAKER_UNAVAILABLE("No speaker: others hear you, you can't hear them", true),
        NO_AUDIO("No microphone or speaker found", false),
        FAILED("Voice failed to start", false);

        private final String label;
        private final boolean canTalk;

        Status(String label, boolean canTalk) {
            this.label = label;
            this.canTalk = canTalk;
        }

        public String getLabel() {
            return label;
        }

        public boolean canTalk() {
            return canTalk;
        }
    }

    public interface StatusListener {
        void onStatusChanged(Status status);
    }

    private volatile StatusListener statusListener;
    private volatile Status status = Status.OFF;

    private volatile SpeakingListener speakingListener;
    private volatile String localNickname;

    // kept here so they survive the capture/playback objects being recreated on start()
    private volatile boolean transmitting = false;
    private volatile boolean deafened = false;

    public void setSpeakingListener(SpeakingListener listener) {
        this.speakingListener = listener;
    }

    public void setStatusListener(StatusListener listener) {
        this.statusListener = listener;
    }

    public Status getStatus() {
        return status;
    }

    private void setStatus(Status newStatus) {
        this.status = newStatus;
        StatusListener listener = this.statusListener;
        if (listener != null) {
            listener.onStatusChanged(newStatus);
        }
    }

    public void setLocalNickname(String localNickname) {
        this.localNickname = localNickname;
    }

    private volatile boolean consoleOutput = false;

    public VoiceClient(String serverHost) {
        this.serverHost = serverHost;
        this.muLawEnabled = ConfigLoader.getBoolean("audio.mulaw.enabled", false);
    }

    // Called on VOICE_READY.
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
            VoiceQos.mark(udpSocket); // DSCP EF: low-latency queue where the network honors it
            this.active.set(true);

            // hello ([token][seq 0], no audio) lets the relay learn our UDP address
            sendHelloPacket();

            this.audioPlayback = new AudioPlayback(stats);
            this.audioPlayback.setDeafened(deafened);
            // audio threads run above the UI (the board animates at 60 fps) so they're never late;
            // none of them touches Swing (listeners post to the event bus) and playback never
            // waits on the network, only on the speaker line
            this.playbackThread = new Thread(audioPlayback, "client-voice-playback");
            this.playbackThread.setDaemon(true);
            this.playbackThread.setPriority(Thread.MAX_PRIORITY);
            this.playbackThread.start();

            this.audioCapture = new AudioCapture(this::sendAudioFrame, stats);
            this.audioCapture.setTransmitting(transmitting);
            this.captureThread = new Thread(audioCapture, "client-voice-capture");
            this.captureThread.setDaemon(true);
            this.captureThread.setPriority(Thread.MAX_PRIORITY);
            this.captureThread.start();

            this.receiveThread = new Thread(this::receiveLoop, "client-voice-receiver");
            this.receiveThread.setDaemon(true);
            this.receiveThread.setPriority(Thread.MAX_PRIORITY - 1);
            this.receiveThread.start();

            // someone counts as stopped after 1s without packets
            this.silenceChecker = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "speaking-detector");
                t.setDaemon(true);
                return t;
            });
            this.silenceChecker.scheduleAtFixedRate(this::checkSpeakingSilence, 250, 250, TimeUnit.MILLISECONDS);

            logger.info("VoiceClient started (token: {}, server UDP: {}:{}, local port {})", voiceToken, serverHost, serverUdpPort, udpSocket.getLocalPort());

            boolean mic = audioCapture.isAudioAvailable();
            boolean speaker = audioPlayback.isAudioAvailable();
            if (mic && speaker) {
                setStatus(Status.READY);
            } else if (!mic && !speaker) {
                setStatus(Status.NO_AUDIO);
            } else if (!mic) {
                setStatus(Status.MIC_UNAVAILABLE);
            } else {
                setStatus(Status.SPEAKER_UNAVAILABLE);
            }
        } catch (Exception e) {
            logger.warn("VoiceClient init failure: {}", e.getMessage());
            setStatus(Status.FAILED);
        }
    }

    private void sendHelloPacket() {
        try {
            byte[] hello = new byte[8];
            ByteBuffer.wrap(hello).putInt(voiceToken).putInt(0);
            DatagramPacket packet = new DatagramPacket(hello, hello.length, serverAddress, serverUdpPort);
            udpSocket.send(packet);
        } catch (IOException e) {
            logger.debug("Failed to send UDP hello: {}", e.getMessage());
        }
    }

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
            stats.packetSent();
        } catch (Exception e) {
            logger.debug("Error transmitting voice frame: {}", e.getMessage());
        }
    }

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

                String senderNick = tokenToNickname.get(senderToken);
                if (senderNick != null && mutedNicknames.contains(senderNick.toLowerCase())) {
                    continue;
                }

                // half a frame means the sender used µ-law (one byte per sample), a full frame is PCM
                byte[] pcmData = payload;
                if (payloadLen == AudioCapture.FRAME_SIZE_BYTES / 2) {
                    pcmData = MuLawCodec.decode(payload, 0, payloadLen);
                }

                if (audioPlayback != null) {
                    audioPlayback.enqueueFrame(senderToken, seq, pcmData);
                }

                handleSpeakingNotice(senderToken);

            } catch (IOException e) {
                if (active.get()) {
                    logger.debug("UDP voice receive error: {}", e.getMessage());
                }
            }
        }
    }

    // the F3 overlay reads this
    public VoiceStats getStats() {
        return stats;
    }

    public void setConsoleOutput(boolean consoleOutput) {
        this.consoleOutput = consoleOutput;
    }

    // speaking notices for the terminal client; the GUI shows a speaking dot instead
    private void console(String text) {
        if (consoleOutput) {
            System.out.println("\n" + text);
            System.out.print("> ");
            System.out.flush();
        }
    }

    private void handleSpeakingNotice(int senderToken) {
        long now = System.currentTimeMillis();
        lastHeard.put(senderToken, now);

        if (activeSpeakers.add(senderToken)) {
            String name = tokenToNickname.getOrDefault(senderToken, "User#" + senderToken);
            console("[voice] " + name + " is speaking");
            SpeakingListener listener = this.speakingListener;
            if (listener != null) {
                listener.onSpeakingChanged(name, true);
            }
        }
    }

    private void checkSpeakingSilence() {
        long now = System.currentTimeMillis();

        for (Integer token : new ArrayList<>(activeSpeakers)) {
            Long lastTime = lastHeard.get(token);
            if (lastTime == null || (now - lastTime) >= 1000) {
                activeSpeakers.remove(token);
                String name = tokenToNickname.getOrDefault(token, "User#" + token);
                console("[voice] " + name + " stopped");
                SpeakingListener listener = this.speakingListener;
                if (listener != null) {
                    listener.onSpeakingChanged(name, false);
                }
            }
        }
    }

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
        this.transmitting = enable;
        if (audioCapture != null) {
            audioCapture.setTransmitting(enable);
        }
        SpeakingListener listener = this.speakingListener;
        if (listener != null && localNickname != null) {
            listener.onSpeakingChanged(localNickname, enable);
        }
    }

    public boolean isTransmitting() {
        return transmitting;
    }

    public void setDeafened(boolean deafen) {
        this.deafened = deafen;
        if (audioPlayback != null) {
            audioPlayback.setDeafened(deafen);
        }
    }

    public boolean toggleDeafen() {
        setDeafened(!deafened);
        return deafened;
    }

    public boolean isDeafened() {
        return deafened;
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

        if (silenceChecker != null) {
            silenceChecker.shutdownNow();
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
        lastHeard.clear();
        setStatus(Status.OFF);
        logger.info("VoiceClient stopped.");
    }
}
