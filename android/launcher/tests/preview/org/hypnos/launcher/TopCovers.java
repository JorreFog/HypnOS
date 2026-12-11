package org.hypnos.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The top screen's covers on a cold cache, against the frame budget (tests/java/Budget; preview.sh runs it pinned to
 * one core with a busy sibling, as TopBudget):
 *
 *   decode     box art as it comes from a scraper (PNG thumbnails, large JPEG scans) written to a fresh folder, synced
 *              and dropped from the page cache (dd iflag=nocache: no root needed; said when it can't), then decoded by
 *              Decode.cover at the card's size: the worker's time per cover, cold and warm. On the host's javax.imageio,
 *              not Skia: the order of magnitude and the cold/warm difference, not the Thor's numbers.
 *   arrival    what a decoded cover costs the main thread when it comes (Art.cover's post: the card given it, its
 *              average colour, Covers.bound, a redraw) and the frames drawn as a screen of covers comes in: held to
 *              the 120 Hz budget like any frame.
 *   queue      Art's one worker, modelled with the decode time measured above, behind the real view and its
 *              showing(): (a) a process started again on a saved place in the middle of 5000 games, (b) right held for
 *              3 s across the row and let go. Before: the covers asked for in index order and every one decoded in
 *              turn; after: the focused card's first, then outward (Covers.order), and a card the view has left is not
 *              decoded (Covers.Near). Measured: how long after the start, or after the key is let go, until every
 *              card on the screen has its cover, and how many decodes were for cards no longer near.
 *
 *   TopCovers                checks (exit 1 on a failure)
 *   TopCovers evidence <dir> the same, the frames as CSV there
 */
public final class TopCovers {
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top covers: " + what);
    }

    static final int CARD = (int) (Tokens.TILE_FOCUSED * TopBudget.THOR);

    // ---- decode, cold --------------------------------------------------------------------------------------------
    static BufferedImage scan(int w, int h, int seed) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x6750A4 ^ seed * 0x10307), w, h, new Color(0xF2B8B5 ^ seed * 0x30103)));
        g.fillRect(0, 0, w, h);
        java.util.Random r = new java.util.Random(seed);
        // (detail, as a scan has: compression has work to do)
        for (int k = 0; k < 400; k++) {
            g.setColor(new Color(r.nextInt(0xFFFFFF)));
            g.fillOval(r.nextInt(w), r.nextInt(h), 8 + r.nextInt(w / 6), 8 + r.nextInt(h / 6));
        }
        g.dispose();
        return i;
    }

    /** the kinds of files: a libretro thumbnail (PNG), scraped JPEG scans of two sizes, a square PNG */
    static final Object[][] KINDS = { { "png", 512, 712 }, { "jpg", 1000, 1400 }, { "jpg", 1500, 2000 }, { "png", 640, 640 } };

    static boolean dropped;

    static List<File> files(File dir, int n) throws Exception {
        List<File> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Object[] k = KINDS[i % KINDS.length];
            File f = new File(dir, "cover-" + i + "." + k[0]);
            try (FileOutputStream o = new FileOutputStream(f)) {
                javax.imageio.ImageIO.write(scan((Integer) k[1], (Integer) k[2], i), (String) k[0], o);
                o.getFD().sync();
            }
            l.add(f);
        }
        return l;
    }

    /** the files dropped from the page cache (posix_fadvise DONTNEED through GNU dd); false: they could not be */
    static boolean drop(List<File> l) {
        try {
            boolean ok = true;
            for (File f : l) {
                Process p = new ProcessBuilder("dd", "if=" + f.getPath(), "iflag=nocache", "count=0", "status=none")
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                ok &= p.waitFor() == 0;
            }
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    static double decodeMs;	// (the cold decode's median, for the queue's model)

    static void decode() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("hypnos-covers").toFile();
        try {
            List<File> l = files(dir, 24);
            // (a warm-up: the decoders' classes loaded and compiled, so cold below means the page cache alone)
            for (int r = 0; r < 3; r++) for (File f : l) Decode.cover(f.getPath(), CARD, CARD);
            dropped = drop(l);
            long[] cold = new long[l.size()], warm = new long[l.size()];
            for (int i = 0; i < l.size(); i++) {
                long t0 = System.nanoTime();
                Bitmap b = Decode.cover(l.get(i).getPath(), CARD, CARD);
                cold[i] = System.nanoTime() - t0;
                check(b != null && Math.max(b.getWidth(), b.getHeight()) <= 2 * CARD, "the cover decodes at about its card's size (" + l.get(i).getName() + ")");
            }
            for (int i = 0; i < l.size(); i++) {
                long t0 = System.nanoTime();
                Decode.cover(l.get(i).getPath(), CARD, CARD);
                warm[i] = System.nanoTime() - t0;
            }
            Arrays.sort(cold);
            Arrays.sort(warm);
            decodeMs = Budget.q(cold, 0.5) / 1e6;
            long bytes = 0;
            for (File f : l) bytes += f.length();
            System.out.println(String.format("covers decoded at a %d px card, 24 files (%.1f MB: PNG thumbnails, JPEG scans to 1500x2000), %s:",
                    CARD, bytes / 1048576.0, dropped ? "dropped from the page cache first" : "page cache NOT dropped (fresh files)"));
            System.out.println(String.format("  cold p50 %s  p99 %s ms; warm p50 %s  p99 %s ms (the worker's time, javax.imageio, not Skia)",
                    Budget.ms(Budget.q(cold, 0.5)), Budget.ms(Budget.q(cold, 0.99)), Budget.ms(Budget.q(warm, 0.5)), Budget.ms(Budget.q(warm, 0.99))));
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }

    // ---- a cover's arrival on the main thread ----------------------------------------------------------------------
    static void arrival(File out) throws Exception {
        Budget arrive = new Budget("top cover arrives (main thread)", Budget.HZ120), frames = new Budget("top frames as covers arrive", Budget.HZ120);
        Bitmap[] pics = new Bitmap[6];
        for (int i = 0; i < pics.length; i++) pics[i] = new Bitmap(scan(CARD * 3 / 4, CARD, i));
        Runnable film = () -> {
            List<TopView.Row> rows = TopBudget.rows(TopBudget.GAMES);
            for (Tile t : rows.get(1).tiles) { t.image = null; t.average = 0; }
            TopView v = TopBudget.view(rows);
            TopBudget b = new TopBudget(v, "arrival");
            b.home(1);
            Covers held = new Covers(Covers.MAX_BYTES);
            List<Tile> row = rows.get(1).tiles;
            held.begin();
            for (int k = 0; k < 24; k++) held.near(row.get(k));
            Canvas none = new Canvas(null, 0, 0);
            for (int k = 0; k < 24; k++) {
                Tile t = row.get(k);
                // (Art.cover's post: the card still wants it, it is given it and its colour, the bound kept, a redraw)
                arrive.begin();
                if (held.holds(t)) {
                    t.image = pics[k % pics.length];
                    t.average = Art_average(t.image);
                    held.bound();
                    v.invalidate();
                }
                arrive.end();
                // (two covers a frame: a 120 Hz frame is shorter than a decode)
                if (k % 2 == 1) {
                    SystemClock.now += Preview.FRAME;
                    frames.begin();
                    v.hostDraw(none);
                    frames.end();
                }
            }
        };
        arrive.measure(film, 3, 5);
        frames.measure(film, 3, 5);
        check(arrive.report(), "a cover's arrival on the main thread within the budget");
        check(frames.report(), "the frames as a screen of covers arrives within the budget");
        if (out != null) { arrive.csv(new File(out, "top-cover-arrival.csv")); frames.csv(new File(out, "top-cover-frames.csv")); }
    }

    /** Art.average's 4x4 samples (Art itself is Android's: the same arithmetic) */
    static int Art_average(Bitmap b) { return Preview.average(b); }

    // ---- Art's worker, modelled -----------------------------------------------------------------------------------
    static final class Job {
        final Tile tile;
        final java.util.function.BooleanSupplier near;
        Job(Tile tile, java.util.function.BooleanSupplier near) { this.tile = tile; this.near = near; }
    }

    /** the view, its listener as HomeActivity's (before: index order, every decode; after: Covers.order and Near) */
    static final class Model {
        final boolean after;
        final TopView v;
        final ArrayDeque<Job> queue = new ArrayDeque<>();
        final java.util.Set<Tile> pending = new java.util.HashSet<>();
        final Covers.Near near = new Covers.Near();
        final Bitmap pic = new Bitmap(new BufferedImage(CARD * 3 / 4, CARD, BufferedImage.TYPE_INT_ARGB));
        int decoded, stale, skipped;
        TopView.Row lastRow;
        int lastFirst, lastLast;
        double busy;	// (ms the worker still has on the decode it is in)

        Model(boolean after, List<TopView.Row> rows) {
            this.after = after;
            for (TopView.Row r : rows) for (Tile t : r.tiles) { t.image = null; t.average = 0; }
            v = new TopView(new android.content.Context(), Preview.tokens(null), TopBudget.THOR, 1f);
            v.setData(rows, new ArrayList<>());
            v.setListener(new TopView.Listener() {
                @Override public void open(Tile t, int row) { }
                @Override public void focused(Tile t) { }
                @Override public void showing(TopView.Row row, int first, int last) { report(row, first, last); }
            });
            v.hostLayout(Preview.TOP_W, Preview.TOP_H);
        }

        void report(TopView.Row row, int first, int last) {
            last = Math.min(last, row.tiles.size() - 1);
            lastRow = row; lastFirst = first; lastLast = last;
            int[] ks;
            if (after) { near.set(row, first, last); ks = Covers.order(first, last, v.focusIndex()); }
            else { ks = new int[last - first + 1]; for (int i = 0; i < ks.length; i++) ks[i] = first + i; }
            for (int k : ks) {
                Tile t = row.tiles.get(k);
                if (t.image != null || !pending.add(t)) continue;
                final int at = k;
                queue.add(new Job(t, after ? () -> near.near(row, at) : () -> true));
            }
        }

        /** ms of the worker's time pass (decodes of decodeMs each) */
        void work(double ms) {
            busy -= ms;
            while (busy <= 0 && !queue.isEmpty()) {
                Job j = queue.poll();
                pending.remove(j.tile);
                if (!j.near.getAsBoolean()) { skipped++; continue; }
                busy += decodeMs;
                j.tile.image = pic;
                decoded++;
                int k = lastRow.tiles.indexOf(j.tile);
                if (k < lastFirst || k > lastLast) stale++;
            }
            if (queue.isEmpty() && busy < 0) busy = 0;
        }

        /** frames (and the worker) until every card on the screen has its cover: ms, or -1 past limit */
        double untilCovered(double limitMs) {
            Canvas none = new Canvas(null, 0, 0);
            for (double t = 0; t <= limitMs; t += Budget.HZ120) {
                SystemClock.now += Preview.FRAME;
                v.hostDraw(none);
                work(Budget.HZ120);
                if (covered()) return t;
            }
            return -1;
        }

        boolean covered() {
            TopView.Row r = lastRow;
            int f = v.focusIndex();
            int shown = 0;
            for (int k = Math.max(0, f - 8); k < Math.min(r.tiles.size(), f + 9); k++) {
                if (!v.onScreen(r.tiles.get(k))) continue;
                if (r.tiles.get(k).image == null) return false;
                shown++;
            }
            return shown >= 5;	// (a screen's cards drawn, the row at rest on the focus or nearly)
        }
    }

    /** the two cases timed, before and after, with a decode of ms each: {start, after the key, decodes, stale, skipped} x 2 */
    static double[][] queue(double ms) {
        decodeMs = ms;
        double[][] res = new double[2][];
        for (int mode = 0; mode < 2; mode++) {
            boolean after = mode == 1;
            // (a) a start on a saved place in the middle of the 5000
            List<TopView.Row> rows = TopBudget.rows(TopBudget.GAMES);
            Model m = new Model(after, rows);
            new TopBudget(m.v, "queue").home(1);
            for (int i = 0; i < 300; i++) m.v.onKeyDown(KeyEvent.KEYCODE_BUTTON_R2, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R2));
            Preview.settle(m.v);
            m.queue.clear(); m.pending.clear();
            for (TopView.Row r : rows) for (Tile t : r.tiles) t.image = null;
            m.v.reportAgain();
            double start = m.untilCovered(20_000);
            // (b) right held 3 s from the 300th game (the down, 400 ms, a repeat every 50 ms), let go
            Model h = new Model(after, TopBudget.rows(TopBudget.GAMES));
            new TopBudget(h.v, "queue").home(1);
            for (int i = 0; i < 40; i++) h.v.onKeyDown(KeyEvent.KEYCODE_BUTTON_R2, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R2));
            h.untilCovered(20_000);
            h.decoded = h.stale = h.skipped = 0;
            Canvas none = new Canvas(null, 0, 0);
            h.v.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0));
            for (int f = 0; f < 48; f++) { SystemClock.now += Preview.FRAME; h.v.hostDraw(none); h.work(Budget.HZ120); }
            for (int rep = 1; rep <= 60; rep++) {
                h.v.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, rep));
                for (int f = 0; f < 6; f++) { SystemClock.now += Preview.FRAME; h.v.hostDraw(none); h.work(Budget.HZ120); }
            }
            h.v.onKeyUp(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0));
            double land = h.untilCovered(60_000);
            res[mode] = new double[] { start, land, h.decoded, h.stale, h.skipped };
            System.out.println(String.format("  %2.0f ms a cover, %s: a start in the middle of the row: its screen's covers in %4.0f ms; right held 3 s and let go: the screen's covers %4.0f ms after, %d decodes (%d for cards left behind, %d skipped)",
                    ms, after ? "after " : "before", start, land, h.decoded, h.stale, h.skipped));
        }
        return res;
    }

    static void queue() {
        // (fixed decode times, so the model's checks never depend on this host's load: the host's cold median above, a
        // little core's guess for a scraped JPEG, and twice that)
        for (double ms : new double[] { 8, 16, 32 }) {
            double[][] res = queue(ms);
            check(res[1][0] >= 0 && res[1][0] < res[0][0], ms + " ms: a start in the middle of a long row: its screen's covers sooner (" + res[0][0] + " -> " + res[1][0] + " ms)");
            check(res[1][1] >= 0 && (res[0][1] < 0 || res[1][1] <= res[0][1]), ms + " ms: after a held key: the screen's covers no later (" + res[0][1] + " -> " + res[1][1] + " ms)");
            check(res[1][3] == 0 && res[1][3] <= res[0][3], ms + " ms: after a held key: no decode for a card left behind (" + res[0][3] + " -> " + res[1][3] + ")");
            if (ms >= 32) check(res[1][1] < res[0][1] * 0.8, ms + " ms: after a held key: the screen's covers at least a fifth sooner (" + res[0][1] + " -> " + res[1][1] + " ms)");
        }
        // the order itself
        check(Arrays.equals(Covers.order(10, 14, 12), new int[] { 12, 13, 11, 14, 10 }), "Covers.order: the focus, then outward");
        check(Arrays.equals(Covers.order(0, 4, 0), new int[] { 0, 1, 2, 3, 4 }) && Arrays.equals(Covers.order(0, 4, 9), new int[] { 4, 3, 2, 1, 0 }), "Covers.order at the ends");
        check(Covers.order(3, 2, 0).length == 0, "Covers.order: nothing to ask for");
        Covers.Near n = new Covers.Near();
        Object row = new Object();
        n.set(row, 5, 9);
        check(n.near(row, 5) && n.near(row, 9) && !n.near(row, 10) && !n.near(new Object(), 6), "Covers.Near: in the reported window of the reported row only");
    }

    public static void main(String[] a) throws Exception {
        File out = a.length > 1 && "evidence".equals(a[0]) ? new File(a[1]) : null;
        SystemClock.now = 1_000_000_000L;
        android.graphics.Paint.realMetrics = true;
        try (Budget.Squeeze q = Budget.squeeze()) {
            System.out.println("top covers: " + q.what);
            decode();
            arrival(out);
            System.out.println("Art's worker modelled (one worker, a fixed time a cover; the host's cold median is above), 5000 games:");
            queue();
        }
        System.out.println("top covers: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }
}
