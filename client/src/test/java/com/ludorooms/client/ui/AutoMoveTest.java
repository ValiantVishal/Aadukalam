package com.ludorooms.client.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutoMoveTest {

    @Test
    void movesTheOnlyLegalPawnOnMyTurn() {
        assertEquals("RED-2", GamePanel.autoMovePawn(true, false, List.of("RED-2")));
    }

    @Test
    void leavesTheChoiceToThePlayerWhenSeveralPawnsCanMove() {
        assertNull(GamePanel.autoMovePawn(true, false, List.of("RED-0", "RED-2")));
    }

    @Test
    void doesNothingWithoutAMove() {
        assertNull(GamePanel.autoMovePawn(true, false, List.of()));
    }

    @Test
    void neverMovesForSomeoneElse() {
        // VALID_MOVES goes to everyone in the room
        assertNull(GamePanel.autoMovePawn(false, false, List.of("GREEN-1")));
    }

    @Test
    void doesNotSendASecondMove() {
        assertNull(GamePanel.autoMovePawn(true, true, List.of("RED-2")));
    }

    @Test
    void delayIsShortAndShorterWithReduceMotion() {
        assertTrue(UiTheme.AUTO_MOVE_DELAY_REDUCED_MS < UiTheme.AUTO_MOVE_DELAY_MS);
        assertTrue(UiTheme.AUTO_MOVE_DELAY_MS < 1000, "must not eat noticeably into the 15 s turn");
    }
}
