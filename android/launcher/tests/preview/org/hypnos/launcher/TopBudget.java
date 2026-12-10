package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The top screen against its frame budget (tests/java/Budget: 120 Hz, a quarter of the 8.33 ms frame, the JVM pinned
 * to one core with a busy sibling there; preview.sh runs it as `$budget java ... TopBudget`). A library of 5000 games
 * in one system's row (A to Z, the way Library sorts it), the Thor's density, real text metrics, covers on every card.
 * Each film starts from the same state, is run cold once, three times more to warm up, then five times measured:
 *
 *   hero      a move right or left at a time along the row, each followed by its 40 frames (the hero's words crossfade,
 *             the scene's colour turns, the backdrop's screenshot arrives and fades in)
 *   page      the game page opened (the cover flying out of the row, the pills rising), a pill moved, closed (back)
 *   held      right held for 3 s (Android's repeats: 400 ms, then every 50 ms; one, two, then four tiles a repeat) over
 *             the 5000, let go and landed; then R2 and L2 paging a screen at a time
 *   letters   down and up jumping by letter in the long row
 *   tabs      R1 and L1 through the tabs (the row sliding and fading over the one before)
 *   care      screen care's steps (the bar and the foot a pixel or two along their orbit), the dim and the wake
 *
 * and the input side: every key of those films handled as HomeActivity.dispatchKeyEvent hands it on (keyboard(),
 * wakeBy(), onKeyDown()), each event's time held to the same budget ("keys"). Then the costs that are not per frame:
 * input to settle (the frames from a key until the motion has come to rest), screen care's tick (the frames and the CPU
 * one step costs), the view made and given 5000 games until its first frame (cold start's share of the view),
 * setData's time and the memory it keeps at 1000, 2000, 5000 and 10000 games (linear, or better), and the system
 * asking for memory at every level (Covers.plan: what goes, the bytes before and after, the next frame drawn).
 *
 *   TopBudget                checks (exit 1 on a failure)
 *   TopBudget evidence <dir> the same, and each film's frame times as CSV and a chart of their distributions there
 */
public final class TopBudget {
    static final float THOR = 369f / 160f;
    static final int GAMES = 5000;
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top budget: " + what);
    }

    // ---- a library ------------------------------------------------------------------------------------------------
    static final String[] A = { "Astro", "Blade", "Crystal", "Dragon", "Echo", "Final", "Galaxy", "Hyper", "Iron", "Jungle", "Kart",
            "Legend", "Mega", "Neon", "Ocean", "Pixel", "Quest", "Rocket", "Shadow", "Turbo", "Ultra", "Vector", "Wild", "Xeno", "Yokai", "Zero" };
    static final String[] B = { "Racer", "Knights", "Saga", "Fighter", "Islands", "Party", "Tactics", "Odyssey", "Rally", "Dungeon",
            "Strikers", "Chronicles", "Drift", "Golf", "Puzzle", "Heroes", "Frontier", "Arena", "Mystery", "Legacy" };

    /** n made-up titles, A to Z as Library sorts them */
    static List<String> titles(int n) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(A[i % A.length] + " " + B[(i / A.length) % B.length] + (i >= A.length * B.length ? " " + (i / (A.length * B.length) + 1) : ""));
        Collections.sort(l, String::compareToIgnoreCase);
        return l;
    }

    /** a few covers shared by the cards (as Art's cache shares a decode): their shapes and colours vary */
    static final Bitmap[] COVERS = new Bitmap[8];
    static Bitmap cover(int i) {
        int k = i % COVERS.length;
        if (COVERS[k] == null) {
            int[] d = Covers.decoded(k % 3 == 0 ? 1000 : 1500, k % 3 == 0 ? 1000 : 2000, (int) (Tokens.TILE_FOCUSED * THOR), (int) (Tokens.TILE_FOCUSED * THOR));
            COVERS[k] = Preview.art("Cover " + k, d[0], d[1]);
        }
        return COVERS[k];
    }

    static List<TopView.Row> rows(int n) {
        List<TopView.Row> rows = new ArrayList<>();
        List<Tile> recent = new ArrayList<>(), big = new ArrayList<>();
        int i = 0;
        for (String title : titles(n)) {
            Tile t = new Tile(title, "Super 16", "snap");
            t.meta = i % 3 == 0 ? (2 + i % 40) + " h played" : "Not played yet";
            t.image = cover(i);
            t.average = Preview.average(t.image);
            big.add(t);
            if (i % 500 == 7 && recent.size() < 10) {
                Tile r = new Tile(title, "Super 16", "snap");
                r.image = t.image; r.average = t.average; r.meta = t.meta;
                recent.add(r);
            }
            i++;
        }
        rows.add(new TopView.Row(Systems.RECENTS, true, recent));
        rows.add(new TopView.Row("Super 16", false, big));
        for (int s = 0; s < Preview.SYSTEMS.length; s++) if (!"Super 16".equals(Preview.SYSTEMS[s])) {
            List<Tile> l = new ArrayList<>();
            for (int k = 0; k < Preview.GAMES[s].length; k++) {
                Tile t = Preview.game(Preview.GAMES[s][k], Preview.SYSTEMS[s], "Not played yet", 276, 368, true);
                l.add(t);
            }
            rows.add(new TopView.Row(Preview.SYSTEMS[s], false, l));
        }
        return rows;
    }

    static int showingCalls;

    static TopView view(List<TopView.Row> rows) {
        TopView v = new TopView(new Context(), Preview.tokens(null), THOR, 1f);
        v.setOther(true);
        List<Tile> dock = new ArrayList<>();
        for (String a : Preview.DOCK) dock.add(Preview.app(a, (int) (TopView.DOCK_ICON * THOR), true));
        v.setData(rows, dock);
        v.setOptions(Preview.OPTIONS, Preview.SWITCHES, Preview.SWITCH_NAMES);
        v.setFolder("SD card/roms");
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return Preview.facts(); }
            @Override public void showing(TopView.Row row, int first, int last) { showingCalls++; }
        });
        v.setStatus("9:41", "Sun, Dec 6", "Sunday, December 6", 82, false, 3);
        v.hostLayout(Preview.TOP_W, Preview.TOP_H);
        return v;
    }

    // ---- the films ------------------------------------------------------------------------------------------------
    static final Canvas NONE = new Canvas(null, 0, 0);
    static final int R = KeyEvent.KEYCODE_DPAD_RIGHT, L = KeyEvent.KEYCODE_DPAD_LEFT, D = KeyEvent.KEYCODE_DPAD_DOWN, U = KeyEvent.KEYCODE_DPAD_UP,
            X = KeyEvent.KEYCODE_BUTTON_X, BB = KeyEvent.KEYCODE_BUTTON_B, R1 = KeyEvent.KEYCODE_BUTTON_R1, L1 = KeyEvent.KEYCODE_BUTTON_L1,
            R2 = KeyEvent.KEYCODE_BUTTON_R2, L2 = KeyEvent.KEYCODE_BUTTON_L2, HOME = Input.KEYCODE_MOVE_HOME;

    final TopView v;
    final Budget frames, keys;
    /** frames from each key to the view's rest (input to settle), and the keys counted */
    long settleFrames;
    int settleKeys, lateKeys;

    TopBudget(TopView v, String name) {
        this.v = v;
        frames = new Budget("top " + name, Budget.HZ120);
        keys = new Budget("top " + name + " (keys)", Budget.HZ120);
    }

    /** a key down (repeat: its repeat count) and up, as Home's dispatchKeyEvent hands them to the view, timed */
    void key(int code, int repeat, boolean up) {
        KeyEvent e = new KeyEvent(KeyEvent.ACTION_DOWN, code, repeat);
        keys.begin();
        KeyEvent k = v.keyboard(e, false);
        if (!v.wakeBy(k)) v.onKeyDown(k.getKeyCode(), k);
        keys.end();
        if (!up) return;
        KeyEvent u = new KeyEvent(KeyEvent.ACTION_UP, code, 0);
        keys.begin();
        KeyEvent ku = v.keyboard(u, false);
        if (!v.wakeBy(ku)) v.onKeyUp(ku.getKeyCode(), ku);
        keys.end();
    }

    /** frames drawn by this film and the draw calls they made (what a device's display list would record) */
    long drawn, calls0 = NONE.calls;

    /** n frames at 120 Hz, each timed */
    void frames(int n) {
        drawn += n;
        for (int f = 0; f < n; f++) {
            SystemClock.now += Preview.FRAME;
            frames.begin();
            v.hostDraw(NONE);
            frames.end();
        }
    }

    /** frames until the view stops asking for more (at most n), each timed; how many */
    int rest(int n) {
        for (int f = 0; f < n; f++) {
            int before = v.animationFrames;
            drawn++;
            SystemClock.now += Preview.FRAME;
            frames.begin();
            v.hostDraw(NONE);
            frames.end();
            if (v.animationFrames == before) return f + 1;
        }
        return n;
    }

    /** a key pressed and let go, then its frames to rest (counted as input to settle) */
    void tap(int code) {
        int asked = v.invalidations + v.animationFrames;
        key(code, 0, true);
        // (the key's effect is in the very next frame: the view asked for one as it took the key)
        if (v.invalidations + v.animationFrames == asked) lateKeys++;
        Preview.backdrop(v);	// (the focused game's screenshot comes: Art.backdrop, BACKDROP_DELAY_MS later on a device)
        settleFrames += rest(240);
        settleKeys++;
    }

    /** the view at rest at the row's start (not timed) */
    void home(int tab) {
        Preview.settle(v);
        while (v.tab() != tab) { v.onKeyDown(R1, new KeyEvent(KeyEvent.ACTION_DOWN, R1)); Preview.settle(v); }
        v.onKeyDown(HOME, new KeyEvent(KeyEvent.ACTION_DOWN, HOME));
        Preview.settle(v);
    }

    void hero() {
        home(1);
        for (int i = 0; i < 4; i++) v.onKeyDown(R, new KeyEvent(KeyEvent.ACTION_DOWN, R));
        Preview.settle(v);
        for (int i = 0; i < 10; i++) tap(R);
        for (int i = 0; i < 10; i++) tap(L);
    }

    void page() {
        home(1);
        v.onKeyDown(R2, new KeyEvent(KeyEvent.ACTION_DOWN, R2));
        Preview.settle(v);
        for (int i = 0; i < 3; i++) {
            tap(X);
            tap(R);
            tap(BB);
            tap(R);
        }
    }

    void held() {
        home(1);
        for (int i = 0; i < 40; i++) v.onKeyDown(R2, new KeyEvent(KeyEvent.ACTION_DOWN, R2));
        Preview.settle(v);
        // right held: the down, 400 ms, then a repeat every 50 ms (6 frames at 120 Hz) for 3 s
        key(R, 0, false);
        frames(48);
        for (int rep = 1; rep <= 60; rep++) { key(R, rep, false); frames(6); }
        KeyEvent up = new KeyEvent(KeyEvent.ACTION_UP, R, 0);
        keys.begin();
        v.onKeyUp(R, up);
        keys.end();
        settleFrames += rest(360);
        settleKeys++;
        for (int i = 0; i < 6; i++) tap(R2);
        for (int i = 0; i < 6; i++) tap(L2);
    }

    void letters() {
        home(1);
        for (int i = 0; i < 6; i++) tap(D);
        for (int i = 0; i < 6; i++) tap(U);
    }

    void tabs() {
        home(0);
        for (int i = 0; i < 6; i++) tap(R1);
        for (int i = 0; i < 6; i++) tap(L1);
    }

    /** screen care: five steps (the bar and the foot a px or two on), the dim, a key that only wakes */
    int careFrames, careSteps;
    void care() {
        home(1);
        for (int i = 0; i < 5; i++) { v.careStep(); careFrames += rest(400); careSteps++; }
        v.dim();
        rest(400);
        tap(R);	// (only wakes)
    }

    static final String[] FILMS = { "hero", "page", "held", "letters", "tabs", "care" };

    void film(String name) {
        switch (name) {
            case "hero": hero(); break;
            case "page": page(); break;
            case "held": held(); break;
            case "letters": letters(); break;
            case "tabs": tabs(); break;
            default: care(); break;
        }
    }

    // ---- the costs that are not per frame ---------------------------------------------------------------------------

    static long cpu() { return java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime(); }

    static long heap() {
        Runtime rt = Runtime.getRuntime();
        for (int i = 0; i < 3; i++) { System.gc(); try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        return rt.totalMemory() - rt.freeMemory();
    }

    /** the view made, given n games, laid out and drawn once: cpu ms of each part (the best of a few, warm) */
    static double[] coldView(List<TopView.Row> rows) {
        double best[] = { 1e9, 1e9, 1e9, 1e9 };
        for (int i = 0; i < 6; i++) {
            long c0 = cpu();
            TopView v = new TopView(new Context(), Preview.tokens(null), THOR, 1f);
            long c1 = cpu();
            v.setData(rows, new ArrayList<>());
            long c2 = cpu();
            v.hostLayout(Preview.TOP_W, Preview.TOP_H);
            long c3 = cpu();
            SystemClock.now += Preview.FRAME;
            v.hostDraw(NONE);
            long c4 = cpu();
            double[] t = { (c1 - c0) / 1e6, (c2 - c1) / 1e6, (c3 - c2) / 1e6, (c4 - c3) / 1e6 };
            for (int k = 0; k < 4; k++) best[k] = Math.min(best[k], t[k]);
        }
        return best;
    }

    static void scaling() {
        int[] sizes = { 1000, 2000, 5000, 10000 };
        double[] ms = new double[sizes.length];
        long[] bytes = new long[sizes.length];
        Paint.realMetrics = true;
        for (int k = 0; k < COVERS.length; k++) cover(k);	// (the shared covers made before the memory is measured)
        for (int round = 0; round < 2; round++)	// (the first round warms the JIT: the second is reported)
            for (int i = 0; i < sizes.length; i++) {
                List<TopView.Row> rows = rows(sizes[i]);
                double[] c = coldView(rows);
                ms[i] = c[1];
                rows = null;
                long h0 = heap();
                rows = rows(sizes[i]);
                TopView v = view(rows);
                Preview.settle(v);
                long h1 = heap();
                bytes[i] = h1 - h0;
                if (round == 1) System.out.println(String.format("  %5d games: view made %.2f ms, setData %.2f ms, layout %.2f ms, first frame %.2f ms; tiles and view %.1f MB on the heap",
                        sizes[i], c[0], c[1], c[2], c[3], bytes[i] / 1048576.0));
                if (v.getWidth() < 0) System.out.println();	// (v kept alive to the measure)
            }
        System.out.println(String.format("  each game more: %.0f bytes (10000 against 1000; the rest is fixed: the other tabs' made-up art)",
                (bytes[3] - bytes[0]) / 9000.0));
        // linear or better: 10000 games cost no more than 10x 1000's (plus a fixed part), 5000 no more than 2.5x 2000's
        check(ms[3] <= 10 * ms[0] + 2 && ms[2] <= 2.5 * ms[1] + 2, String.format("setData scales linearly (%.2f, %.2f, %.2f, %.2f ms)", ms[0], ms[1], ms[2], ms[3]));
        check(bytes[0] > 0 && bytes[3] <= 12L * bytes[0] + (1 << 20), "the memory the view keeps scales linearly (" + bytes[0] + " .. " + bytes[3] + " bytes)");
    }

    /** cold start's share of the view: made, 5000 games given, laid out, its first frame (the entrance waiting) */
    static void cold() {
        Paint.realMetrics = true;
        List<TopView.Row> rows = rows(GAMES);
        double[] c = coldView(rows);
        double total = c[0] + c[1] + c[2] + c[3];
        System.out.println(String.format("cold start, the view's part (warm JIT, best of 6, cpu): made %.2f ms, 5000 games given %.2f ms, laid out %.2f ms, first frame %.2f ms: %.2f ms",
                c[0], c[1], c[2], c[3], total));
        // (the first frame within one frame of the 120 Hz panel, on this host's one core; ART on a little core is slower)
        check(total <= Budget.HZ120, String.format("the view's part of a cold start fits a frame (%.2f ms)", total));
    }

    /** onTrimMemory at every level: what the covers keep (Covers.plan), the bytes, the next frame */
    static void trims() {
        int[] levels = { 5, 10, 15, 20, 40, 60, 80 };
        String[] names = { "RUNNING_MODERATE", "RUNNING_LOW", "RUNNING_CRITICAL", "UI_HIDDEN", "BACKGROUND", "MODERATE", "COMPLETE" };
        for (int i = 0; i < levels.length; i++) {
            List<TopView.Row> rows = rows(GAMES);
            TopView v = view(rows);
            new TopBudget(v, "trim").home(1);
            // the covers near the view, held as HomeActivity's listener holds them (distinct pictures: real bytes)
            Covers held = new Covers(Covers.MAX_BYTES);
            TopView.Row row = rows.get(1);
            int[] d = Covers.decoded(1500, 2000, (int) (Tokens.TILE_FOCUSED * THOR), (int) (Tokens.TILE_FOCUSED * THOR));
            held.begin();
            for (int k = 0; k < 40; k++) {
                Tile t = row.tiles.get(k);
                t.image = new Bitmap(new BufferedImage(d[0], d[1], BufferedImage.TYPE_INT_ARGB));
                held.near(t);
            }
            held.bound();
            long before = held.bytes();
            int plan = Covers.plan(levels[i]);
            int asked = showingCalls;
            if (plan != Covers.KEEP) held.trim(plan == Covers.ALL ? null : v::onScreen);
            long after = held.bytes();
            int onScreen = 0;
            for (Tile t : row.tiles) if (v.onScreen(t) && t.image != null) onScreen++;
            SystemClock.now += Preview.FRAME;
            v.hostDraw(NONE);
            boolean drawn = v.drawnFocusTile;
            System.out.println(String.format("  trim %-17s (%2d): %s; covers held %.1f MB -> %.1f MB, %d on the screen keep theirs; next frame drawn: %b",
                    names[i], levels[i], plan == Covers.KEEP ? "nothing let go" : plan == Covers.ALL ? "every cover" : "the covers off the screen",
                    before / 1048576.0, after / 1048576.0, onScreen, drawn));
            check(drawn, "after a trim at " + names[i] + " the next frame still draws the focused card");
            check(showingCalls == asked, "a trim at " + names[i] + " asks for nothing again (it is decoded again when it is needed)");
            if (levels[i] < 20) check(after == before, names[i] + " (not sent since Android 14): nothing let go while Home is in front");
            else if (levels[i] < 40) check(after < before && onScreen > 0, "UI_HIDDEN: the covers off the screen go, those on it stay");
            else check(after == 0, names[i] + ": every cover goes");
            int was = showingCalls;
            v.reportAgain();
            check(showingCalls > was, "back in front after a trim (onStart): the cards near the view are asked for again");
        }
    }

    /**
     * Home's fill (HomeActivity.fill, on the main thread before the first frame and again at each library change):
     * every game's play facts in words. Before: a plural looked up and a NumberFormat made per game (Played.of);
     * after: once per value (Played.Memo). Timed on the host's Resources stand-in (its lookups are cheaper than
     * Android's: the count is what carries over)
     */
    static void words() {
        Context c = new Context();
        long[] secs = new long[GAMES];
        int[] plays = new int[GAMES];
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < GAMES; i++) {
            // (most of a big library never played; some played a few minutes, a few for hours)
            int kind = r.nextInt(10);
            secs[i] = kind < 7 ? 0 : kind < 9 ? 60L * (1 + r.nextInt(50)) : 3600L * (1 + r.nextInt(30));
            plays[i] = secs[i] == 0 ? 0 : 1 + r.nextInt(20);
        }
        double before = 1e9, after = 1e9;
        int lookups = 0;
        String[] a = new String[GAMES], b = new String[GAMES];
        for (int round = 0; round < 5; round++) {
            long t0 = cpu();
            for (int i = 0; i < GAMES; i++) a[i] = Played.of(c, secs[i], plays[i]);
            long t1 = cpu();
            Played.Memo m = new Played.Memo(c);
            for (int i = 0; i < GAMES; i++) b[i] = m.of(secs[i], plays[i]);
            long t2 = cpu();
            before = Math.min(before, (t1 - t0) / 1e6);
            after = Math.min(after, (t2 - t1) / 1e6);
            lookups = m.lookups;
        }
        System.out.println(String.format("Home's fill, 5000 games' play facts in words: %d lookups and %.2f ms before, %d lookups and %.2f ms after (host stand-in)",
                GAMES, before, lookups, after));
        check(Arrays.equals(a, b), "the facts in words are the same, said once per value");
        check(lookups <= 120, "5000 games' facts: a lookup per value said (" + lookups + "), not per game");
        check(after < before, "the fill's words take less time");
    }

    public static void main(String[] a) throws Exception {
        File out = a.length > 1 && "evidence".equals(a[0]) ? new File(a[1]) : null;
        SystemClock.now = 1_000_000_000L;
        Paint.realMetrics = true;
        List<Budget> all = new ArrayList<>(), allKeys = new ArrayList<>();
        try (Budget.Squeeze q = Budget.squeeze()) {
            System.out.println("top budget: " + q.what + "; " + GAMES + " games, density " + THOR + ", 1920x1080 at 120 Hz");
            for (String f : FILMS) {
                TopBudget b = new TopBudget(view(rows(GAMES)), f);
                // (two passes of the same runs: the frames recorded in one, the keys in the other)
                b.frames.measure(() -> b.film(f), 3, 5);
                b.keys.measure(() -> b.film(f), 1, 5);
                check(b.frames.report(), "the " + f + " film's frames within the budget");
                check(b.keys.report(), "the " + f + " film's keys within the budget");
                System.out.println(String.format("  %.0f draw calls a frame on average (recorded into a display list on a device: not timed here)",
                        (NONE.calls - b.calls0) / (double) Math.max(1, b.drawn)));
                check(b.lateKeys == 0, "every key of the " + f + " film asks for the next frame (" + b.lateKeys + " did not)");
                if (b.settleKeys > 0) {
                    // (settleFrames: summed over the cold, warm and measured runs alike: the same each run)
                    double perKey = b.settleFrames / (double) b.settleKeys;
                    System.out.println(String.format("  input to settle: %.1f frames (%.0f ms at 120 Hz) a key, on average", perKey, perKey * Budget.HZ120));
                }
                if (f.equals("care")) {
                    double per = b.careFrames / (double) b.careSteps;
                    System.out.println(String.format("  screen care: a step draws %.0f frames (%.2f s at 120 Hz), cpu p50 %s ms a frame: %.1f ms of the UI thread a step",
                            per, per / 120, Budget.ms(b.frames.p50()), per * b.frames.p50() / 1e6));
                    check(per <= 60, "a screen care step (one or two px) settles within half a second of frames (" + per + ")");
                }
                all.add(b.frames);
                allKeys.add(b.keys);
                if (out != null) { b.frames.csv(new File(out, "top-" + f + ".csv")); b.keys.csv(new File(out, "top-" + f + "-keys.csv")); }
            }
        }
        cold();
        words();
        System.out.println("the view's setData and memory against the library's size:");
        scaling();
        System.out.println("the system asking for memory, every level (Covers.plan; HomeActivity.trimMemory):");
        trims();
        if (out != null) {
            Budget.chart(new File(out, "top-frames.png"), "Top screen: onDraw per frame, 5000 games, one core shared with a busy sibling", all);
            Budget.chart(new File(out, "top-keys.png"), "Top screen: each key handled (keyboard, wakeBy, onKeyDown)", allKeys);
        }
        System.out.println("top budget: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }
}
