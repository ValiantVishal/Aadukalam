package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.GameLocation;
import com.ludorooms.client.ServerConnection;
import com.ludorooms.client.SoundEffects;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.server.ChatServer;
import com.ludorooms.server.LanHost;
import com.ludorooms.shared.AppIcon;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomSummary;
import com.ludorooms.shared.game.PlayerColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Main window. Screens are cards in a CardLayout. Holds the connection, the voice
 * client and the current room state.
 * <p>
 * "Host a Game" starts a server inside the app (LanHost), connects to it like any player and
 * creates the room, so the host is the room host. "Join a Game" connects to a host, asks which
 * rooms it has (ROOMS) and joins one; on an empty dedicated server it creates the room.
 */
public class MainFrame extends JFrame implements UiEventListener {

    private static final Logger logger = LoggerFactory.getLogger(MainFrame.class);

    public static final String CARD_LOCATION = "LOCATION";
    public static final String CARD_HOME = "HOME";
    public static final String CARD_JOIN = "JOIN";
    public static final String CARD_WAITING = "WAITING";
    public static final String CARD_GAME = "GAME";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardsPanel = new JPanel(cardLayout);

    private LocationSelectPanel locationSelectPanel;
    private HomePanel homePanel;
    private JoinGamePanel joinGamePanel;
    private WaitingRoomPanel waitingRoomPanel;
    private GamePanel gamePanel;

    private ServerConnection connection;
    private VoiceClient voiceClient;
    private String currentNickname;
    private String currentRoomCode;
    private String currentHost;
    private int currentCapacity = 4;
    private final List<String> currentMembers = Collections.synchronizedList(new ArrayList<>());
    private String currentCard = CARD_HOME;

    // one copy of the voice toggles, shared by the waiting room and game screens
    private boolean micOn = false;
    private boolean deafened = false;
    private volatile VoiceClient.Status voiceStatus = VoiceClient.Status.OFF;
    private PushToTalk pushToTalk;

    // Ludo has 4 colors; the room the host opens fits exactly the players
    private static final int HOSTED_ROOM_CAPACITY = 4;
    // gives up if the server accepts the socket but never gets us into a room
    private static final int REPLY_TIMEOUT_MS = 10000;

    // while hosting: the server running inside this app
    private volatile LanHost lanHost;
    private String connectedAddress = ""; // host:port we're playing on, for the waiting room

    // between the Host/Join click and ROOM_JOINED
    private enum Pending { NONE, HOST, JOIN }
    private Pending pending = Pending.NONE;
    private Consumer<String> pendingFailure = m -> { };
    private String pendingJoinHost;
    private int pendingJoinPort;
    private Timer replyTimer;

    private static final String TITLE = "Aadukalam";

    public MainFrame() {
        super(TITLE);
        initUI();
    }

