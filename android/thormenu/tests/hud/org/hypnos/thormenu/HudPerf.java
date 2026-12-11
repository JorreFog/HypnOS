package org.hypnos.thormenu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.Locale;

/**
 * The in-game strip's cost on the host (tests/perf.sh: one pinned core with a busy sibling on it), HudModel and
 * HudView as they are, through tests/hud's Java2D stand-ins, on a canvas that only counts (the UI thread's part):
 *   - a frame: HudView.onDraw while it fades in, while its width springs (a field arriving), and a plain redraw (a
 *     value changed), at 120 Hz (the top panel); p50/p95/p99/worst against 8.33 ms / 4;
 *   - a tick: HudModel.format, what Hud runs on the main thread each second (Full) or minute (Battery and time);
 *   - its polling over an hour as Hud schedules it (HudModel.nextTickMs, TEMP_EVERY): the main thread's wakeups, the
 *     redraws, hypnos-hwd's STATS (the sysfs reads behind the temperature), in each mode.
 * Host numbers: to compare versions on one machine (tests/perf.sh with OLD=), not the device's.
 */
public final class HudPerf {
    static { HostStr.init(); }
    static final float DP = 3f; // (the top panel: 1920x1080 at 480 dpi)
    static final double BUDGET_MS = 1000.0 / 120 / 4;
    /** the thread's CPU time: the strip's own cost on this core, not the time the busy sibling held it meanwhile */
    static final java.lang.management.ThreadMXBean CPU = java.lang.management.ManagementFactory.getThreadMXBean();

    static HudView view(HudModel m) {
        HudView v = new HudView(new Context(), m, Theme17.fallback(), DP);
        v.hostLayout(Math.round(HudView.WINDOW_W * DP), Math.round(HudView.WINDOW_H * DP));
        return v;
    }

    static long[] add(long[] a, int n, long v) { if (n == a.length) a = Arrays.copyOf(a, n * 2); a[n] = v; return a; }
    static double pct(long[] s, int n, double p) { return n == 0 ? 0 : s[Math.min(n - 1, (int) Math.floor(p * n))] / 1e6; }

    public static void main(String[] a) {
        final int reps = a.length > 0 ? Integer.parseInt(a[0]) : 20;
        Paint.realMetrics = true;
        final Canvas none = new Canvas(null);
        long[] frame = new long[4096], tick = new long[4096];
        int nf = 0, nt = 0;
        for (int r = -5; r < reps; r++) {                  // (five runs warm up: classes, the JIT)
            for (int mode = HudModel.BASIC; mode <= HudModel.FULL; mode++) {
                SystemClock.now = 1_000_000 + r * 100_000L;
                HudModel m = new HudModel();
                m.mode(mode);
                m.battery(81, false);
                m.time(21, 7, true);
                m.temp(47);
                m.fps(59.8f, SystemClock.now);
                m.format(SystemClock.now);
                HudView v = view(m);
                v.fadeIn();
                // the fade in, and a field arriving (the width springs), each frame drawn until it rests
                for (int k = 0; k < 120; k++) {
                    SystemClock.now += k % 3 == 2 ? 9 : 8;
                    if (k == 40) { m.temp(61); m.fps(120f, SystemClock.now); m.format(SystemClock.now); v.invalidate(); }
                    final int before = v.animationFrames;
                    final long t0 = CPU.getCurrentThreadCpuTime();
                    v.hostDraw(none);
                    final long t = CPU.getCurrentThreadCpuTime() - t0;
                    if (r >= 0) frame = add(frame, nf++, t);
                    if (v.animationFrames == before && k > 40) break;
                }
                // a minute of ticks: format, and a redraw when it changed
                for (int s = 0; s < 60; s++) {
                    SystemClock.now += 1000;
                    m.fps(30 + s % 30, SystemClock.now);
                    m.time(21, 8 + s / 60, true);
                    final long t0 = CPU.getCurrentThreadCpuTime();
                    final boolean changed = m.format(SystemClock.now);
                    final long t1 = CPU.getCurrentThreadCpuTime();
                    if (r >= 0) tick = add(tick, nt++, t1 - t0);
                    if (changed) {
                        final long t2 = CPU.getCurrentThreadCpuTime();
                        v.hostDraw(none);
                        if (r >= 0) frame = add(frame, nf++, CPU.getCurrentThreadCpuTime() - t2);
                    }
                }
            }
        }
        Arrays.sort(frame, 0, nf);
        Arrays.sort(tick, 0, nt);
        System.out.printf(Locale.ROOT, "HudView.onDraw (cpu): %d frames, p50 %.4f p95 %.4f p99 %.4f worst %.4f ms (budget %.2f)%n",
            nf, pct(frame, nf, .5), pct(frame, nf, .95), pct(frame, nf, .99), frame[nf - 1] / 1e6, BUDGET_MS);
        System.out.printf(Locale.ROOT, "HudModel.format (a tick, cpu): %d ticks, p50 %.4f p99 %.4f worst %.4f ms%n",
            nt, pct(tick, nt, .5), pct(tick, nt, .99), tick[nt - 1] / 1e6);
        // an hour of Hud's schedule, each mode: main-thread wakeups (ticks), hwd STATS (the worker's sysfs reads)
        for (int mode = HudModel.BASIC; mode <= HudModel.FULL; mode++) {
            long wall = 1_700_000_000_000L + 17_345, end = wall + 3_600_000L;
            int ticks = 0, stats = 0;
            while (wall < end) {
                if (HudModel.wantsTemp(mode) && ticks % HudModel.TEMP_EVERY == 0) stats++;
                ticks++;
                wall += HudModel.nextTickMs(mode, wall);
            }
            System.out.printf(Locale.ROOT, "an hour shown, %s: %d ticks (main-thread wakeups), %d hwd STATS%n",
                mode == HudModel.FULL ? "Full" : "Battery and time", ticks, stats);
        }
        final double p99 = pct(frame, nf, .99);
        if (p99 > BUDGET_MS) { System.out.println("FAIL: HudView p99 " + p99 + " ms over " + BUDGET_MS); System.exit(1); }
    }
}
