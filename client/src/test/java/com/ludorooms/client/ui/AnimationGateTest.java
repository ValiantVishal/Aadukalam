package com.ludorooms.client.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnimationGateTest {

    private boolean diceRolling = false;
    private boolean pawnMoving = false;
    private final List<String> shown = new ArrayList<>();
    private final AnimationGate gate = new AnimationGate(() -> diceRolling || pawnMoving);

    @Test
    void runsAtOnceWhenNothingAnimates() {
        gate.run(() -> shown.add("chat notice"));
        assertEquals(List.of("chat notice"), shown);
    }

    @Test
    void nextTurnWaitsForTheDieAndThenThePawnWalk() {
        // DICE_RESULT, PAWN_MOVED and TURN_CHANGED arrive together (the server's auto-move)
        gate.run(() -> { shown.add("roll"); diceRolling = true; });
        gate.run(() -> { shown.add("pawn moves"); pawnMoving = true; });
        gate.run(() -> shown.add("turn changed"));
        assertEquals(List.of("roll"), shown);

        diceRolling = false;
        gate.flush(); // the die landed
        assertEquals(List.of("roll", "pawn moves"), shown, "the die stays while the pawn walks");

        pawnMoving = false;
        gate.flush(); // the pawn arrived
        assertEquals(List.of("roll", "pawn moves", "turn changed"), shown);
    }

    @Test
    void captureSlideBackAlsoHoldsTheNextTurn() {
        gate.run(() -> { shown.add("pawn moves"); pawnMoving = true; });
        gate.run(() -> { shown.add("captured"); pawnMoving = true; });
        gate.run(() -> shown.add("turn changed"));

        pawnMoving = false;
        gate.flush(); // capturer landed; the captured pawn now pauses and slides home
        assertEquals(List.of("pawn moves", "captured"), shown);

        pawnMoving = false;
        gate.flush();
        assertEquals(List.of("pawn moves", "captured", "turn changed"), shown);
    }

    @Test
    void laterEventsKeepTheirOrderEvenIfTheAnimationEndedInBetween() {
        pawnMoving = true;
        gate.run(() -> shown.add("first"));
        pawnMoving = false; // ended, but flush hasn't run yet
        gate.run(() -> shown.add("second"));
        assertEquals(List.of(), shown, "never jumps the queue");
        gate.flush();
        assertEquals(List.of("first", "second"), shown);
    }

    @Test
    void newMatchDropsWhatWaited() {
        diceRolling = true;
        gate.run(() -> shown.add("old turn"));
        gate.clear();
        diceRolling = false;
        gate.flush();
        assertTrue(shown.isEmpty());
        assertEquals(0, gate.size());
    }
}
