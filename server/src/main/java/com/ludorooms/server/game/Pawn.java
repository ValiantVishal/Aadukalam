package com.ludorooms.server.game;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

/**
 * Pawn ids are COLOR-index, e.g. RED-0 .. RED-3. The client relies on that format.
 * steps: 0 = yard, 1..51 = shared track, 52..57 = home column, 58 = finished.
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
        this.steps = 0;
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

    // -1 unless the pawn is on the shared track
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
