package com.ludorooms.client.ui;

import com.ludorooms.shared.AppIcon;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Image;

import static org.junit.jupiter.api.Assertions.*;

class HeaderBrandTest {

    @Test
    @DisplayName("The header names the game after its host")
    void gameName() {
        assertEquals("Vishal's game", HeaderBrand.gameNameFor("Vishal"));
        assertEquals(" ", HeaderBrand.gameNameFor(null));
        assertEquals(" ", HeaderBrand.gameNameFor(""));
    }

    @Test
    @DisplayName("The header logo is the app icon at 28 px, and 56 px for scaled displays")
    void logoSizes() {
        Image logo = AppIcon.image(HeaderBrand.LOGO_SIZE);
        assertNotNull(logo);
        assertEquals(28, logo.getWidth(null));
        assertEquals(56, AppIcon.image(56).getHeight(null));
    }
}
