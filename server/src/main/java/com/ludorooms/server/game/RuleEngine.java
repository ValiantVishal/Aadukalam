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
        private final int newSteps;
        private final List<Pawn> capturedPawns;
        private final boolean extraTurn;
        private final boolean gameWon;

        public MoveResult(int newSteps, List<Pawn> capturedPawns, boolean extraTurn, boolean gameWon) {
            this.newSteps = newSteps;
            this.capturedPawns = (capturedPawns != null) ? Collections.unmodifiableList(capturedPawns) : Collections.emptyList();
            this.extraTurn = extraTurn;
            this.gameWon = gameWon;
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
        if (player == null || roll < 1 || roll > Dice.SIDES) {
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
        if (pawn == null || roll < 1 || roll > Dice.SIDES) {
            return false;
        }

        if (pawn.isFinished()) {
            return false;
        }

        // need a 6 to leave the yard (the start square is safe, so it never blocks)
        if (pawn.isInYard()) {
            return roll == Dice.SIX;
        }

        // can't overshoot the finish
        int targetSteps = pawn.getSteps() + roll;
        if (targetSteps > BoardGeometry.STEPS_TO_FINISH) {
            return false;
        }

        // no sharing with your own token, except on a safe square or in the final home
        return !isBlockedByOwnToken(player, pawn, targetSteps);
    }

    // true when another of this player's tokens already stands on the target square
    // and that square is neither safe (start/star) nor the final home
    private boolean isBlockedByOwnToken(Player player, Pawn pawn, int targetSteps) {
        if (player == null || targetSteps >= BoardGeometry.STEPS_TO_FINISH) {
            return false;
        }
        boolean onTrack = targetSteps <= BoardGeometry.LAST_TRACK_STEP;
        if (onTrack && BoardGeometry.isSafeCell(BoardGeometry.getAbsoluteTrackIndex(player.getColor(), targetSteps))) {
            return false;
        }
        // same colour, same steps = same square (track or home column)
        for (Pawn other : player.getPawns()) {
            if (other != pawn && other.getSteps() == targetSteps) {
                return true;
            }
        }
        return false;
    }

    public MoveResult applyMove(Player player, Pawn pawn, int roll, List<Player> allPlayers) {
        if (!isMoveLegal(player, pawn, roll)) {
            throw new IllegalArgumentException("Illegal move for pawn " + (pawn != null ? pawn.getId() : "null") + " with roll " + roll);
        }

        int newSteps;

        if (pawn.isInYard()) {
            // leaving the yard always lands on the start cell
            newSteps = 1;
        } else {
            newSteps = pawn.getSteps() + roll;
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
        boolean extraTurn = (roll == Dice.SIX) || !captured.isEmpty() || (newSteps == BoardGeometry.STEPS_TO_FINISH);
        boolean gameWon = player.hasWon();

        return new MoveResult(newSteps, captured, extraTurn, gameWon);
    }
}