    private void initUI() {
        // cross-platform look and feel: unlike the Windows one it honors our colors everywhere
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        UiTheme.installDefaults();
        getContentPane().setBackground(UiTheme.BG_MAIN);
        setIconImages(AppIcon.images());

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (isHosting()) {
                    if (!confirmStopHosting()) {
                        return;
                    }
                } else if (CARD_GAME.equals(currentCard) && gamePanel.isMatchActive()) {
                    if (!ConfirmDialog.ask(MainFrame.this, "Close Ludo Rooms?",
                            "A match is in progress. Closing leaves the match.", "Close", true)) {
                        return;
                    }
                }
                shutdown();
            }
        });

        // hold Space to talk; let go if the window loses focus mid-press
        pushToTalk = new PushToTalk(this);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(pushToTalk);
        addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent e) {
                pushToTalk.cancel();
            }

            @Override
            public void windowGainedFocus(WindowEvent e) {
                setTitle(TITLE);
            }
        });

        setMinimumSize(new Dimension(920, 680));
        setPreferredSize(new Dimension(1020, 740));
        setLocationRelativeTo(null);

        locationSelectPanel = new LocationSelectPanel(this);
        homePanel = new HomePanel(this);
        joinGamePanel = new JoinGamePanel(this);
        waitingRoomPanel = new WaitingRoomPanel(this);
        gamePanel = new GamePanel(this);

        cardsPanel.add(locationSelectPanel, CARD_LOCATION);
        cardsPanel.add(homePanel, CARD_HOME);
        cardsPanel.add(joinGamePanel, CARD_JOIN);
        cardsPanel.add(waitingRoomPanel, CARD_WAITING);
        cardsPanel.add(gamePanel, CARD_GAME);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(cardsPanel, BorderLayout.CENTER);

        // anything not built with the ThemedButtonUI factories gets the secondary style
        ThemedButtonUI.installAll(cardsPanel);

        replyTimer = new Timer(REPLY_TIMEOUT_MS, e -> {
            if (pending != Pending.NONE) {
                failPending("The host didn't answer. Check the address and that the game is still open.");
            }
        });
        replyTimer.setRepeats(false);

        // F3: voice numbers (delay, loss, jitter, buffers) over every screen
        VoiceStatsOverlay statsOverlay = new VoiceStatsOverlay(this::getVoiceClient);
        setGlassPane(statsOverlay);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F3, 0), "voiceStats");
        getRootPane().getActionMap().put("voiceStats", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                statsOverlay.toggle();
            }
        });

        showCard(CARD_LOCATION);
    }

    public void onLocationSelected(GameLocation location) {
        if (gamePanel != null) {
            gamePanel.setGameLocation(location);
        }
    }

    public void showCard(String cardName) {
        this.currentCard = cardName;
        cardLayout.show(cardsPanel, cardName);

        if (!CARD_JOIN.equals(cardName)) {
            joinGamePanel.onLeft();
        }
        if (CARD_LOCATION.equals(cardName)) {
            locationSelectPanel.onEntered();
        } else if (CARD_HOME.equals(cardName)) {
            homePanel.onEntered();
        } else if (CARD_JOIN.equals(cardName)) {
            joinGamePanel.onEntered();
        } else if (CARD_WAITING.equals(cardName)) {
            waitingRoomPanel.onEntered(currentHost, currentCapacity, new ArrayList<>(currentMembers));
        } else if (CARD_GAME.equals(cardName)) {
            gamePanel.setGameLocation(ClientPrefs.getSelectedLocation());
        }
    }

    // after a match: show the waiting room again without resetting it
    public void returnToRoom() {
        if (currentRoomCode == null) {
            showCard(CARD_HOME);
            return;
        }
        this.currentCard = CARD_WAITING;
        cardLayout.show(cardsPanel, CARD_WAITING);
        gamePanel.onReturnedToRoom();
        waitingRoomPanel.onReturned();
    }

    // it's our turn and the window is in the background: flash the taskbar and change the title
    public void requestAttention(String message) {
        if (isFocused()) {
            return;
        }
        setTitle(message + " - " + TITLE);
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) {
            Taskbar.getTaskbar().requestWindowUserAttention(this);
        }
    }

    public String getCurrentCard() {
        return currentCard;
    }

    // Host a Game: start the server here, then join it like everyone else (on a worker thread:
    // binding can take a moment). onFailure gets a message for people, on the EDT.
    public void hostGame(String nickname, Consumer<String> onFailure) {
        ClientPrefs.saveLastNickname(nickname);
        Thread.ofVirtual().name("lan-host-start").start(() -> {
            LanHost host;
            try {
                host = LanHost.start(ConfigLoader.getInt("server.tcp.port", ChatServer.DEFAULT_TCP_PORT),
                        ConfigLoader.getInt("server.udp.port", ChatServer.DEFAULT_UDP_PORT), LanHost.DEFAULT_ATTEMPTS);
            } catch (IOException e) {
                logger.warn("Could not start hosting: {}", e.getMessage());
                SwingUtilities.invokeLater(() -> onFailure.accept("Couldn't start the game server: " + e.getMessage()));
                return;
            }
            SwingUtilities.invokeLater(() -> {
                lanHost = host;
                beginPending(Pending.HOST, onFailure);
                connectedAddress = "127.0.0.1:" + host.tcpPort();
                connect("127.0.0.1", host.tcpPort(), nickname);
            });
        });
    }

    // Join a Game: connect, then ROOMS tells us which room to join (see onOk / onRooms)
    public void joinGame(String host, int port, String nickname, Consumer<String> onFailure) {
        ClientPrefs.saveLastNickname(nickname);
        beginPending(Pending.JOIN, onFailure);
        pendingJoinHost = host;
        pendingJoinPort = port;
        connectedAddress = host + ":" + port;
        connect(host, port, nickname);
    }

    private void beginPending(Pending what, Consumer<String> onFailure) {
        pending = what;
        pendingFailure = onFailure != null ? onFailure : m -> { };
        replyTimer.restart();
    }

    // hosting or joining didn't work: drop the connection (and our server) and say why
    private void failPending(String message) {
        if (pending == Pending.NONE) {
            return;
        }
        pending = Pending.NONE;
        replyTimer.stop();
        closeConnection();
        stopHosting();
        pendingFailure.accept(message);
    }

    public boolean isHosting() {
        return lanHost != null;
    }

    public LanHost getLanHost() {
        return lanHost;
    }

    public String getConnectedAddress() {
        return connectedAddress;
    }

    private void stopHosting() {
        LanHost host = lanHost;
        lanHost = null;
        if (host != null) {
            host.stop();
        }
    }

    // the host's Leave / close: everyone else loses the game, so ask first
    private boolean confirmStopHosting() {
        return ConfirmDialog.ask(this, "Stop hosting?",
                "Players will be disconnected and the game ends for everyone.", "Stop Hosting", true);
    }

    // Leave Room (waiting room, game, game-over dialog). The host stops the whole game, after
    // a confirm; false when they cancelled.
    public boolean leaveRoom() {
        if (isHosting()) {
            if (!confirmStopHosting()) {
                return false;
            }
        } else {
            send(Protocol.CMD_LEAVE);
        }
        disconnect();
        return true;
    }

    public void connect(String host, int port, String nickname) {
        // don't block the EDT while connecting
        Thread.ofVirtual().name("gui-connect-worker").start(() -> {
            try {
                if (connection != null) {
                    // old connection closing must not look like the new one dropping
                    connection.getEventBus().clearListeners();
                    connection.close();
                }
                if (voiceClient != null) {
                    voiceClient.stop();
                }

                voiceClient = new VoiceClient(host);
                voiceClient.setLocalNickname(nickname);
                voiceClient.setDeafened(deafened);
                voiceClient.setStatusListener(this::postVoiceStatus);
                micOn = false;
                voiceClient.setSpeakingListener((speakerNick, speaking) -> {
                    if (connection != null) {
                        connection.getEventBus().post(l -> l.onSpeakingChanged(speakerNick, speaking));
                    }
                });

                connection = new ServerConnection(host, port);
                connection.getEventBus().addListener(this);
                connection.getEventBus().addListener(waitingRoomPanel);
                connection.getEventBus().addListener(gamePanel);

                connection.connect();
                this.currentNickname = nickname;

                connection.send(Protocol.CMD_NICK + Protocol.SEPARATOR + nickname + Protocol.SEPARATOR + AppVersion.current());

            } catch (Exception e) {
                logger.error("Failed to connect to {}:{}: {}", host, port, e.getMessage());
                SwingUtilities.invokeLater(() -> failPending("Couldn't connect to " + host + ":" + port + " (" + e.getMessage() + ")."));
            }
        });
    }

    public void send(String message) {
        if (connection != null && connection.isConnected()) {
            connection.send(message);
        }
    }

    // back to the home screen: closes the connection, and stops our server if we host
    public void disconnect() {
        pending = Pending.NONE;
        replyTimer.stop();
        closeConnection();
        stopHosting();
        currentRoomCode = null;
        currentHost = null;
        currentMembers.clear();
        showCard(CARD_HOME);
    }

    private void closeConnection() {
        if (voiceClient != null) {
            voiceClient.stop();
        }
        if (connection != null) {
            // we're leaving on purpose, so nobody should react to the close as a lost connection
            connection.getEventBus().clearListeners();
            connection.send(Protocol.CMD_QUIT);
            connection.close();
            connection = null;
        }
    }

    public void shutdown() {
        closeConnection();
        stopHosting();
        dispose();
        System.exit(0);
    }


    public VoiceClient getVoiceClient() {
        return voiceClient;
    }

    public boolean isMicOn() {
        return micOn;
    }

    public boolean isDeafened() {
        return deafened;
    }

    public void setMicOn(boolean on) {
        this.micOn = on;
        if (voiceClient != null) {
            voiceClient.setTransmitting(on);
        }
        postVoiceState();
    }

    public void setDeafened(boolean deafen) {
        this.deafened = deafen;
        if (voiceClient != null) {
            voiceClient.setDeafened(deafen);
        }
        postVoiceState();
    }

    public boolean isSoundOn() {
        return SoundEffects.isEnabled();
    }

    public void setSoundOn(boolean on) {
        SoundEffects.setEnabled(on);
        if (connection != null) {
            connection.getEventBus().post(l -> l.onSoundChanged(on));
        }
    }

    public boolean isReduceMotion() {
        return ClientPrefs.isReduceMotion();
    }

    public void setReduceMotion(boolean on) {
        ClientPrefs.setReduceMotion(on);
        if (connection != null) {
            connection.getEventBus().post(l -> l.onMotionChanged(on));
        }
    }

    public VoiceClient.Status getVoiceStatus() {
        return voiceStatus;
    }

    private void postVoiceStatus(VoiceClient.Status status) {
        this.voiceStatus = status;
        if (status != null && !status.canTalk() && micOn) {
            micOn = false;
            postVoiceState();
        }
        if (connection != null) {
            connection.getEventBus().post(l -> l.onVoiceStatusChanged(status));
        }
    }

    private void postVoiceState() {
        if (connection != null) {
            boolean mic = micOn;
            boolean deaf = deafened;
            connection.getEventBus().post(l -> l.onVoiceStateChanged(mic, deaf));
        }
    }

    public String getCurrentNickname() {
        return currentNickname;
    }

    public String getCurrentHost() {
        return currentHost;
    }

    public boolean isCurrentUserHost() {
        return currentNickname != null && currentNickname.equalsIgnoreCase(currentHost);
    }


    @Override
    public void onDisconnected(String reason) {
        if (pending != Pending.NONE) {
            failPending(reason);
        } else if (!CARD_HOME.equals(currentCard) && !CARD_JOIN.equals(currentCard)) {
            ConfirmDialog.inform(this, "Connection lost", reason + " You're back on the home screen.");
            disconnect();
        }
    }

    // NICK accepted: the host opens its room, a joiner asks which rooms there are
    @Override
    public void onOk(String message) {
        if (!message.startsWith("Welcome")) {
            return;
        }
        if (pending == Pending.HOST) {
            send(Protocol.CMD_CREATE + Protocol.SEPARATOR + HOSTED_ROOM_CAPACITY);
        } else if (pending == Pending.JOIN) {
            ClientPrefs.saveLastConnection(pendingJoinHost, pendingJoinPort, currentNickname);
            send(Protocol.CMD_ROOMS);
        }
    }

    // a hosted game has one room; a dedicated server nobody has opened a room on yet: open it
    @Override
    public void onRooms(List<RoomSummary> rooms) {
        if (pending != Pending.JOIN) {
            return;
        }
        if (rooms.isEmpty()) {
            send(Protocol.CMD_CREATE + Protocol.SEPARATOR + HOSTED_ROOM_CAPACITY);
            return;
        }
        Optional<RoomSummary> room = RoomSummary.pickToJoin(rooms);
        if (room.isPresent()) {
            send(Protocol.CMD_JOIN + Protocol.SEPARATOR + room.get().code());
        } else {
            failPending("That game is full.");
        }
    }

    @Override
    public void onError(String errorMessage) {
        if (pending != Pending.NONE) {
            failPending(errorMessage);
        }
    }

    @Override
    public void onRoomCreated(String roomCode, int capacity) {
        this.currentRoomCode = roomCode;
        this.currentCapacity = capacity;
    }

    @Override
    public void onRoomJoined(String roomCode, String hostName, List<String> members, int capacity) {
        pending = Pending.NONE;
        replyTimer.stop();
        this.currentRoomCode = roomCode;
        this.currentCapacity = capacity;
        this.currentHost = hostName;
        this.currentMembers.clear();
        this.currentMembers.addAll(members);
        showCard(CARD_WAITING);
        postVoiceStatus(VoiceClient.Status.CONNECTING);
    }

    @Override
    public void onMemberJoined(String nickname) {
        if (!currentMembers.contains(nickname)) {
            currentMembers.add(nickname);
        }
        SoundEffects.play(SoundEffects.Sound.MEMBER_JOINED);
    }

    @Override
    public void onMemberLeft(String nickname) {
        currentMembers.remove(nickname);
    }

    @Override
    public void onHostChanged(String newHost) {
        this.currentHost = newHost;
    }

    @Override
    public void onKicked(String reason) {
        ConfirmDialog.inform(this, "Removed from room", "The host removed you from the room (" + reason + ").");
        setMicOn(false);
        disconnect();
    }

    @Override
    public void onLeftRoom() {
        setMicOn(false);
        if (CARD_WAITING.equals(currentCard) || CARD_GAME.equals(currentCard)) {
            disconnect();
        }
    }

    @Override
    public void onGameStarted(Map<String, PlayerColor> playerColors) {
        showCard(CARD_GAME);
    }

    @Override
    public void onGameState(Map<String, PlayerColor> playerColors, Map<String, Integer> pawnSteps,
                            String currentTurnNickname, long localDeadlineMillis, int lastRoll,
                            Map<String, Integer> places) {
        showCard(CARD_GAME);
    }

    @Override
    public void onVoiceReady(int voiceToken, int udpPort) {
        if (voiceClient != null) {
            voiceClient.start(voiceToken, udpPort);
        }
    }

    @Override
    public void onVoiceUsersUpdate(String usersMapStr) {
        if (voiceClient != null) {
            voiceClient.updateVoiceUsers(usersMapStr);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            frame.setVisible(true);
        });
    }
}
