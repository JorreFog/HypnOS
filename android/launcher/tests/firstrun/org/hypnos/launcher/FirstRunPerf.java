package org.hypnos.launcher;

import android.content.Context;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The first run's performance on the host (round 7; docs/gaming-lineage/firstrun.md, Performance), through Budget
 * (tests/java/Budget.java). The first run draws on the top screen: 120 Hz, a frame's CPU within 8.33 / 4 = 2.08 ms.
 *   budget [dir]   onDraw and each key's own work through the language page (26 languages: down, R1 a screenful, L1
 *                  back) and the time zone page (every zone listed: down, pages, back), timed under one core and a busy
 *                  sibling: p99 within the budget (dir: CSVs and a chart)
 *   cold [dir]     FirstRunActivity's start to its first frame, each in a fresh JVM: the model and the view made, laid
 *                  out, drawn (the lists come later from the worker, as on the device: their arrival timed after)
 * What it is: FirstRunView's and FirstRun's own work on a JVM, on a canvas that records nothing; not ART, the GPU, the
 * helper's binder calls nor the package manager's (those are on the worker: FirstRunActivity.load).
 */
public final class FirstRunPerf {
    static int failed;

    static void film(FirstRunPreview.Scene s, Budget frame, Budget input, int[][] steps) {
        for (int[] st : steps) {
            input.begin();
            s.key(st[0]);
            input.end();
            for (int f = 0; f < st[1]; f++) {
                SystemClock.now += FRAME120;
                frame.begin();
                s.v.hostDraw(FirstRunPreview.NONE);
                frame.end();
            }
        }
        s.settle();
    }
    static final long FRAME120 = 1_000_000_000L / 120;

    static int[][] steps(int downs, int pages) {
        List<int[]> l = new ArrayList<>();
        for (int i = 0; i < downs; i++) l.add(new int[] { KeyEvent.KEYCODE_DPAD_DOWN, 14 });
        for (int i = 0; i < pages; i++) l.add(new int[] { KeyEvent.KEYCODE_BUTTON_R1, 40 });
        for (int i = 0; i < pages + 2; i++) l.add(new int[] { KeyEvent.KEYCODE_BUTTON_L1, 40 });
        return l.toArray(new int[0][]);
    }

    static boolean budget(File dir) throws Exception {
        List<Budget> all = new ArrayList<>();
        boolean ok = true;
        try (Budget.Squeeze sq = Budget.squeeze()) {
            System.out.println("budget: " + sq.what);
            for (int page : new int[] { FirstRun.LANGUAGE, FirstRun.TIMEZONE }) {
                FirstRunPreview.Scene s = new FirstRunPreview.Scene(FirstRunPreview.tokens(null), page);
                s.settle();
                String name = page == FirstRun.LANGUAGE ? "first run: language page, 26 languages" : "first run: time zone page, every zone";
                Budget f = new Budget(name + ", frames", Budget.HZ120), in = new Budget(name + ", keys", Budget.HZ120);
                int[][] st = steps(page == FirstRun.LANGUAGE ? 12 : 30, page == FirstRun.LANGUAGE ? 2 : 6);
                Budget none = new Budget("(not recorded)", Budget.HZ120);
                f.measure(() -> film(s, f, none, st), 3, 8);
                in.measure(() -> film(s, none, in, st), 1, 30);
                all.add(f); all.add(in);
            }
            for (Budget b : all) ok &= b.report();
            if (dir != null) {
                for (Budget b : all) b.csv(new File(dir, b.name.replaceAll("[^A-Za-z0-9]+", "-") + ".csv"));
                Budget.chart(new File(dir, "firstrun-budget.png"), "First run (top screen): CPU per frame and per key (120 Hz, limit 2.08 ms)", all);
            }
        }
        if (!ok) { failed++; System.out.println("FAIL first run: a film's p99 over its budget"); }
        return ok;
    }

    /** one start in this fresh JVM: the first frame (no lists yet), then the lists told as the worker would */
    static void coldOne() {
        long t0 = System.nanoTime();
        FirstRunPreview.Fake host = new FirstRunPreview.Fake();
        FirstRun m = new FirstRun(host, 0);
        host.m = m;
        FirstRunView v = new FirstRunView(new Context(), FirstRunPreview.tokens(null), FirstRunPreview.DP, 1f, m);
        v.hostLayout(FirstRunPreview.W, FirstRunPreview.H);
        SystemClock.now += FRAME120;
        v.hostDraw(FirstRunPreview.NONE);
        long t1 = System.nanoTime();
        // (the worker's lists: a Scene makes them as FirstRunActivity.load does, the view told)
        new FirstRunPreview.Scene(FirstRunPreview.tokens(null), 0);
        long t2 = System.nanoTime();
        System.out.println("COLD " + (t1 - t0) + " " + (t2 - t1));
    }

    static void cold(File dir) throws Exception {
        final int n = 7;
        long[] first = new long[n], lists = new long[n];
        try (Budget.Squeeze sq = Budget.squeeze()) {
            System.out.println("cold: " + sq.what + "; " + n + " fresh JVMs");
            for (int i = 0; i < n; i++) {
                String java = new File(System.getProperty("java.home"), "bin/java").getPath();
                List<String> cmd = new ArrayList<>(Arrays.asList(java, "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path")));
                for (String p : new String[] { "font.regular", "font.medium" }) if (System.getProperty(p) != null) cmd.add("-D" + p + "=" + System.getProperty(p));
                cmd.add(FirstRunPerf.class.getName()); cmd.add("cold-one");
                Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    for (String l; (l = r.readLine()) != null; )
                        if (l.startsWith("COLD ")) { String[] f = l.split(" "); first[i] = Long.parseLong(f[1]); lists[i] = Long.parseLong(f[2]); }
                }
                p.waitFor();
                if (first[i] == 0) throw new IllegalStateException("a cold start printed nothing");
            }
        }
        long[] a = first.clone(), b = lists.clone();
        Arrays.sort(a); Arrays.sort(b);
        String line = String.format("first run: cold start to the first frame %.1f ms (median of %d fresh JVMs, %.1f..%.1f), the lists told after it %.1f ms more",
                a[n / 2] / 1e6, n, a[0] / 1e6, a[n - 1] / 1e6, b[n / 2] / 1e6);
        System.out.println(line);
        if (dir != null) { dir.mkdirs(); java.nio.file.Files.writeString(new File(dir, "firstrun-cold.txt").toPath(), line + "\n"); }
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "budget";
        File dir = args.length > 1 ? new File(args[1]) : null;
        if (mode.equals("cold-one")) { coldOne(); return; }
        if (mode.equals("cold")) cold(dir); else budget(dir);
        System.out.println("FirstRunPerf " + mode + ": " + (failed == 0 ? "within the budget" : failed + " failed"));
        if (failed > 0) System.exit(1);
    }
}
