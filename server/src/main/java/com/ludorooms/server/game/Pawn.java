package com.ludorooms.server.game;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

/**
 * Represents a single Ludo pawn.
 * Each player controls 4 pawns identified as <COLOR>-<INDEX> (e.g. "RED-0" to "RED-3").
 *
 * Steps model:
 * - 0 = in yard
 * - 1..51 = on 52-cell shared track
 * - 52..57 = in color-specific home column (6 cells)
 * - 58 = finished (center triangle)
 */
public class Pawn {

    private final String id;
    private final PlayerColor color;
    private final int index;
    private int steps;

    public Pawn(PlayerColor color, int index) {
        this.color = color;
        this.index = index;
        this.id = color.name() + "-" + index;
        this.steps = 0; // Starts in yard
    }

    public String getId() {
        return id;
    }

    public PlayerColor getColor() {
        return color;
    }

    public int getIndex() {
        return index;
    }

    public int getSteps() {
        return steps;
    }

    public void setSteps(int steps) {
        this.steps = steps;
    }

    public boolean isInYard() {
        return steps == 0;
    }

    public boolean isOnTrack() {
        return steps >= 1 && steps <= 51;
    }

    public boolean isInHomeColumn() {
        return steps >= 52 && steps <= 57;
    }

    public boolean isFinished() {
        return steps >= BoardGeometry.STEPS_TO_FINISH;
    }

    /**
     * Returns the absolute 0..51 cell index on the outer track if this pawn is on the track,
     * or -1 if the pawn is in yard, home column, or finished.
     */
    public int getAbsoluteTrackIndex() {
        if (!isOnTrack()) {
            return -1;
        }
        return BoardGeometry.getAbsoluteTrackIndex(color, steps);
    }

    @Override
    public String toString() {
        return id + "(steps=" + steps + ")";
    }
}
