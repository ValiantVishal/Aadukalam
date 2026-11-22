package com.ludorooms.client.ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Hands events from the network/audio threads to listeners on the EDT.
 */
public class UiEventBus {

    private static final Logger logger = LoggerFactory.getLogger(UiEventBus.class);
    private final List<UiEventListener> listeners = new CopyOnWriteArrayList<>();

    public void addListener(UiEventListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(UiEventListener listener) {
        listeners.remove(listener);
    }

    public void clearListeners() {
        listeners.clear();
    }

    // runs inline if we're already on the EDT
    public void post(Consumer<UiEventListener> action) {
        if (action == null || listeners.isEmpty()) {
            return;
        }

        if (SwingUtilities.isEventDispatchThread()) {
            dispatchToListeners(action);
        } else {
            SwingUtilities.invokeLater(() -> dispatchToListeners(action));
        }
    }

    private void dispatchToListeners(Consumer<UiEventListener> action) {
        for (UiEventListener listener : listeners) {
            try {
                action.accept(listener);
            } catch (Exception e) {
                logger.error("Error executing UI event listener: {}", e.getMessage(), e);
            }
        }
    }
}
