package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;

import javax.swing.*;
import java.awt.*;

/**
 * Screen 3: Create Room Panel.
 * Allows host to choose maximum players (2–4, default 4) and create a private room.
 */
public class CreateRoomPanel extends JPanel implements UiEventListener {

    private final MainFrame mainFrame;
    private final JSpinner capacitySpinner;
    private final JLabel errorLabel;
    private final JButton createButton;
    private final JButton backButton;

    private volatile boolean creating = false;

    public CreateRoomPanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(UiTheme.BG_CARD);
        card.setBorder(UiTheme.createCardBorder());
        card.setPreferredSize(new Dimension(480, 420));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 16, 8, 16);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;

        JLabel titleLabel = new JLabel("Create a Private Room", SwingConstants.CENTER);
        titleLabel.setFont(UiTheme.FONT_TITLE);
        titleLabel.setForeground(UiTheme.PRIMARY);
        card.add(titleLabel, gbc);

        gbc.gridy++;
        JLabel subtitle = new JLabel("Choose the maximum number of players for this room:", SwingConstants.CENTER);
        subtitle.setFont(UiTheme.FONT_SUBTITLE);
        subtitle.setForeground(UiTheme.TEXT_MUTED);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 16, 16, 16);
        JSeparator sep = new JSeparator();
        sep.setForeground(UiTheme.BORDER_COLOR);
        card.add(sep, gbc);

        // Capacity Spinner Row
        gbc.gridy++;
        gbc.insets = new Insets(8, 16, 4, 16);
        JLabel capacityLabel = new JLabel("Maximum Players (2 to 4):");
        capacityLabel.setFont(UiTheme.FONT_BODY_BOLD);
        capacityLabel.setForeground(UiTheme.TEXT_PRIMARY);
        card.add(capacityLabel, gbc);

        gbc.gridy++;
        SpinnerNumberModel spinnerModel = new SpinnerNumberModel(4, 2, 4, 1);
        capacitySpinner = new JSpinner(spinnerModel);
        capacitySpinner.setFont(UiTheme.FONT_HEADER);
        capacitySpinner.setPreferredSize(new Dimension(400, 38));
        card.add(capacitySpinner, gbc);

        // Error message label
        gbc.gridy++;
        gbc.insets = new Insets(6, 16, 6, 16);
        errorLabel = new JLabel(" ", SwingConstants.CENTER);
        errorLabel.setFont(UiTheme.FONT_SMALL);
        errorLabel.setForeground(UiTheme.DANGER);
        card.add(errorLabel, gbc);

        // Create Button
        gbc.gridy++;
        gbc.insets = new Insets(8, 16, 8, 16);
        createButton = new JButton("Create Room & Enter");
        createButton.setFont(UiTheme.FONT_HEADER);
        createButton.setBackground(UiTheme.PRIMARY);
        createButton.setForeground(Color.WHITE);
        createButton.setFocusPainted(false);
        createButton.setPreferredSize(new Dimension(400, 44));
        createButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        createButton.addActionListener(e -> attemptCreate());
        card.add(createButton, gbc);

        // Back Button
        gbc.gridy++;
        backButton = new JButton("← Back to Lobby");
        backButton.setFont(UiTheme.FONT_BODY);
        backButton.setBackground(Color.WHITE);
        backButton.setForeground(UiTheme.TEXT_MUTED);
        backButton.setFocusPainted(false);
        backButton.setPreferredSize(new Dimension(400, 36));
        backButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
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
        capacitySpinner.setValue(4);
    }

    private void attemptCreate() {
        errorLabel.setText(" ");
        int capacity = (Integer) capacitySpinner.getValue();
        if (capacity < 2 || capacity > 4) {
            errorLabel.setText("Room capacity must be between 2 and 4 players.");
            return;
        }

        setCreatingState(true);
        mainFrame.send(Protocol.CMD_CREATE + Protocol.SEPARATOR + capacity);
    }

    private void setCreatingState(boolean isCreating) {
        this.creating = isCreating;
        createButton.setEnabled(!isCreating);
        backButton.setEnabled(!isCreating);
        capacitySpinner.setEnabled(!isCreating);

        if (isCreating) {
            createButton.setText("Creating Room...");
        } else {
            createButton.setText("Create Room & Enter");
        }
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
            errorLabel.setText(errorMessage);
        }
    }
}
