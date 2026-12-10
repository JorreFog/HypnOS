package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The bottom screen's performance on the host (round 7: docs/gaming-lineage/launcher.md, Performance), through Budget
 * (tests/java/Budget.java: one core, a busy sibling on it, the bottom panel's 60 Hz frame / 4 = 4.17 ms of CPU a frame).
 *   budget [dir]   each onDraw, and each input's own work (a key, a letter typed, a list told), timed in films of the
 *                  Apps grid with 400 apps (rows and pages, the window's icons asked for as BottomActivity does), the
 *                  search with 5000 games behind it, the Running tab with 12 cards closed one by one, the tray with
 *                  its 8 chips coming out and going: p99 within the budget (dir: CSVs and a chart of the distributions)
 *   cold [dir]     the bottom screen's start to its first frame, each in a fresh JVM (its classes loaded, the shim's
 *                  strings read, the interpreter: the host's cold start), before (the library's 5000 games listed for the
 *                  search before the first frame, as onCreate did) and after (listed once it is drawn): the time to the
 *                  first frame and the bytes allocated on the way, medians of alternate runs
 *   memory         onTrimMemory at every level (BottomView.trim): what is let go, the bytes held before and after, nothing
 *                  made again by the trim, the next frame drawn (plates where pictures were, the window asked for again)
 *   scale          the drawer's work at 100 to 1600 apps and 1250 to 20000 games: a list told, a letter typed, a frame;
 *                  each grows linearly or better (the log-log slope from the smallest to the largest at most 1.25)
 * What these numbers are: the views' own work on a JVM (springs, layout, text measured through the shim's Java2D
 * metrics, the lists), on a canvas that records nothing. Not ART's speed, nor RenderThread's or the GPU's time, nor the
 * real decode (icons are drawn by the system's icon loader on the device, on Art's worker, never here).
 */
public final class BottomPerf {
    static int failed, passed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static final Canvas NONE = new Canvas(null, 0, 0);

    /** the apps' tiles: n of them, the first pictures ones (icons at 64 dp, as the grid draws them) */
    static List<Tile> apps(int n, int pictures) {
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(Preview.app(Preview.APPS[i % Preview.APPS.length] + " " + (i / Preview.APPS.length + 1), 128, i < pictures));
        return l;
    }

