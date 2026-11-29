package com.ludorooms.client.ui;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;

import static org.junit.jupiter.api.Assertions.*;

class AnimationTimingTest {

    @Test
    void timingsAreSlowerThanBefore() {
        // before: a 700 ms roll and about 85 ms per cell; the roll is now about 1.4 s
        assertEquals(1400, UiTheme.DICE_ROLL_MS);
        assertEquals(1.4, UiTheme.PAWN_HOP_MS / 85.0, 0.05);
        assertTrue(UiTheme.CAPTURE_PAUSE_MS > 0);
    }

    @Test
    void diceTumbleSlowsDownSmoothlyUntilItLands() {
        long previousInterval = 0;
        double previousStrength = Double.MAX_VALUE;
        for (long t = 0; t <= DiceView.LAND_AT; t += 10) {
            long interval = DiceView.faceInterval(t);
            double strength = DiceView.tumbleStrength(t);
            assertTrue(interval >= previousInterval, "faces never speed up again (t=" + t + ")");
            assertTrue(strength <= previousStrength, "shake never grows again (t=" + t + ")");
            // no sudden step like the old 55 ms -> 110 ms switch
            if (t > 0) {
                assertTrue(interval - previousInterval <= 10, "smooth, no jump at t=" + t);
            }
            previousInterval = interval;
            previousStrength = strength;
        }
        assertEquals(1.0, DiceView.tumbleStrength(0), 1e-9);
        assertEquals(0.0, DiceView.tumbleStrength(DiceView.LAND_AT), 1e-9);
        assertTrue(DiceView.faceInterval(DiceView.LAND_AT) > 5 * DiceView.faceInterval(0));
        // a clear slow-down: the last fifth of the tumble shows only a few, slow faces
        assertTrue(DiceView.faceInterval((long) (DiceView.LAND_AT * 0.8)) >= 200);
        assertTrue(DiceView.LAND_AT < UiTheme.DICE_ROLL_MS, "time left for the landing bounce");
    }

    @Test
    void oneHopTakesPawnHopMs() {
        GameBoardPanel.PawnState pawn = new GameBoardPanel.PawnState("RED-0", PlayerColor.RED, 0, 1);
        Point2D.Float next = BoardGeometry.getCoordinates(PlayerColor.RED, 0, 2);
        pawn.waypoints.addLast(next);

        long frame = UiTheme.FRAME_MS;
        long elapsed = 0;
        while (elapsed + frame < UiTheme.PAWN_HOP_MS) {
            GameBoardPanel.walkStep(pawn, frame);
            elapsed += frame;
            assertFalse(pawn.waypoints.isEmpty(), "arrived too early, after " + elapsed + " ms");
        }
        GameBoardPanel.walkStep(pawn, UiTheme.PAWN_HOP_MS - elapsed);
        assertTrue(pawn.waypoints.isEmpty(), "arrives after PAWN_HOP_MS");
        assertEquals(next.x, pawn.animX, 1e-6);
        assertEquals(next.y, pawn.animY, 1e-6);
    }
}
