package com.ludorooms.shared.game;

/**
 * Represents the four playable colors in Ludo.
 * Each color has a distinct start offset on the 52-cell shared track.
 */
public enum PlayerColor {
    RED(0, "Red", "#EF4444"),
    GREEN(13, "Green", "#10B981"),
    YELLOW(26, "Yellow", "#F59E0B"),
    BLUE(39, "Blue", "#3B82F6");

    private final int startOffset;
    private final String displayName;
    private final String hexColor;

    PlayerColor(int startOffset, String displayName, String hexColor) {
        this.startOffset = startOffset;
        this.displayName = displayName;
        this.hexColor = hexColor;
    }

    public int getStartOffset() {
        return startOffset;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getHexColor() {
        return hexColor;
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
