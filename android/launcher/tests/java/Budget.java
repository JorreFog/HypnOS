package org.hypnos.launcher;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The frame budget harness (tests only, shared by the top and the bottom screen's timings): each onDraw, or each
 * input-to-settle path, timed under a pessimistic squeeze and held against a fraction of the panel's frame.
 *
 * The Thor's top panel runs at 120 Hz (8.33 ms a frame), the bottom one at 60 Hz (16.7 ms). Home draws next to a
 * game that wants every big core and the GPU, so a frame here may only take a quarter of that (MARGIN): 2.08 ms on
 * the top screen, 4.17 ms on the bottom one. The host is faster per core than the Thor's little cores but runs no ART,
 * so the harness makes it worse on purpose instead of pretending: the JVM is pinned to one core (`taskset -c 0`, by
 * the script that starts it: preview.sh's $budget) and squeeze() starts a busy sibling process on that same core (it
 * ends with the test, or by itself when the JVM is gone), so the frames share their core, its caches and the JIT's
 * threads with a load that never yields.
 *
 * Two clocks per frame:
 *   - cpu: the thread's own CPU time (CLOCK_THREAD_CPUTIME_ID): the work of the frame, with the sibling's cache and
 *     branch predictor pollution in it but none of the time the scheduler gave the sibling. This is the one checked:
 *     p99 within frame / MARGIN.
 *   - wall: System.nanoTime around the frame: cpu plus every slice the sibling took in the middle of it (CFS gives two
 *     busy tasks on one core turns of a few ms each). Reported, never checked: it is mostly the host's scheduler (and
 *     whatever else the host runs on that core), and the Thor's has 8 cores, Home's UI thread not sharing one with
 *     the game's main thread.
 *
 * Runs: the film is run cold first (the first run: the interpreter and the JIT compiling: reported as the cold
 * numbers, never checked: ART's AOT-compiled profile on the device starts warm), then `warm` more runs thrown away,
 * then `runs` steady runs whose frames are pooled for p50, p95, p99 and the worst. The spread: the steady runs' p99s,
 * least to most, so a reader sees how far a repeat moves (stated, and a run's numbers are comparable when it is small).
 * The check: the steady cpu p99 within frame / MARGIN.
 * A before and after compared in one process (compare) run alternately, so the machine's state is the same for both.
 *
 *   Budget b = new Budget("top: the game page", Budget.HZ120);
 *   b.measure(film, 2, 10);	// film: a Runnable that calls b.begin() and b.end() around each frame it draws
 *   ok &= b.report();
 *
 * What it does not prove: the device's speed (ART, the little cores' clocks, thermal limits), RenderThread and the
 * GPU's time (the views draw on a canvas that records nothing here), nor the game's effect on memory bandwidth.
 */
public final class Budget {
    public static final double HZ120 = 1000.0 / 120, HZ60 = 1000.0 / 60;
    /** a frame here takes at most a quarter of the panel's frame: the rest is the game's (the big cores are its) */
    public static final int MARGIN = 4;

    final String name;
    final double frameMs, limitMs;
    private final ThreadMXBean mx = ManagementFactory.getThreadMXBean();
    private final boolean hasCpu;
    // (the samples of the run being recorded; null: not recording)
    private long[] wall = new long[4096], cpu = new long[4096];
    private int n;
    private long w0, c0;
    private boolean recording;
    /** the cold run's samples, and the steady runs' each (ns) */
    long[] coldWall = new long[0], coldCpu = new long[0];
    final List<long[]> runWall = new ArrayList<>(), runCpu = new ArrayList<>();
    /** every steady frame, sorted (ns) */
    long[] steadyWall = new long[0], steadyCpu = new long[0];

    public Budget(String name, double frameMs) {
        this.name = name;
        this.frameMs = frameMs;
        this.limitMs = frameMs / MARGIN;
        boolean c = mx.isCurrentThreadCpuTimeSupported();
        if (c && !mx.isThreadCpuTimeEnabled()) mx.setThreadCpuTimeEnabled(true);
        hasCpu = c;
    }

    /** a frame starts (allocates nothing) */
    public void begin() {
        c0 = hasCpu ? mx.getCurrentThreadCpuTime() : 0;
        w0 = System.nanoTime();
    }

    /** the frame ends: its two times recorded, when a run is being recorded */
    public void end() {
        long w = System.nanoTime() - w0, c = hasCpu ? mx.getCurrentThreadCpuTime() - c0 : w;
        if (!recording) return;
        if (n == wall.length) { wall = Arrays.copyOf(wall, n * 2); cpu = Arrays.copyOf(cpu, n * 2); }
        wall[n] = w;
        cpu[n++] = c;
    }

    /** one run of the film recorded: its samples {wall, cpu} */
    private long[][] record(Runnable film) {
        n = 0;
        recording = true;
        film.run();
        recording = false;
        return new long[][] { Arrays.copyOf(wall, n), Arrays.copyOf(cpu, n) };
    }

    /** the film cold, warm times thrown away, then runs steady runs pooled */
    public Budget measure(Runnable film, int warm, int runs) {
        long[][] cold = record(film);
        coldWall = cold[0];
        coldCpu = cold[1];
        for (int i = 0; i < warm; i++) film.run();
        steady(film, runs);
        return this;
    }

    private void steady(Runnable film, int runs) {
        for (int i = 0; i < runs; i++) add(record(film));
        pool();
    }

    private void add(long[][] r) { runWall.add(r[0]); runCpu.add(r[1]); }

    private void pool() {
        steadyWall = concat(runWall);
        steadyCpu = concat(runCpu);
        Arrays.sort(steadyWall);
        Arrays.sort(steadyCpu);
    }

    private static long[] concat(List<long[]> l) {
        int t = 0;
        for (long[] a : l) t += a.length;
        long[] o = new long[t];
        int at = 0;
        for (long[] a : l) { System.arraycopy(a, 0, o, at, a.length); at += a.length; }
        return o;
    }

    /**
     * a before and an after of the same film timed in one process, run for run alternately (the machine's state, its
     * clocks and the sibling's load the same for both); each is then reported on its own
     */
    public static void compare(Budget before, Runnable filmBefore, Budget after, Runnable filmAfter, int warm, int runs) {
        long[][] cb = before.record(filmBefore), ca = after.record(filmAfter);
        before.coldWall = cb[0]; before.coldCpu = cb[1];
        after.coldWall = ca[0]; after.coldCpu = ca[1];
        for (int i = 0; i < warm; i++) { filmBefore.run(); filmAfter.run(); }
        for (int i = 0; i < runs; i++) { before.add(before.record(filmBefore)); after.add(after.record(filmAfter)); }
        before.pool();
        after.pool();
    }

    /** the q-quantile of sorted samples (nearest rank), ns */
    static long q(long[] sorted, double q) {
        if (sorted.length == 0) return 0;
        int i = (int) Math.ceil(q * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, i))];
    }

    static String ms(long ns) { return String.format("%.3f", ns / 1e6); }

    static long[] sorted(long[] a) { long[] s = a.clone(); Arrays.sort(s); return s; }

    public long p50() { return q(steadyCpu, 0.50); }
    public long p95() { return q(steadyCpu, 0.95); }
    public long p99() { return q(steadyCpu, 0.99); }
    public long worst() { return q(steadyCpu, 1.0); }
    public long wallP99() { return q(steadyWall, 0.99); }
    public long frames() { return steadyCpu.length; }

    /** the steady runs' p99s (cpu), least and most: how far one repeat moves */
    public long[] spread() {
        long lo = Long.MAX_VALUE, hi = 0;
        for (long[] r : runCpu) { long p = q(sorted(r), 0.99); lo = Math.min(lo, p); hi = Math.max(hi, p); }
        return runCpu.isEmpty() ? new long[] { 0, 0 } : new long[] { lo, hi };
    }

    /**
     * within the budget: the steady cpu p99 within frame / MARGIN. The wall clock is reported, not checked: on a host
     * that runs other tests (other pinned JVMs and their siblings on the same core) a scheduler's slice can reach
     * 10 ms or more, which says nothing about the frame's own work
     */
    public boolean ok() { return p99() <= limitMs * 1e6; }

    /** the numbers printed (ms), and whether they are within the budget */
    public boolean report() {
        long[] s = spread();
        long[] cc = sorted(coldCpu);
        System.out.println(String.format("budget %s: %d frames x %d runs at %.0f Hz, limit %s ms (frame / %d)",
                name, runCpu.isEmpty() ? 0 : runCpu.get(0).length, runCpu.size(), 1000 / frameMs, String.format("%.2f", limitMs), MARGIN));
        System.out.println(String.format("  cpu  p50 %s  p95 %s  p99 %s  worst %s ms; p99 per run %s..%s ms (spread x%.2f)",
                ms(p50()), ms(p95()), ms(p99()), ms(worst()), ms(s[0]), ms(s[1]), s[0] > 0 ? s[1] / (double) s[0] : 0));
        System.out.println(String.format("  wall p50 %s  p95 %s  p99 %s  worst %s ms (with the sibling's slices: reported, not checked; the frame is %.2f ms)",
                ms(q(steadyWall, 0.5)), ms(q(steadyWall, 0.95)), ms(wallP99()), ms(q(steadyWall, 1)), frameMs));
        System.out.println(String.format("  cold run (interpreter and JIT, not checked): cpu p50 %s  p99 %s  worst %s ms",
                ms(q(cc, 0.5)), ms(q(cc, 0.99)), ms(q(cc, 1))));
        boolean ok = ok();
        if (!ok) System.out.println("FAIL budget " + name + ": cpu p99 " + ms(p99()) + " ms over " + String.format("%.2f", limitMs) + " ms");
        return ok;
    }

    /** the steady samples (and the cold run's) as CSV for charts: run,frame,wall_ns,cpu_ns (run -1: cold) */
    public void csv(File f) throws IOException {
        File dir = f.getParentFile();
        if (dir != null) dir.mkdirs();
        try (PrintWriter w = new PrintWriter(f, StandardCharsets.UTF_8)) {
            w.println("run,frame,wall_ns,cpu_ns");
            for (int i = 0; i < coldCpu.length; i++) w.println("-1," + i + "," + coldWall[i] + "," + coldCpu[i]);
            for (int r = 0; r < runCpu.size(); r++)
                for (int i = 0; i < runCpu.get(r).length; i++) w.println(r + "," + i + "," + runWall.get(r)[i] + "," + runCpu.get(r)[i]);
        }
    }

    // ---- the squeeze: one core, shared with a process that never yields ----------------------------------------------

    /** the busy sibling while it runs (close() ends it); what the throttle is, in words */
    public static final class Squeeze implements AutoCloseable {
        final Process sibling;
        public final String what;
        Squeeze(Process p, String what) { sibling = p; this.what = what; }
        public boolean running() { return sibling != null && sibling.isAlive(); }
        @Override public void close() {
            if (sibling == null) return;
            sibling.destroy();
            try { sibling.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    /** the CPUs this process may run on, as /proc/self/status says ("0", "0-3"); "" where unknown */
    static String cpus() {
        try {
            for (String l : Files.readAllLines(Paths.get("/proc/self/status")))
                if (l.startsWith("Cpus_allowed_list:")) return l.substring(l.indexOf(':') + 1).trim();
        } catch (IOException | RuntimeException e) { /* not Linux */ }
        return "";
    }

    /**
     * The busy sibling started on the core this JVM is pinned to (a child inherits the affinity); it spins in sh and
     * stops by itself once this JVM is gone (it looks for it between spins), so a killed test leaves nothing behind.
     * Not pinned (no taskset, or another OS): no sibling, and the report says the numbers are the host's free run.
     */
    public static Squeeze squeeze() {
        String c = cpus();
        if (c.isEmpty() || c.contains("-") || c.contains(",")) return new Squeeze(null, "not pinned (CPUs " + (c.isEmpty() ? "unknown" : c) + "): the host's free run, no squeeze");
        long me = ProcessHandle.current().pid();
        try {
            Process p = new ProcessBuilder("sh", "-c", "while kill -0 " + me + " 2>/dev/null; do i=0; while [ $i -lt 20000 ]; do i=$((i+1)); done; done")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            Runtime.getRuntime().addShutdownHook(new Thread(p::destroy));
            return new Squeeze(p, "pinned to CPU " + c + " with a busy sibling (pid " + p.pid() + ") on the same core");
        } catch (IOException e) {
            return new Squeeze(null, "pinned to CPU " + c + ", no sibling (" + e.getMessage() + ")");
        }
    }

    // ---- a chart of the distributions (evidence, never a check): one PNG, frame times on a log axis -----------------

    /** the cpu frame times of each budget as a cumulative distribution, the limit as a line (PNG at f) */
    public static void chart(File f, String title, List<Budget> all) throws IOException {
        int W = 1200, H = 160 + 46 * all.size() + 360;
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new java.awt.Color(0xFCF8FF));
        g.fillRect(0, 0, W, H);
        g.setColor(new java.awt.Color(0x1D1A22));
        g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 24));
        g.drawString(title, 40, 44);
        g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 15));
        g.drawString("CPU time per frame, cumulative (x: ms, log scale; y: share of frames); dashed: each budget's limit (frame / " + MARGIN + ")", 40, 70);
        int L = 90, T = 100, PW = W - 140, PH = 320;
        double lo = Math.log10(0.005), hi = Math.log10(20);
        g.setColor(new java.awt.Color(0xE7E0EC));
        for (double v : new double[] { 0.01, 0.1, 1, 10 }) {
            int x = L + (int) ((Math.log10(v) - lo) / (hi - lo) * PW);
            g.drawLine(x, T, x, T + PH);
        }
        for (int i = 0; i <= 4; i++) g.drawLine(L, T + PH * i / 4, L + PW, T + PH * i / 4);
        g.setColor(new java.awt.Color(0x49454F));
        for (double v : new double[] { 0.01, 0.1, 1, 10 }) {
            int x = L + (int) ((Math.log10(v) - lo) / (hi - lo) * PW);
            g.drawString(v + " ms", x - 18, T + PH + 20);
        }
        for (int i = 0; i <= 4; i++) g.drawString((100 - 25 * i) + "%", L - 46, T + PH * i / 4 + 5);
        int[] colours = { 0x6750A4, 0xB3261E, 0x006A60, 0x7D5260, 0x386A20, 0x0061A4, 0x8B5000, 0x984061, 0x5B5D72, 0x00658E };
        int y = T + PH + 56;
        for (int k = 0; k < all.size(); k++) {
            Budget b = all.get(k);
            java.awt.Color col = new java.awt.Color(colours[k % colours.length]);
            g.setColor(col);
            g.setStroke(new java.awt.BasicStroke(2.5f));
            long[] s = b.steadyCpu;
            int px = -1, py = -1;
            for (int i = 0; i < s.length; i += Math.max(1, s.length / 600)) {
                double v = Math.max(0.005, s[i] / 1e6);
                int x = L + (int) ((Math.log10(v) - lo) / (hi - lo) * PW), yy = T + PH - (int) ((i + 1) / (double) s.length * PH);
                if (px >= 0) g.drawLine(px, py, x, yy);
                px = x; py = yy;
            }
            int lx = L + (int) ((Math.log10(b.limitMs) - lo) / (hi - lo) * PW);
            g.setStroke(new java.awt.BasicStroke(1.5f, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER, 1, new float[] { 6, 6 }, 0));
            g.drawLine(lx, T, lx, T + PH);
            g.fillRect(40, y - 12, 16, 16);
            g.setColor(new java.awt.Color(0x1D1A22));
            g.drawString(String.format("%s: p50 %s, p99 %s, worst %s ms (limit %.2f ms) %s", b.name, ms(b.p50()), ms(b.p99()), ms(b.worst()),
                    b.limitMs, b.ok() ? "within" : "OVER"), 66, y + 2);
            y += 46;
        }
        g.dispose();
        File dir = f.getParentFile();
        if (dir != null) dir.mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }
}
