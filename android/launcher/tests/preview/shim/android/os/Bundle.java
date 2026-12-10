// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.os;
public class Bundle {
    private final java.util.HashMap<String, Object> m = new java.util.HashMap<>();
    public void putFloat(String k, float v) { m.put(k, v); }
    public float getFloat(String k) { Object o = m.get(k); return o instanceof Float ? (Float) o : 0f; }
    public void putInt(String k, int v) { m.put(k, v); }
    public int getInt(String k) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : 0; }
    // (what a saved state holds besides: words, switches, rows by what they are; keySet and get: the checks look in)
    public void putString(String k, String v) { m.put(k, v); }
    public String getString(String k) { Object o = m.get(k); return o instanceof String ? (String) o : null; }
    public void putBoolean(String k, boolean v) { m.put(k, v); }
    public boolean getBoolean(String k) { Object o = m.get(k); return o instanceof Boolean && (Boolean) o; }
    public void putIntArray(String k, int[] v) { m.put(k, v); }
    public int[] getIntArray(String k) { Object o = m.get(k); return o instanceof int[] ? (int[]) o : null; }
    public void putStringArray(String k, String[] v) { m.put(k, v); }
    public String[] getStringArray(String k) { Object o = m.get(k); return o instanceof String[] ? (String[]) o : null; }
    public boolean containsKey(String k) { return m.containsKey(k); }
    public java.util.Set<String> keySet() { return m.keySet(); }
    public Object get(String k) { return m.get(k); }
}
