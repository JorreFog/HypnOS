// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java).
package android.os;
public class Bundle {
    private final java.util.Map<String, Object> m = new java.util.HashMap<>();
    public void putFloat(String k, float v) { m.put(k, v); }
    public float getFloat(String k, float d) { Object v = m.get(k); return v instanceof Float ? (Float) v : d; }
    public float getFloat(String k) { return getFloat(k, 0f); }
    public boolean containsKey(String k) { return m.containsKey(k); }
}
