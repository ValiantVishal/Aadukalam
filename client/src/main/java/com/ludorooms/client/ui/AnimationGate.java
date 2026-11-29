package com.ludorooms.client.ui;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

/**
 * Game events wait here while something is still animating (the die rolling, a pawn walking or
 * a captured pawn going home), then run in the order they came. So the next turn, and the die
 * moving to the next player, show only once the current turn has visibly finished.
 * EDT only.
 */
final class AnimationGate {

    private final BooleanSupplier busy;
    private final Deque<Runnable> waiting = new ArrayDeque<>();

    AnimationGate(BooleanSupplier busy) {
        this.busy = busy;
    }

    void run(Runnable action) {
        if (busy.getAsBoolean() || !waiting.isEmpty()) {
            waiting.addLast(action);
        } else {
            action.run();
        }
    }

    // an animation ended: run what waited, stopping again if one of them starts a new animation
    void flush() {
        while (!waiting.isEmpty() && !busy.getAsBoolean()) {
            waiting.pollFirst().run();
        }
    }

    void clear() {
        waiting.clear();
    }

    int size() {
        return waiting.size();
    }
}
