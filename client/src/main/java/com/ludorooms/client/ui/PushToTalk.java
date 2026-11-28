package com.ludorooms.client.ui;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;

/**
 * Hold Space to talk in the waiting room and game screens. Ignored while typing in a text field.
 * If the mic is already latched on with the Mic button, Space does nothing.
 */
final class PushToTalk implements KeyEventDispatcher {

    // key auto-repeat can send release+press pairs while the key is held, so wait a bit before letting go
    private static final int RELEASE_DEBOUNCE_MS = 80;

    private final MainFrame frame;
    private final Timer releaseTimer;
    private boolean holding = false;

    PushToTalk(MainFrame frame) {
        this.frame = frame;
        this.releaseTimer = new Timer(RELEASE_DEBOUNCE_MS, e -> release());
        this.releaseTimer.setRepeats(false);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.VK_SPACE && e.getKeyChar() != ' ') {
            return false;
        }
        if (e.getModifiersEx() != 0 || !appliesTo(e.getComponent())) {
            return false;
        }

        switch (e.getID()) {
            case KeyEvent.KEY_PRESSED -> {
                releaseTimer.stop();
                if (!holding && !frame.isMicOn() && frame.getVoiceStatus().canTalk()) {
                    holding = true;
                    frame.setMicOn(true);
                }
            }
            case KeyEvent.KEY_RELEASED -> {
                if (holding) {
                    releaseTimer.restart();
                }
            }
            default -> {
                // KEY_TYPED: swallow it too
            }
        }
        // consume so a focused button isn't "clicked" by Space
        return true;
    }

    // window lost focus or we left the room while Space was held
    void cancel() {
        releaseTimer.stop();
        if (holding) {
            release();
        }
    }

    private void release() {
        holding = false;
        frame.setMicOn(false);
    }

    private boolean appliesTo(Component source) {
        String card = frame.getCurrentCard();
        if (!MainFrame.CARD_WAITING.equals(card) && !MainFrame.CARD_GAME.equals(card)) {
            return false;
        }
        // only in the main window, not in dialogs
        if (source == null || (source != frame && SwingUtilities.getWindowAncestor(source) != frame)) {
            return false;
        }
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return !(focus instanceof JTextComponent);
    }
}
