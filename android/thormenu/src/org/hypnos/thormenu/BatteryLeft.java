package org.hypnos.thormenu;

/**
 * How long the battery lasts at the current draw (round 10): the charge left (BatteryManager's CHARGE_COUNTER, µAh)
 * over the current drawn from it (CURRENT_NOW, µA), the draw smoothed over the readings so one busy second (a loading
 * screen, a shader compile) doesn't swing it by hours. Shown in the menu's statistics chip and the in-game strip's
 * Full mode; nothing while charging, or while either number is missing.
 *
 * Units and sign: Android documents µAh and µA, and CURRENT_NOW as + into the battery, but kernels differ (some give
 * mAh and mA, some give draining as +). So:
 *   - the direction comes from the battery's status, never from the sign alone: charging, full or "not charging" (on
 *     power but held: the charge limit, Charge bypass) is no estimate (onPower);
 *   - the units come from the charge counter, the one number whose size can't be mistaken: under 100 000 it is mAh
 *     (no handheld's battery has under 100 mAh), and the current is then mA too (a driver keeps one scale). The
 *     current's own size isn't trusted: a few mA of µA while on power would read as amps;
 *   - the sign of the first reading is taken as this device's "draining"; a reading of the other sign means power is
 *     coming in after all (a charger plugged, a balance on bypass): nothing is shown and the smoothing starts again.
 * So a wrong guess shows nothing (past 99 h, or a sign that flips), never a confident wrong time. Unverified on a Thor:
 * `adb shell dumpsys battery` and /sys/class/power_supply/battery/{charge_counter,current_now,status} show which it
 * gives.
 *
 * Pure Java (host-tested). Not thread-safe: one owner thread (ThorMenu's worker).
 */
final class BatteryLeft {
    /** the share of a new reading in the smoothed draw (about the last 4 readings: a few seconds in the menu, ~10 s on
     *  the strip, which reads every third second) */
    static final double WEIGHT = 0.25;
    /** the longest and shortest estimate shown (minutes): past 99 h it says nothing useful, under 1 min it's empty */
    static final int MIN_MIN = 1, MAX_MIN = 99 * 60;
    static final long UNKNOWN = Long.MIN_VALUE;

    private double draw = Double.NaN; // µA, smoothed
    private boolean wasCharging;
    private int sign; // the draining sign seen in this session (0: none yet)

    /**
     * A reading: the charge counter (µAh, or mAh: above), the current (µA or mA as the counter, either sign), the
     * battery on power (onPower). Returns the minutes left at the smoothed draw, or -1: on power, a number missing, no
     * draw, a sign against the session's.
     */
    int update(long charge, long current, boolean charging) {
        if (charging != wasCharging) { reset(); wasCharging = charging; }
        if (charging || charge == UNKNOWN || current == UNKNOWN || charge <= 0 || current == 0) return -1;
        final int s = current > 0 ? 1 : -1;
        if (sign != 0 && s != sign) { reset(); sign = s; return -1; }
        sign = s;
        final boolean milli = charge < 100_000;
        final double uah = milli ? charge * 1000.0 : charge;
        final double ua = milli ? Math.abs(current) * 1000.0 : Math.abs(current);
        draw = Double.isNaN(draw) ? ua : draw + WEIGHT * (ua - draw);
        return minutes(uah, draw);
    }

    /** the battery is on power, whatever the current says: charging, full, or plugged but held ("not charging":
     *  the charge limit, Charge bypass); BatteryManager.BATTERY_STATUS_* and isCharging() */
    static boolean onPower(int status, boolean charging) {
        return charging || status == STATUS_CHARGING || status == STATUS_FULL || status == STATUS_NOT_CHARGING;
    }
    /** BatteryManager.BATTERY_STATUS_CHARGING, _NOT_CHARGING, _FULL (their values: the preview's build has no android.os) */
    static final int STATUS_CHARGING = 2, STATUS_NOT_CHARGING = 4, STATUS_FULL = 5;

    /** forget the smoothed draw (the screen went off: the next readings are a new session) */
    void reset() { draw = Double.NaN; sign = 0; }

    /** the minutes a charge (µAh) lasts at a draw (µA), or -1 out of the shown range */
    static int minutes(double uah, double ua) {
        if (!(ua > 0) || !(uah > 0)) return -1;
        final double m = uah / ua * 60.0;
        if (m < MIN_MIN || m > MAX_MIN) return -1;
        return (int) Math.round(m);
    }

    /** a BatteryManager property's value as read (Integer.MIN_VALUE / Long.MIN_VALUE: not there) */
    static long property(long v) { return v == Long.MIN_VALUE || v == Integer.MIN_VALUE ? UNKNOWN : v; }

    /** the menu's words: "3 h 10 min left", "45 min left" (numbers as the locale writes them); "" for -1 */
    static String words(int minutes) {
        if (minutes < 0) return "";
        if (minutes < 60) return Str.f(R.string.stats_left_min, Str.num(minutes));
        return Str.f(R.string.stats_left, Str.num(minutes / 60), Str.num(minutes % 60));
    }
}
