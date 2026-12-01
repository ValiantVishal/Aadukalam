package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.GameLocation;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.server.LanHost;
import com.ludorooms.shared.LanAddresses;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Room screen before the game: members, voice controls, chat and the host's Start Game button.
 * The header shows the app logo and name, the same round sound / motion / leave buttons as the
 * game screen, and below them where the game runs: while
 * hosting, every LAN address friends can use (best first), a Copy button, how many players are
 * connected and a firewall hint.
 */
public class WaitingRoomPanel extends JPanel implements UiEventListener {

    private static final int COPIED_FEEDBACK_MS = 1500; // how long "Copied!" stays on the button
    private static final int HOST_INFO_REFRESH_MS = 1000;
    static final String FIREWALL_HINT =
            "If friends can't connect, allow Aadukalam in Windows Firewall (Private networks).";

    private final MainFrame mainFrame;

    private final HeaderBrand brand = new HeaderBrand();
    private final JLabel addressCaption;
    private final JLabel addressLabel;
    private final JLabel addressDetails;
    private final JLabel firewallHint;
    private final JButton copyAddressButton;
    private final Timer hostInfoTimer;
    private List<LanAddresses.Address> hostAddresses = List.of(); // read when the screen opens
    private String copyText = "";
    private final IconButton leaveButton;
    private final IconButton soundButton;
    private final IconButton motionButton;

    private final JLabel membersHeaderLabel;
    private final DefaultListModel<String> memberListModel = new DefaultListModel<>();
    private final JList<String> memberList = new JList<>(memberListModel);
    private final JPanel emptySeatsPanel = new JPanel();
    private final JButton kickButton;
    private final JButton muteMemberButton;
    private final JButton startGameButton;
    private final JLabel startNoteLabel;
    private final JPanel startNotePill;
    private final JLabel locationBadgeLabel;

    private final JToggleButton micToggleButton;
    private final JToggleButton deafenToggleButton;
    private final JLabel voiceStatusLabel;

    private final ChatView chatArea;
    private final ToastStrip toastStrip = new ToastStrip();
    private final ChatInputRow chatInput;

