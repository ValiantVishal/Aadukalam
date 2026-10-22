package com.ludorooms.server.game;

import com.ludorooms.shared.game.PlayerColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents a player in an active Ludo game, controlling 4 pawns of an assigned color.
 */
public class Player {

    private final String nickname;
    private final PlayerColor color;
    private final List<Pawn> pawns = new ArrayList<>();

    public Player(String nickname, PlayerColor color) {
        this.nickname = nickname;
        this.color = color;
        for (int i = 0; i < 4; i++) {
            pawns.add(new Pawn(color, i));
        }
    }

    public String getNickname() {
        return nickname;
    }

    public PlayerColor getColor() {
        return color;
    }

    public List<Pawn> getPawns() {
        return Collections.unmodifiableList(pawns);
    }

    public Pawn getPawn(String pawnId) {
        if (pawnId == null) {
            return null;
        }
        for (Pawn p : pawns) {
            if (p.getId().equalsIgnoreCase(pawnId.trim())) {
                return p;
            }
        }
        return null;
    }

    public int getFinishedCount() {
        int count = 0;
        for (Pawn p : pawns) {
            if (p.isFinished()) {
                count++;
            }
        }
        return count;
    }

    public boolean hasWon() {
        return getFinishedCount() == 4;
    }

    @Override
    public String toString() {
        return nickname + " (" + color + ", finished=" + getFinishedCount() + "/4)";
    }
}
