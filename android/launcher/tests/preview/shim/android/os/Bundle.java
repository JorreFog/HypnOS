// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.os;
public class Bundle {
    private final java.util.HashMap<String, Object> m = new java.util.HashMap<>();
    public void putFloat(String k, float v) { m.put(k, v); }
    public float getFloat(String k) { Object o = m.get(k); return o instanceof Float ? (Float) o : 0f; }
    public void putInt(String k, int v) { m.put(k, v); }
    public int getInt(String k) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : 0; }
}
