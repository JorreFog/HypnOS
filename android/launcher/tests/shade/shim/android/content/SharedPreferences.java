package android.content;

import java.util.Set;

public interface SharedPreferences {
    String getString(String key, String defValue);
    Set<String> getStringSet(String key, Set<String> defValues);
    long getLong(String key, long defValue);
    int getInt(String key, int defValue);
    boolean getBoolean(String key, boolean defValue);
    Editor edit();

    interface Editor {
        Editor putBoolean(String key, boolean v);
        Editor putString(String key, String v);
        Editor remove(String key);
        void apply();
    }
}
