package org.hypnos.thormenu;

import android.content.SharedPreferences;

/**
 * ThorMenu's preferences read so that a bad file can't stop it. Android's SharedPreferences already reads a file it
 * can't parse as empty; what it does throw on is a key holding another type than asked (ClassCastException: a file
 * from an older ThorMenu, edited by hand, or restored from elsewhere). Here that key is reset (removed), the default
 * used and one line logged under Crash.TAG; the rest of the file is kept. Every preference read in ThorMenu goes
 * through these (tests/host FailSoft checks the sources: no getInt/getBoolean/getString/getFloat on a preferences
 * object anywhere else).
 */
final class Prefs {
    private Prefs() { }

    static int getInt(SharedPreferences p, String key, int def) {
        try { return p.getInt(key, def); } catch (ClassCastException e) { reset(p, key, e); return def; }
    }

    static boolean getBoolean(SharedPreferences p, String key, boolean def) {
        try { return p.getBoolean(key, def); } catch (ClassCastException e) { reset(p, key, e); return def; }
    }

    static String getString(SharedPreferences p, String key, String def) {
        try {
            final String s = p.getString(key, def);
            return s == null ? def : s;
        } catch (ClassCastException e) {
            reset(p, key, e);
            return def;
        }
    }

    static float getFloat(SharedPreferences p, String key, float def) {
        try { return p.getFloat(key, def); } catch (ClassCastException e) { reset(p, key, e); return def; }
    }

    /** the keys that start with prefix (the per-game profiles' store: Profiles); none when the file can't be read */
    static java.util.List<String> keys(SharedPreferences p, String prefix) {
        final java.util.List<String> l = new java.util.ArrayList<>();
        try {
            for (String k : p.getAll().keySet()) if (k.startsWith(prefix)) l.add(k);
        } catch (RuntimeException e) {
            Crash.note("preferences unreadable (" + e.getMessage() + ")");
        }
        return l;
    }

    /** every preference (the backup: ThorBackup picks the ones that travel); none when the file can't be read */
    static java.util.Map<String, ?> all(SharedPreferences p) {
        try {
            return new java.util.HashMap<>(p.getAll());
        } catch (RuntimeException e) {
            Crash.note("preferences unreadable (" + e.getMessage() + ")");
            return new java.util.HashMap<>();
        }
    }

    private static void reset(SharedPreferences p, String key, ClassCastException e) {
        Crash.note("preference " + key + " unreadable (" + e.getMessage() + "): reset to its default");
        try { p.edit().remove(key).apply(); } catch (RuntimeException x) { /* (read-only storage: the default each time) */ }
    }
}
