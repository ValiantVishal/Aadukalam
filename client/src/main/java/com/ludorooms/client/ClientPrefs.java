package com.ludorooms.client;

import java.util.prefs.Preferences;

/**
 * Small settings remembered between launches (java.util.prefs, per OS user).
 */
public final class ClientPrefs {

    private static final Preferences PREFS = Preferences.userNodeForPackage(ClientPrefs.class);

    private static final String KEY_SOUND_ON = "sound.on";
    private static final String KEY_HOST = "last.host";
    private static final String KEY_PORT = "last.port";
    private static final String KEY_NICKNAME = "last.nickname";
    private static final String KEY_REDUCE_MOTION = "reduce.motion";

    // read every animation frame, so cached
    private static volatile boolean reduceMotion = PREFS.getBoolean(KEY_REDUCE_MOTION, false);

    private ClientPrefs() {
    }

    public static boolean isSoundOn() {
        return PREFS.getBoolean(KEY_SOUND_ON, true);
    }

    public static void setSoundOn(boolean on) {
        PREFS.putBoolean(KEY_SOUND_ON, on);
    }

    // Reduce motion: no dice tumble, no yard pulse, pawns slide instead of hopping, no message fades
    public static boolean isReduceMotion() {
        return reduceMotion;
    }

    public static void setReduceMotion(boolean on) {
        reduceMotion = on;
        PREFS.putBoolean(KEY_REDUCE_MOTION, on);
    }

    // last server and nickname that connected successfully; the defaults come from config.properties
    public static String getLastHost(String fallback) {
        return PREFS.get(KEY_HOST, fallback);
    }

    public static int getLastPort(int fallback) {
        return PREFS.getInt(KEY_PORT, fallback);
    }

    public static String getLastNickname() {
        return PREFS.get(KEY_NICKNAME, "");
    }

    public static void saveLastNickname(String nickname) {
        PREFS.put(KEY_NICKNAME, nickname);
    }

    public static void saveLastConnection(String host, int port, String nickname) {
        PREFS.put(KEY_HOST, host);
        PREFS.putInt(KEY_PORT, port);
        PREFS.put(KEY_NICKNAME, nickname);
    }
}
