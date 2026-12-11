package org.hypnos.launcher;

import android.graphics.Bitmap;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The covers a screen of rows holds, bounded in bytes, and the size box art is decoded at.
 *
 * Held: the cards near the view keep their pictures (Art decodes them once they come near); past MAX_BYTES the cards
 * the longest out of view let go of theirs (Art's cache, bounded too, may still have them), so neither a library's size
 * nor its pictures' size sets the memory used. The cards the view reported last are never let go: a window larger than
 * the bound (a huge display size) holds what it shows, no more. trim() lets go of more when the system asks for memory.
 *
 * Decoding: a picture is decoded straight to the size it is drawn at, never larger. A power-of-two inSampleSize alone
 * left up to twice the size in each dimension (a 1500x2000 scan for a 424 px card: 750x1000, 3 MB instead of 0.96);
 * the rest of the way is BitmapFactory's density scaling, which scales while decoding (no full-size copy).
 *
 * Plain Java on Tile and Bitmap, so the host checks (tests/preview TopLean) run it.
 */
final class Covers {
    /** pictures held by one screen's cards: 40 MB, about 40 covers at a 424 px card (184 dp at the top's density) */
    static final long MAX_BYTES = 40L << 20;

    /** Art's cache of decoded covers, by bytes */
    static final int CACHE_BYTES = 24 << 20;

    private final long max;
    /** the screen's backdrop was let go (trimMemory): the listener forgets which one it showed */
    Runnable backdropGone = () -> { };
    // the cards holding a picture, the least recently near the view first; the value: the report that last named it
    private final LinkedHashMap<Tile, int[]> held = new LinkedHashMap<>(64, 0.75f, true);
    private int report;

    Covers(long max) { this.max = max; }

    /** a new report of the cards near the view starts (the view's showing()) */
    void begin() { report++; }

    /** t is near the view: it keeps its picture (and is asked for it) */
    void near(Tile t) {
        int[] r = held.get(t);	// (get: to the young end)
        if (r == null) held.put(t, new int[] { report });
        else r[0] = report;
    }

    /** whether t is still to have its picture (Art asks when the decode is done) */
    boolean holds(Tile t) { return held.containsKey(t); }

    int size() { return held.size(); }

    /** the bytes of the pictures held (a picture two cards share counted twice: the bound errs low) */
    long bytes() {
        long b = 0;
        for (Tile t : held.keySet()) b += bytes(t.image);
        return b;
    }

    static long bytes(Bitmap b) { return b == null ? 0 : b.getAllocationByteCount(); }

    /** within the bound again: the cards longest out of view let go, never ones the last report named */
    void bound() {
        long b = bytes();
        for (Iterator<Map.Entry<Tile, int[]>> i = held.entrySet().iterator(); b > max && i.hasNext(); ) {
            Map.Entry<Tile, int[]> e = i.next();
            if (e.getValue()[0] == report) break;
            b -= bytes(e.getKey().image);
            release(e.getKey());
            i.remove();
        }
    }

    /** every card lets go except those keep accepts (the ones on the screen; none: all go) */
    void trim(Predicate<Tile> keep) {
        for (Iterator<Tile> i = held.keySet().iterator(); i.hasNext(); ) {
            Tile t = i.next();
            if (keep != null && keep.test(t)) continue;
            release(t);
            i.remove();
        }
    }

    private static void release(Tile t) { t.image = null; t.average = 0; }

    /** what a trim lets go of: nothing, the covers off the screen, or every cover (and the backdrop) */
    static final int KEEP = 0, OFF_SCREEN = 1, ALL = 2;

    /**
     * What the system's asking for memory (ComponentCallbacks2's level) takes from a screen: while Home is in front
     * (the RUNNING levels, not sent since Android 14) nothing, its covers are on the screen; hidden (UI_HIDDEN, 20: a
     * game in front) the covers off the screen and Art's cache, so coming back shows the same pictures at once; in the
     * background (BACKGROUND, 40, and past: the process may be ended) every cover and the backdrop. What goes is not
     * decoded again until its card is near the view in a shown Home (HomeActivity.onStart: TopView.reportAgain).
     */
    static int plan(int level) { return level >= 40 ? ALL : level >= 20 ? OFF_SCREEN : KEEP; }

    // ---- which covers first, and which no more ----------------------------------------------------------------------

    /**
     * The cards first..last in the order their covers are asked for: the focused one, then outward, one to the right
     * and one to the left, nearer before farther. Art decodes on one worker in the order it is asked: in index order
     * (before) a focus in the middle of a long row (a process started again on its saved place, R2's pages, a held key
     * let go) waited for two screens of covers to its left, none of them on the screen, before its own came.
     */
    static int[] order(int first, int last, int focus) {
        if (last < first) return new int[0];
        int f = Math.max(first, Math.min(last, focus)), n = 0;
        int[] o = new int[last - first + 1];
        for (int d = 0; n < o.length; d++) {
            if (f + d <= last) o[n++] = f + d;
            if (d > 0 && f - d >= first) o[n++] = f - d;
        }
        return o;
    }

    /**
     * The cards near the view now, as the view last reported them (its showing()): Art's worker asks before it
     * decodes a cover whether its card is still near (stillNear), and a card the view has left (a held key streams
     * past hundreds) costs no decode: before, every card the focus passed was decoded in turn, and once the key was
     * let go the covers on the screen waited behind all of them. Written on the main thread, read on the worker.
     */
    static final class Near {
        private volatile Object row;
        private volatile int first, last = -1;

        /** the view reports first..last of row (main thread) */
        void set(Object row, int first, int last) {
            this.first = first;
            this.last = last;
            this.row = row;
        }

        /** card k of row is still near the view (any thread) */
        boolean near(Object row, int k) { return row == this.row && k >= first && k <= last; }
    }

    // ---- the decoding size --------------------------------------------------------------------------------------

    /**
     * Whether a picture of this shape is drawn whole in a card (Draw.cover: one within 15% of the card's proportion is
     * cropped to it, any other shown whole; a card is between 0.72 and 1 wide for 1 high): then it needs only its longer
     * side as long as the card's, not to cover it.
     */
    static boolean whole(int w, int h) {
        float a = w / (float) h;
        return a > 1.15f || a < 0.87f * 0.72f;
    }

    /** the largest power of two the picture can be divided by (BitmapFactory's inSampleSize) and still fill w x h */
    static int sample(int srcW, int srcH, int w, int h) {
        boolean whole = whole(srcW, srcH);
        int s = 1;
        while (whole ? srcW / (s * 2) >= w || srcH / (s * 2) >= h : srcW / (s * 2) >= w && srcH / (s * 2) >= h) s *= 2;
        return s;
    }

    /**
     * The density scaling that takes a picture already sampled to sw x sh down to just cover w x h (or, a picture drawn
     * whole, to just fit it): {inDensity, inTargetDensity}, or {0, 0} when it needs none (already that size or
     * smaller: never scaled up). The side that sets the scale is scaled exactly.
     */
    static int[] density(int sw, int sh, int w, int h) {
        if (sw <= 0 || sh <= 0 || w <= 0 || h <= 0) return new int[] { 0, 0 };
        boolean byW = (long) w * sh >= (long) h * sw;	// w/sw >= h/sh: covering, the width sets the scale
        if (whole(sw, sh)) byW = !byW;	// (fitting: the other one)
        int from = byW ? sw : sh, to = byW ? w : h;
        return to >= from ? new int[] { 0, 0 } : new int[] { from, to };
    }

    /** the size BitmapFactory decodes srcW x srcH to with sample() and density() for a w x h box: {width, height} */
    static int[] decoded(int srcW, int srcH, int w, int h) {
        int s = sample(srcW, srcH, w, h);
        // (BitmapFactory's sampled size: the source divided, rounded down, never under 1)
        int sw = Math.max(1, srcW / s), sh = Math.max(1, srcH / s);
        int[] d = density(sw, sh, w, h);
        if (d[0] == 0) return new int[] { sw, sh };
        float k = d[1] / (float) d[0];	// (BitmapFactory's density scaling: each side * scale + 0.5, truncated)
        return new int[] { Math.max(1, (int) (sw * k + 0.5f)), Math.max(1, (int) (sh * k + 0.5f)) };
    }

    /** the same with inSampleSize alone (before this class): what it costs is what the density scaling saves */
    static int[] sampledOnly(int srcW, int srcH, int w, int h) {
        int s = 1;
        while (srcW / (s * 2) >= w && srcH / (s * 2) >= h) s *= 2;
        return new int[] { Math.max(1, srcW / s), Math.max(1, srcH / s) };
    }
}
