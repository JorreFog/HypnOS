package org.hypnos.thormenu;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * HypnOS's backup file, shared by every part of HypnOS that has settings (docs/gaming-lineage/backup.md): one JSON
 * file, HypnOS-backup.json, in the games folder (or Download), made and restored from the top screen's options.
 *
 *   {
 *     "format": "hypnos-backup",          what the file is (anything else: not a backup, refused)
 *     "version": 1,                       the format's version: a reader refuses a newer one, calmly
 *     "made": "2026-12-10T18:04:00Z",     when (UTC), for people
 *     "areas": {                          one object per area, by its name; each area's own, read only by it
 *       "home":     { ... },              the top screen: favourites, play times, collections, hidden games, sorts, options
 *       "bottom":   { ... },              the bottom screen's (its agent adds them: BackupFormat.register)
 *       "thormenu": { ... }               the Thor menu's (another app: through its provider, see below)
 *     }
 *   }
 *
 * An area is anything with a name, a save() to JSON values and a restore(data, replace): replace, the area becomes
 * what the file says (what it doesn't name goes back to its default); else merge, the file's added to what is there.
 * An area in the launcher's process registers itself (register); an area in another app answers the launcher's
 * provider calls on content://<its package>.backup (BRIDGE_*: call "backup" gives its object as JSON text under
 * "json", call "restore" takes it with "replace"), guarded by a signature permission. An area that is missing, throws
 * or answers nothing is left out of the file (or out of the restore) and named in the log: never the whole backup lost.
 *
 * Preferences go through prefs() and restorePrefs(): SharedPreferences' values as JSON with their type kept (a string,
 * true or false, a string set as an array, and {"int": n}, {"long": n}, {"float": x}, so a value comes back as the type
 * its reader asks for, never a ClassCastException at the next start).
 *
 * Plain Java (no Android): the host checks it (tests/java BackupTest). Other apps copy this file and Json.java.
 */
final class BackupFormat {
    static final String FORMAT = "hypnos-backup";	// (not shown: the file's kind)
    /** this format's version: 1. A file of a higher one is refused (NEWER), never half read */
    static final int VERSION = 1;
    /** the file's name, in the games folder (or Download) */
    static final String FILE = "HypnOS-backup.json";	// (not shown: a file's name)
    /** larger is not a backup of settings (a few hundred kB for 10000 games' play times): refused before it is read */
    static final long MAX_BYTES = 8L << 20;

    // the keys of the document
    static final String K_FORMAT = "format", K_VERSION = "version", K_MADE = "made", K_AREAS = "areas";	// (not shown: JSON keys)

    // another app's area: its provider, content://<package>.backup, call() only, the launcher the caller
    static final String BRIDGE_SUFFIX = ".backup", BRIDGE_SAVE = "backup", BRIDGE_RESTORE = "restore";	// (not shown: a provider's names)
    static final String BRIDGE_JSON = "json", BRIDGE_REPLACE = "replace";	// (not shown: a Bundle's keys)

    /** one part of HypnOS with settings in the file */
    interface Area {
        /** its object's name under "areas": "home", "bottom", "thormenu" (letters, digits, '-' and '_') */
        String name();
        /** its settings now, as JSON values (Map, List, String, Boolean, Number); null: nothing to save */
        Map<String, Object> save();
        /** the file's object for it; replace: it becomes that, else the file's merged into what is there */
        void restore(Map<String, Object> data, boolean replace);
    }

    private static final List<Area> areas = new ArrayList<>();

    /** an area of this process, in the file from now on (one per name: a second of the same name replaces the first) */
    static synchronized void register(Area a) {
        areas.removeIf(x -> x.name().equals(a.name()));
        areas.add(a);
    }

    /** the areas registered, in their order */
    static synchronized List<Area> areas() { return new ArrayList<>(areas); }

    // ---- the document --------------------------------------------------------------------------------------------------

