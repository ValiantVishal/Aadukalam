package com.ludorooms.shared;

import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlayerColorTest {

    @Test
    @DisplayName("Seats by player count: 2 diagonal, 3 without blue, 4 all, always clockwise")
    void testSeatsFor() {
        assertEquals(List.of(PlayerColor.RED, PlayerColor.YELLOW), PlayerColor.seatsFor(2));
        assertEquals(List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW), PlayerColor.seatsFor(3));
        assertEquals(List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE), PlayerColor.seatsFor(4));
        assertEquals(4, PlayerColor.seatsFor(8).size());
        // seats are always in board order, so turn order is clockwise
        for (int n = 1; n <= 4; n++) {
            List<PlayerColor> seats = PlayerColor.seatsFor(n);
            for (int i = 1; i < seats.size(); i++) {
                assertTrue(seats.get(i - 1).ordinal() < seats.get(i).ordinal());
            }
        }
    }
}