    private String hostName = "";
    private int capacity = 4;
    private boolean startPending = false; // START_GAME sent, waiting for GAME_STARTED or ERR
    private final Set<String> speakingUsers = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public WaitingRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new BorderLayout(UiTheme.GAP, UiTheme.GAP));
        setBackground(UiTheme.BG_MAIN);
        setBorder(new EmptyBorder(16, 16, 16, 16));

        // header: logo, name and game name on the left, sound + leave on the right; below,
        // where the game runs (copyable) and, while hosting, the firewall hint
        JPanel headerPanel = frostedCard(new JPanel(new BorderLayout(0, 10)), 12, 18, 170);

        JPanel leftHeaderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftHeaderRow.setOpaque(false);
        leftHeaderRow.add(brand);
        locationBadgeLabel = UiTheme.label("Environment: " + ClientPrefs.getSelectedLocation().getDisplayName(),
                UiTheme.FONT_SMALL_BOLD, UiTheme.GOLD);
        JPanel locationPill = frostedCard(new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0)), 4, 10, 140);
        locationPill.setBorder(new CardBorder(12, new Insets(4, 10, 4, 10), UiTheme.withAlpha(UiTheme.GOLD, 120)));
        locationPill.add(locationBadgeLabel);
        leftHeaderRow.add(locationPill);

        JPanel brandWrap = new JPanel(new GridBagLayout()); // vertically centred
        brandWrap.setOpaque(false);
        brandWrap.add(leftHeaderRow);
        headerPanel.add(brandWrap, BorderLayout.WEST);

        JPanel addressRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        addressRow.setOpaque(false);
        addressCaption = UiTheme.label("Hosting on", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED);
        addressRow.add(addressCaption);
        addressLabel = UiTheme.label("-", UiTheme.FONT_BODY_BOLD, UiTheme.PRIMARY);
        addressRow.add(addressLabel);
        copyAddressButton = ThemedButtonUI.secondary("Copy");
        copyAddressButton.setFont(UiTheme.FONT_SMALL_BOLD);
        copyAddressButton.setToolTipText("Copy the address for friends who join by IP");
        copyAddressButton.addActionListener(e -> copyAddress());
        addressRow.add(copyAddressButton);
        addressDetails = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        addressRow.add(addressDetails);

        firewallHint = UiTheme.label(FIREWALL_HINT, UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        firewallHint.setIcon(Icons.dot(UiTheme.GOLD, 8, true));
        firewallHint.setIconTextGap(8);
        firewallHint.setBorder(new EmptyBorder(6, 0, 0, 0));

        JPanel infoPanel = new JPanel(new BorderLayout());
        infoPanel.setOpaque(false);
        infoPanel.add(addressRow, BorderLayout.NORTH);
        infoPanel.add(firewallHint, BorderLayout.SOUTH);
        headerPanel.add(infoPanel, BorderLayout.SOUTH);

        hostInfoTimer = new Timer(HOST_INFO_REFRESH_MS, e -> refreshHostInfo());

        // the same round buttons as the game screen
        soundButton = new IconButton(IconButton.Glyph.SPEAKER, false);
        soundButton.addActionListener(e -> mainFrame.setSoundOn(!mainFrame.isSoundOn()));
        applySoundState(mainFrame.isSoundOn());

        motionButton = new IconButton(IconButton.Glyph.MOTION, false);
        motionButton.addActionListener(e -> mainFrame.setReduceMotion(!mainFrame.isReduceMotion()));
        applyMotionState(mainFrame.isReduceMotion());

        leaveButton = new IconButton(IconButton.Glyph.EXIT, true);
        leaveButton.setToolTipText("Leave the room");
        leaveButton.addActionListener(e -> leaveRoom());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundButton);
        rightHeader.add(motionButton);
        rightHeader.add(Box.createHorizontalStrut(GameHeader.GROUP_GAP));
        rightHeader.add(leaveButton);
        JPanel rightWrap = new JPanel(new GridBagLayout()); // vertically centred
        rightWrap.setOpaque(false);
        rightWrap.add(rightHeader);
        headerPanel.add(rightWrap, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel(new GridBagLayout());
        contentPanel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.BOTH;
        gbc.weighty = 1.0;

        // left: members, voice, start button
        gbc.gridx = 0;
        gbc.weightx = 0.36;
        JPanel leftColumn = new JPanel(new BorderLayout(0, UiTheme.GAP));
        leftColumn.setOpaque(false);
        leftColumn.setPreferredSize(new Dimension(330, 400));

        JPanel membersCard = frostedCard(new JPanel(new BorderLayout(0, 10)), 18, 18, 165);

        JPanel membersHeader = new JPanel(new BorderLayout());
        membersHeader.setOpaque(false);
        membersHeader.add(UiTheme.label("Table Seats", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.WEST);
        membersHeaderLabel = UiTheme.label("0/4", UiTheme.FONT_BODY_BOLD, UiTheme.TEXT_MUTED);
        membersHeader.add(membersHeaderLabel, BorderLayout.EAST);
        membersCard.add(membersHeader, BorderLayout.NORTH);

        memberList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        memberList.setCellRenderer(new MemberCellRenderer(mainFrame, () -> hostName, speakingUsers));
        memberList.setOpaque(false);
        memberList.setFixedCellHeight(56);
        memberList.addListSelectionListener(e -> updateMemberActionButtons());

        emptySeatsPanel.setLayout(new BoxLayout(emptySeatsPanel, BoxLayout.Y_AXIS));
        emptySeatsPanel.setOpaque(false);

        JPanel seatsContainer = new JPanel(new BorderLayout());
        seatsContainer.setOpaque(false);
        seatsContainer.add(memberList, BorderLayout.NORTH);
        seatsContainer.add(emptySeatsPanel, BorderLayout.CENTER);

        JScrollPane memberScrollPane = new JScrollPane(seatsContainer);
        UiTheme.styleScroll(memberScrollPane);
        memberScrollPane.setOpaque(false);
        memberScrollPane.getViewport().setOpaque(false);
        membersCard.add(memberScrollPane, BorderLayout.CENTER);

        JPanel memberActionsRow = new JPanel(new GridLayout(1, 2, 8, 0));
        memberActionsRow.setOpaque(false);

        muteMemberButton = ThemedButtonUI.secondary("Mute");
        muteMemberButton.setFont(UiTheme.FONT_SMALL_BOLD);
        muteMemberButton.setEnabled(false);
        muteMemberButton.addActionListener(e -> toggleMuteSelectedMember());
        memberActionsRow.add(muteMemberButton);

        kickButton = ThemedButtonUI.danger("Kick");
        kickButton.setFont(UiTheme.FONT_SMALL_BOLD);
        kickButton.setEnabled(false);
        kickButton.addActionListener(e -> kickSelectedMember());
        memberActionsRow.add(kickButton);

        membersCard.add(memberActionsRow, BorderLayout.SOUTH);
        leftColumn.add(membersCard, BorderLayout.CENTER);

        JPanel leftBottomPanel = new JPanel(new BorderLayout(0, UiTheme.GAP));
        leftBottomPanel.setOpaque(false);

        JPanel voiceCard = frostedCard(new JPanel(new BorderLayout(0, 10)), 16, 18, 165);
        voiceCard.add(UiTheme.label("Voice", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.NORTH);

        // two halves of one control: Mic | Deafen
        JPanel voiceButtonsRow = new JPanel(new GridLayout(1, 2, 6, 0));
        voiceButtonsRow.setOpaque(false);

        micToggleButton = ThemedButtonUI.toggle("Mic: OFF", ThemedButtonUI.Variant.SUCCESS);
        micToggleButton.addActionListener(e -> toggleMic());
        voiceButtonsRow.add(micToggleButton);

        deafenToggleButton = ThemedButtonUI.toggle("Deafen: OFF", ThemedButtonUI.Variant.DANGER_SOLID);
        deafenToggleButton.addActionListener(e -> toggleDeafen());
        voiceButtonsRow.add(deafenToggleButton);

        voiceCard.add(voiceButtonsRow, BorderLayout.CENTER);

        voiceStatusLabel = UiTheme.label("Voice off", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        voiceStatusLabel.setIconTextGap(8);
        voiceCard.add(voiceStatusLabel, BorderLayout.SOUTH);

        leftBottomPanel.add(voiceCard, BorderLayout.NORTH);

        startGameButton = ThemedButtonUI.primary("Start Game");
        startGameButton.setFont(UiTheme.FONT_HEADER);
        startGameButton.setPreferredSize(new Dimension(300, 52));
        startGameButton.setEnabled(false);
        startGameButton.setToolTipText("Waiting for at least 2 members to start the game.");
        startGameButton.addActionListener(e -> handleStartGame());

        startNoteLabel = new JLabel(" ", SwingConstants.CENTER);
        startNoteLabel.setFont(UiTheme.FONT_BODY_BOLD);
        startNoteLabel.setForeground(UiTheme.TEXT_PRIMARY);

        startNotePill = frostedCard(new JPanel(new BorderLayout()), 12, 16, 170);
        startNotePill.setBorder(new CardBorder(14, new Insets(12, 16, 12, 16), UiTheme.withAlpha(UiTheme.PRIMARY, 140)));
        startNotePill.add(startNoteLabel, BorderLayout.CENTER);

        JPanel startArea = new JPanel(new BorderLayout(0, 8));
        startArea.setOpaque(false);
        startArea.add(startGameButton, BorderLayout.CENTER);
        startArea.add(startNotePill, BorderLayout.SOUTH);
        leftBottomPanel.add(startArea, BorderLayout.SOUTH);

        leftColumn.add(leftBottomPanel, BorderLayout.SOUTH);
        contentPanel.add(leftColumn, gbc);

        // right: chat
        gbc.gridx = 1;
        gbc.weightx = 0.64;
        gbc.insets = new Insets(0, UiTheme.GAP, 0, 0);

        JPanel chatCard = frostedCard(new JPanel(new BorderLayout(0, 10)), 18, 18, 125);
        // header row: title, then short event messages (errors, host changes, match finished...)
        JPanel chatHeader = new JPanel(new BorderLayout(16, 0));
        chatHeader.setOpaque(false);
        chatHeader.add(UiTheme.label("Chat", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), BorderLayout.WEST);
        chatHeader.add(toastStrip, BorderLayout.CENTER);
        chatCard.add(chatHeader, BorderLayout.NORTH);

        chatArea = new ChatView();
        chatCard.add(chatArea.inTransparentScrollPane(), BorderLayout.CENTER);

        chatInput = new ChatInputRow(mainFrame, 42, 200, 86, 8);
        chatCard.add(chatInput, BorderLayout.SOUTH);
        contentPanel.add(chatCard, gbc);

        add(contentPanel, BorderLayout.CENTER);

        // Esc hands focus to the member list so hold-Space push-to-talk works
        chatInput.installFocusKeys(this, memberList::requestFocusInWindow);
        chatInput.field().setToolTipText("Enter to send, Esc to leave the chat box (then hold Space to talk)");
    }

    private static JPanel frostedCard(JPanel panel, int padV, int padH, int alpha) {
        panel.setOpaque(false);
        panel.setBackground(new Color(15, 23, 42, alpha));
        panel.setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(padV, padH, padV, padH), new Color(255, 255, 255, 42)));
        return panel;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int w = getWidth();
        int h = getHeight();
        GameLocation loc = ClientPrefs.getSelectedLocation();
        BufferedImage bg = loc != null ? loc.getGameplayImage() : null;
        if (bg != null && w > 0 && h > 0) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double imgRatio = (double) bg.getWidth() / bg.getHeight();
            double pRatio = (double) w / h;
            int drawW, drawH, drawX, drawY;
            if (pRatio > imgRatio) {
                drawW = w;
                drawH = (int) (w / imgRatio);
                drawX = 0;
                drawY = (h - drawH) / 2;
            } else {
                drawH = h;
                drawW = (int) (h * imgRatio);
                drawX = (w - drawW) / 2;
                drawY = 0;
            }
            g2.drawImage(bg, drawX, drawY, drawW, drawH, null);
            g2.setColor(new Color(8, 12, 24, 55));
            g2.fillRect(0, 0, w, h);
            g2.dispose();
        }
    }

    public void onEntered(String hostName, int capacity, List<String> members) {
        this.hostName = hostName;
        this.capacity = capacity;
        this.startPending = false;

        locationBadgeLabel.setText("Environment: " + ClientPrefs.getSelectedLocation().getDisplayName());
        showWhereTheGameRuns();
        memberListModel.clear();
        speakingUsers.clear();
        chatArea.clear();

        for (String m : members) {
            memberListModel.addElement(m);
        }

        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        toastStrip.clear();
        // focus the member list, not the chat box, so hold-Space push-to-talk works straight away
        SwingUtilities.invokeLater(memberList::requestFocusInWindow);
        repaint();
    }

    // back from a finished match: keep the chat and member list (we kept listening during the game)
    public void onReturned() {
        this.startPending = false;
        locationBadgeLabel.setText("Environment: " + ClientPrefs.getSelectedLocation().getDisplayName());
        showWhereTheGameRuns();
        updateRoomState();
        applyVoiceState(mainFrame.isMicOn(), mainFrame.isDeafened());
        applyVoiceStatus(mainFrame.getVoiceStatus());
        SwingUtilities.invokeLater(memberList::requestFocusInWindow);
        if (mainFrame.isCurrentUserHost()) {
            toastStrip.show("Match finished. Press Start Game for a rematch", UiTheme.PRIMARY);
        } else {
            toastStrip.show("Match finished. Waiting for the host to start a rematch", UiTheme.PRIMARY);
        }
        repaint();
    }

    private void rebuildEmptySeats(int filledCount) {
        emptySeatsPanel.removeAll();
        int openSlots = Math.max(0, Math.min(4, capacity) - filledCount);
        for (int i = 0; i < openSlots; i++) {
            final int seatNum = filledCount + i + 1;
            JPanel slot = new JPanel(new BorderLayout(10, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    UiTheme.antialias(g2);
                    RoundRectangle2D.Float rect = new RoundRectangle2D.Float(1, 3, getWidth() - 2, getHeight() - 6, 12, 12);
                    g2.setColor(new Color(255, 255, 255, 10));
                    g2.fill(rect);
                    g2.setColor(new Color(255, 255, 255, 45));
                    g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, new float[]{5f, 5f}, 0));
                    g2.draw(rect);
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            slot.setOpaque(false);
            slot.setBorder(new EmptyBorder(8, 12, 8, 12));
            slot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            slot.setPreferredSize(new Dimension(200, 56));
            JLabel lbl = UiTheme.label("Open Seat " + seatNum + "  —  Waiting for player...", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
            slot.add(lbl, BorderLayout.CENTER);
            emptySeatsPanel.add(slot);
        }
        emptySeatsPanel.revalidate();
        emptySeatsPanel.repaint();
    }

    private void updateRoomState() {
        int count = memberListModel.size();
        membersHeaderLabel.setText(count + "/" + capacity);
        rebuildEmptySeats(count);

        boolean isHost = mainFrame.isCurrentUserHost();

        // only the host sees Start Game, and it needs 2+ people
        startGameButton.setVisible(isHost);
        startGameButton.setText(startPending ? "Starting..." : "Start Game");
        if (isHost) {
            if (startPending) {
                startGameButton.setEnabled(false);
            } else if (count >= 2) {
                startGameButton.setEnabled(true);
                startGameButton.setToolTipText("Start the match with the current room members.");
            } else {
                startGameButton.setEnabled(false);
                startGameButton.setToolTipText("Waiting for at least 2 players to join before starting.");
            }
        }

        // non-hosts get a frosted status pill where the Start button would be.
        // Ludo has 4 colors, so anyone after the 4th member watches.
        String note = isHost ? "" : "Waiting for " + hostName + " to start the game.";
        if (count > 4) {
            note = (note.isEmpty() ? "" : note + " ") + "Only the first 4 members play. The rest will watch.";
        }
        startNotePill.setVisible(!note.isEmpty());
        startNoteLabel.setText(note.isEmpty() ? " " : "<html><div style='text-align:center'>" + note + "</div></html>");
        startNoteLabel.setFont(isHost ? UiTheme.FONT_SMALL : UiTheme.FONT_BODY_BOLD);
        startNoteLabel.setForeground(isHost ? UiTheme.TEXT_MUTED : UiTheme.TEXT_PRIMARY);

        updateMemberActionButtons();
        memberList.repaint();
    }

    private void updateMemberActionButtons() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute");
            kickButton.setEnabled(false);
            return;
        }

        boolean isSelf = selected.equalsIgnoreCase(mainFrame.getCurrentNickname());
        boolean isHost = mainFrame.isCurrentUserHost();

        if (isSelf) {
            muteMemberButton.setEnabled(false);
            muteMemberButton.setText("Mute");
        } else {
            muteMemberButton.setEnabled(true);
            boolean muted = mainFrame.getVoiceClient() != null && mainFrame.getVoiceClient().isUserMuted(selected);
            muteMemberButton.setText(muted ? "Unmute " + selected : "Mute " + selected);
        }

        kickButton.setVisible(isHost);
        kickButton.setEnabled(isHost && !isSelf);
    }

    private void toggleMic() {
        mainFrame.setMicOn(micToggleButton.isSelected());
    }

    private void toggleDeafen() {
        mainFrame.setDeafened(deafenToggleButton.isSelected());
    }

    private void applyVoiceState(boolean micOn, boolean deafened) {
        // the toggles paint their "on" look themselves (ThemedButtonUI selected variant)
        micToggleButton.setSelected(micOn);
        micToggleButton.setText(micOn ? "Mic: ON" : "Mic: OFF");
        deafenToggleButton.setSelected(deafened);
        deafenToggleButton.setText(deafened ? "Deafen: ON" : "Deafen: OFF");
    }

    private void toggleMuteSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null || mainFrame.getVoiceClient() == null) {
            return;
        }
        boolean currentlyMuted = mainFrame.getVoiceClient().isUserMuted(selected);
        if (currentlyMuted) {
            mainFrame.getVoiceClient().unmuteUser(selected);
            toastStrip.show("Unmuted " + selected, UiTheme.TEXT_MUTED);
        } else {
            mainFrame.getVoiceClient().muteUser(selected);
            toastStrip.show("Muted " + selected + " (only for you)", UiTheme.TEXT_MUTED);
        }
        updateMemberActionButtons();
        memberList.repaint();
    }

    private void kickSelectedMember() {
        String selected = memberList.getSelectedValue();
        if (selected == null) {
            return;
        }
        if (ConfirmDialog.ask(this, "Kick " + selected + "?",
                selected + " will be removed from the room. They can join again.", "Kick", true)) {
            mainFrame.send(Protocol.CMD_KICK + Protocol.SEPARATOR + selected);
        }
    }

    private void handleStartGame() {
        if (startPending) {
            return;
        }
        startPending = true;
        updateRoomState();
        mainFrame.send(Protocol.CMD_START_GAME);
    }

    // hosting: our LAN addresses and the player count (kept fresh while this screen shows);
    // joined: the address we're connected to
    private void showWhereTheGameRuns() {
        boolean hosting = mainFrame.isHosting();
        firewallHint.setVisible(hosting);
        if (hosting) {
            addressCaption.setText("Hosting on");
            copyAddressButton.setVisible(true);
            hostAddresses = LanAddresses.find();
            refreshHostInfo();
            hostInfoTimer.start();
        } else {
            hostInfoTimer.stop();
            addressCaption.setText("Connected to");
            copyText = mainFrame.getConnectedAddress();
            addressLabel.setText(copyText);
            addressDetails.setText(" ");
            copyAddressButton.setVisible(false); // the host shares the address, not the joiners
        }
    }

    private void refreshHostInfo() {
        LanHost host = mainFrame.getLanHost();
        if (host == null || !isShowing()) {
            hostInfoTimer.stop();
            return;
        }
        List<LanAddresses.Address> addresses = hostAddresses;
        String best = addresses.isEmpty() ? "127.0.0.1" : addresses.get(0).ip();
        copyText = best + ":" + host.tcpPort();
        addressLabel.setText(copyText);
        addressLabel.setToolTipText(addresses.isEmpty() ? "No network found: only this PC can join"
                : "On " + addresses.get(0).adapter());
        int players = host.connectionCount();
        StringBuilder details = new StringBuilder(players + (players == 1 ? " player connected" : " players connected"));
        if (addresses.size() > 1) {
            details.append("   Also: ");
            for (int i = 1; i < addresses.size(); i++) {
                details.append(i > 1 ? ", " : "").append(addresses.get(i).ip());
            }
        }
        addressDetails.setText(details.toString());
        firewallHint.setText(host.discoveryProblem() != null ? host.discoveryProblem() : FIREWALL_HINT);
    }

    private void copyAddress() {
        if (!copyText.isBlank()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(copyText), null);
            copyAddressButton.setText("Copied!");
            Timer timer = new Timer(COPIED_FEEDBACK_MS, e -> copyAddressButton.setText("Copy"));
            timer.setRepeats(false);
            timer.start();
        }
    }

    private void leaveRoom() {
        mainFrame.leaveRoom();
    }

    public void appendChatMessage(String sender, String timestamp, String text) {
        chatArea.appendChat(sender, timestamp, text, sender.equalsIgnoreCase(mainFrame.getCurrentNickname()));
    }


    // the server also sends a SYSTEM line for joins, leaves and host changes, so we don't add our own
    @Override
    public void onMemberJoined(String nickname) {
        if (!memberListModel.contains(nickname)) {
            memberListModel.addElement(nickname);
            updateRoomState();
        }
    }

    @Override
    public void onMemberLeft(String nickname) {
        if (memberListModel.removeElement(nickname)) {
            speakingUsers.remove(nickname.toLowerCase());
            updateRoomState();
        }
    }

    @Override
    public void onHostChanged(String newHost) {
        this.hostName = newHost;
        updateRoomState();
    }

    @Override
    public void onChatMessage(String sender, String timestamp, String text) {
        appendChatMessage(sender, timestamp, text);
    }

    @Override
    public void onGameStarted(Map<String, PlayerColor> playerColors) {
        startPending = false;
        updateRoomState();
    }

    // joins and leaves stay in the chat as one small grey line (nowhere else shows them);
    // other notices become short messages in the strip
    @Override
    public void onSystemMessage(String message) {
        if (message.endsWith(" joined the room.") || message.endsWith(" left the room.") || message.contains(" was kicked by host ")) {
            chatArea.appendNotice(message);
        } else if (message.startsWith("Room host changed to ")) {
            toastStrip.show(message.substring("Room host changed to ".length()) + " is now the host", UiTheme.TEXT_MUTED);
        } else {
            toastStrip.show(message.endsWith(".") ? message.substring(0, message.length() - 1) : message, UiTheme.TEXT_MUTED);
        }
    }

    @Override
    public void onError(String errorMessage) {
        if (startPending) {
            startPending = false;
            updateRoomState();
        }
        if (MainFrame.CARD_WAITING.equals(mainFrame.getCurrentCard())) {
            toastStrip.show(errorMessage, UiTheme.DANGER);
        }
    }

    private void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatusLabel.setText(status.getLabel());
        voiceStatusLabel.setForeground(UiTheme.colorOf(status));
        voiceStatusLabel.setIcon(Icons.dot(UiTheme.colorOf(status), 8, true));
        micToggleButton.setEnabled(status.canTalk());
        micToggleButton.setToolTipText(status.canTalk() ? "Hold Space to talk, or click to keep the mic on." : status.getLabel());
    }

    @Override
    public void onVoiceStatusChanged(VoiceClient.Status status) {
        applyVoiceStatus(status);
    }

    private void applySoundState(boolean soundOn) {
        GameHeader.showSound(soundButton, soundOn);
    }

    private void applyMotionState(boolean reduceMotion) {
        GameHeader.showMotion(motionButton, reduceMotion);
    }

    @Override
    public void onMotionChanged(boolean reduceMotion) {
        applyMotionState(reduceMotion);
    }

    @Override
    public void onSoundChanged(boolean soundOn) {
        applySoundState(soundOn);
    }

    @Override
    public void onVoiceStateChanged(boolean micOn, boolean deafened) {
        applyVoiceState(micOn, deafened);
    }

    @Override
    public void onSpeakingChanged(String nickname, boolean speaking) {
        if (speaking) {
            speakingUsers.add(nickname.toLowerCase());
        } else {
            speakingUsers.remove(nickname.toLowerCase());
        }
        memberList.repaint();
    }
}
