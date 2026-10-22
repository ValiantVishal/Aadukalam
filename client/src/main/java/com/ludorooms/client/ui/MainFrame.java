package com.ludorooms.client.ui;

import com.ludorooms.client.ServerConnection;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Main application window for the Ludo Rooms Swing GUI.
 * Uses CardLayout to navigate between Home, Lobby Choice, Create Room,
 * Join Room, and Waiting Room screens.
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

    // Panels
    private HomePanel homePanel;
    private LobbyChoicePanel lobbyChoicePanel;
    private CreateRoomPanel createRoomPanel;
    private JoinRoomPanel joinRoomPanel;
    private WaitingRoomPanel waitingRoomPanel;
    private GamePanel gamePanel;

    // Active session state
    private ServerConnection connection;
    private VoiceClient voiceClient;
    private String currentNickname;
    private String currentRoomCode;
    private String currentHost;
    private int currentCapacity = 4;
    private final List<String> currentMembers = Collections.synchronizedList(new ArrayList<>());
    private String currentCard = CARD_HOME;

    public MainFrame() {
        super("Ludo Rooms");
        initUI();
    }

    private void initUI() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });

        setMinimumSize(new Dimension(920, 680));
        setPreferredSize(new Dimension(1020, 740));
        setLocationRelativeTo(null);

        // Instantiate cards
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

    public String getCurrentCard() {
        return currentCard;
    }

    /**
     * Connects to the server, starts voice client listener, and sends NICK command.
     */
    public void connect(String host, int port, String nickname) {
        // Run network connection asynchronously off EDT
        Thread.ofVirtual().name("gui-connect-worker").start(() -> {
            try {
                if (connection != null) {
                    connection.close();
                }
                if (voiceClient != null) {
                    voiceClient.stop();
                }

                voiceClient = new VoiceClient(host);
                voiceClient.setLocalNickname(nickname);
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

                // Send NICK registration command
                connection.send(Protocol.CMD_NICK + Protocol.SEPARATOR + nickname);

            } catch (Exception e) {
                logger.error("Failed to connect to {}:{}: {}", host, port, e.getMessage());
                SwingUtilities.invokeLater(() -> homePanel.onConnectionFailed("Could not connect to server at " + host + ":" + port + " (" + e.getMessage() + ")"));
            }
        });
    }

    /**
     * Sends a raw command line to the server.
     */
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

    // --- Accessors ---

    public ServerConnection getConnection() {
        return connection;
    }

    public VoiceClient getVoiceClient() {
        return voiceClient;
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

    public List<String> getCurrentMembers() {
        return new ArrayList<>(currentMembers);
    }

    // --- UiEventListener Implementation for Global Frame State ---

    @Override
    public void onDisconnected(String reason) {
        if (!CARD_HOME.equals(currentCard)) {
            JOptionPane.showMessageDialog(this, "Disconnected from server.", "Connection Lost", JOptionPane.WARNING_MESSAGE);
            disconnect();
        }
    }

    @Override
    public void onRoomCreated(String roomCode, int capacity) {
        this.currentRoomCode = roomCode;
        this.currentCapacity = capacity;
    }

    @Override
    public void onRoomJoined(String roomCode, String hostName, List<String> members) {
        this.currentRoomCode = roomCode;
        this.currentHost = hostName;
        this.currentMembers.clear();
        this.currentMembers.addAll(members);
        showCard(CARD_WAITING);
    }

    @Override
    public void onMemberJoined(String nickname) {
        if (!currentMembers.contains(nickname)) {
            currentMembers.add(nickname);
        }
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
        JOptionPane.showMessageDialog(this, "You have been kicked from the room by the host (" + reason + ").", "Kicked", JOptionPane.INFORMATION_MESSAGE);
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
    public void onGameStarted(java.util.Map<String, com.ludorooms.shared.game.PlayerColor> playerColors) {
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
