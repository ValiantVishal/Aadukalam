package com.ludorooms.shared;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * The app's version (the Maven project version, e.g. 1.0.0). Host and players must run the
 * same one: the server refuses other versions and the Join list greys them out.
 */
public final class AppVersion {

    private static final String UNKNOWN = "dev";
    private static final String CURRENT = load();

    private AppVersion() {
    }

    public static String current() {
        return CURRENT;
    }

    // what people see: no -SNAPSHOT
    public static String display(String version) {
        return version == null ? UNKNOWN : version.replace("-SNAPSHOT", "");
    }

    // versions must match exactly ("1.0.0" and "1.0.0-SNAPSHOT" count as the same)
    public static boolean compatible(String a, String b) {
        return a != null && b != null && display(a).equals(display(b));
    }

    private static String load() {
        try (InputStream in = AppVersion.class.getResourceAsStream("version.properties")) {
            if (in == null) {
                return UNKNOWN;
            }
            Properties p = new Properties();
            p.load(in);
            String v = p.getProperty("version", UNKNOWN).trim();
            return v.isEmpty() || v.startsWith("${") ? UNKNOWN : v;
        } catch (IOException e) {
            return UNKNOWN;
        }
    }
}
