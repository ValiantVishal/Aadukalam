package com.ludorooms.client;

import java.util.prefs.Preferences;

/**
 * Small settings remembered between launches (java.util.prefs, per OS user).
 */
public final class ClientPrefs {

    private static final Preferences PREFS = Preferences.userNodeForPackage(ClientPrefs.class);

    private static final String KEY_SOUND_ON = "sound.on";

    private ClientPrefs() {
    }

    public static boolean isSoundOn() {
        return PREFS.getBoolean(KEY_SOUND_ON, true);
    }

    public static void setSoundOn(boolean on) {
        PREFS.putBoolean(KEY_SOUND_ON, on);
    }
}
