package android.content;

import java.util.Set;

/**
 * The part of Android's SharedPreferences that Prefs uses, for FailSoftTest on a PC: the same names and types, so a
 * map-backed test double behaves as the platform's (a getter of the wrong type throws ClassCastException).
 */
public interface SharedPreferences {
    String getString(String key, String defValue);
    Set<String> getStringSet(String key, Set<String> defValues);
    long getLong(String key, long defValue);
    int getInt(String key, int defValue);
    boolean getBoolean(String key, boolean defValue);
    Editor edit();

    interface Editor {
        Editor remove(String key);
        void apply();
    }
}
