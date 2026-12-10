package android.os;

import java.util.HashMap;
import java.util.Map;

public class Bundle {
    public final Map<String, Object> m = new HashMap<>();
    public CharSequence getCharSequence(String k) { return (CharSequence) m.get(k); }
}
