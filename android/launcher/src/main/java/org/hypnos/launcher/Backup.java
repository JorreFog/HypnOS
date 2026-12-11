package org.hypnos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * HypnOS's backup on Android (docs/gaming-lineage/backup.md; the file's format is BackupFormat's): the launcher's own
 * area ("home": favourites, hidden games, each shelf's sort, the options, collections, play times), the areas other
 * parts of the launcher register, and the other HypnOS apps' through their providers (BRIDGES), into one file in the
 * games folder, or Download when that can't be written; and back. Everything on a worker thread of its own, the
 * outcome on the main thread. An area that fails is logged and left out; a file that can't be read, isn't a backup or
 * is newer than this HypnOS is said calmly (Found.problem) and nothing is changed.
 */
final class Backup {
    /** other HypnOS apps' backup providers (content://<authority>, BackupFormat.BRIDGE_*) */
    static final String[] BRIDGES = { "org.hypnos.thormenu" + BackupFormat.BRIDGE_SUFFIX };	// (not shown: a provider's name)
    /** how long one is waited for */
    static final long BRIDGE_MS = 4000;
    /** Home's area's name in the file */
    static final String HOME = "home";	// (not shown: an area's name)
    /** when the last backup was made (ms) and where (the folder's label): the backup sheet says so; never in the file */
    static final String PREF_AT = "backupAt", PREF_WHERE = "backupWhere";	// (not shown: preferences' keys)

    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(() -> {
            try { r.run(); }
            catch (RuntimeException | OutOfMemoryError e) { Log.e(Core.TAG, "the backup's worker", e); }
        }, "hypnos-backup");
        t.setDaemon(true);
        return t;
    });
    private static final ExecutorService bridges = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "hypnos-backup-bridge");
        t.setDaemon(true);
        return t;
    });

    /** a backup or a restore on its way (main thread): another press waits for it */
    static boolean busy;

    // ---- the launcher's own area -------------------------------------------------------------------------------------

    /** the preferences of Home's area: what the player chose, never this boot's state nor this device's */
    static final Predicate<String> HOME_KEYS = k -> k.equals("favourites") || k.equals("hidden") || k.equals("backdrop")	// (not shown: preferences' keys)
            || k.equals(Care.PREF) || k.equals("dock") || k.startsWith("emu.") || k.startsWith("shelf.");	// (not shown: preferences' keys)

    private static final String K_PREFS = "prefs", K_COLLECTIONS = "collections", K_STATS = "playstats", K_VERSION = "version";	// (not shown: JSON keys)

    /** Home's area: version 1 */
    static final class HomeArea implements BackupFormat.Area {
        private final Context c;
        HomeArea(Context c) { this.c = c.getApplicationContext(); }
        @Override public String name() { return HOME; }

        @Override public Map<String, Object> save() {
            SharedPreferences p = prefs(c);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put(K_VERSION, 1L);
            m.put(K_PREFS, BackupPrefs.save(p, HOME_KEYS));
            m.put(K_COLLECTIONS, Shelves.parse(Prefs.string(p, Shelves.PREF, null)).toJson());
            // the play times: the card's playstats.tsv, each game's counts
            Library l = new Library();
            File data = Core.data;
            if (data != null) l.loadStats(new File(data, "playstats.tsv"));
            List<Object> stats = new ArrayList<>();
            for (Map.Entry<String, long[]> e : new java.util.TreeMap<>(l.stats).entrySet()) {
                List<Object> row = new ArrayList<>();
                row.add(e.getKey());
                for (long v : e.getValue()) row.add(v);
                stats.add(row);
            }
            m.put(K_STATS, stats);
            return m;
        }

        @Override public void restore(Map<String, Object> d, boolean replace) {
            if (BackupFormat.number(d.get(K_VERSION), 1) > 1) { Log.w(Core.TAG, "backup: Home's area is of a newer version: skipped"); return; }
            SharedPreferences p = prefs(c);
            // (the collections first: a merge may give one of the backup's another id here, and its sort follows it)
            Map<String, String> ids = new LinkedHashMap<>();
            Object coll = d.get(K_COLLECTIONS);
            if (coll instanceof List) {
                Shelves s = replace ? new Shelves() : Shelves.parse(Prefs.string(p, Shelves.PREF, null));
                ids = s.read(coll, true);
                p.edit().putString(Shelves.PREF, s.write()).commit();
            }
            Map<String, Object> pr = BackupFormat.object(d.get(K_PREFS));
            if (pr != null) BackupPrefs.restore(p, Shelves.prefs(pr, ids), replace, HOME_KEYS);
            Map<String, long[]> stats = new LinkedHashMap<>();
            if (d.get(K_STATS) instanceof List) for (Object o : (List<?>) d.get(K_STATS)) {
                if (!(o instanceof List) || ((List<?>) o).size() < 4 || !(((List<?>) o).get(0) instanceof String)) continue;
                List<?> r = (List<?>) o;
                long[] v = new long[3];
                for (int k = 0; k < 3; k++) v[k] = Math.max(0, BackupFormat.number(r.get(k + 1), 0));
                stats.put((String) r.get(0), v);
            }
            File data = Core.data;
            if (!stats.isEmpty() && data != null && !Library.restoreStats(new File(data, "playstats.tsv"), stats, replace))
                Log.w(Core.TAG, "backup: the play times couldn't be written back");
        }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hypnos", Context.MODE_PRIVATE); }

    /** Home's area registered (Core.start; the bottom screen and the others register theirs) */
    static void init(Context c) { BackupFormat.register(new HomeArea(c)); }

    // ---- where the file goes -----------------------------------------------------------------------------------------

    /** the folders a backup goes to and is looked for in, in order: the games folder, then Download */
    static List<File> folders() {
        List<File> l = new ArrayList<>();
        if (Core.roms != null) l.add(Core.roms);
        try { l.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)); }
        catch (RuntimeException e) { Log.w(Core.TAG, "no Download folder", e); }
        return l;
    }

    /** a folder for people: the games folder's label ("SD card/roms"), or Download's */
    static String label(Context c, File dir) {
        if (dir != null && dir.equals(Core.roms)) return Core.romsLabel(c);
        return c.getString(R.string.top_storage_internal) + "/" + (dir == null ? "" : dir.getName());
    }

    // ---- backing up --------------------------------------------------------------------------------------------------

    /** a backup made: the file, or null (none could be written) */
    static void backUp(Context c, Consumer<File> done) {
        final Context app = c.getApplicationContext();
        final boolean safe = Safe.on;
        busy = true;
        worker.execute(() -> {
            File wrote = null;
            try {
                Map<String, Map<String, Object>> areas = new LinkedHashMap<>();
                for (BackupFormat.Area a : BackupFormat.areas()) {
                    try {
                        Map<String, Object> m = a.save();
                        if (m != null) areas.put(a.name(), m);
                    } catch (RuntimeException e) { Log.w(Core.TAG, "backup: the area " + a.name() + " failed: left out", e); }
                }
                // (safe mode: no other app asked: the backup is Home's alone, what safe mode is there to save)
                if (!safe) for (String auth : BRIDGES) {
                    Map<String, Object> m = bridgeSave(app, auth);
                    if (m != null) areas.put(areaOf(auth), m);
                }
                String text = BackupFormat.write(areas, java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
                for (File dir : folders()) {
                    try {
                        if (!dir.isDirectory() && !dir.mkdirs()) continue;
                        File f = new File(dir, BackupFormat.FILE);
                        BackupFormat.save(f, text);
                        wrote = f;
                        break;
                    } catch (IOException | SecurityException e) { Log.w(Core.TAG, "backup: " + dir + " couldn't be written", e); }
                }
                if (wrote != null) {
                    prefs(app).edit().putLong(PREF_AT, System.currentTimeMillis()).putString(PREF_WHERE, label(app, wrote.getParentFile())).apply();
                    Log.i(Core.TAG, "backup: " + areas.keySet() + " to " + wrote + " (" + text.length() + " bytes)");
                }
            } finally {
                final File f = wrote;
                Core.ui.post(() -> { busy = false; done.accept(f); });
            }
        });
    }

    /** an area's name for a provider's authority: its package's last part ("org.hypnos.thormenu.backup": thormenu) */
    static String areaOf(String authority) {
        String p = authority.endsWith(BackupFormat.BRIDGE_SUFFIX) ? authority.substring(0, authority.length() - BackupFormat.BRIDGE_SUFFIX.length()) : authority;
        return p.substring(p.lastIndexOf('.') + 1);
    }

    /** another app's area, asked through its provider (BRIDGE_MS at most), or null: not there, refused, slow, broken */
    private static Map<String, Object> bridgeSave(Context c, String auth) {
        Bundle b = bridge(c, auth, BackupFormat.BRIDGE_SAVE, null);
        if (b == null) return null;
        try { return BackupFormat.object(Json.parse(b.getString(BackupFormat.BRIDGE_JSON))); }
        catch (Json.Bad e) { Log.w(Core.TAG, "backup: " + auth + " answered no JSON: left out"); return null; }
    }

    private static Bundle bridge(Context c, String auth, String method, Bundle extras) {
        Future<Bundle> f = bridges.submit(() -> c.getContentResolver().call(Uri.parse("content://" + auth), method, null, extras));
        try { return f.get(BRIDGE_MS, TimeUnit.MILLISECONDS); }
        catch (Exception e) {
            f.cancel(true);
            // (not installed: "Unknown authority"; refused: a SecurityException; slow: a timeout. All: left out)
            Log.w(Core.TAG, "backup: " + auth + " didn't answer " + method + ": " + e);
            return null;
        }
    }

    // ---- restoring ---------------------------------------------------------------------------------------------------

    /** a backup file looked for and read: its problem (BackupFormat.OK...; NONE: no file), when it was made, its areas */
    static final class Found {
        static final int NONE = -1;
        int problem = NONE;
        File file;
        String made = "";
        BackupFormat.Read read;
    }

    /** the newest backup file of the folders, read (on the worker); done on the main thread */
    static void find(Consumer<Found> done) {
        busy = true;
        worker.execute(() -> {
            Found found = new Found();
            try {
                File newest = null;
                for (File dir : folders()) {
                    File f = new File(dir, BackupFormat.FILE);
                    if (f.isFile() && (newest == null || f.lastModified() > newest.lastModified())) newest = f;
                }
                if (newest != null) {
                    found.file = newest;
                    try {
                        found.read = BackupFormat.read(BackupFormat.load(newest));
                        found.problem = found.read.problem;
                        found.made = found.read.made;
                    } catch (IOException | SecurityException e) {
                        Log.w(Core.TAG, "backup: " + newest + " couldn't be read", e);
                        found.problem = BackupFormat.DAMAGED;
                    }
                }
            } finally {
                Core.ui.post(() -> { busy = false; done.accept(found); });
            }
        });
    }

    /** found's areas restored (replace or merge); done: true, every area that was there was given its part */
    static void restore(Context c, Found found, boolean replace, Consumer<Boolean> done) {
        final Context app = c.getApplicationContext();
        final boolean safe = Safe.on;
        busy = true;
        worker.execute(() -> {
            boolean ok = found != null && found.read != null && found.problem == BackupFormat.OK;
            try {
                if (ok) {
                    for (BackupFormat.Area a : BackupFormat.areas()) {
                        Map<String, Object> m = found.read.areas.get(a.name());
                        if (m == null) continue;
                        try { a.restore(m, replace); }
                        catch (RuntimeException e) { ok = false; Log.w(Core.TAG, "backup: restoring " + a.name() + " failed", e); }
                    }
                    if (!safe) for (String auth : BRIDGES) {
                        Map<String, Object> m = found.read.areas.get(areaOf(auth));
                        if (m == null) continue;
                        Bundle x = new Bundle();
                        x.putString(BackupFormat.BRIDGE_JSON, Json.write(m));
                        x.putBoolean(BackupFormat.BRIDGE_REPLACE, replace);
                        if (bridge(app, auth, BackupFormat.BRIDGE_RESTORE, x) == null) ok = false;
                    }
                    Log.i(Core.TAG, "backup: " + found.file + " restored (" + (replace ? "replace" : "merge") + ")");
                }
            } finally {
                final boolean all = ok;
                Core.ui.post(() -> { busy = false; done.accept(all); });
            }
        });
    }

    /** a time for people, in their language ("10 Dec, 18:04") */
    static String when(Context c, long ms) {
        java.util.Locale l = c.getResources().getConfiguration().getLocales().get(0);
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(l, android.text.format.DateFormat.is24HourFormat(c) ? "dMMMyHHmm" : "dMMMyhmma");
        return new java.text.SimpleDateFormat(pattern, l).format(new java.util.Date(ms));
    }

    /** the file's "made" (an ISO time) for people; as it is if it doesn't parse */
    static String when(Context c, String iso) {
        try { return when(c, java.time.Instant.parse(iso).toEpochMilli()); }
        catch (RuntimeException e) { return iso; }
    }

    private Backup() { }
}
