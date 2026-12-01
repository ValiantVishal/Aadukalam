package com.ludorooms.client;

import com.ludorooms.client.ui.GameBoardPanel;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

public class LocationTest {

    @Test
    public void testAllLocationsHaveValidImages() {
        for (GameLocation loc : GameLocation.values()) {
            assertNotNull(loc.getDisplayName(), "Display name must not be null for " + loc);
            assertNotNull(loc.getResourcePath(), "Resource path must not be null for " + loc);
            assertNotNull(loc.getDescription(), "Description must not be null for " + loc);

            BufferedImage img = loc.getImage();
            assertNotNull(img, "Image resource must load successfully for " + loc.getResourcePath());
            assertTrue(img.getWidth() > 0, "Image width must be > 0 for " + loc);
            assertTrue(img.getHeight() > 0, "Image height must be > 0 for " + loc);

            BufferedImage gameplayImg = loc.getGameplayImage();
            assertNotNull(gameplayImg, "Gameplay image must load successfully for " + loc);
            assertTrue(gameplayImg.getWidth() > 0, "Gameplay image width must be > 0 for " + loc);
            assertTrue(gameplayImg.getHeight() > 0, "Gameplay image height must be > 0 for " + loc);
        }
    }

    @Test
    public void testLocationFromName() {
        assertEquals(GameLocation.CAFE, GameLocation.fromName("CAFE", null));
        assertEquals(GameLocation.CAFE, GameLocation.fromName("cafe", null));
        assertEquals(GameLocation.HOSTEL_ROOM, GameLocation.fromName("Hostel Room", null));
        assertEquals(GameLocation.FOREST, GameLocation.fromName("FOREST", null));
        assertEquals(GameLocation.RESTAURANT, GameLocation.fromName("Restaurant", null));
        assertEquals(GameLocation.CAFE, GameLocation.fromName("INVALID_LOCATION", GameLocation.CAFE));
    }

    @Test
    public void testClientPrefsLocationPersistence() {
        GameLocation original = ClientPrefs.getSelectedLocation();
        try {
            ClientPrefs.setSelectedLocation(GameLocation.HOSTEL_ROOM);
            assertEquals(GameLocation.HOSTEL_ROOM, ClientPrefs.getSelectedLocation());

            ClientPrefs.setSelectedLocation(GameLocation.FOREST);
            assertEquals(GameLocation.FOREST, ClientPrefs.getSelectedLocation());
        } finally {
            ClientPrefs.setSelectedLocation(original);
        }
    }

    @Test
    public void testGameBoardPanelLocationConfiguration() {
        GameBoardPanel panel = new GameBoardPanel();
        assertNotNull(panel.getGameLocation());

        panel.setGameLocation(GameLocation.RESTAURANT);
        assertEquals(GameLocation.RESTAURANT, panel.getGameLocation());

        panel.setGameLocation(GameLocation.CAFE);
        assertEquals(GameLocation.CAFE, panel.getGameLocation());
    }
}
