package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;

import javax.swing.*;
import java.awt.*;

/**
 * Create a room. Capped at 4 here since Ludo only has 4 colors (the server allows 8).
 */
public class CreateRoomPanel extends JPanel implements UiEventListener {

    private static final int[] CAPACITIES = {2, 3, 4};

    private final MainFrame mainFrame;
    private final JToggleButton[] capacityButtons = new JToggleButton[CAPACITIES.length];
    private final JLabel errorLabel;
    private final JButton createButton;
    private final JButton backButton;

    private volatile boolean creating = false;

    public CreateRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 28, 32);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel titleLabel = UiTheme.label("Create a Room", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        titleLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 24, 0);
        JLabel subtitle = UiTheme.label("You'll get a code to share with friends.", UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        card.add(UiTheme.label("Players", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        // segmented 2 / 3 / 4 choice
        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        JPanel segments = new JPanel(new GridLayout(1, CAPACITIES.length, 8, 0));
        segments.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        for (int i = 0; i < CAPACITIES.length; i++) {
            JToggleButton b = ThemedButtonUI.toggle(String.valueOf(CAPACITIES[i]), ThemedButtonUI.Variant.PRIMARY);
            b.setFont(UiTheme.FONT_HEADER);
            b.setPreferredSize(new Dimension(110, 48));
            group.add(b);
            segments.add(b);
            capacityButtons[i] = b;
        }
        card.add(segments, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(4, 0, 10, 0);
        createButton = ThemedButtonUI.primary("Create Room");
        createButton.setFont(UiTheme.FONT_HEADER);
        createButton.setPreferredSize(new Dimension(360, 46));
        createButton.addActionListener(e -> attemptCreate());
        card.add(createButton, gbc);

        gbc.gridy++;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 0, 0, 0);
        backButton = ThemedButtonUI.link("Back to Lobby");
        backButton.addActionListener(e -> {
            if (!creating) {
                mainFrame.showCard(MainFrame.CARD_LOBBY);
            }
        });
        card.add(backButton, gbc);

        add(card);
    }

    public void onEntered() {
        errorLabel.setText(" ");
        setCreatingState(false);
        capacityButtons[capacityButtons.length - 1].setSelected(true);
    }

    private int selectedCapacity() {
        for (int i = 0; i < capacityButtons.length; i++) {
            if (capacityButtons[i].isSelected()) {
                return CAPACITIES[i];
            }
        }
        return 4;
    }

    private void attemptCreate() {
        errorLabel.setText(" ");
        setCreatingState(true);
        mainFrame.send(Protocol.CMD_CREATE + Protocol.SEPARATOR + selectedCapacity());
    }

    private void setCreatingState(boolean isCreating) {
        this.creating = isCreating;
        createButton.setEnabled(!isCreating);
        backButton.setEnabled(!isCreating);
        for (JToggleButton b : capacityButtons) {
            b.setEnabled(!isCreating);
        }
        createButton.setText(isCreating ? "Creating Room..." : "Create Room");
    }

    @Override
    public void onRoomCreated(String roomCode, int capacity) {
        setCreatingState(false);
        errorLabel.setText(" ");
    }

    @Override
    public void onError(String errorMessage) {
        if (creating) {
            setCreatingState(false);
            errorLabel.setText(UiTheme.wrap(errorMessage, 340));
        }
    }
}
