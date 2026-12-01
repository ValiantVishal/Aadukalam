package com.ludorooms.client;

import java.util.prefs.Preferences;

/**
 * Small settings remembered between launches (java.util.prefs, per OS user).
 */
public final class ClientPrefs {

    private static final Preferences PREFS = initPrefs();

    private static final String KEY_SOUND_ON = "sound.on";
    private static final String KEY_HOST = "last.host";
    private static final String KEY_PORT = "last.port";
    private static final String KEY_NICKNAME = "last.nickname";
    private static final String KEY_REDUCE_MOTION = "reduce.motion";
    private static final String KEY_LOCATION = "selected.location";

    private static Preferences initPrefs() {
        try {
            return Preferences.userNodeForPackage(ClientPrefs.class);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean getBoolean(String key, boolean def) {
        if (PREFS != null) {
            try {
                return PREFS.getBoolean(key, def);
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    private static void putBoolean(String key, boolean val) {
        if (PREFS != null) {
            try {
                PREFS.putBoolean(key, val);
            } catch (Throwable ignored) {
            }
        }
    }

    private static String get(String key, String def) {
        if (PREFS != null) {
            try {
                return PREFS.get(key, def);
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    private static void put(String key, String val) {
        if (PREFS != null) {
            try {
                PREFS.put(key, val);
            } catch (Throwable ignored) {
            }
        }
    }

    private static int getInt(String key, int def) {
        if (PREFS != null) {
            try {
                return PREFS.getInt(key, def);
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    private static void putInt(String key, int val) {
        if (PREFS != null) {
            try {
                PREFS.putInt(key, val);
            } catch (Throwable ignored) {
            }
        }
    }

    // read every animation frame, so cached
    private static volatile boolean reduceMotion = getBoolean(KEY_REDUCE_MOTION, false);
    private static volatile GameLocation selectedLocation = GameLocation.fromName(
            get(KEY_LOCATION, GameLocation.CAFE.name()), GameLocation.CAFE);

    private ClientPrefs() {
    }

    public static GameLocation getSelectedLocation() {
        return selectedLocation;
    }

    public static void setSelectedLocation(GameLocation location) {
        if (location != null) {
            selectedLocation = location;
            put(KEY_LOCATION, location.name());
        }
    }

    public static boolean isSoundOn() {
        return getBoolean(KEY_SOUND_ON, true);
    }

    public static void setSoundOn(boolean on) {
        putBoolean(KEY_SOUND_ON, on);
    }

    // Reduce motion: no dice tumble, no yard pulse, pawns slide instead of hopping, no message fades
    public static boolean isReduceMotion() {
        return reduceMotion;
    }

    public static void setReduceMotion(boolean on) {
        reduceMotion = on;
        putBoolean(KEY_REDUCE_MOTION, on);
    }

    // last server and nickname that connected successfully; the defaults come from config.properties
    public static String getLastHost(String fallback) {
        return get(KEY_HOST, fallback);
    }

    public static int getLastPort(int fallback) {
        return getInt(KEY_PORT, fallback);
    }

    public static String getLastNickname() {
        return get(KEY_NICKNAME, "");
    }

    public static void saveLastNickname(String nickname) {
        put(KEY_NICKNAME, nickname);
    }

    public static void saveLastConnection(String host, int port, String nickname) {
        put(KEY_HOST, host);
        putInt(KEY_PORT, port);
        put(KEY_NICKNAME, nickname);
    }
}
