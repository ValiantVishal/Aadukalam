package com.ludorooms.server.game;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests verifying pure Ludo rules in RuleEngine.
 */
public class RuleEngineTest {

    private RuleEngine ruleEngine;
    private Player redPlayer;
    private Player greenPlayer;
    private List<Player> allPlayers;

    @BeforeEach
    public void setUp() {
        ruleEngine = new RuleEngine();
        redPlayer = new Player("alice", PlayerColor.RED);
        greenPlayer = new Player("bob", PlayerColor.GREEN);
        allPlayers = new ArrayList<>();
        allPlayers.add(redPlayer);
        allPlayers.add(greenPlayer);
    }

    @Test
    public void testLeavingYardNeedsSix() {
        Pawn p0 = redPlayer.getPawns().get(0);
        assertEquals(0, p0.getSteps());
        assertTrue(p0.isInYard());

        // Rolls 1 to 5 cannot leave yard
        for (int roll = 1; roll <= 5; roll++) {
            assertFalse(ruleEngine.isMoveLegal(redPlayer, p0, roll), "Roll " + roll + " should not be legal to leave yard");
            List<Pawn> legalMoves = ruleEngine.getLegalMoves(redPlayer, roll, allPlayers);
            assertFalse(legalMoves.contains(p0));
        }

        // Roll 6 allows leaving yard
        assertTrue(ruleEngine.isMoveLegal(redPlayer, p0, 6));
        List<Pawn> legalMoves = ruleEngine.getLegalMoves(redPlayer, 6, allPlayers);
        assertTrue(legalMoves.contains(p0));

        RuleEngine.MoveResult result = ruleEngine.applyMove(redPlayer, p0, 6, allPlayers);
        assertEquals(1, result.getNewSteps());
        assertEquals(1, p0.getSteps());
        assertFalse(p0.isInYard());
        assertTrue(p0.isOnTrack());
        assertTrue(result.isExtraTurn(), "Rolling a 6 should grant an extra turn");
    }

    @Test
    public void testExactRollRequiredToFinish() {
        Pawn p0 = redPlayer.getPawns().get(0);
        p0.setSteps(55); // In home column, 3 steps away from 58

        // Roll 4 overshoots 58 (55 + 4 = 59 > 58)
        assertFalse(ruleEngine.isMoveLegal(redPlayer, p0, 4), "Overshoot move should be illegal");

        // Roll 2 moves to 57 (legal)
        assertTrue(ruleEngine.isMoveLegal(redPlayer, p0, 2));

        // Roll 3 exact to 58 (finish!)
        assertTrue(ruleEngine.isMoveLegal(redPlayer, p0, 3));
        RuleEngine.MoveResult result = ruleEngine.applyMove(redPlayer, p0, 3, allPlayers);
        assertEquals(BoardGeometry.STEPS_TO_FINISH, result.getNewSteps());
        assertTrue(p0.isFinished());
        assertTrue(result.isExtraTurn(), "Reaching the finish cell should grant an extra turn");
    }

    @Test
    public void testSafeCellBlocksCapture() {
        // Red pawn at step 1: absolute track index = 0 (Safe start cell)
        Pawn redPawn = redPlayer.getPawns().get(0);
        redPawn.setSteps(1);
        assertEquals(0, redPawn.getAbsoluteTrackIndex());
        assertTrue(BoardGeometry.isSafeCell(0));

        // Green pawn starts at offset 13.
        // To reach track index 0: needs (13 + steps - 1) % 52 == 0
        // (12 + steps) % 52 == 0 -> steps = 40.
        Pawn greenPawn = greenPlayer.getPawns().get(0);
        greenPawn.setSteps(39); // 1 step before track cell 0

        // Green rolls 1 to land on track cell 0
        assertEquals(0, (PlayerColor.GREEN.getStartOffset() + (40 - 1)) % 52);

        RuleEngine.MoveResult result = ruleEngine.applyMove(greenPlayer, greenPawn, 1, allPlayers);
        assertEquals(40, result.getNewSteps());

        // Safe cell should block capture!
        assertTrue(result.getCapturedPawns().isEmpty(), "Safe cell must block capture");
        assertEquals(1, redPawn.getSteps(), "Red pawn should still remain on track cell 0");
    }

    @Test
    public void testCaptureSendsPawnToYardAndGrantsExtraTurn() {
        // Cell 5 is not a safe cell.
        assertFalse(BoardGeometry.isSafeCell(5));

        // Place green pawn on cell 5:
        // Green start offset = 13. To reach cell 5: (12 + steps) % 52 == 5 -> steps = 45.
        // (13 + 45 - 1) = 57 % 52 = 5.
        Pawn greenPawn = greenPlayer.getPawns().get(0);
        greenPawn.setSteps(45);
        assertEquals(5, greenPawn.getAbsoluteTrackIndex());

        // Red pawn at steps = 4 (track cell 3). Rolls 2 to reach steps = 6 (track cell 5).
        Pawn redPawn = redPlayer.getPawns().get(0);
        redPawn.setSteps(4);
        assertEquals(3, redPawn.getAbsoluteTrackIndex());

        // Red rolls 2 -> steps = 6 (track index = (0 + 6 - 1) % 52 = 5)
        RuleEngine.MoveResult result = ruleEngine.applyMove(redPlayer, redPawn, 2, allPlayers);
        assertEquals(6, result.getNewSteps());
        assertEquals(5, redPawn.getAbsoluteTrackIndex());

        // Captured list should contain greenPawn
        assertEquals(1, result.getCapturedPawns().size());
        assertEquals(greenPawn, result.getCapturedPawns().get(0));

        // Green pawn should be sent back to yard
        assertEquals(0, greenPawn.getSteps());
        assertTrue(greenPawn.isInYard());

        // Capturer earns an extra turn even though roll was not a 6!
        assertTrue(result.isExtraTurn(), "Capturing opponent pawn must grant an extra turn");
    }

    @Test
    public void testNoLegalMovesReturnsEmptyList() {
        // All red pawns in yard
        for (Pawn p : redPlayer.getPawns()) {
            assertEquals(0, p.getSteps());
        }

        // Rolling 1..5 gives 0 legal moves
        for (int roll = 1; roll <= 5; roll++) {
            List<Pawn> legalMoves = ruleEngine.getLegalMoves(redPlayer, roll, allPlayers);
            assertTrue(legalMoves.isEmpty(), "Should have no legal moves for roll " + roll);
        }
    }

    @Test
    public void testAllFourPawnsFinishedEndsGame() {
        // Set first 3 pawns to finished (58)
        redPlayer.getPawns().get(0).setSteps(BoardGeometry.STEPS_TO_FINISH);
        redPlayer.getPawns().get(1).setSteps(BoardGeometry.STEPS_TO_FINISH);
        redPlayer.getPawns().get(2).setSteps(BoardGeometry.STEPS_TO_FINISH);

        Pawn lastPawn = redPlayer.getPawns().get(3);
        lastPawn.setSteps(56); // Needs 2 to finish

        assertFalse(redPlayer.hasWon());

        RuleEngine.MoveResult result = ruleEngine.applyMove(redPlayer, lastPawn, 2, allPlayers);
        assertEquals(BoardGeometry.STEPS_TO_FINISH, result.getNewSteps());
        assertTrue(lastPawn.isFinished());
        assertTrue(result.isGameWon(), "Moving all 4 pawns to finish must trigger gameWon");
        assertTrue(redPlayer.hasWon());
    }
}
