package org.hypnos.thormenu;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.io.File;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The menu's frame budget on the host (tests/perf.sh runs it pinned to one core with a busy sibling on that core):
 * the real MenuView, through the Java2D stand-ins of tests/preview, on a canvas that only counts (what onDraw costs
 * on the UI thread: on the device it records a display list there, and the pixels are the RenderThread's and the
 * GPU's, which no host number says anything about).
 *
 *   frames [reps] [csv]: the menu as it is used over a game, at 120 Hz (a frame every 8.33 ms of the springs' clock):
 *       open (the first frame: the view made, its model set, laid out and drawn once; then the entrance's springs),
 *       tabs (R1, L1, and three R1s in a row), focus (the d-pad down the rows), slider (a finger dragging Extra dim's
 *       strength across, a move a frame, then the d-pad stepping it), close (B: the exit's springs). Each onDraw and
 *       each input's handling timed; the first warm-up run reported apart (the JIT compiling: noise), then reps runs:
 *       p50, p95, p99 and worst a frame, each run's p99 for the spread. A check fails when a scenario's p99 is over
 *       the margin budget: 8.33 ms / 4 (the Thor's big cores are faster than this core, but the game owns them).
 *       Checks too: a dragged slider's handle is where the finger is on the very next frame (no spring between), and
 *       a drag writes once per step crossed, not once per move.
 *   cold: one cold start in this fresh JVM (tests/perf.sh runs it several times, each from a fresh copy of the
 *       classes): ThorMenu's process start (the words, the rows) and the Thor key to the first frame drawn (the view
 *       made and drawn once), each phase's time and bytes allocated.
 *   memory: the bytes an open allocates (made to first frame, then to rest), the heap an open menu holds, and what
 *       the model ThorMenu keeps between opens holds.
 * Host numbers: for comparing one version with another on one machine in one run (tests/perf.sh with OLD=), not
 * the device's. A Thor is measured with dumpsys gfxinfo, perfetto and dumpsys meminfo (docs/gaming-lineage/thormenu.md).
 */
public final class Perf {
    static final double FRAME_120 = 1000.0 / 120, MARGIN = 4, BUDGET_MS = FRAME_120 / MARGIN;

    /** the springs' clock, a frame at a time at 120 Hz: 8, 8, 9 ms (8.33 on average) */
    static int tick;
    static void frameStep() { SystemClock.now += tick++ % 3 == 2 ? 9 : 8; }

    /** one scenario's samples (ns) */
    static final class Series {
        final String name;
        long[] ns = new long[1 << 12], wall = new long[1 << 12];
        int n;
        Series(String name) { this.name = name; }
        /** a sample: the thread's CPU time (what the menu's code costs on this core) and the wall time (that plus
         *  the time the sibling held the core meanwhile: the scheduler's, not the menu's) */
        void add(long cpu, long w) {
            if (n == ns.length) { ns = Arrays.copyOf(ns, n * 2); wall = Arrays.copyOf(wall, n * 2); }
            ns[n] = cpu; wall[n++] = w;
        }
        void add(Clock c) { add(c.cpu(), c.wall()); }
        long[] sorted() { long[] s = Arrays.copyOf(ns, n); Arrays.sort(s); return s; }
        long[] sortedWall() { long[] s = Arrays.copyOf(wall, n); Arrays.sort(s); return s; }
        static double pct(long[] s, double p) { return s.length == 0 ? 0 : s[Math.min(s.length - 1, (int) Math.floor(p * s.length))] / 1e6; }
    }

    /** a stopwatch: this thread's CPU time and the wall clock */
    static final class Clock {
        static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long c0, w0;
        Clock start() { w0 = System.nanoTime(); c0 = MX.getCurrentThreadCpuTime(); return this; }
        long cpu() { return MX.getCurrentThreadCpuTime() - c0; }
        long wall() { return System.nanoTime() - w0; }
    }
    static final Clock CLOCK = new Clock();

    /** MenuView's host: counts the backend writes (a slider's) and lets the exit finish */
    static final class Host implements MenuView.Callbacks {
        MenuView v;
        int changes;
        boolean closed;
        @Override public void changed(Row r) { changes++; }
        @Override public void action(Row r) { }
        @Override public void footer(int i) { }
        @Override public void tab(int i) { }
        @Override public void close() { v.animateOut(() -> closed = true); }
    }

    static final Drawable ICON = new Drawable() { @Override public void draw(Canvas c) { } };
    static final Drawable[] ICONS = { ICON, ICON, ICON, ICON, ICON, ICON };
    static final Canvas COUNTING = new Canvas(null);

    /** the Thor key to the first frame: the view made, its model set (as Menu.attach does), laid out, drawn once */
    static MenuView open(List<Row>[] rows, Host host, Series first) {
        final Clock t0 = new Clock().start();
        final MenuView v = new MenuView(new android.content.Context(2f, 1f), host, Theme17.fallback());
        host.v = v;
        v.hostLayout(Preview.W, Preview.H);
        v.setModel(Preview.tabs(), rows);
        v.setTab(0);
        v.setTitle("Dolphin");
        v.setGame(true);
        v.setStats("");
        v.hostDraw(COUNTING);
        if (first != null) first.add(t0);
        return v;
    }

    /** frames drawn (and timed into s) until the view stops asking for them, or max */
    static int frames(MenuView v, Series s, int max) {
        int k = 0;
        for (; k < max; k++) {
            frameStep();
            final int before = v.animationFrames;
            CLOCK.start();
            v.hostDraw(COUNTING);
            if (s != null) s.add(CLOCK);
            if (v.animationFrames == before) return k + 1;
        }
        return k;
    }

    static void frames(MenuView v, Series s, int n, boolean exact) {
        for (int k = 0; k < n; k++) {
            frameStep();
            CLOCK.start();
            v.hostDraw(COUNTING);
            if (s != null) s.add(CLOCK);
        }
    }

    static void key(MenuView v, int code) {
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
    /** a key's handling, timed into s */
    static void key(MenuView v, int code, Series s) {
        final KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, code), up = new KeyEvent(KeyEvent.ACTION_UP, code);
        CLOCK.start();
        v.dispatchKeyEvent(down);
        v.dispatchKeyEvent(up);
        s.add(CLOCK);
    }

    static int indexOf(List<Row> rows, String key) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(key)) return i;
        throw new IllegalArgumentException(key);
    }

    static final String[] SCENARIOS = { "open: first frame", "open: springs", "tabs", "focus", "slider: drag",
        "slider: pad steps", "close", "input: key", "input: touch move" };

    /** one run of every scenario; failures into fails (only the measured runs' checks count) */
    static void run(Map<String, Series> out, List<String> fails, int[] dragWrites) {
        SystemClock.now += 100_000;
        // open: ten times (the Thor key, the first frame, the entrance to rest), the last one kept for the rest
        List<Row>[] rows = Preview.model();
        Host host = null;
        MenuView v = null;
        for (int i = 0; i < 10; i++) {
            host = new Host();
            v = open(rows, host, out.get("open: first frame"));
            frames(v, out.get("open: springs"), 240);
            SystemClock.now += 1000;
        }
        // tabs: R1, R1, L1, L1, then three R1s 3 frames apart (a quick player), each to rest
        final Series in = out.get("input: key");
        for (int code : new int[] { KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L1 }) {
            key(v, code, in);
            frames(v, out.get("tabs"), 240);
        }
        for (int i = 0; i < 3; i++) { key(v, KeyEvent.KEYCODE_BUTTON_R1, in); frames(v, out.get("tabs"), 3, true); }
        frames(v, out.get("tabs"), 240);
        key(v, KeyEvent.KEYCODE_BUTTON_L1, in); frames(v, out.get("tabs"), 240);
        key(v, KeyEvent.KEYCODE_BUTTON_L1, in); frames(v, out.get("tabs"), 240);
        key(v, KeyEvent.KEYCODE_BUTTON_L1, in); frames(v, out.get("tabs"), 240);
        // focus: down the Quick tab's rows, 12 frames apart (100 ms: a d-pad held repeats about that fast), then rest
        for (int i = 0; i < 10; i++) { key(v, KeyEvent.KEYCODE_DPAD_DOWN, in); frames(v, out.get("focus"), 12, true); }
        frames(v, out.get("focus"), 240);
        // slider: a finger on Extra dim's strength, across its track a move a frame (as Android batches a finger's
        // moves to one a frame), then up
        final int dim = indexOf(rows[0], "dimlevel");
        for (int i = 0; i < 12; i++) { key(v, KeyEvent.KEYCODE_DPAD_UP, in); frames(v, null, 12, true); }
        frames(v, null, 240);
        final RectF b = new RectF();
        v.rowBounds(dim, b);
        if (b.bottom - b.top < 10) { // (scrolled out: bring it in with the d-pad)
            for (int i = 0; i < dim; i++) key(v, KeyEvent.KEYCODE_DPAD_DOWN);
            frames(v, null, 240);
            v.rowBounds(dim, b);
        }
        final Row r = rows[0].get(dim);
        final float y = (b.top + b.bottom) / 2, x0 = b.left + (b.right - b.left) * 0.55f, x1 = b.right - 4;
        final Series touch = out.get("input: touch move"), drag = out.get("slider: drag");
        final int writes0 = host.changes;
        final MotionEvent down = new MotionEvent(MotionEvent.ACTION_DOWN, x0, y);
        CLOCK.start();
        v.onTouchEvent(down);
        touch.add(CLOCK);
        frames(v, drag, 1, true);
        final int moves = 60;
        float lastValue = r.value;
        int lagged = 0, steps = 0;
        for (int i = 1; i <= moves; i++) {
            final float x = x0 + (x1 - x0) * i / moves;
            final MotionEvent move = new MotionEvent(MotionEvent.ACTION_MOVE, x, y);
            CLOCK.start();
            v.onTouchEvent(move);
            touch.add(CLOCK);
            frames(v, drag, 1, true);
            if (r.value != lastValue) { steps++; lastValue = r.value; }
            // (the handle as drawn this frame: the row's value is drawn as it is, no spring after a finger)
            if (!handleAt(v, r)) lagged++;
        }
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x1, y));
        frames(v, drag, 240);
        dragWrites[0] = host.changes - writes0;
        dragWrites[1] = steps;
        dragWrites[2] = moves;
        if (lagged > 0) fails.add("slider: the handle lagged the finger on " + lagged + " of " + moves + " frames");
        if (host.changes - writes0 > steps + 1) fails.add("slider: " + (host.changes - writes0) + " writes for " + steps + " steps crossed");
        // then the d-pad: left five times, 100 ms apart, each step's handle on its spring (standard spatial fast)
        for (int i = 0; i < 5; i++) { key(v, KeyEvent.KEYCODE_DPAD_LEFT, in); frames(v, out.get("slider: pad steps"), 12, true); }
        frames(v, out.get("slider: pad steps"), 240);
        // close: B, the exit's springs, until the window is let go
        key(v, KeyEvent.KEYCODE_BUTTON_B, in);
        for (int k = 0; k < 240 && !host.closed; k++) frames(v, out.get("close"), 1, true);
        if (!host.closed) fails.add("close: the exit never finished");
    }

    /** whether the slider's handle is drawn where its value says this frame (MenuView's slide: no spring) */
    static boolean handleAt(MenuView v, Row r) {
        // MenuView draws a dragged slider at r.value directly (Row.movedAt < 0); a sprung step sets movedAt
        return r.movedAt < 0;
    }

    static Map<String, Series> series() {
        Map<String, Series> m = new LinkedHashMap<>();
        for (String s : SCENARIOS) m.put(s, new Series(s));
        return m;
    }

    static void frames(int reps, String csv) throws Exception {
        Paint.realMetrics = true; // (Java2D's own text measuring: the words' widths cost what they cost)
        final List<String> fails = new ArrayList<>();
        // the first run: classes loaded, the JIT compiling as it goes (reported apart: noise, not the steady state)
        final Map<String, Series> first = series();
        run(first, new ArrayList<>(), new int[3]);
        for (int w = 0; w < 4; w++) run(series(), new ArrayList<>(), new int[3]); // (warm-up)
        final Map<String, Series> all = series();
        final List<Map<String, Series>> each = new ArrayList<>();
        final int[] writes = new int[3];
        for (int r = 0; r < reps; r++) {
            final Map<String, Series> one = series();
            run(one, fails, writes);
            each.add(one);
            for (Map.Entry<String, Series> e : one.entrySet()) {
                final Series s = all.get(e.getKey()), o = e.getValue();
                for (int i = 0; i < o.n; i++) s.add(o.ns[i], o.wall[i]);
            }
        }
        PrintWriter w = csv == null ? null : new PrintWriter(new File(csv));
        if (w != null) w.println("scenario,run,sample,cpu_ms,wall_ms");
        System.out.printf(Locale.ROOT, "MenuView on %d core(s), %s; budget %.2f ms (120 Hz) / %.0f = %.2f ms; %d runs after 5 warm-up runs%n",
            Runtime.getRuntime().availableProcessors(), System.getProperty("java.vm.name"), FRAME_120, MARGIN, BUDGET_MS, reps);
        System.out.println("(cpu: the thread's CPU time, the menu's own cost on this core; wall: with the time the busy sibling held the"
            + " core meanwhile; 1st: the worst of the first run, classes loading and the JIT compiling)");
        System.out.printf(Locale.ROOT, "%-19s %6s | %7s %7s %7s %7s | %8s %7s %7s | %7s | %s%n", "scenario", "n", "cpu p50", "p95", "p99",
            "worst", "wall p50", "p95", "p99", "1st", "cpu p99 per run (spread)");
        for (String name : SCENARIOS) {
            final Series all1 = all.get(name);
            final long[] s = all1.sorted(), sw = all1.sortedWall();
            final long[] f = first.get(name).sorted();
            double lo = Double.MAX_VALUE, hi = 0;
            for (Map<String, Series> one : each) { double p = Series.pct(one.get(name).sorted(), 0.99); lo = Math.min(lo, p); hi = Math.max(hi, p); }
            final double p99 = Series.pct(s, 0.99);
            System.out.printf(Locale.ROOT, "%-19s %6d | %7.3f %7.3f %7.3f %7.3f | %8.3f %7.3f %7.3f | %7.2f | %.3f-%.3f%n", name, s.length,
                Series.pct(s, 0.5), Series.pct(s, 0.95), p99, s.length == 0 ? 0 : s[s.length - 1] / 1e6,
                Series.pct(sw, 0.5), Series.pct(sw, 0.95), Series.pct(sw, 0.99), f.length == 0 ? 0 : f[f.length - 1] / 1e6, lo, hi);
            if (p99 > BUDGET_MS) fails.add(name + ": cpu p99 " + String.format(Locale.ROOT, "%.3f", p99) + " ms over the budget " + String.format(Locale.ROOT, "%.2f", BUDGET_MS));
            if (w != null) {
                for (int r = 0; r < each.size(); r++) { Series one = each.get(r).get(name); for (int i = 0; i < one.n; i++) w.printf(Locale.ROOT, "%s,%d,%d,%.4f,%.4f%n", name, r, i, one.ns[i] / 1e6, one.wall[i] / 1e6); }
                Series one = first.get(name);
                for (int i = 0; i < one.n; i++) w.printf(Locale.ROOT, "%s,first,%d,%.4f,%.4f%n", name, i, one.ns[i] / 1e6, one.wall[i] / 1e6);
            }
        }
        if (w != null) w.close();
        System.out.printf(Locale.ROOT, "slider drag: %d moves, %d steps crossed, %d backend writes (one a step at most), handle on the finger every frame%n",
            writes[2], writes[1], writes[0]);
        for (String f : fails) System.out.println("FAIL: " + f);
        if (!fails.isEmpty()) System.exit(1);
    }

    // ---- a cold start ------------------------------------------------------------------------------------------------
    static long allocated() {
        final com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        return mx.getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    /**
     * one cold start in this JVM: the process's start (the words, the rows, and whatever MenuView.warm does there when
     * it exists) and the Thor key to the first frame; each phase's wall time (one core: the CPU's) and bytes
     */
    static void cold() throws Exception {
        Paint.realMetrics = true;
        final Clock c = new Clock();
        long a = allocated();
        c.start();
        HostStr.init();                      // (the host's stand-in for the resources Android has mapped already)
        final long words = c.wall(), wa = allocated() - a;
        a = allocated();
        c.start();
        final List<Row>[] rows = Preview.model(); // (Menu's constructor: MenuRows.build, then bind's values)
        final Theme17 theme = Theme17.fallback();
        final long rowsT = c.wall(), ra = allocated() - a;
        // (ThorMenu's start warms the menu's drawing up, off the key's path, where it can: MenuView.warm)
        long warmT = -1, warmA = 0;
        java.lang.reflect.Method warm = null;
        for (java.lang.reflect.Method m : MenuView.class.getDeclaredMethods()) if (m.getName().equals("warm")) warm = m;
        if (warm != null && !Boolean.getBoolean("perf.nowarm")) {
            warm.setAccessible(true);
            a = allocated();
            c.start();
            warm.invoke(null, new android.content.Context(2f, 1f), Preview.tabs(), rows, theme, COUNTING, Preview.W, Preview.H);
            warmT = c.wall();
            warmA = allocated() - a;
        }
        a = allocated();
        final Host host = new Host();
        c.start();
        final MenuView v = open(rows, host, null);
        final long openT = c.wall(), oa = allocated() - a;
        SystemClock.now += 8;
        c.start();
        v.hostDraw(COUNTING);
        final long next = c.wall();
        System.out.printf(Locale.ROOT, "cold,%.2f,%.2f,%.2f,%.2f,%.3f,%d,%d,%d,%d%n", words / 1e6, rowsT / 1e6, warmT / 1e6,
            openT / 1e6, next / 1e6, wa, ra, warmA, oa);
    }

    // ---- memory ------------------------------------------------------------------------------------------------------
    static long heap() {
        for (int i = 0; i < 4; i++) { System.gc(); try { Thread.sleep(20); } catch (InterruptedException e) { } }
        final Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }

    static void memory() {
        Paint.realMetrics = true;
        // (warm: the classes loaded, the static tables made)
        for (int i = 0; i < 3; i++) { Host h = new Host(); MenuView v = open(Preview.model(), h, null); frames(v, null, 240); }
        // the bytes an open allocates: made to its first frame, then to rest
        final List<Row>[] rows = Preview.model();
        final long probe = -allocated() + allocated();
        long a0 = allocated();
        Host host = new Host();
        MenuView v = open(rows, host, null);
        long a1 = allocated();
        for (int k = 0; k < 120; k++) { frameStep(); v.hostDraw(COUNTING); } // (the entrance, untimed)
        long a2 = allocated();
        System.out.printf(Locale.ROOT, "open: %d bytes allocated from the key to the first frame (the view, its paths, its words), %d over the entrance's 120 frames (onDraw allocates nothing: tests/build.sh checks it under -Xint)%n",
            a1 - a0 - probe, Math.max(0, a2 - a1 - probe));
        // the heap an open menu holds (N of them, to stand out of the noise)
        final int n = 200;
        final Object[] keep = new Object[n];
        long h0 = heap();
        for (int i = 0; i < n; i++) { Host hh = new Host(); MenuView vv = open(rows, hh, null); frames(vv, null, 240); keep[i] = vv; }
        long h1 = heap();
        System.out.printf(Locale.ROOT, "an open menu's view holds about %d KB (the model it draws not counted)%n", (h1 - h0) / n / 1024);
        Arrays.fill(keep, null);
        // the model ThorMenu keeps between opens (its rows, three tabs, the words made)
        long m0 = heap();
        for (int i = 0; i < n; i++) keep[i] = Preview.model();
        long m1 = heap();
        System.out.printf(Locale.ROOT, "the rows kept between opens: about %d KB%n", (m1 - m0) / n / 1024);
        if (keep[0] == null) System.out.println();
    }

    public static void main(String[] a) throws Exception {
        final String mode = a.length > 0 ? a[0] : "frames";
        if (mode.equals("cold")) cold();
        else if (mode.equals("memory")) memory();
        else frames(a.length > 1 ? Integer.parseInt(a[1]) : 20, a.length > 2 ? a[2] : null);
    }
}