    /** the library's games as BottomActivity.games lists them: plain tiles, a cover only for the few a search shows */
    static List<Tile> games(int n) {
        List<Tile> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String sys = "System " + (i % 40);
            Tile t = new Tile(GAME_WORDS[i % GAME_WORDS.length] + " " + GAME_WORDS[(i / 7) % GAME_WORDS.length] + " " + i, sys, null);
            t.tone = (sys.hashCode() & 0x7fffffff) % 3;
            l.add(t);
        }
        return l;
    }
    static final String[] GAME_WORDS = { "Mango", "Kart", "Turbo", "Quest", "Peel", "Star", "Racer", "Legend", "Moon", "Island", "Dragon", "Pixel", "Ninja", "Castle", "Rally" };

    static List<Tile> running(int n) {
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Tile t = new Tile(i == 0 ? "Mango Kart Turbo" : "Task " + i, i == 0 ? "Pocket Dual" : null, null);
            t.image = Preview.art(t.title, i == 0 ? 1144 : 360, i == 0 ? 408 : 152);
            l.add(t);
        }
        return l;
    }

    /**
     * The window's icons as BottomActivity.icons does (a replica: the activity is not on the host): the window and half of
     * it either side kept, the rest let go; an icon missing is "decoded" (here: the picture handed back at once)
     */
    static final class Window implements BottomView.Listener {
        BottomView v;
        List<Tile> all;
        int asks;
        final android.graphics.Bitmap icon = Preview.icon("Icon", 128);
        @Override public void appsShown(int first, int count) {
            asks++;
            List<Tile> shown = v.shownApps();
            int from = Math.max(0, first - count / 2), to = Math.min(shown.size(), first + count + count / 2);
            java.util.Set<Tile> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (int i = from; i < to; i++) { Tile t = shown.get(i); keep.add(t); if (t.image == null) t.image = icon; }
            for (Tile t : all) if (!keep.contains(t)) t.image = null;
        }
        @Override public void openApp(Tile t) { }
        @Override public void resume(Tile t) { }
        @Override public void close(Tile t) { }
        @Override public void closeAll() { }
        @Override public void search() { }
        @Override public void pin(Tile t) { }
        @Override public void tabChanged(int tab) { }
    }

    static BottomView view(int nApps, int nGames, int nRun, Window w) {
        BottomView v = new BottomView(new Context(), Preview.tokens(null), Preview.DENSITY);
        List<Tile> a = apps(nApps, 0);
        v.setApps(a);
        v.setGames(games(nGames));
        v.setRunning(running(nRun));
        if (w != null) { w.v = v; w.all = a; v.setListener(w); } else v.setListener(Robust.NONE);
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        return v;
    }

    /** frames after an input, each onDraw timed by frame (Budget.begin, end), at 60 Hz (the bottom panel's) */
    static void frames(View0 v, Budget frame, int n) {
        for (int i = 0; i < n; i++) {
            SystemClock.now += FRAME60;
            frame.begin();
            v.draw(NONE);
            frame.end();
        }
    }
    interface View0 { void draw(Canvas c); }
    static final long FRAME60 = 16_666_667L;

    static void key(BottomView v, int code, Budget input) {
        input.begin();
        Preview.key(v, code);
        input.end();
    }

    // ---- budget ------------------------------------------------------------------------------------------------------
    static boolean budget(File dir) throws Exception {
        List<Budget> all = new ArrayList<>();
        boolean ok = true;
        try (Budget.Squeeze s = Budget.squeeze()) {
            System.out.println("budget: " + s.what);
            // the Apps grid, 400 apps: down a row at a time, pages with R2 and back with L2, up again
            Window w = new Window();
            BottomView g = view(400, 5000, 12, w);
            Budget gf = new Budget("bottom: Apps grid, 400 apps, frames", Budget.HZ60), gi = new Budget("bottom: Apps grid, 400 apps, keys (and the window's icons)", Budget.HZ60);
            Runnable grid = () -> {
                for (int i = 0; i < 8; i++) { key(g, KeyEvent.KEYCODE_DPAD_DOWN, gi); frames(g::hostDraw, gf, 12); }
                for (int i = 0; i < 6; i++) { key(g, 105, gi); frames(g::hostDraw, gf, 30); }
                for (int i = 0; i < 6; i++) { key(g, 104, gi); frames(g::hostDraw, gf, 30); }
                for (int i = 0; i < 8; i++) { key(g, KeyEvent.KEYCODE_DPAD_UP, gi); frames(g::hostDraw, gf, 12); }
                Preview.settle(g);
            };
            // (the keys' budget: each key's own work and the window's icons asked for in the frame after it)
            gf.measure(grid, 3, 8);
            gi.measure(grid, 1, 30);
            all.add(gf); all.add(gi);
            // the search, 5000 games behind it: a word typed letter by letter, then cleared
            BottomView q = view(400, 5000, 12, null);
            Budget qf = new Budget("bottom: search, 5000 games, frames", Budget.HZ60), qi = new Budget("bottom: search, 5000 games, a letter typed", Budget.HZ60);
            String word = "mango kart";
            Runnable search = () -> {
                for (int i = 1; i <= word.length(); i++) { qi.begin(); q.setQuery(word.substring(0, i)); qi.end(); frames(q::hostDraw, qf, 10); }
                qi.begin(); q.setQuery(""); qi.end(); frames(q::hostDraw, qf, 40);
                Preview.settle(q);
            };
            qf.measure(search, 3, 8);
            qi.measure(search, 1, 30);
            all.add(qf); all.add(qi);
            // the Running tab, 12 cards: along them, closed one by one (the list told again each time), all back
            BottomView r = view(400, 0, 12, null);
            List<Tile> twelve = running(12);
            Budget rf = new Budget("bottom: Running, 12 cards, frames", Budget.HZ60), ri = new Budget("bottom: Running, 12 cards, a key or the list told", Budget.HZ60);
            Runnable run = () -> {
                key(r, KeyEvent.KEYCODE_BUTTON_R1, ri); frames(r::hostDraw, rf, 30);
                key(r, KeyEvent.KEYCODE_DPAD_DOWN, ri); frames(r::hostDraw, rf, 12);
                for (int i = 0; i < 6; i++) { key(r, KeyEvent.KEYCODE_DPAD_RIGHT, ri); frames(r::hostDraw, rf, 12); }
                List<Tile> l = new ArrayList<>(twelve);
                for (int i = 0; i < 6; i++) { l.remove(l.size() > 2 ? 2 : l.size() - 1); ri.begin(); r.setRunning(new ArrayList<>(l)); ri.end(); frames(r::hostDraw, rf, 24); }
                ri.begin(); r.setRunning(twelve); ri.end(); frames(r::hostDraw, rf, 30);
                key(r, KeyEvent.KEYCODE_BUTTON_L1, ri); frames(r::hostDraw, rf, 30);
                Preview.settle(r);
            };
            rf.measure(run, 3, 8);
            ri.measure(run, 1, 30);
            all.add(rf); all.add(ri);
            // the tray: out from below with its 8 chips (the most it keeps), the pad along them, away; again from a side
            GestureView t = new GestureView(new Context(), Preview.tokens(null), Preview.DENSITY, 1f, EdgeGesture.HINGE_TOP);
            t.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
            t.insets(0, 48 * Preview.DENSITY);
            Tile[] chips = new Tile[GestureView.MAX_CHIPS];
            for (int i = 0; i < chips.length; i++) { chips[i] = new Tile("Recent app " + i, i % 2 == 0 ? "Top screen" : "Bottom screen", null); chips[i].image = Preview.art("chip" + i, 96, 96); }
            t.chips(chips, chips.length);
            Budget tf = new Budget("tray: 8 chips out, along, away, frames", Budget.HZ60), ti = new Budget("tray: 8 chips, the input's own work", Budget.HZ60);
            Runnable tray = () -> {
                for (int side = -1; side <= 1; side++) {
                    ti.begin(); t.chips(chips, chips.length); t.showTray(side); ti.end(); frames(t::hostDraw, tf, 30);
                    for (int i = 0; i < chips.length; i++) { ti.begin(); t.select(i); ti.end(); frames(t::hostDraw, tf, 8); }
                    ti.begin(); t.select(-1); t.hideTray(); ti.end(); frames(t::hostDraw, tf, 30);
                }
                Preview.settle(t);
            };
            tf.measure(tray, 3, 8);
            ti.measure(tray, 1, 30);
            all.add(tf); all.add(ti);
            // (each film run for its frames, then again for its inputs: a budget records only its own runs)
            for (Budget b : all) ok &= b.report();
            if (dir != null) {
                for (Budget b : all) b.csv(new File(dir, b.name.replaceAll("[^A-Za-z0-9]+", "-") + ".csv"));
                Budget.chart(new File(dir, "bottom-budget.png"), "Bottom screen and tray: CPU per frame and per input (60 Hz, limit 4.17 ms)", all);
            }
        }
        check(ok, "budget: every film's p99 within its limit");
        return ok;
    }

    // ---- cold start ------------------------------------------------------------------------------------------------
    /** one start in this fresh JVM: before ("old": the games listed before the first frame) or after; prints its numbers */
    static void coldOne(boolean old) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long t0 = System.nanoTime(), a0 = mx.getCurrentThreadAllocatedBytes();
        // (onCreate: the view, its words; the apps' list comes from a thread (here: at once, as the fastest case);
        // old: the library's tiles made and told before the first frame)
        BottomView v = new BottomView(new Context(), Preview.tokens(null), Preview.DENSITY);
        v.setListener(Robust.NONE);
        v.setApps(apps(400, 0));
        if (old) v.setGames(games(5000));
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        SystemClock.now += FRAME60;
        v.hostDraw(NONE);
        long t1 = System.nanoTime(), a1 = mx.getCurrentThreadAllocatedBytes();
        // (after: the games once drawn)
        if (!old) v.setGames(games(5000));
        long t2 = System.nanoTime();
        System.out.println("COLD " + (t1 - t0) + " " + (a1 - a0) + " " + (t2 - t0));
    }

    static long[] child(boolean old) throws Exception {
        String java = new File(System.getProperty("java.home"), "bin/java").getPath();
        List<String> cmd = new ArrayList<>(Arrays.asList(java, "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path")));
        for (String p : new String[] { "font.regular", "font.medium" }) if (System.getProperty(p) != null) cmd.add("-D" + p + "=" + System.getProperty(p));
        cmd.add(BottomPerf.class.getName()); cmd.add("cold-one"); cmd.add(old ? "old" : "new");
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        long[] r = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String l; (l = in.readLine()) != null; )
                if (l.startsWith("COLD ")) { String[] f = l.split(" "); r = new long[] { Long.parseLong(f[1]), Long.parseLong(f[2]), Long.parseLong(f[3]) }; }
        }
        p.waitFor();
        if (r == null) throw new IllegalStateException("a cold start printed nothing");
        return r;
    }

    static long median(long[] a) { long[] s = a.clone(); Arrays.sort(s); return s[s.length / 2]; }

    static void cold(File dir) throws Exception {
        final int n = 7;
        long[] bt = new long[n], ba = new long[n], at = new long[n], aa = new long[n], ab = new long[n];
        try (Budget.Squeeze s = Budget.squeeze()) {
            System.out.println("cold: " + s.what + "; " + n + " fresh JVMs each, alternately");
            for (int i = 0; i < n; i++) {
                long[] b = child(true), a = child(false);
                bt[i] = b[0]; ba[i] = b[1]; at[i] = a[0]; aa[i] = a[1]; ab[i] = a[2];
            }
        }
        double before = median(bt) / 1e6, after = median(at) / 1e6;
        String line = String.format("cold start to the first frame (400 apps, 5000 games): before %.1f ms (%.1f MB allocated), after %.1f ms (%.1f MB); "
                + "the games told after the first frame, done at %.1f ms; runs before %s ms, after %s ms",
                before, median(ba) / 1048576.0, after, median(aa) / 1048576.0, median(ab) / 1e6, ms(bt), ms(at));
        System.out.println(line);
        check(after < before, "cold: the first frame sooner with the games told after it (" + String.format("%.1f < %.1f ms", after, before) + ")");
        check(median(aa) < median(ba), "cold: fewer bytes allocated before the first frame");
        if (dir != null) {
            dir.mkdirs();
            java.nio.file.Files.writeString(new File(dir, "cold.txt").toPath(), line + "\n");
        }
    }

    static String ms(long[] a) {
        StringBuilder b = new StringBuilder();
        for (long x : a) b.append(b.length() == 0 ? "" : ",").append(String.format("%.0f", x / 1e6));
        return b.toString();
    }

    // ---- memory ------------------------------------------------------------------------------------------------------
    static void memory() {
        int[] levels = { 5, 10, 15, 20, 40, 60, 80 };
        String[] names = { "RUNNING_MODERATE", "RUNNING_LOW", "RUNNING_CRITICAL", "UI_HIDDEN", "BACKGROUND", "MODERATE", "COMPLETE" };
        for (int tab = 0; tab < 2; tab++) {
            for (int k = 0; k < levels.length; k++) {
                Window w = new Window();
                BottomView v = view(400, 5000, 12, w);
                if (tab == 1) { Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1); Preview.settle(v); }
                else { for (int i = 0; i < 3; i++) Preview.key(v, 105); Preview.settle(v); }
                // (the window's icons in: what the activity holds after it asked)
                SystemClock.now += FRAME60;
                v.hostDraw(NONE);
                long before = v.held();
                int asks = w.asks;
                List<Tile> shown = v.shownApps();
                long freed = v.trim(levels[k]);
                long after = v.held();
                String what = (tab == 0 ? "Apps" : "Running") + " at " + names[k];
                System.out.println(String.format("trim %-28s held %6.1f MB -> %6.1f MB (%.1f MB let go)", what + ":", before / 1048576.0, after / 1048576.0, freed / 1048576.0));
                check(before - after == freed, what + ": the bytes said let go are the bytes no longer held");
                // what each level lets go
                boolean runHeld = false, appsHeld = false;
                for (Tile t : v.runningTiles()) runHeld |= t.image != null;
                for (Tile t : shown) appsHeld |= t.image != null;
                if (levels[k] >= 20) check(after == 0, what + ": every picture let go");
                else if (tab == 0) {
                    check(!runHeld, what + ": the Running cards' pictures let go (the tab is not shown)");
                    check(appsHeld, what + ": the icons in view kept");
                    if (levels[k] >= 10) check(after <= before / 2, what + ": the icons out of view let go too (" + after + " of " + before + ")");
                } else {
                    check(!appsHeld, what + ": the drawer's icons let go (the tab is not shown)");
                    check(runHeld, what + ": the Running cards' pictures kept");
                }
                // nothing made again by the trim itself; the next frame draws, and the window is asked for again when
                // the grid's icons went
                check(v.held() == after && w.asks == asks, what + ": nothing made again by the trim");
                SystemClock.now += FRAME60;
                try { v.hostDraw(NONE); check(true, ""); } catch (RuntimeException e) { check(false, what + ": the next frame draws (" + e + ")"); }
                if (tab == 0 && levels[k] >= 20) check(w.asks > asks && v.held() > 0, what + ": the next frame asks for the window's icons again, and they come");
                if (tab == 1 && levels[k] < 20) {
                    Preview.key(v, KeyEvent.KEYCODE_BUTTON_L1);
                    Preview.settle(v);
                    check(w.asks > asks, what + ": back on Apps, the window's icons asked for again");
                }
            }
        }
        // (the control: the trim before round 7 did nothing below UI_HIDDEN; the check above would see it)
        System.out.println("memory: " + passed + " checks passed, " + failed + " failed");
    }

    // ---- scale -------------------------------------------------------------------------------------------------------
    /** the least of five timings of r (ns), after a warm-up */
    static long time(Runnable r) {
        for (int i = 0; i < 3; i++) r.run();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) { long t0 = System.nanoTime(); r.run(); best = Math.min(best, System.nanoTime() - t0); }
        return best;
    }

    static void scale() {
        int[] ns = { 100, 200, 400, 800, 1600 };
        long[] tell = new long[ns.length], frame = new long[ns.length];
        for (int k = 0; k < ns.length; k++) {
            int n = ns[k];
            List<Tile> a = apps(n, 0);
            BottomView v = view(n, 0, 0, null);
            tell[k] = time(() -> v.setApps(a));
            for (int i = 0; i < 6; i++) Preview.key(v, 105);
            Preview.settle(v);
            frame[k] = time(() -> { for (int i = 0; i < 20; i++) { SystemClock.now += FRAME60; v.hostDraw(NONE); } });
        }
        int[] gs = { 1250, 2500, 5000, 10000, 20000 };
        long[] gtell = new long[gs.length], letter = new long[gs.length];
        for (int k = 0; k < gs.length; k++) {
            List<Tile> g = games(gs[k]);
            BottomView v = view(400, 0, 0, null);
            gtell[k] = time(() -> v.setGames(g));
            v.setGames(g);
            letter[k] = time(() -> { v.setQuery("m"); v.setQuery("ma"); v.setQuery("man"); v.setQuery(""); });
        }
        report("apps: the list told (setApps)", ns, tell, 1.25);
        report("apps: 20 frames, the grid paged deep", ns, frame, 1.25);
        report("games: the library told (setGames)", gs, gtell, 1.25);
        report("games: three letters typed and cleared", gs, letter, 1.25);
    }

    static void report(String what, int[] n, long[] t, double most) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length; i++) b.append(String.format(" %d: %.3f ms", n[i], t[i] / 1e6));
        // (the slope from the smallest to the largest, on log scales: 1 is linear; frames that do not grow are 0)
        double slope = Math.log((double) Math.max(1, t[t.length - 1]) / Math.max(1, t[0])) / Math.log((double) n[n.length - 1] / n[0]);
        System.out.println(String.format("scale %s:%s; slope %.2f", what, b, slope));
        check(slope <= most, "scale " + what + ": linear or better (slope " + String.format("%.2f", slope) + " <= " + most + ")");
    }

    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "budget";
        File dir = a.length > 1 ? new File(a[1]) : null;
        switch (mode) {
            case "cold-one": coldOne(a.length > 1 && a[1].equals("old")); return;
            case "budget": budget(dir); break;
            case "cold": cold(dir); break;
            case "memory": memory(); break;
            case "scale": scale(); break;
            default: throw new IllegalArgumentException(mode);
        }
        System.out.println("BottomPerf " + mode + ": " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
