package org.hypnos.launcher;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * A small least-recently-used map, bounded by entry count (Apps' icons, Switcher's labels) and, given a weigher, by the
 * sum of its values' weights too (Apps' icons: bytes). get() moves the entry to the young end without allocating; put()
 * past a bound drops the oldest. Thread-safe (every method is synchronized), plain Java so the host tests (tests/java)
 * run it on a PC.
 */
final class Lru<K, V> {
    private final int max;
    private final long maxWeight;
    private final ToLongFunction<V> weigh;
    private long weight;
    private final LinkedHashMap<K, V> map;

    Lru(int max) { this(max, Long.MAX_VALUE, null); }

    /** at most max entries whose weights (weigh, fixed per value) add up to maxWeight at most; one entry is always kept */
    Lru(int max, long maxWeight, ToLongFunction<V> weigh) {
        if (max < 1) throw new IllegalArgumentException("max < 1");
        this.max = max;
        this.maxWeight = maxWeight;
        this.weigh = weigh;
        this.map = new LinkedHashMap<K, V>(16, 0.75f, true);
    }

    private long w(V v) { return weigh == null || v == null ? 0 : weigh.applyAsLong(v); }

    synchronized V get(K k) { return map.get(k); }
    /** a null value removes the key */
    synchronized void put(K k, V v) {
        if (v == null) { remove(k); return; }
        weight += w(v) - w(map.put(k, v));
        Iterator<Map.Entry<K, V>> it = map.entrySet().iterator();
        while (map.size() > 1 && (map.size() > max || weight > maxWeight) && it.hasNext()) {
            Map.Entry<K, V> e = it.next();
            weight -= w(e.getValue());
            it.remove();
        }
    }
    synchronized void remove(K k) { weight -= w(map.remove(k)); }
    synchronized void clear() { map.clear(); weight = 0; }
    synchronized int size() { return map.size(); }
    /** the sum of the values' weights (0 without a weigher) */
    synchronized long weight() { return weight; }
    int max() { return max; }

    /** drops every entry whose key the test accepts (a package's icons after it changed) */
    synchronized void removeIf(Predicate<K> test) {
        Iterator<Map.Entry<K, V>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<K, V> e = it.next();
            if (test.test(e.getKey())) { weight -= w(e.getValue()); it.remove(); }
        }
    }
}
