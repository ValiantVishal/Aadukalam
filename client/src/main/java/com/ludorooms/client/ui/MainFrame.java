package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.ServerConnection;
import com.ludorooms.client.SoundEffects;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Main window. Screens are cards in a CardLayout. Holds the connection, the voice
 * client and the current room state.
 */
public class MainFrame extends JFrame implements UiEventListener {

    private static final Logger logger = LoggerFactory.getLogger(MainFrame.class);

    public static final String CARD_HOME = "HOME";
    public static final String CARD_LOBBY = "LOBBY";
    public static final String CARD_CREATE = "CREATE";
    public static final String CARD_JOIN = "JOIN";
    public static final String CARD_WAITING = "WAITING";
    public static final String CARD_GAME = "GAME";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardsPanel = new JPanel(cardLayout);

    private HomePanel homePanel;
    private LobbyChoicePanel lobbyChoicePanel;
    private CreateRoomPanel createRoomPanel;
    private JoinRoomPanel joinRoomPanel;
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

    private static final String TITLE = "Ludo Rooms";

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

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (CARD_GAME.equals(currentCard) && gamePanel.isMatchActive()) {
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

        homePanel = new HomePanel(this);
        lobbyChoicePanel = new LobbyChoicePanel(this);
        createRoomPanel = new CreateRoomPanel(this);
        joinRoomPanel = new JoinRoomPanel(this);
        waitingRoomPanel = new WaitingRoomPanel(this);
        gamePanel = new GamePanel(this);

        cardsPanel.add(homePanel, CARD_HOME);
        cardsPanel.add(lobbyChoicePanel, CARD_LOBBY);
        cardsPanel.add(createRoomPanel, CARD_CREATE);
        cardsPanel.add(joinRoomPanel, CARD_JOIN);
        cardsPanel.add(waitingRoomPanel, CARD_WAITING);
        cardsPanel.add(gamePanel, CARD_GAME);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(cardsPanel, BorderLayout.CENTER);

        // anything not built with the ThemedButtonUI factories gets the secondary style
        ThemedButtonUI.installAll(cardsPanel);

        showCard(CARD_HOME);
    }

    public void showCard(String cardName) {
        this.currentCard = cardName;
        cardLayout.show(cardsPanel, cardName);

        if (CARD_LOBBY.equals(cardName)) {
            lobbyChoicePanel.onEntered(currentNickname);
        } else if (CARD_CREATE.equals(cardName)) {
            createRoomPanel.onEntered();
        } else if (CARD_JOIN.equals(cardName)) {
            joinRoomPanel.onEntered();
        } else if (CARD_WAITING.equals(cardName)) {
            waitingRoomPanel.onEntered(currentRoomCode, currentHost, currentCapacity, new ArrayList<>(currentMembers));
        }
    }

    // after a match: show the waiting room again without resetting it
    public void returnToRoom() {
        if (currentRoomCode == null) {
            showCard(CARD_LOBBY);
            return;
        }
        this.currentCard = CARD_WAITING;
        cardLayout.show(cardsPanel, CARD_WAITING);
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
                connection.getEventBus().addListener(homePanel);
                connection.getEventBus().addListener(createRoomPanel);
                connection.getEventBus().addListener(joinRoomPanel);
                connection.getEventBus().addListener(waitingRoomPanel);
                connection.getEventBus().addListener(gamePanel);

                connection.connect();
                this.currentNickname = nickname;

                connection.send(Protocol.CMD_NICK + Protocol.SEPARATOR + nickname);

            } catch (Exception e) {
                logger.error("Failed to connect to {}:{}: {}", host, port, e.getMessage());
                SwingUtilities.invokeLater(() -> homePanel.onConnectionFailed("Could not connect to server at " + host + ":" + port + " (" + e.getMessage() + ")"));
            }
        });
    }

    public void send(String message) {
        if (connection != null && connection.isConnected()) {
            connection.send(message);
        }
    }

    public void disconnect() {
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
        currentRoomCode = null;
        currentHost = null;
        currentMembers.clear();
        showCard(CARD_HOME);
    }

    public void shutdown() {
        if (connection != null && connection.isConnected()) {
            connection.send(Protocol.CMD_QUIT);
            connection.close();
        }
        if (voiceClient != null) {
            voiceClient.stop();
        }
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

    public String getCurrentRoomCode() {
        return currentRoomCode;
    }

    public String getCurrentHost() {
        return currentHost;
    }

    public boolean isCurrentUserHost() {
        return currentNickname != null && currentNickname.equalsIgnoreCase(currentHost);
    }


    @Override
    public void onDisconnected(String reason) {
        if (!CARD_HOME.equals(currentCard)) {
            ConfirmDialog.inform(this, "Connection lost", reason + " You're back on the home screen.");
            disconnect();
        }
    }

    @Override
    public void onRoomCreated(String roomCode, int capacity) {
        this.currentRoomCode = roomCode;
        this.currentCapacity = capacity;
    }

    @Override
    public void onRoomJoined(String roomCode, String hostName, List<String> members, int capacity) {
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
        if (voiceClient != null) {
            voiceClient.stop();
        }
        currentRoomCode = null;
        currentHost = null;
        currentMembers.clear();
        showCard(CARD_LOBBY);
    }

    @Override
    public void onLeftRoom() {
        setMicOn(false);
        if (voiceClient != null) {
            voiceClient.stop();
        }
        currentRoomCode = null;
        currentHost = null;
        currentMembers.clear();
        if (CARD_WAITING.equals(currentCard) || CARD_GAME.equals(currentCard)) {
            showCard(CARD_LOBBY);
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
        // saved per OS user (java.util.prefs: HKCU\Software\JavaSoft\Prefs\com\ludorooms\client on
        // Windows), so every client of that user shares it; see it with
        // -Dorg.slf4j.simpleLogger.defaultLogLevel=debug
        logger.debug("Reduce motion at startup: {} (Java {})", ClientPrefs.isReduceMotion(), System.getProperty("java.version"));
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            frame.setVisible(true);
        });
    }
}