    /** the file's text for these areas' objects (by name, in order), made at made (an ISO time, UTC) */
    static String write(Map<String, Map<String, Object>> byArea, String made) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put(K_FORMAT, FORMAT);
        doc.put(K_VERSION, VERSION);
        doc.put(K_MADE, made);
        doc.put(K_AREAS, byArea);
        return Json.write(doc);
    }

    /** what a read found: OK, or why it is refused (each said in calm words by the screen that reads it) */
    static final int OK = 0, NOT_BACKUP = 1, NEWER = 2, DAMAGED = 3;

    static final class Read {
        int problem = OK;
        int version;
        String made = "";
        /** each area's object, by name (only objects: anything else under "areas" is skipped) */
        final Map<String, Map<String, Object>> areas = new LinkedHashMap<>();
    }

    /** the file's text read: its areas, or the problem (not JSON: DAMAGED; JSON but not ours: NOT_BACKUP; NEWER) */
    static Read read(String text) {
        Read r = new Read();
        Object doc;
        try { doc = Json.parse(text); }
        catch (Json.Bad e) { r.problem = DAMAGED; return r; }
        Map<String, Object> m = object(doc);
        if (m == null || !FORMAT.equals(m.get(K_FORMAT))) { r.problem = NOT_BACKUP; return r; }
        Object v = m.get(K_VERSION);
        if (!(v instanceof Long) || (Long) v < 1) { r.problem = DAMAGED; return r; }
        if ((Long) v > VERSION) { r.problem = NEWER; r.version = (int) Math.min(Integer.MAX_VALUE, (Long) v); return r; }
        r.version = (int) (long) (Long) v;
        if (m.get(K_MADE) instanceof String) r.made = (String) m.get(K_MADE);
        Map<String, Object> as = object(m.get(K_AREAS));
        if (as == null) { r.problem = DAMAGED; return r; }
        for (Map.Entry<String, Object> e : as.entrySet()) {
            Map<String, Object> a = object(e.getValue());
            if (a != null) r.areas.put(e.getKey(), a);
        }
        return r;
    }

    /** v as a JSON object, or null */
    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object v) { return v instanceof Map ? (Map<String, Object>) v : null; }

    /** v as a list of strings (other items left out), or an empty list */
    static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof Collection) for (Object o : (Collection<?>) v) if (o instanceof String) out.add((String) o);
        return out;
    }

    /** v as a whole number, or def */
    static long number(Object v, long def) { return v instanceof Long ? (Long) v : v instanceof Double ? (long) (double) (Double) v : def; }

    // ---- preferences ------------------------------------------------------------------------------------------------

    private static final String T_INT = "int", T_LONG = "long", T_FLOAT = "float";	// (not shown: JSON keys)

    /** a preference's value as JSON (its type kept), or null for a type preferences don't hold */
    static Object encode(Object pref) {
        if (pref instanceof String || pref instanceof Boolean) return pref;
        if (pref instanceof Set) return new ArrayList<>(new TreeSet<>(strings(pref)));
        Map<String, Object> typed = new LinkedHashMap<>();
        if (pref instanceof Integer) typed.put(T_INT, (long) (Integer) pref);
        else if (pref instanceof Long) typed.put(T_LONG, pref);
        else if (pref instanceof Float) typed.put(T_FLOAT, pref);
        else return null;
        return typed;
    }

    /** a JSON value as a preference's: String, Boolean, Set<String>, Integer, Long, Float; null: not one */
    static Object decode(Object json) {
        if (json instanceof String || json instanceof Boolean) return json;
        if (json instanceof List) return new TreeSet<>(strings(json));
        Map<String, Object> m = object(json);
        if (m == null || m.size() != 1) return null;
        Object v = m.values().iterator().next();
        if (!(v instanceof Number)) return null;
        if (m.containsKey(T_INT)) return v instanceof Long && (Long) v == (int) (long) (Long) v ? (Integer) (int) (long) (Long) v : null;
        if (m.containsKey(T_LONG)) return v instanceof Long ? v : null;
        if (m.containsKey(T_FLOAT)) return ((Number) v).floatValue();
        return null;
    }

    /** the preferences (SharedPreferences.getAll()) that keep accepts, as a JSON object, keys in order */
    static Map<String, Object> prefs(Map<String, ?> all, Predicate<String> keep) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : new TreeSet<>(all.keySet())) {
            if (!keep.test(k)) continue;
            Object v = encode(all.get(k));
            if (v != null) out.put(k, v);
        }
        return out;
    }

    /** where restorePrefs writes (an Android SharedPreferences.Editor, a map in the checks) */
    interface Sink {
        /** value: a String, Boolean, Set<String>, Integer, Long or Float */
        void put(String key, Object value);
        void remove(String key);
    }

    /**
     * saved (a prefs() object) into the preferences, whose values now are now; only keys keep accepts are touched.
     * replace: the kept keys become the file's (one it doesn't name is removed). Merge: the file's values set over
     * what is there, string sets joined (a favourite of either kept), keys the file doesn't name left as they are.
     * Values of a type preferences don't hold are skipped. The number of values written.
     */
    static int restorePrefs(Map<String, Object> saved, Map<String, ?> now, boolean replace, Predicate<String> keep, Sink out) {
        int n = 0;
        if (replace) for (String k : now.keySet()) if (keep.test(k) && !saved.containsKey(k)) out.remove(k);
        for (Map.Entry<String, Object> e : saved.entrySet()) {
            String k = e.getKey();
            if (!keep.test(k)) continue;
            Object v = decode(e.getValue());
            if (v == null) continue;
            if (!replace && v instanceof Set && now.get(k) instanceof Set) {
                Set<String> joined = new TreeSet<>(strings(now.get(k)));
                joined.addAll(strings(v));
                v = joined;
            }
            out.put(k, v);
            n++;
        }
        return n;
    }

    // ---- the file ---------------------------------------------------------------------------------------------------

    /** text written to f whole or not at all: a temporary beside it, synced, then renamed over it */
    static void save(File f, String text) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(text.getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new IOException("couldn't rename " + tmp + " to " + f);	// (not shown: an exception's words, logged)
        }
    }

    /** f's text (UTF-8); larger than MAX_BYTES: an IOException, nothing read past it */
    static String load(File f) throws IOException {
        if (f.length() > MAX_BYTES) throw new IOException(f + " is too large for a backup");	// (not shown: an exception's words, logged)
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int r; (r = in.read(buf)) > 0;) {
                b.write(buf, 0, r);
                if (b.size() > MAX_BYTES) throw new IOException(f + " is too large for a backup");	// (not shown: an exception's words, logged)
            }
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private BackupFormat() { }
}
