package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen's memory and work, held to what it was made to (tests/preview.sh; ROUND3's lean theme):
 *   - the drawer's icons: the grid tells its window (appsShown) as it scrolls through 300 apps; every row drawn is
 *     inside it, and the icons it holds (the window and half a window either side, BottomActivity.icons) stay a
 *     fraction of the 300 it held before;
 *   - the pictures' sizes: a found game's cover and the Running cards' pictures as large as they are drawn;
 *   - a resting icon's circle is four cubics, not 180 points;
 *   - the worst case in bytes for 300 apps, 2000 games and 12 running tasks, before and after (printed).
 */
public final class Lean {
    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    // the windows told, in order
    static final List<int[]> windows = new ArrayList<>();

    public static void main(String[] args) {
        float dp = Preview.DENSITY;
        int iconPx = (int) (64 * dp), iconB = iconPx * iconPx * 4;

        // the drawer: 300 apps scrolled to the end a page at a time, then back a row at a time
        BottomView v = new BottomView(new Context(), Preview.tokens(null), dp, 1f);
        List<Tile> apps = new ArrayList<>();
        for (int i = 0; i < 300; i++) apps.add(Preview.app("App " + i, 128, false));
        v.setApps(apps);
        v.setListener(new BottomView.Listener() {
            @Override public void openApp(Tile t) { }
            @Override public void resume(Tile t) { }
            @Override public void close(Tile t) { }
            @Override public void closeAll() { }
            @Override public void search() { }
            @Override public void pin(Tile t) { }
            @Override public void tabChanged(int tab) { }
            @Override public void appsShown(int first, int count) { windows.add(new int[] { first, count }); }
        });
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Canvas none = new Canvas(null, 0, 0);
        int held = 0, frames = 0, outside = 0;
        int cols = Math.round((Preview.BOTTOM_W - 48 * dp) / v.cell());
        int[] codes = new int[60];
        for (int i = 0; i < codes.length; i++) codes[i] = i < 12 ? 105 : 19;		// (R2 a page down; up a row)
        Preview.settle(v);
        for (int code : codes) {
            Preview.key(v, code);
            for (int f = 0; f < 40; f++) {
                SystemClock.now += Preview.FRAME;
                v.hostDraw(none);
                frames++;
                int[] w = windows.get(windows.size() - 1);
                // the rows on screen now (scroll as drawn): inside the window told, or the half window either side
                int top = (int) (v.scrolled() / v.cellHeight()) * cols, bottom = top + ((int) Math.ceil(v.gridBottom() / v.cellHeight()) + 1) * cols;
                if (top < w[0] - w[1] / 2 || Math.min(bottom, 300) > w[0] + w[1] + w[1] / 2) outside++;
                held = Math.max(held, Math.min(300, w[0] + w[1] + w[1] / 2) - Math.max(0, w[0] - w[1] / 2));
            }
        }
        System.out.println("drawer, 300 apps: " + windows.size() + " windows told over " + frames + " frames; icons held at most " + held
                + " (" + kb(held * (long) iconB) + "), were 300 (" + kb(300L * iconB) + ")");
        check(windows.size() > 3 && windows.size() < frames / 4, "the grid's window is told as it moves, not every frame (" + windows.size() + ")");
        check(outside == 0, "every row drawn is inside the icons' window (" + outside + " frames not)");
        check(held <= 72, "the drawer holds at most 72 icons, not 300 (" + held + ")");

        // the pictures' sizes
        int cw = BottomView.coverW(dp), ch = BottomView.coverH(dp);
        check(cw <= Math.ceil(48 * Tokens.FOCUS_SCALE * dp) && ch <= Math.ceil(64 * Tokens.FOCUS_SCALE * dp), "a found game's cover at its drawn size");
        int large = BottomView.thumbW(true, Preview.BOTTOM_W, dp), small = BottomView.thumbW(false, Preview.BOTTOM_W, dp);
        check(large <= Preview.BOTTOM_W && small <= 180 * dp + 1, "the Running pictures at their cards' sizes (" + large + ", " + small + ")");

        // a resting icon's circle: four cubics
        Path p = new Path();
        Shapes.morph(p, Shapes.CIRCLE, Shapes.COOKIE9, 0f, 100, 100, 64, 0);
        int seg = p.hostSegments();
        Shapes.morph(p, Shapes.CIRCLE, Shapes.COOKIE9, 0.5f, 100, 100, 64, 20);
        int seg2 = p.hostSegments();
        check(seg <= 6, "a resting icon's circle is a few cubics (" + seg + " segments)");
        check(seg2 > 100, "a morphing icon keeps its 180 points (" + seg2 + ")");

        // the worst case in bytes (300 apps, 2000 games behind the search, 12 running tasks; a 16:9 snapshot)
        long coverBefore = 4L * (88 * (int) dp) * (88 * (int) dp) * 4, coverAfter = (long) (cw * ch * 4 * 1.5f);
        long thumbBefore = 12L * (320 * (int) dp) * (320 * (int) dp * 9 / 16) * 4;
        long thumbAfter = (long) large * (large * 9 / 16) * 4 + 11L * small * (small * 9 / 16) * 4;
        long tiles = tileBytes(2000);
        // (the icons: the tiles held every one before, beside a cache of 160; now the cache's 4 MB (Apps.ICON_BYTES) and
        // the window's, the same bitmaps mostly: at most both)
        long iconsAfter = (4L << 20) + held * (long) iconB;
        System.out.println("worst case, bytes: icons " + kb(300L * iconB) + " -> " + kb(iconsAfter) + " (window " + kb(held * (long) iconB) + " + cache 4 MB)"
                + "; found covers (10) " + kb(10 * coverBefore) + " -> " + kb(10 * coverAfter)
                + "; Running pictures (12) " + kb(thumbBefore) + " -> " + kb(thumbAfter)
                + "; 2000 games' tiles " + kb(tiles) + " (no pictures)");
        System.out.println("  in all: " + kb(300L * iconB + 10 * coverBefore + thumbBefore + tiles) + " -> "
                + kb(iconsAfter + 10 * coverAfter + thumbAfter + tiles));
        System.out.println("Lean: " + passed + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static String kb(long b) { return b >= 10 << 20 ? (b >> 20) + " MB" : String.format("%.1f MB", b / 1048576.0); }

    /** the heap 2000 games' tiles take (their titles and systems), measured */
    static long tileBytes(int n) {
        Runtime r = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) System.gc();
        long before = r.totalMemory() - r.freeMemory();
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < n; i++) { Tile t = new Tile("Game number " + i + " of a long name", "System " + (i % 20), null); t.game = true; l.add(t); }
        for (int i = 0; i < 3; i++) System.gc();
        long after = r.totalMemory() - r.freeMemory();
        if (l.size() != n) throw new IllegalStateException();
        return Math.max(0, after - before);
    }
}
