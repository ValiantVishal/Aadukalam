package com.ludorooms.shared.game;

import java.awt.geom.Point2D;
import java.util.*;

/**
 * Defines the standard 15x15 Ludo board geometry, cell numbering,
 * start offsets, safe cells, and home columns.
 *
 * Cell numbering scheme:
 * - steps = 0: In Yard (waiting)
 * - steps = 1..51: On the 52-cell shared outer track.
 *     Absolute track index = (color.startOffset + (steps - 1)) % 52
 * - steps = 52..57: Color-specific Home Column (6 cells leading into center)
 * - steps = 58: Finished! (In the center triangle)
 *
 * Safe cells (cannot be captured on):
 * - The 4 start cells: RED (0), GREEN (13), YELLOW (26), BLUE (39)
 * - The 4 star cells: RED star (8), GREEN star (21), YELLOW star (34), BLUE star (47)
 */
public final class BoardGeometry {

    public static final int TRACK_CELL_COUNT = 52;
    public static final int STEPS_TO_FINISH = 58;
    public static final int GRID_SIZE = 15;

    // Safe cell indices on the 52-cell track
    public static final Set<Integer> SAFE_CELLS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(0, 8, 13, 21, 26, 34, 39, 47))
    );

    // Track coordinates on a 15x15 grid (x, y) for cells 0 to 51
    public static final Point2D.Float[] TRACK_COORDINATES = new Point2D.Float[TRACK_CELL_COUNT];

    // Home column coordinates for steps 52 to 57 (index 0 = step 52, index 5 = step 57)
    public static final Map<PlayerColor, Point2D.Float[]> HOME_COLUMNS = new EnumMap<>(PlayerColor.class);

    // Yard pawn coordinates (4 pawn resting spots per color)
    public static final Map<PlayerColor, Point2D.Float[]> YARD_POSITIONS = new EnumMap<>(PlayerColor.class);

    // Finish center coordinates per color (step 58)
    public static final Map<PlayerColor, Point2D.Float> FINISH_POSITIONS = new EnumMap<>(PlayerColor.class);

    static {
        // --- 52 Track Cells ---
        // Top-left arm moving right
        TRACK_COORDINATES[0] = new Point2D.Float(1, 6); // RED start
        TRACK_COORDINATES[1] = new Point2D.Float(2, 6);
        TRACK_COORDINATES[2] = new Point2D.Float(3, 6);
        TRACK_COORDINATES[3] = new Point2D.Float(4, 6);
        TRACK_COORDINATES[4] = new Point2D.Float(5, 6);

        // Top arm moving up
        TRACK_COORDINATES[5] = new Point2D.Float(6, 5);
        TRACK_COORDINATES[6] = new Point2D.Float(6, 4);
        TRACK_COORDINATES[7] = new Point2D.Float(6, 3);
        TRACK_COORDINATES[8] = new Point2D.Float(6, 2); // RED Star
        TRACK_COORDINATES[9] = new Point2D.Float(6, 1);
        TRACK_COORDINATES[10] = new Point2D.Float(6, 0);

        // Top turn
        TRACK_COORDINATES[11] = new Point2D.Float(7, 0);

        // Top arm moving down
        TRACK_COORDINATES[12] = new Point2D.Float(8, 0);
        TRACK_COORDINATES[13] = new Point2D.Float(8, 1); // GREEN start
        TRACK_COORDINATES[14] = new Point2D.Float(8, 2);
        TRACK_COORDINATES[15] = new Point2D.Float(8, 3);
        TRACK_COORDINATES[16] = new Point2D.Float(8, 4);
        TRACK_COORDINATES[17] = new Point2D.Float(8, 5);

        // Right arm moving right
        TRACK_COORDINATES[18] = new Point2D.Float(9, 6);
        TRACK_COORDINATES[19] = new Point2D.Float(10, 6);
        TRACK_COORDINATES[20] = new Point2D.Float(11, 6);
        TRACK_COORDINATES[21] = new Point2D.Float(12, 6); // GREEN Star
        TRACK_COORDINATES[22] = new Point2D.Float(13, 6);
        TRACK_COORDINATES[23] = new Point2D.Float(14, 6);

        // Right turn
        TRACK_COORDINATES[24] = new Point2D.Float(14, 7);

        // Right arm moving left
        TRACK_COORDINATES[25] = new Point2D.Float(14, 8);
        TRACK_COORDINATES[26] = new Point2D.Float(13, 8); // YELLOW start
        TRACK_COORDINATES[27] = new Point2D.Float(12, 8);
        TRACK_COORDINATES[28] = new Point2D.Float(11, 8);
        TRACK_COORDINATES[29] = new Point2D.Float(10, 8);
        TRACK_COORDINATES[30] = new Point2D.Float(9, 8);

        // Bottom arm moving down
        TRACK_COORDINATES[31] = new Point2D.Float(8, 9);
        TRACK_COORDINATES[32] = new Point2D.Float(8, 10);
        TRACK_COORDINATES[33] = new Point2D.Float(8, 11);
        TRACK_COORDINATES[34] = new Point2D.Float(8, 12); // YELLOW Star
        TRACK_COORDINATES[35] = new Point2D.Float(8, 13);
        TRACK_COORDINATES[36] = new Point2D.Float(8, 14);

        // Bottom turn
        TRACK_COORDINATES[37] = new Point2D.Float(7, 14);

        // Bottom arm moving up
        TRACK_COORDINATES[38] = new Point2D.Float(6, 14);
        TRACK_COORDINATES[39] = new Point2D.Float(6, 13); // BLUE start
        TRACK_COORDINATES[40] = new Point2D.Float(6, 12);
        TRACK_COORDINATES[41] = new Point2D.Float(6, 11);
        TRACK_COORDINATES[42] = new Point2D.Float(6, 10);
        TRACK_COORDINATES[43] = new Point2D.Float(6, 9);

        // Left arm moving left
        TRACK_COORDINATES[44] = new Point2D.Float(5, 8);
        TRACK_COORDINATES[45] = new Point2D.Float(4, 8);
        TRACK_COORDINATES[46] = new Point2D.Float(3, 8);
        TRACK_COORDINATES[47] = new Point2D.Float(2, 8); // BLUE Star
        TRACK_COORDINATES[48] = new Point2D.Float(1, 8);
        TRACK_COORDINATES[49] = new Point2D.Float(0, 8);

        // Left turn
        TRACK_COORDINATES[50] = new Point2D.Float(0, 7);
        TRACK_COORDINATES[51] = new Point2D.Float(0, 6);

        // --- Home Columns (Steps 52 to 57) ---
        HOME_COLUMNS.put(PlayerColor.RED, new Point2D.Float[]{
                new Point2D.Float(1, 7), new Point2D.Float(2, 7), new Point2D.Float(3, 7),
                new Point2D.Float(4, 7), new Point2D.Float(5, 7), new Point2D.Float(6, 7)
        });
        HOME_COLUMNS.put(PlayerColor.GREEN, new Point2D.Float[]{
                new Point2D.Float(7, 1), new Point2D.Float(7, 2), new Point2D.Float(7, 3),
                new Point2D.Float(7, 4), new Point2D.Float(7, 5), new Point2D.Float(7, 6)
        });
        HOME_COLUMNS.put(PlayerColor.YELLOW, new Point2D.Float[]{
                new Point2D.Float(13, 7), new Point2D.Float(12, 7), new Point2D.Float(11, 7),
                new Point2D.Float(10, 7), new Point2D.Float(9, 7), new Point2D.Float(8, 7)
        });
        HOME_COLUMNS.put(PlayerColor.BLUE, new Point2D.Float[]{
                new Point2D.Float(7, 13), new Point2D.Float(7, 12), new Point2D.Float(7, 11),
                new Point2D.Float(7, 10), new Point2D.Float(7, 9), new Point2D.Float(7, 8)
        });

        // --- Yard Positions (4 pawn spots per yard) ---
        YARD_POSITIONS.put(PlayerColor.RED, new Point2D.Float[]{
                new Point2D.Float(1.5f, 1.5f), new Point2D.Float(3.5f, 1.5f),
                new Point2D.Float(1.5f, 3.5f), new Point2D.Float(3.5f, 3.5f)
        });
        YARD_POSITIONS.put(PlayerColor.GREEN, new Point2D.Float[]{
                new Point2D.Float(10.5f, 1.5f), new Point2D.Float(12.5f, 1.5f),
                new Point2D.Float(10.5f, 3.5f), new Point2D.Float(12.5f, 3.5f)
        });
        YARD_POSITIONS.put(PlayerColor.YELLOW, new Point2D.Float[]{
                new Point2D.Float(10.5f, 10.5f), new Point2D.Float(12.5f, 10.5f),
                new Point2D.Float(10.5f, 12.5f), new Point2D.Float(12.5f, 12.5f)
        });
        YARD_POSITIONS.put(PlayerColor.BLUE, new Point2D.Float[]{
                new Point2D.Float(1.5f, 10.5f), new Point2D.Float(3.5f, 10.5f),
                new Point2D.Float(1.5f, 12.5f), new Point2D.Float(3.5f, 12.5f)
        });

        // --- Finish Positions (Center Home) ---
        FINISH_POSITIONS.put(PlayerColor.RED, new Point2D.Float(6.7f, 7.0f));
        FINISH_POSITIONS.put(PlayerColor.GREEN, new Point2D.Float(7.0f, 6.7f));
        FINISH_POSITIONS.put(PlayerColor.YELLOW, new Point2D.Float(7.3f, 7.0f));
        FINISH_POSITIONS.put(PlayerColor.BLUE, new Point2D.Float(7.0f, 7.3f));
    }

    private BoardGeometry() {
    }

    /**
     * Converts a pawn's steps (1..51) to its absolute track index on the 52-cell track.
     */
    public static int getAbsoluteTrackIndex(PlayerColor color, int steps) {
        if (steps < 1 || steps > 51) {
            throw new IllegalArgumentException("Steps must be between 1 and 51 for outer track index, got: " + steps);
        }
        return (color.getStartOffset() + (steps - 1)) % TRACK_CELL_COUNT;
    }

    /**
     * Checks if an absolute track index is a safe cell.
     */
    public static boolean isSafeCell(int trackIndex) {
        return SAFE_CELLS.contains(trackIndex);
    }

    /**
     * Gets the grid coordinates (x, y in range 0..14) for a pawn given its color, pawn index (0..3), and steps.
     */
    public static Point2D.Float getCoordinates(PlayerColor color, int pawnIndex, int steps) {
        if (steps <= 0) {
            Point2D.Float[] yardSpots = YARD_POSITIONS.get(color);
            return yardSpots[Math.min(Math.max(pawnIndex, 0), 3)];
        }
        if (steps <= 51) {
            int trackIdx = getAbsoluteTrackIndex(color, steps);
            return TRACK_COORDINATES[trackIdx];
        }
        if (steps <= 57) {
            int colIdx = steps - 52;
            Point2D.Float[] colSpots = HOME_COLUMNS.get(color);
            return colSpots[colIdx];
        }
        return FINISH_POSITIONS.get(color);
    }
}
