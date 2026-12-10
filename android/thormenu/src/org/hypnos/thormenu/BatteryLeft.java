package org.hypnos.thormenu;

/**
 * How long the battery lasts at the current draw (round 10): the charge left (BatteryManager's CHARGE_COUNTER, µAh)
 * over the current drawn from it (CURRENT_NOW, µA), the draw smoothed over the readings so one busy second (a loading
 * screen, a shader compile) doesn't swing it by hours. Shown in the menu's statistics chip and the in-game strip's
 * Full mode; nothing while charging, or while either number is missing.
 *
 * Units: Android documents µAh and µA, and the sign of CURRENT_NOW as + into the battery, but kernels differ (some give
 * mA, some draining as +). So: the direction comes from the battery's status (charging or not), never from the sign,
 * and a charge under 100 000 (under 100 mAh in µAh: no handheld's battery) is read as mAh, a current under 5 000 (5 mA
 * in µA: less than the screen alone) as mA. Unverified on a Thor: `adb shell dumpsys battery` and
 * /sys/class/power_supply/battery/{charge_counter,current_now} show which it gives.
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

    /**
     * A reading: the charge counter (µAh, or mAh: above), the current (µA or mA, either sign), the battery charging or
     * full. Returns the minutes left at the smoothed draw, or -1: charging, a number missing, no draw.
     */
    int update(long charge, long current, boolean charging) {
        if (charging != wasCharging) { draw = Double.NaN; wasCharging = charging; }
        if (charging || charge == UNKNOWN || current == UNKNOWN || charge <= 0 || current == 0) return -1;
        final double uah = charge < 100_000 ? charge * 1000.0 : charge;
        final double ua = Math.abs(current) < 5_000 ? Math.abs(current) * 1000.0 : Math.abs(current);
        draw = Double.isNaN(draw) ? ua : draw + WEIGHT * (ua - draw);
        return minutes(uah, draw);
    }

    /** forget the smoothed draw (the screen went off: the next readings are a new session) */
    void reset() { draw = Double.NaN; }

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
