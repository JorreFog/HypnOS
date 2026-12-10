package org.hypnos.launcher;

import android.content.SharedPreferences;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * An area's SharedPreferences in the backup (BackupFormat.prefs and restorePrefs, on Android): its values with their
 * types, read and written back. An area of the launcher's process uses these in its save() and restore().
 */
final class BackupPrefs {
    /** the preferences keep accepts, as the file's JSON */
    static Map<String, Object> save(SharedPreferences p, Predicate<String> keep) {
        return BackupFormat.prefs(p.getAll(), keep);
    }

    /** the file's object back into the preferences (replace or merge: BackupFormat.restorePrefs), written at once */
    static int restore(SharedPreferences p, Map<String, Object> saved, boolean replace, Predicate<String> keep) {
        final SharedPreferences.Editor e = p.edit();
        int n = BackupFormat.restorePrefs(saved, p.getAll(), replace, keep, new BackupFormat.Sink() {
            @SuppressWarnings("unchecked")
            @Override public void put(String k, Object v) {
                if (v instanceof String) e.putString(k, (String) v);
                else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
                else if (v instanceof Integer) e.putInt(k, (Integer) v);
                else if (v instanceof Long) e.putLong(k, (Long) v);
                else if (v instanceof Float) e.putFloat(k, (Float) v);
                else if (v instanceof Set) e.putStringSet(k, (Set<String>) v);
            }
            @Override public void remove(String k) { e.remove(k); }
        });
        // (written now, not later: a restore is followed by a refill that reads them)
        e.commit();
        return n;
    }

    private BackupPrefs() { }
}
