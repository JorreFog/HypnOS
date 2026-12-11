package org.hypnos.thormenu;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Thor menu's area of HypnOS's backup (docs/gaming-lineage/backup.md, "In another app"): the launcher makes and
 * restores the file and calls this provider, content://org.hypnos.thormenu.backup, call() only:
 *
 *   call("backup")                                  a Bundle with "json": the area's object (ThorBackup.save) as text
 *   call("restore", extras json=..., replace=bool)  the preferences put back, hwd's half sent, the menu told; an empty
 *                                                   Bundle when done, null when refused
 *
 * Guarded by the launcher's signature permission org.hypnos.permission.BACKUP: the manifest names it, and call() checks
 * it itself (a provider's permission attribute guards query/insert/update/delete, not call()). Runs on a binder
 * thread, never ThorMenu's main thread; whatever goes wrong is logged and answered with null, never a crash of this
 * persistent process. Not in safe mode: a restore then is refused (its effects are the extras safe mode keeps off).
 */
public final class BackupBridge extends ContentProvider {
    private static final String TAG = "ThorMenu";
    static final String PERMISSION = "org.hypnos.permission.BACKUP";	// (not shown: a permission's name)

    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        final Context c = getContext();
        if (c == null || c.checkCallingPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "backup: a caller without " + PERMISSION);
            return null;
        }
        try {
            if (BackupFormat.BRIDGE_SAVE.equals(method)) return backup(c);
            if (BackupFormat.BRIDGE_RESTORE.equals(method) && extras != null)
                return restore(c, extras.getString(BackupFormat.BRIDGE_JSON), extras.getBoolean(BackupFormat.BRIDGE_REPLACE, false));
        } catch (RuntimeException | Json.Bad e) {
            Log.w(TAG, "backup: " + method, e);
        }
        return null;
    }

    private static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("thormenu", Context.MODE_PRIVATE);
    }

    /** the area now: the menu's kept settings, hwd's profiles and charge limit (what hwd doesn't answer, left out) */
    private static Bundle backup(Context c) {
        Map<String, String> hwd = null;
        final Set<String> pkgs = Profiles.hwdPackages();
        if (pkgs != null) {
            hwd = new HashMap<>();
            for (String pkg : pkgs) {
                final String got = Hwd.request("PROFILE GET " + pkg);
                if (got != null) hwd.put(pkg, got);
            }
        }
        int limit = -1;
        final String caps = Hwd.request("CAPS");
        if (caps != null && Options.hasCap(caps, "charge_limit")) {
            try { limit = Integer.parseInt(Options.kv(Hwd.request("CHARGE")).get("limit")); } catch (RuntimeException e) { limit = -1; }
        }
        final Bundle b = new Bundle();
        b.putString(BackupFormat.BRIDGE_JSON, Json.write(ThorBackup.save(Prefs.all(prefs(c)), hwd, limit)));
        return b;
    }

    /** the file's area put back (merge or replace); null: refused (safe mode, a newer area, not an object) */
    private static Bundle restore(Context c, String json, boolean replace) throws Json.Bad {
        final Menu menu = App.menu();
        if (menu != null && menu.safe) return null;
        final Map<String, Object> area = json == null ? null : BackupFormat.object(Json.parse(json));
        if (area == null || !ThorBackup.readable(area)) return null;
        final SharedPreferences p = prefs(c);
        final Map<String, Object> saved = BackupFormat.object(area.get(ThorBackup.K_PREFS));
        if (saved != null) {
            final SharedPreferences.Editor e = p.edit();
            BackupFormat.restorePrefs(saved, Prefs.all(p), replace, ThorBackup.KEEP, new BackupFormat.Sink() {
                @Override public void put(String key, Object v) {
                    if (v instanceof String) e.putString(key, (String) v);
                    else if (v instanceof Boolean) e.putBoolean(key, (Boolean) v);
                    else if (v instanceof Integer) e.putInt(key, (Integer) v);
                    else if (v instanceof Long) e.putLong(key, (Long) v);
                    else if (v instanceof Float) e.putFloat(key, (Float) v);
                    else if (v instanceof Set) {
                        final java.util.Set<String> s = new java.util.TreeSet<>();
                        for (Object o : (Set<?>) v) if (o instanceof String) s.add((String) o);
                        e.putStringSet(key, s);
                    }
                }
                @Override public void remove(String key) { e.remove(key); }
            });
            e.commit();
        }
        final Set<String> have = replace ? Profiles.hwdPackages() : null;
        final List<String> lines = ThorBackup.lines(area, replace, have == null ? null : new ArrayList<>(have));
        int failed = 0;
        for (String l : lines) if (!Hwd.ok(l)) failed++;
        if (failed > 0) Log.w(TAG, "backup: " + failed + " of " + lines.size() + " lines to hypnos-hwd refused");
        if (menu != null) menu.restored();
        return new Bundle();
    }

    // (call() only)
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
