package org.hypnos.thormenu;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * A least-recently-used cache bounded by bytes, not by entries: the switcher's app icons, each a bitmap at the size it
 * is drawn. Emptied when the system asks for memory with ThorMenu's windows hidden (trim). Not thread-safe: Menu keeps
 * it on the worker. Pure Java: tested on the host.
 */
final class ByteCache<K, V> {
    /** ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN and TRIM_MEMORY_BACKGROUND: from these up, the cache is emptied */
    static final int TRIM_UI_HIDDEN = 20, TRIM_BACKGROUND = 40;

    private final long max;
    private final ToIntFunction<V> sizer;
    private final LinkedHashMap<K, V> map = new LinkedHashMap<>(16, 0.75f, true);
    private long bytes;

    ByteCache(long maxBytes, ToIntFunction<V> sizer) {
        this.max = maxBytes;
        this.sizer = sizer;
    }

    V get(K k) { return map.get(k); }

    /** kept, the least recently used dropped until it all fits; one bigger than the whole budget is not kept */
    void put(K k, V v) {
        final V was = map.remove(k);
        if (was != null) bytes -= sizer.applyAsInt(was);
        final int size = sizer.applyAsInt(v);
        if (size > max) return;
        map.put(k, v);
        bytes += size;
        for (Iterator<Map.Entry<K, V>> it = map.entrySet().iterator(); bytes > max && it.hasNext();) {
            final Map.Entry<K, V> e = it.next();
            if (e.getKey().equals(k)) continue;
            bytes -= sizer.applyAsInt(e.getValue());
            it.remove();
        }
    }

    /** the system's memory call (onTrimMemory's level): emptied from UI_HIDDEN up; true if anything went */
    boolean trim(int level) {
        if (level < TRIM_UI_HIDDEN || map.isEmpty()) return false;
        clear();
        return true;
    }

    void clear() { map.clear(); bytes = 0; }

    long bytes() { return bytes; }

    int size() { return map.size(); }

    long max() { return max; }
}
