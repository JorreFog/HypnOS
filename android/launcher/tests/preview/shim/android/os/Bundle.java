// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check), and for the
// saved state's checks (a view's state saved, a fresh view made from it).
package android.os;
public class Bundle {
    private final java.util.HashMap<String, Object> m = new java.util.HashMap<>();
    public void putFloat(String k, float v) { m.put(k, v); }
    public float getFloat(String k) { Object o = m.get(k); return o instanceof Float ? (Float) o : 0f; }
    public void putInt(String k, int v) { m.put(k, v); }
    public int getInt(String k) { return getInt(k, 0); }
    public int getInt(String k, int or) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : or; }
    public void putBoolean(String k, boolean v) { m.put(k, v); }
    public boolean getBoolean(String k) { Object o = m.get(k); return o instanceof Boolean && (Boolean) o; }
    public void putString(String k, String v) { m.put(k, v); }
    public String getString(String k) { Object o = m.get(k); return o instanceof String ? (String) o : null; }
    public void putStringArray(String k, String[] v) { m.put(k, v == null ? null : v.clone()); }
    public String[] getStringArray(String k) { Object o = m.get(k); return o instanceof String[] ? ((String[]) o).clone() : null; }
    public void putIntArray(String k, int[] v) { m.put(k, v == null ? null : v.clone()); }
    public int[] getIntArray(String k) { Object o = m.get(k); return o instanceof int[] ? ((int[]) o).clone() : null; }
    public void putBundle(String k, Bundle v) { m.put(k, v); }
    public Bundle getBundle(String k) { Object o = m.get(k); return o instanceof Bundle ? (Bundle) o : null; }
    public boolean containsKey(String k) { return m.containsKey(k); }
    public java.util.Set<String> keySet() { return m.keySet(); }
    public int size() { return m.size(); }
    /** host only: what a Parcel would carry (its values: no picture, nothing but names and numbers), for the checks */
    public java.util.Collection<Object> hostValues() { return m.values(); }
    public Object get(String k) { return m.get(k); }
}
