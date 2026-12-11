package org.hypnos.thormenu;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * A least-recently-used cache bounded by bytes, not by entries: the switcher's app icons, each a bitmap at the size it
 * is drawn. Emptied when the menu closes (Menu.dismiss: nothing of the Apps tab is kept between opens), and when the
 * system asks for memory (trim). Not thread-safe: Menu keeps it on the worker. Pure Java: tested on the host.
 */
final class ByteCache<K, V> {
    /** ComponentCallbacks2's levels: TRIM_MEMORY_RUNNING_MODERATE, _LOW and _CRITICAL (the only ones a persistent
     *  process like ThorMenu's is sent: its process state never falls to where UI_HIDDEN and up are), UI_HIDDEN,
     *  BACKGROUND */
    static final int TRIM_RUNNING_MODERATE = 5, TRIM_RUNNING_LOW = 10, TRIM_RUNNING_CRITICAL = 15, TRIM_UI_HIDDEN = 20,
        TRIM_BACKGROUND = 40;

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

    /**
     * The system's memory call (onTrimMemory's level), shown: the menu is up. Closed, any call empties it (a running
     * process is only ever sent RUNNING_MODERATE, LOW or CRITICAL, so waiting for UI_HIDDEN, as before, kept it for
     * good); shown, from UI_HIDDEN up (the icons are on screen, the view holds them either way). Nothing is made
     * again until the Apps tab is opened. True if anything went.
     */
    boolean trim(int level, boolean shown) {
        if (map.isEmpty() || level < (shown ? TRIM_UI_HIDDEN : TRIM_RUNNING_MODERATE)) return false;
        clear();
        return true;
    }

    void clear() { map.clear(); bytes = 0; }

    long bytes() { return bytes; }

    int size() { return map.size(); }

    long max() { return max; }
}
