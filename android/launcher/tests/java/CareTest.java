package org.hypnos.launcher;

/**
 * Screen care's rules on a PC (Care): the chrome's orbit stays within a few pixels, moves in steps too small to see,
 * visits every side and averages out where it was; the shift and the dim come only after their idle times, and the
 * clock looks again no later than the next of them.  java ... org.hypnos.launcher.CareTest
 */
public final class CareTest {
    private static int failed, passed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { System.out.println("FAIL " + what); failed++; }
    }

    public static void main(String[] a) {
        check(Care.x(0) == 0 && Care.y(0) == 0, "step 0 is the chrome's own place");
        int maxStep = 0, minX = 0, maxX = 0, minY = 0, maxY = 0;
        long sx = 0, sy = 0;
        java.util.Set<Long> places = new java.util.HashSet<>();
        for (int i = 0; i < Care.CYCLE; i++) {
            int x = Care.x(i), y = Care.y(i), nx = Care.x(i + 1), ny = Care.y(i + 1);
            maxStep = Math.max(maxStep, Math.max(Math.abs(nx - x), Math.abs(ny - y)));
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            sx += x; sy += y;
            places.add(((long) x << 32) ^ (y & 0xffffffffL));
        }
        check(maxStep <= Care.STEP_MAX, "a step moves at most " + Care.STEP_MAX + " px each way (was " + maxStep + ")");
        check(minX >= -Care.RADIUS && maxX <= Care.RADIUS && minY >= -Care.RADIUS && maxY <= Care.RADIUS, "never more than " + Care.RADIUS + " px from its place");
        check(minX == -Care.RADIUS && maxX == Care.RADIUS && minY == -Care.RADIUS && maxY == Care.RADIUS, "it reaches every side");
        check(Math.abs(sx) <= Care.CYCLE / 10 && Math.abs(sy) <= Care.CYCLE / 10, "over an orbit it spends as long on each side (" + sx + ", " + sy + ")");
        check(places.size() >= 40, "it visits many places, not a few (" + places.size() + ")");
        check(Care.x(Care.CYCLE) == Care.x(0) && Care.y(Care.CYCLE + 5) == Care.y(5), "the orbit repeats");
        check(Care.x(-1) == Care.x(Care.CYCLE - 1), "a step count that wrapped stays on the orbit");
        check(!Care.shiftDue(59_999) && Care.shiftDue(60_000), "the first step after a minute without input");
        check(!Care.dimDue(119_999) && Care.dimDue(120_000), "dimmed after two minutes without input");
        check(Care.next(0) == 60_000 && Care.next(30_000) == 30_000 && Care.next(60_000) == 60_000, "looks again at the next minute");
        check(Care.next(119_000) == 1_000, "or at the dim, if sooner");
        check(Care.next(200_000) == 40_000, "dimmed: the minutes go on (the shift carries on under the dim)");
        check(Care.DIM >= 0.5f && Care.DIM < 1f, "the dim leaves the screen readable through it");
        check(Care.DIM_MS < 300_000, "the dim comes before HypnOS's screen-off (5 minutes)");
        // the step on the clock's minute (Care.onMinute): never sooner than due, on a whole minute, within a minute
        boolean aligned = true;
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 1000; i++) {
            long wall = 1_700_000_000_000L + r.nextInt(86_400_000), d = r.nextInt(200_000), m = Care.onMinute(d, wall);
            aligned &= m >= d && (wall + m) % 60_000 == 0 && m < d + 60_000;
        }
        check(aligned, "a step is put off to the clock's next whole minute, never sooner, never a minute late");
        check(Care.onMinute(0, 120_000) == 0 && Care.onMinute(1, 120_000) == 60_000 && Care.onMinute(30_000, 100_000) == 80_000, "a whole minute is its own");
        // an idle hour on the top screen: the wakes (a wake: anything drawn, the clock's change or a step, within
        // the 0.3 s a step's frames last), before (screen care on its own timer, from the last input) and after
        int[] wakes = new int[2];
        for (int mode = 0; mode < 2; mode++) {
            java.util.TreeSet<Long> at = new java.util.TreeSet<>();
            long input = 1_700_000_017_345L;	// (the last input, 17.345 s into a minute)
            for (long m = (input / 60_000 + 1) * 60_000; m < input + 3_600_000; m += 60_000) at.add(m);	// (TIME_TICK)
            long t = input + (mode == 0 ? Care.SHIFT_MS : Care.onMinute(Care.SHIFT_MS, input));
            while (t < input + 3_600_000) {
                at.add(t);
                long idle = t - input;
                t += mode == 0 ? Care.next(idle) : Care.onMinute(Care.next(idle), t);
            }
            long last = Long.MIN_VALUE;
            for (long x : at) { if (x - last > 300) wakes[mode]++; last = x; }
        }
        System.out.println("an idle hour: " + wakes[0] + " wakes before (the clock and screen care apart), " + wakes[1] + " after (together)");
        check(wakes[1] <= 61 && wakes[1] * 3 < wakes[0] * 2, "an idle hour wakes about once a minute, not twice (" + wakes[0] + " -> " + wakes[1] + ")");
        System.out.println("CareTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private CareTest() { }
}
