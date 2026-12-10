package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * The Thor menu's area of HypnOS's backup file (docs/gaming-lineage/backup.md; "thormenu" under "areas"):
 *
 *   {
 *     "version": 1,
 *     "prefs":    { "dnd_mode": {"int": 2}, "hud": {"int": 1}, "profile.<pkg>": "dim=on hud=full", ... },
 *     "profiles": { "<pkg>": "perf=performance gpuboost=off fan=max fps=120", ... },   hwd's half of each game's profile
 *     "charge_limit": 80                                                              hwd's CHARGE LIMIT (0: none)
 *   }
 *
 * prefs: the menu's own settings that are the player's (KEEP: the in-game strip's mode, Do not disturb's, each game's
 * half kept here). Never the device's or the moment's: the owner's values recorded while a profile holds (own_*), the
 * zen rule's id. profiles and charge_limit are hypnos-hwd's, read with
 * PROFILE GET / CHARGE and put back with PROFILE SET / CHARGE LIMIT.
 *
 * A backup is a file a person can edit, so nothing read from it reaches hwd's line protocol unchecked: a package is
 * a package name, a key one of a profile's keys, a value one word (lines()). Pure Java: tested on the host.
 */
final class ThorBackup {
    private ThorBackup() { }

    static final String AREA = "thormenu";	// (not shown: the area's name in the file)
    static final long VERSION = 1;
    static final String K_VERSION = "version", K_PREFS = "prefs", K_PROFILES = "profiles", K_CHARGE = "charge_limit";	// (not shown: JSON keys)

    /** the menu's preferences that travel in the file (the player's settings; never the device's or the moment's) */
    static final String[] PREFS = { "hud", Dnd.PREF_MODE };
    static final Predicate<String> KEEP = k -> {
        if (k.startsWith(Profiles.STORE)) return pkg(k.substring(Profiles.STORE.length()));
        for (String p : PREFS) if (p.equals(k)) return true;
        return false;
    };

    /** a package name as Android writes one (letters, digits, '_' and '.'; no space, '=' or newline) */
    static boolean pkg(String s) {
        if (s == null || s.isEmpty() || s.length() > 255 || s.equals("none")) return false;
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '.')) return false;
        }
        return true;
    }

    /** one word of a profile's value (letters, digits, '_', '.', ':' and ','; nothing that breaks a line) */
    static boolean word(String s) {
        if (s == null || s.isEmpty() || s.length() > 64) return false;
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == ':' || c == ',' || c == '-')) return false;
        }
        return true;
    }

    /** a profile's hwd keys checked: only GameProfile.hwdKeys' keys, each value one word; null if nothing is left */
    static String profileWords(String text) {
        final Map<String, String> keys = new TreeMap<>(GameProfile.hwdKeys(Options.kv(text == null ? "" : text)));
        final StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : keys.entrySet())
            if (word(e.getValue())) b.append(b.length() > 0 ? " " : "").append(e.getKey()).append('=').append(e.getValue());
        return b.length() == 0 ? null : b.toString();
    }

    /**
     * The area's object: the kept preferences (all: SharedPreferences.getAll()), hwd's profiles (package: PROFILE
     * GET's words; null: hwd didn't answer, left out) and the charge limit (-1: not known, left out).
     */
    static Map<String, Object> save(Map<String, ?> all, Map<String, String> hwdProfiles, int chargeLimit) {
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put(K_VERSION, VERSION);
        m.put(K_PREFS, BackupFormat.prefs(all, KEEP));
        if (hwdProfiles != null) {
            final Map<String, Object> p = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : new TreeMap<>(hwdProfiles).entrySet()) {
                final String w = profileWords(e.getValue());
                if (pkg(e.getKey()) && w != null) p.put(e.getKey(), w);
            }
            m.put(K_PROFILES, p);
        }
        if (chargeLimit >= 0) m.put(K_CHARGE, (long) chargeLimit);
        return m;
    }

    /**
     * The lines to hypnos-hwd that put a file's area back: each game's profile (PROFILE SET), the charge limit
     * (CHARGE LIMIT). replace: a profile hwd has (have) that the file doesn't name is cleared. A package, key or value
     * that isn't one is left out (an edited file can't put a second command on a line).
     */
    static List<String> lines(Map<String, Object> area, boolean replace, List<String> have) {
        final List<String> l = new ArrayList<>();
        final Map<String, Object> p = BackupFormat.object(area.get(K_PROFILES));
        if (p != null) {
            if (replace && have != null) for (String pkg : have) if (pkg(pkg) && !p.containsKey(pkg)) l.add("PROFILE CLEAR " + pkg);
            for (Map.Entry<String, Object> e : new TreeMap<>(p).entrySet()) {
                if (!pkg(e.getKey()) || !(e.getValue() instanceof String)) continue;
                final String w = profileWords((String) e.getValue());
                if (w != null) l.add("PROFILE SET " + e.getKey() + " " + w);
            }
        }
        if (area.containsKey(K_CHARGE)) {
            final long c = BackupFormat.number(area.get(K_CHARGE), -1);
            if (c == 0 || c >= 100) l.add("CHARGE LIMIT off");
            else if (c >= 50) l.add("CHARGE LIMIT " + c);
        }
        return l;
    }

    /** the area's version can be read (a newer one is refused, calmly: nothing restored) */
    static boolean readable(Map<String, Object> area) {
        final long v = BackupFormat.number(area.get(K_VERSION), 1);
        return v >= 1 && v <= VERSION;
    }
}
