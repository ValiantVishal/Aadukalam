package com.ludorooms.server.game;

import com.ludorooms.shared.game.BoardGeometry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure rule evaluation engine for Ludo.
 * Implements movement, yard exits, exact-roll finishes, safe cells, captures,
 * extra-turn rewards, and win conditions.
 */
public class RuleEngine {

    /**
     * Result of executing a legal move on a pawn.
     */
    public static class MoveResult {
        private final Pawn movedPawn;
        private final int oldSteps;
        private final int newSteps;
        private final List<Pawn> capturedPawns;
        private final boolean extraTurn;
        private final boolean gameWon;

        public MoveResult(Pawn movedPawn, int oldSteps, int newSteps, List<Pawn> capturedPawns, boolean extraTurn, boolean gameWon) {
            this.movedPawn = movedPawn;
            this.oldSteps = oldSteps;
            this.newSteps = newSteps;
            this.capturedPawns = (capturedPawns != null) ? Collections.unmodifiableList(capturedPawns) : Collections.emptyList();
            this.extraTurn = extraTurn;
            this.gameWon = gameWon;
        }

        public Pawn getMovedPawn() {
            return movedPawn;
        }

        public int getOldSteps() {
            return oldSteps;
        }

        public int getNewSteps() {
            return newSteps;
        }

        public List<Pawn> getCapturedPawns() {
            return capturedPawns;
        }

        public boolean isExtraTurn() {
            return extraTurn;
        }

        public boolean isGameWon() {
            return gameWon;
        }
    }

    /**
     * Determines all legal pawns the player can move given the current roll.
     */
    public List<Pawn> getLegalMoves(Player player, int roll, List<Player> allPlayers) {
        if (player == null || roll < 1 || roll > 6) {
            return Collections.emptyList();
        }

        List<Pawn> legalPawns = new ArrayList<>();
        for (Pawn pawn : player.getPawns()) {
            if (isMoveLegal(player, pawn, roll)) {
                legalPawns.add(pawn);
            }
        }
        return legalPawns;
    }

    /**
     * Checks if moving a specific pawn by the rolled amount is a valid move.
     */
    public boolean isMoveLegal(Player player, Pawn pawn, int roll) {
        if (pawn == null || roll < 1 || roll > 6) {
            return false;
        }

        // Already finished pawns cannot move
        if (pawn.isFinished()) {
            return false;
        }

        // Pawns in yard require an exact roll of 6 to enter the track
        if (pawn.isInYard()) {
            return roll == 6;
        }

        // Exact roll required to reach or enter the finish square (steps 58)
        int targetSteps = pawn.getSteps() + roll;
        return targetSteps <= BoardGeometry.STEPS_TO_FINISH;
    }

    /**
     * Executes a move on the target pawn, evaluates captures, updates steps,
     * and calculates extra turn and win conditions.
     */
    public MoveResult applyMove(Player player, Pawn pawn, int roll, List<Player> allPlayers) {
        if (!isMoveLegal(player, pawn, roll)) {
            throw new IllegalArgumentException("Illegal move for pawn " + (pawn != null ? pawn.getId() : "null") + " with roll " + roll);
        }

        int oldSteps = pawn.getSteps();
        int newSteps;

        if (pawn.isInYard()) {
            // Roll 6 brings pawn out of yard to start cell (steps = 1)
            newSteps = 1;
        } else {
            newSteps = oldSteps + roll;
        }

        pawn.setSteps(newSteps);

        List<Pawn> captured = new ArrayList<>();

        // Capture check applies only on shared track cells (1..51)
        if (pawn.isOnTrack()) {
            int trackIndex = pawn.getAbsoluteTrackIndex();

            // Safe cells prevent any captures
            if (!BoardGeometry.isSafeCell(trackIndex) && allPlayers != null) {
                for (Player opponent : allPlayers) {
                    if (opponent.equals(player)) {
                        continue;
                    }
                    for (Pawn oppPawn : opponent.getPawns()) {
                        if (oppPawn.isOnTrack() && oppPawn.getAbsoluteTrackIndex() == trackIndex) {
                            // Capture opponent pawn! Return to yard (steps = 0)
                            oppPawn.setSteps(0);
                            captured.add(oppPawn);
                        }
                    }
                }
            }
        }

        // An extra turn is granted if:
        // 1. Rolled a 6
        // 2. Captured at least one opponent pawn
        // 3. Reached the finish cell (newSteps == 58)
        boolean extraTurn = (roll == 6) || !captured.isEmpty() || (newSteps == BoardGeometry.STEPS_TO_FINISH);
        boolean gameWon = player.hasWon();

        return new MoveResult(pawn, oldSteps, newSteps, captured, extraTurn, gameWon);
    }
}
