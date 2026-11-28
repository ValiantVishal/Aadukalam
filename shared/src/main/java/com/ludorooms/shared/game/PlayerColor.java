package com.ludorooms.shared.game;

import java.util.List;

/**
 * startOffset is the color's start cell on the 52-cell shared track.
 */
public enum PlayerColor {
    RED(0, "Red"),
    GREEN(13, "Green"),
    YELLOW(26, "Yellow"),
    BLUE(39, "Blue");

    private final int startOffset;
    private final String displayName;

    PlayerColor(int startOffset, String displayName) {
        this.startOffset = startOffset;
        this.displayName = displayName;
    }

    public int getStartOffset() {
        return startOffset;
    }

    public String getDisplayName() {
        return displayName;
    }

    // Colors for a game of this many players, in turn order (clockwise RED, GREEN, YELLOW, BLUE).
    // Two players sit diagonally opposite; three leave blue out; four use all.
    public static List<PlayerColor> seatsFor(int playerCount) {
        return switch (playerCount) {
            case 0 -> List.of();
            case 1 -> List.of(RED);
            case 2 -> List.of(RED, YELLOW);
            case 3 -> List.of(RED, GREEN, YELLOW);
            default -> List.of(RED, GREEN, YELLOW, BLUE);
        };
    }

    public static PlayerColor fromString(String name) {
        if (name == null) {
            return null;
        }
        for (PlayerColor c : values()) {
            if (c.name().equalsIgnoreCase(name.trim())) {
                return c;
            }
        }
        return null;
    }
}
