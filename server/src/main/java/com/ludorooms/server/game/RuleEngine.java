package com.ludorooms.server.game;

import com.ludorooms.shared.game.BoardGeometry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ludo rules only, no networking or timers, so it's easy to unit test.
 */
public class RuleEngine {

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

    public boolean isMoveLegal(Player player, Pawn pawn, int roll) {
        if (pawn == null || roll < 1 || roll > 6) {
            return false;
        }

        if (pawn.isFinished()) {
            return false;
        }

        // need a 6 to leave the yard
        if (pawn.isInYard()) {
            return roll == 6;
        }

        // can't overshoot the finish
        int targetSteps = pawn.getSteps() + roll;
        return targetSteps <= BoardGeometry.STEPS_TO_FINISH;
    }

    public MoveResult applyMove(Player player, Pawn pawn, int roll, List<Player> allPlayers) {
        if (!isMoveLegal(player, pawn, roll)) {
            throw new IllegalArgumentException("Illegal move for pawn " + (pawn != null ? pawn.getId() : "null") + " with roll " + roll);
        }

        int oldSteps = pawn.getSteps();
        int newSteps;

        if (pawn.isInYard()) {
            // leaving the yard always lands on the start cell
            newSteps = 1;
        } else {
            newSteps = oldSteps + roll;
        }

        pawn.setSteps(newSteps);

        List<Pawn> captured = new ArrayList<>();

        // captures only happen on the shared track
        if (pawn.isOnTrack()) {
            int trackIndex = pawn.getAbsoluteTrackIndex();

            if (!BoardGeometry.isSafeCell(trackIndex) && allPlayers != null) {
                for (Player opponent : allPlayers) {
                    if (opponent.equals(player)) {
                        continue;
                    }
                    for (Pawn oppPawn : opponent.getPawns()) {
                        if (oppPawn.isOnTrack() && oppPawn.getAbsoluteTrackIndex() == trackIndex) {
                            // send it back to the yard
                            oppPawn.setSteps(0);
                            captured.add(oppPawn);
                        }
                    }
                }
            }
        }

        // extra turn for a 6, a capture, or getting a pawn home
        boolean extraTurn = (roll == 6) || !captured.isEmpty() || (newSteps == BoardGeometry.STEPS_TO_FINISH);
        boolean gameWon = player.hasWon();

        return new MoveResult(pawn, oldSteps, newSteps, captured, extraTurn, gameWon);
    }
}
