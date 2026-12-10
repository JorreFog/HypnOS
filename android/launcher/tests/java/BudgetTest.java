package org.hypnos.launcher;

/**
 * The frame budget harness on its own (Budget): its quantiles, its squeeze started and gone again, and that it is not
 * blind: a frame that spins past the limit fails, one well within it passes.  java ... org.hypnos.launcher.BudgetTest
 * (tests/java/run.sh runs it under taskset -c 0 when there is one, so the squeeze is tried for real)
 */
public final class BudgetTest {
    private static int failed, passed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { System.out.println("FAIL " + what); failed++; }
    }

    static volatile long sink;

    /** busy for about us microseconds of this thread's CPU time */
    static void spin(long us) {
        java.lang.management.ThreadMXBean mx = java.lang.management.ManagementFactory.getThreadMXBean();
        long end = mx.getCurrentThreadCpuTime() + us * 1000;
        long x = sink;
        while (mx.getCurrentThreadCpuTime() < end) for (int i = 0; i < 200; i++) x = x * 31 + i;
        sink = x;
    }

    public static void main(String[] a) throws Exception {
        long[] s = new long[100];
        for (int i = 0; i < 100; i++) s[i] = i + 1;
        check(Budget.q(s, 0.5) == 50 && Budget.q(s, 0.99) == 99 && Budget.q(s, 1) == 100 && Budget.q(s, 0) == 1, "nearest-rank quantiles");
        check(Budget.q(new long[0], 0.99) == 0, "no samples: 0");
        check(Math.abs(Budget.HZ120 / Budget.MARGIN - 2.083) < 0.001 && Math.abs(Budget.HZ60 / Budget.MARGIN - 4.167) < 0.001,
                "the limits: 2.08 ms at 120 Hz, 4.17 ms at 60 Hz");
        long pid;
        try (Budget.Squeeze q = Budget.squeeze()) {
            System.out.println("squeeze: " + q.what);
            boolean pinned = !Budget.cpus().contains("-") && !Budget.cpus().contains(",") && !Budget.cpus().isEmpty();
            check(!pinned || q.running(), "pinned to one core: the busy sibling runs");
            pid = q.sibling == null ? -1 : q.sibling.pid();
            Budget fast = new Budget("a 0.2 ms frame", Budget.HZ120), slow = new Budget("a 3 ms frame", Budget.HZ120);
            Budget.compare(fast, () -> { for (int i = 0; i < 40; i++) { fast.begin(); spin(200); fast.end(); } },
                    slow, () -> { for (int i = 0; i < 20; i++) { slow.begin(); spin(3000); slow.end(); } }, 1, 3);
            boolean f = fast.report(), sl = slow.ok();
            System.out.println("the control, a 3 ms frame: cpu p99 " + Budget.ms(slow.p99()) + " ms, over the limit: " + !sl);
            check(f, "a 0.2 ms frame is within 2.08 ms");
            check(!sl, "a 3 ms frame is over 2.08 ms (the check is not blind)");
            check(fast.frames() == 120 && fast.runCpu.size() == 3 && fast.coldCpu.length == 40, "cold run kept apart, steady runs pooled");
            check(fast.p50() >= 190_000 && fast.p50() < 1_000_000, "cpu time measures the work (" + fast.p50() + " ns)");
            long[] sp = fast.spread();
            check(sp[0] > 0 && sp[1] >= sp[0], "the spread of the runs' p99s");
            java.io.File tmp = java.io.File.createTempFile("budget", ".csv");
            fast.csv(tmp);
            check(java.nio.file.Files.readAllLines(tmp.toPath()).size() == 1 + 40 + 120, "the CSV has every frame");
            tmp.delete();
        }
        if (pid > 0) {
            java.util.Optional<ProcessHandle> h = ProcessHandle.of(pid);
            check(!h.isPresent() || !h.get().isAlive(), "the sibling is gone once the squeeze is closed");
        }
        System.out.println("BudgetTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private BudgetTest() { }
}
