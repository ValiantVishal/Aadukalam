package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * The game screen's slim header: room code and status pills on the left, round icon buttons
 * (sound, motion | mic, deafen | leave) on the right. OFF is shown as the glyph with a slash.
 */
final class GameHeader extends JPanel {

    private static final int PILL_ARC = 12;
    private static final Insets PILL_PADDING = new Insets(3, 10, 3, 10);
    private static final int GROUP_GAP = 10;

    private final MainFrame mainFrame;
    private final JLabel roomCodeLabel;
    private final JPanel spectatorBadge;
    private final JPanel testDiceBadge;
    private final IconButton soundButton;
    private final IconButton motionButton;
    private final IconButton micButton;
    private final IconButton deafenButton;
    private final IconButton leaveButton;
    private VoiceClient.Status voiceStatus = VoiceClient.Status.OFF;

    GameHeader(MainFrame mainFrame, Runnable onLeave) {
        super(new BorderLayout());
        this.mainFrame = mainFrame;
        UiTheme.card(this, 8, 16);

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftHeader.setOpaque(false);
        leftHeader.add(UiTheme.label("ROOM", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED));
        roomCodeLabel = UiTheme.label("------", UiTheme.FONT_CODE.deriveFont(20f), UiTheme.PRIMARY);
        leftHeader.add(roomCodeLabel);

        JLabel spectatorText = new JLabel("SPECTATING", Icons.eye(UiTheme.GOLD), SwingConstants.LEFT);
        spectatorText.setFont(UiTheme.FONT_SMALL_BOLD);
        spectatorText.setForeground(UiTheme.GOLD);
        spectatorText.setIconTextGap(6);
        spectatorBadge = pill(spectatorText, UiTheme.GOLD);
        spectatorBadge.setToolTipText("You're not playing in this match. You'll be able to play in the next one.");
        leftHeader.add(spectatorBadge);

        // red pill when the server's dice are fixed, so a run of 6s isn't mistaken for a bug
        JLabel testDiceText = UiTheme.label("TEST DICE", UiTheme.FONT_SMALL_BOLD, UiTheme.DANGER);
        testDiceText.setBorder(new EmptyBorder(0, 0, 0, 3)); // bold caps run a little wide
        testDiceBadge = pill(testDiceText, UiTheme.DANGER);
        leftHeader.add(testDiceBadge);

        JPanel leftWrap = new JPanel(new GridBagLayout()); // vertically centred
        leftWrap.setOpaque(false);
        leftWrap.add(leftHeader);
        add(leftWrap, BorderLayout.WEST);

        soundButton = new IconButton(IconButton.Glyph.SPEAKER, false);
        soundButton.addActionListener(e -> mainFrame.setSoundOn(!mainFrame.isSoundOn()));
        applySoundState(mainFrame.isSoundOn());

        motionButton = new IconButton(IconButton.Glyph.MOTION, false);
        motionButton.addActionListener(e -> mainFrame.setReduceMotion(!mainFrame.isReduceMotion()));
        applyMotionState(mainFrame.isReduceMotion());

        micButton = new IconButton(IconButton.Glyph.MIC, false);
        micButton.addActionListener(e -> mainFrame.setMicOn(!mainFrame.isMicOn()));

        deafenButton = new IconButton(IconButton.Glyph.HEADPHONES, false);
        deafenButton.addActionListener(e -> mainFrame.setDeafened(!mainFrame.isDeafened()));

        leaveButton = new IconButton(IconButton.Glyph.EXIT, true);
        leaveButton.setToolTipText("Leave the game");
        leaveButton.addActionListener(e -> onLeave.run());

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightHeader.setOpaque(false);
        rightHeader.add(soundButton);
        rightHeader.add(motionButton);
        rightHeader.add(Box.createHorizontalStrut(GROUP_GAP));
        rightHeader.add(micButton);
        rightHeader.add(deafenButton);
        rightHeader.add(Box.createHorizontalStrut(GROUP_GAP));
        rightHeader.add(leaveButton);
        add(rightHeader, BorderLayout.EAST);
    }

    // the label sits inside a panel because a card border paints over a label's own text
    private static JPanel pill(JLabel text, Color accent) {
        JPanel pill = new JPanel(new BorderLayout());
        pill.setOpaque(false);
        pill.setBackground(UiTheme.BG_CARD);
        pill.setBorder(new CardBorder(PILL_ARC, PILL_PADDING, accent));
        pill.add(text, BorderLayout.CENTER);
        pill.setVisible(false);
        return pill;
    }

    void setRoomCode(String code) {
        roomCodeLabel.setText(code != null ? code : "------");
    }

    void setSpectating(boolean spectating) {
        spectatorBadge.setVisible(spectating);
        leaveButton.setToolTipText(spectating ? "Leave the room" : "Leave the game");
    }

    void showTestDice(int value) {
        testDiceBadge.setToolTipText("The server was started with game.dice.fixed.value=" + value
                + ": every roll is " + value + ". Not for real games.");
        testDiceBadge.setVisible(true);
        testDiceBadge.revalidate();
    }

    void hideTestDice() {
        testDiceBadge.setVisible(false);
    }

    void applyVoiceState(boolean micOn, boolean deafened) {
        // on = filled green mic; off = slashed mic. Deafened = filled red, slashed headphones.
        micButton.setSlashed(!micOn);
        micButton.setActiveFill(micOn ? UiTheme.SUCCESS_FILL : null);
        deafenButton.setSlashed(deafened);
        deafenButton.setActiveFill(deafened ? UiTheme.DANGER_FILL : null);
        deafenButton.setToolTipText(deafened
                ? "Deafened: you can't hear anyone. Click to hear again"
                : "Hearing everyone. Click to deafen");
        updateMicTooltip();
    }

    // greyed out until voice works; a small dot shows the status, the tooltip spells it out
    void applyVoiceStatus(VoiceClient.Status status) {
        voiceStatus = status;
        micButton.setEnabled(status.canTalk());
        micButton.setStatusDot(switch (status) {
            case READY -> UiTheme.SUCCESS;
            case CONNECTING, SPEAKER_UNAVAILABLE -> UiTheme.GOLD;
            case MIC_UNAVAILABLE, NO_AUDIO, FAILED -> UiTheme.DANGER;
            case OFF -> UiTheme.TEXT_DISABLED;
        });
        updateMicTooltip();
    }

    private void updateMicTooltip() {
        String action;
        if (!voiceStatus.canTalk()) {
            action = "Mic unavailable";
        } else if (mainFrame.isMicOn()) {
            action = "Mic on. Click to turn it off";
        } else {
            action = "Mic off. Hold Space to talk, or click to keep it on";
        }
        micButton.setToolTipText("<html>" + action + "<br>" + voiceStatus.getLabel() + "</html>");
    }

    void applySoundState(boolean soundOn) {
        soundButton.setSlashed(!soundOn);
        soundButton.setToolTipText(soundOn ? "Game sounds on. Click to mute them" : "Game sounds off. Click to turn them on");
    }

    // slashed wave = motion reduced
    void applyMotionState(boolean reduceMotion) {
        motionButton.setSlashed(reduceMotion);
        motionButton.setToolTipText(reduceMotion
                ? "Reduce motion is on (no dice tumble, pulses, hops or fades). Click to turn animations back on"
                : "Animations on. Click to reduce motion");
    }
}
