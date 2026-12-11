package org.hypnos.launcher;

/**
 * Screen care for the Thor's AMOLED panels (parity row display.oled_care): what Home does about burn-in while it sits
 * still. Plain Java, tested on the host (tests/java CareTest); HomeActivity runs the clock, TopView draws.
 *
 *  - the shift: the parts of the top screen that never change place (the bar with the clock and the status, the foot
 *    with its hints) move along a slow orbit of a few pixels, one small step (at most STEP_MAX px each way) every
 *    SHIFT_MS while no input comes, so no pixel of their edges stays lit in one place for hours. The covers, the hero
 *    and the backdrop change with the focus and need none.
 *  - the dim: after DIM_MS without input Home dims to DIM (black over it: an OLED's black is its pixels off), well
 *    before Android turns the screen off (def_screen_off_timeout, 5 minutes in HypnOS); the first input only wakes it.
 *  - off: the options sheet's "Screen care" switch (the preference "screenCare", on unless turned off), kept across
 *    reboots.
 *
 * What lineage-24.0 has and why it isn't enough: frameworks/base's config_enableBurnInProtection (false, and only
 * for the ambient display: the Thor has none), LiveDisplay (vendor.lineage.livedisplay-service.sdm: colour modes and
 * picture adjustment, nothing for burn-in) and Dreams, which HypnOS turns off on purpose
 * (android/product/overlay/HypnosFrameworks: a screensaver would keep the SoC awake instead of letting it sleep).
 */
final class Care {
    /** how far the chrome may move from its place, each way (px) */
    static final int RADIUS = 4;
    /** the most one step moves it, each way (px): too little to see */
    static final int STEP_MAX = 2;
    /** a step once a minute while nothing happens */
    static final long SHIFT_MS = 60_000;
    /** dimmed after two minutes without input */
    static final long DIM_MS = 120_000;
    /** how dark the dim is (black's opacity over the screen) */
    static final float DIM = 0.7f;
    /** the orbit's length in steps before it repeats (a Lissajous figure on two periods prime to each other) */
    static final int PERIOD_X = 11, PERIOD_Y = 13, CYCLE = PERIOD_X * PERIOD_Y;

    /** the preference that turns it off (SharedPreferences "hypnos"), and its default */
    static final String PREF = "screenCare";	// (not shown: a preference's key)
    static final boolean DEFAULT_ON = true;

    /** the shift at step i (px, x then y): inside RADIUS, from 0, 0 at step 0 */
    static int x(int i) { return Math.round(RADIUS * (float) Math.sin(2 * Math.PI * Math.floorMod(i, CYCLE) / PERIOD_X)); }
    static int y(int i) { return Math.round(RADIUS * (float) Math.sin(2 * Math.PI * Math.floorMod(i, CYCLE) / PERIOD_Y)); }

    /** after idleMs without input: should the chrome step on (the step is taken at most once per SHIFT_MS) */
    static boolean shiftDue(long idleMs) { return idleMs >= SHIFT_MS; }

    /** after idleMs without input: should Home be dimmed */
    static boolean dimDue(long idleMs) { return idleMs >= DIM_MS; }

    /** when to look again after idleMs without input (ms): the next minute's step or the dim, whichever comes first */
    static long next(long idleMs) {
        long toShift = SHIFT_MS - Math.floorMod(idleMs, SHIFT_MS);
        long toDim = DIM_MS - idleMs;
        return toDim > 0 ? Math.min(toShift, toDim) : toShift;
    }

    /**
     * delay (ms from now, wallMs on the clock) moved on to the clock's next whole minute, so a step is taken in the
     * same wake as the clock's change on the bar (ACTION_TIME_TICK, sent at each whole minute: Status): an idle Home
     * woke twice a minute, the clock's and screen care's, one up to 59 s after the other; now once. The step comes up
     * to a minute later than its idle time says (the dim between 2 and 3 minutes, still before the screen goes off).
     */
    static long onMinute(long delay, long wallMs) {
        long at = wallMs + Math.max(0, delay);
        return Math.floorDiv(at + MINUTE - 1, MINUTE) * MINUTE - wallMs;
    }

    static final long MINUTE = 60_000;

    private Care() { }
}
