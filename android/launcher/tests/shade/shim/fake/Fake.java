package fake;

import android.content.SharedPreferences;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** the system as ShadeLifeTest sets it up: services, notification access, the filter, the list, a log of the asks */
public final class Fake {
    public static final Map<Class<?>, Object> services = new HashMap<>();
    public static boolean access = true;
    public static int filter = 1;
    public static final List<StatusBarNotification> active = new ArrayList<>();
    public static final List<String> log = new ArrayList<>();
    /** the automatic zen rules: id to whether it is on now, and their names */
    public static final Map<String, Boolean> rules = new java.util.LinkedHashMap<>();
    public static final Map<String, String> ruleNames = new HashMap<>();
    /** run once inside the next getActiveNotifications (something that happens while the worker reads) */
    public static Runnable whileReading;
    public static final Map<String, Object> prefsMap = new HashMap<>();
    public static final SharedPreferences prefs = new SharedPreferences() {
        @Override public String getString(String k, String d) { Object v = prefsMap.get(k); return v == null ? d : (String) v; }
        @SuppressWarnings("unchecked") @Override public Set<String> getStringSet(String k, Set<String> d) { Object v = prefsMap.get(k); return v == null ? d : new HashSet<>((Set<String>) v); }
        @Override public long getLong(String k, long d) { Object v = prefsMap.get(k); return v == null ? d : (Long) v; }
        @Override public int getInt(String k, int d) { Object v = prefsMap.get(k); return v == null ? d : (Integer) v; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = prefsMap.get(k); return v == null ? d : (Boolean) v; }
        @Override public Editor edit() {
            return new Editor() {
                final Map<String, Object> put = new HashMap<>();
                final Set<String> gone = new HashSet<>();
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { gone.add(k); return this; }
                @Override public void apply() { prefsMap.keySet().removeAll(gone); prefsMap.putAll(put); }
            };
        }
    };
    public static void reset() { services.clear(); access = true; filter = 1; active.clear(); log.clear(); rules.clear(); ruleNames.clear(); whileReading = null; prefsMap.clear(); }
    private Fake() { }
}
