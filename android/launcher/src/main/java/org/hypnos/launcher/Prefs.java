package org.hypnos.launcher;

import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * The launcher's preferences ("hypnos") read so that a value of the wrong type never ends the process: a file restored
 * from another build, edited by hand, or written by a version that kept a key as something else makes
 * SharedPreferences throw ClassCastException on the read, and the top screen reads its favourites, hidden games and
 * switches while it starts: at every start, the HOME app in a crash loop (docs/gaming-lineage/launcher.md, Fail soft).
 * A value of the wrong type is read as the default, logged, and removed (so the next write puts a good one). A file
 * that doesn't parse is SharedPreferences' own case: it starts empty. tests/java/PrefsTest checks each kind.
 */
final class Prefs {
    /** what a removed value is logged with (App sets it: Log.w under the launcher's tag) */
    static BiConsumer<String, RuntimeException> log = (what, e) -> { };

    /** a copy of the string set at key (to change and store), empty if none or of another type */
    static Set<String> set(SharedPreferences p, String key) {
        try {
            Set<String> s = p.getStringSet(key, null);
            return s == null ? new HashSet<>() : new HashSet<>(s);
        } catch (ClassCastException e) {
            heal(p, key, e);
            return new HashSet<>();
        }
    }

    static boolean bool(SharedPreferences p, String key, boolean def) {
        try { return p.getBoolean(key, def); }
        catch (ClassCastException e) { heal(p, key, e); return def; }
    }

    static String string(SharedPreferences p, String key, String def) {
        try { return p.getString(key, def); }
        catch (ClassCastException e) { heal(p, key, e); return def; }
    }

    static long number(SharedPreferences p, String key, long def) {
        try { return p.getLong(key, def); }
        catch (ClassCastException e) { heal(p, key, e); return def; }
    }

    static int integer(SharedPreferences p, String key, int def) {
        try { return p.getInt(key, def); }
        catch (ClassCastException e) { heal(p, key, e); return def; }
    }

    private static void heal(SharedPreferences p, String key, ClassCastException e) {
        say("the preference " + key + " was of another type: read as its default and removed", e);	// (not shown: a log)
        try { p.edit().remove(key).apply(); } catch (RuntimeException x) { say("and it couldn't be removed", x); }	// (not shown: a log)
    }

    /** logged, never a throw out of a read (a log refused is no reason to end the start) */
    private static void say(String what, RuntimeException e) {
        try { log.accept(what, e); } catch (RuntimeException ignored) { }
    }

    private Prefs() { }
}
