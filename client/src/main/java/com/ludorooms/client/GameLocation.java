package com.ludorooms.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * Available 3D-styled gameplay environments/locations.
 * Each location has a background image featuring a central table on which the Ludo board is placed.
 */
public enum GameLocation {
    CAFE("Cafe", "/locations/cafe.jpg", "/locations/cafe_bg.jpg", "Cozy Coffeehouse Table", 0.60f, 0.84f, 44f),
    HOSTEL_ROOM("Hostel Room", "/locations/hostel.jpg", "/locations/hostel_bg.jpg", "Late Night Study Desk", 0.65f, 0.78f, 50f),
    FOREST("Forest", "/locations/forest.jpg", "/locations/forest_bg.jpg", "Nature Picnic Table", 0.62f, 0.72f, 52f),
    RESTAURANT("Restaurant", "/locations/restaurant.jpg", "/locations/restaurant_bg.jpg", "Classic Diner Booth Table", 0.64f, 0.80f, 48f);

    private static final Logger logger = LoggerFactory.getLogger(GameLocation.class);

    private final String displayName;
    private final String resourcePath;
    private final String gameplayResourcePath;
    private final String description;
    private final float boardCenterY;
    private final float boardScale;
    private final float boardTiltDeg;
    private BufferedImage cachedImage;
    private BufferedImage cachedGameplayImage;

    GameLocation(String displayName, String resourcePath, String gameplayResourcePath,
                 String description, float boardCenterY, float boardScale, float boardTiltDeg) {
        this.displayName = displayName;
        this.resourcePath = resourcePath;
        this.gameplayResourcePath = gameplayResourcePath;
        this.description = description;
        this.boardCenterY = boardCenterY;
        this.boardScale = boardScale;
        this.boardTiltDeg = boardTiltDeg;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getResourcePath() {
        return resourcePath;
    }

    public String getDescription() {
        return description;
    }

    public float getBoardCenterY() {
        return boardCenterY;
    }

    public float getBoardScale() {
        return boardScale;
    }

    public float getBoardTiltDeg() {
        return boardTiltDeg;
    }

    /**
     * Loads and caches the selection-screen image for this location.
     * Returns null if the image cannot be loaded.
     */
    public synchronized BufferedImage getImage() {
        if (cachedImage == null) {
            cachedImage = loadResource(resourcePath);
        }
        return cachedImage;
    }

    /**
     * Loads and caches the clean, text-free tabletop backdrop used during gameplay.
     * Falls back to {@link #getImage()} if unavailable.
     */
    public synchronized BufferedImage getGameplayImage() {
        if (cachedGameplayImage == null) {
            cachedGameplayImage = loadResource(gameplayResourcePath);
            if (cachedGameplayImage == null) {
                cachedGameplayImage = getImage();
            }
        }
        return cachedGameplayImage;
    }

    private BufferedImage loadResource(String path) {
        try (InputStream in = GameLocation.class.getResourceAsStream(path)) {
            if (in != null) {
                return ImageIO.read(in);
            }
            logger.warn("Location resource not found: {}", path);
        } catch (IOException e) {
            logger.error("Failed to load location image {}: {}", path, e.getMessage());
        }
        return null;
    }

    public static GameLocation fromName(String name, GameLocation fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        for (GameLocation loc : values()) {
            if (loc.name().equalsIgnoreCase(name) || loc.displayName.equalsIgnoreCase(name)) {
                return loc;
            }
        }
        return fallback;
    }
}
