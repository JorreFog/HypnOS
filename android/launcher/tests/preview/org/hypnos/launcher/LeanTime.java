package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The bottom screen's onDraw timed on the host (tests/preview.sh runs it; ROUND3's lean theme): a film of the drawer
 * with 300 apps and 2000 games behind the search (keys down and up a row at a time, pages, the Running tab, a search
 * typed and cleared) drawn on a canvas that draws nothing, so the time is the view's own (layout, measuring, springs)
 * and the shim's text metrics. Reported: the median and 99th percentile ns per onDraw after a warm-up run. Then idle:
 * the settled screen asks for no frame in 10 s, and the status set again to the same values draws nothing.
 * Uses only the view's long-standing API (it also times older sources, for the before/after table).
 *
 *   LeanTime            prints the numbers; exits 1 if the idle checks fail
 */
public final class LeanTime {
    static int failed, passed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static BottomView view() {
        BottomView v = new BottomView(new Context(), Preview.tokens(null), Preview.DENSITY);
        List<Tile> apps = new ArrayList<>();
        for (int i = 0; i < 300; i++) apps.add(Preview.app(Preview.APPS[i % Preview.APPS.length] + " " + (i / Preview.APPS.length + 1), 128, true));
        v.setApps(apps);
        List<Tile> games = new ArrayList<>();
        for (int i = 0; i < 2000; i++) games.add(Preview.game("Game number " + i, "System " + (i % 20), null, 96, 128, i < 40));
        v.setGames(games);
        List<Tile> run = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Tile t = new Tile(i == 0 ? "Mango Kart Turbo" : "Task " + i, i == 0 ? "Pocket Dual" : null, null);
            t.image = Preview.art(t.title, i == 0 ? 1144 : 328, i == 0 ? 408 : 152);
            run.add(t);
        }
        v.setRunning(run);
        v.setListener(Robustless.NONE);
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        return v;
    }

    /** the film's steps: a key (or a query, as a negative step) and the frames after it */
    static final int Q_E = -1, Q_CLEAR = -2;
    static final int[][] FILM = {
            { KeyEvent.KEYCODE_DPAD_DOWN, 10 }, { KeyEvent.KEYCODE_DPAD_DOWN, 10 }, { KeyEvent.KEYCODE_DPAD_DOWN, 10 },
            { KeyEvent.KEYCODE_DPAD_RIGHT, 8 }, { KeyEvent.KEYCODE_DPAD_RIGHT, 8 }, { KeyEvent.KEYCODE_DPAD_DOWN, 10 },
            { 105, 40 }, { 105, 40 }, { 105, 40 }, { 104, 40 }, { KeyEvent.KEYCODE_DPAD_UP, 10 }, { KeyEvent.KEYCODE_DPAD_UP, 10 },
            { KeyEvent.KEYCODE_BUTTON_R1, 50 }, { KeyEvent.KEYCODE_DPAD_DOWN, 20 }, { KeyEvent.KEYCODE_DPAD_RIGHT, 12 },
            { KeyEvent.KEYCODE_DPAD_RIGHT, 12 }, { KeyEvent.KEYCODE_DPAD_RIGHT, 12 }, { KeyEvent.KEYCODE_BUTTON_L1, 50 },
            { Q_E, 50 }, { KeyEvent.KEYCODE_DPAD_DOWN, 10 }, { Q_CLEAR, 50 },
    };

    /** the film once; times[] filled from at, returns the next index */
    static int film(BottomView v, long[] times, int at) {
        Canvas none = new Canvas(null, 0, 0);
        for (int[] s : FILM) {
            if (s[0] == Q_E) v.setQuery("e");
            else if (s[0] == Q_CLEAR) v.setQuery("");
            else Preview.key(v, s[0]);
            for (int f = 0; f < s[1]; f++) {
                SystemClock.now += Preview.FRAME;
                long t0 = System.nanoTime();
                v.hostDraw(none);
                long dt = System.nanoTime() - t0;
                if (times != null) times[at++] = dt;
            }
        }
        return at;
    }

    static int frames() { int n = 0; for (int[] s : FILM) n += s[1]; return n; }

    public static void main(String[] args) {
        BottomView v = view();
        for (int i = 0; i < 30; i++) film(v, null, 0);	// (warm-up: the JIT compiles onDraw)
        int n = frames(), runs = 20;
        long[] t = new long[n * runs];
        int at = 0;
        for (int r = 0; r < runs; r++) at = film(v, t, at);
        Arrays.sort(t);
        long med = t[t.length / 2], p99 = t[(int) (t.length * 0.99)];
        double mean = 0; for (long x : t) mean += x; mean /= t.length;
        System.out.println("onDraw over the bottom film (" + n + " frames x " + runs + "): median " + med + " ns, p99 " + p99 + " ns, mean " + Math.round(mean) + " ns");

        // idle: settled, 10 s of frames asked for (none), the status again unchanged (no frame)
        Preview.settle(v);
        int frames0 = v.animationFrames, inv0 = v.invalidations;
        Canvas none = new Canvas(null, 0, 0);
        for (int i = 0; i < 1200; i++) { SystemClock.now += Preview.FRAME; if (v.animationFrames != frames0) break; }
        for (int i = 0; i < 60; i++) v.setStatus("9:41", 82, false, 3);
        int idleFrames = v.animationFrames - frames0, idleInv = v.invalidations - inv0;
        System.out.println("idle 10 s: " + idleFrames + " frames asked for; the status set 60 times unchanged: " + idleInv + " redraws");
        check(idleFrames == 0, "idle: no frame asked for while settled");
        check(idleInv == 0, "idle: the status unchanged draws nothing (battery broadcasts)");
        v.setStatus("9:42", 82, false, 3);
        check(v.invalidations > inv0 + idleInv, "the minute changed: drawn");
        System.out.println("LeanTime: " + passed + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** a listener that does nothing (this file compiles against older views: no newer listener methods) */
    static final class Robustless {
        static final BottomView.Listener NONE = new BottomView.Listener() {
            @Override public void openApp(Tile t) { }
            @Override public void resume(Tile t) { }
            @Override public void close(Tile t) { }
            @Override public void closeAll() { }
            @Override public void search() { }
            @Override public void pin(Tile t) { }
            @Override public void tabChanged(int tab) { }
        };
    }
}
