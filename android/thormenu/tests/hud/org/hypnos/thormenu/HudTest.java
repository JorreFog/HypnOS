package org.hypnos.thormenu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;

/**
 * The in-game strip on a PC (docs/gaming-lineage/hud.md): HudModel's rules and HudView's drawing, through the Java2D
 * stand-ins in tests/hud/shim (never packaged). Run by tests/hud-test.sh.
 *   checks          what each mode shows, the frame rate hidden without a source or once stale, the text of every
 *                   field at its edges, format() telling a change from none, when the strip is on screen, the
 *                   temperature read from hwd's STATS, the clock's arithmetic.
 *   alloc           a tick (HudModel.format) and a frame (HudView.onDraw) allocate 0 bytes, over an hour of ticks in
 *                   each mode with every value changing; a strip whose text did not change is not redrawn; Off draws
 *                   nothing. Run with -Xint.
 *   control         the same with an allocating text measure: the count sees allocations.
 *   render <dir>    overlay-r3-*.png: the strip in the corner of a made-up game frame at the top screen's size
 *                   (1920x1080, density 2), and a sheet of its states enlarged.
 * Host renders with made-up values and a made-up picture: not device screenshots.
 */
public final class HudTest {
    static { HostStr.init(); }
    static final float DP = 2f;
    static final int W = 1920, H = 1080;
    static int run, failed;

    static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    static String shown(HudModel m) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < HudModel.FIELDS; i++) if (m.len[i] > 0) b.append(b.length() > 0 ? " | " : "").append(m.field(i));
        return b.toString();
    }

    static HudModel full() {
        HudModel m = new HudModel();
        m.mode(HudModel.FULL);
        m.fps(59.6f, 1000);
        m.temp(47);
        m.battery(82, false);
        m.time(14, 5, true);
        return m;
    }

    static void checks() {
        HudModel m = full();
        check(m.format(1000) && shown(m).equals("60 FPS | 47°C | 82% | 14:05"), "Full: frame rate, temperature, battery, time (" + shown(m) + ")");
        // what the strip says to the accessibility services: its fields as words, the battery named, charging or low
        HudView said = new HudView(new Context(), m, Theme17.fallback(), DP);
        android.view.accessibility.AccessibilityNodeInfo node = new android.view.accessibility.AccessibilityNodeInfo();
        said.onInitializeAccessibilityNodeInfo(node);
        check("60 FPS, 47°C, battery 82%, 14:05".equals(String.valueOf(node.getText())), "accessibility: the strip's words (" + node.getText() + ")");
        m.battery(9, false); m.format(1001);
        check(said.spoken().equals("60 FPS, 47°C, battery 9%, low, 14:05"), "accessibility: a low battery is said low (" + said.spoken() + ")");
        m.battery(9, true); m.format(1002);
        check(said.spoken().equals("60 FPS, 47°C, battery 9%, charging, 14:05"), "accessibility: charging is said (" + said.spoken() + ")");
        m.battery(82, false); m.format(1003);
        check(!m.format(1500), "nothing changed: no redraw");
        m.fps(59.4f, 2000);
        check(m.format(2000) && m.field(HudModel.FPS).equals("59 FPS"), "a new frame rate: a redraw");
        m.fps(59.3f, 2500);
        check(!m.format(2500), "the same whole number again: no redraw");
        check(m.format(2500 + HudModel.STALE_MS + 1) && shown(m).equals("47°C | 82% | 14:05"), "no report for a while: the frame rate goes");
        m.fps(120f, 9000);
        check(m.format(9000) && m.field(HudModel.FPS).equals("120 FPS"), "and comes back with the next report");
        m.noFps();
        check(m.format(9001) && m.len[HudModel.FPS] == 0 && m.fields() == 3, "no source: the field is hidden, the rest stays");
        m.temp(HudModel.UNKNOWN);
        check(m.format(9002) && shown(m).equals("82% | 14:05"), "no temperature: hidden too");
        m.mode(HudModel.BASIC);
        m.fps(60, 9003);
        m.temp(50);
        check(!m.format(9003) && shown(m).equals("82% | 14:05"), "Battery and time: only those two, whatever else is known");
        m.mode(HudModel.OFF);
        check(m.format(9004) && m.fields() == 0, "Off: nothing");
        m.mode(7);
        check(m.mode() == HudModel.OFF && HudModel.clamp(-1) == HudModel.OFF && HudModel.clamp(2) == HudModel.FULL, "a mode out of range is Off");

        // the fields at their edges
        HudModel e = new HudModel();
        e.mode(HudModel.FULL);
        e.fps(0f, 0); e.temp(-5); e.battery(0, false); e.time(0, 0, true);
        e.format(0);
        check(shown(e).equals("0 FPS | -5°C | 0% | 00:00") && e.low, "zeros, a negative temperature, midnight (" + shown(e) + ")");
        e.fps(1234.5f, 0); e.temp(105); e.battery(100, true); e.time(23, 59, true);
        e.format(0);
        check(shown(e).equals("999 FPS | 105°C | 100% | 23:59") && !e.low && e.charging, "the largest values (" + shown(e) + ")");
        e.time(0, 7, false); e.format(0);
        check(e.field(HudModel.TIME).equals("12:07"), "12-hour time: midnight is 12");

        // (round 10) the time the battery lasts: Full only, not while charging, H:MM in the locale's digits
        HudModel bl = full();
        bl.left(185);
        check(bl.format(0) && shown(bl).equals("60 FPS | 47°C | 82% | 3:05 left | 14:05"), "Full: the time left after the battery (" + shown(bl) + ")");
        HudView blv = new HudView(new Context(), bl, Theme17.fallback(), DP);
        check(blv.spoken().equals("60 FPS, 47°C, battery 82%, 3:05 left, 14:05"), "accessibility: the time left is said (" + blv.spoken() + ")");
        bl.battery(82, true);
        check(bl.format(1) && bl.len[HudModel.LEFT] == 0, "charging: no time left");
        bl.battery(82, false); bl.left(99 * 60 + 59 + 600);
        bl.format(2);
        check(bl.field(HudModel.LEFT).equals("99:59 left"), "past 99 h: capped (" + bl.field(HudModel.LEFT) + ")");
        bl.left(-1); bl.format(3);
        check(bl.len[HudModel.LEFT] == 0, "unknown: left out");
        bl.left(45); bl.mode(HudModel.BASIC); bl.format(4);
        check(bl.len[HudModel.LEFT] == 0, "Basic: no time left");
        e.time(13, 30, false); e.format(0);
        check(e.field(HudModel.TIME).equals("1:30"), "12-hour time: no leading zero");
        e.time(9, 5, true); e.format(0);
        check(e.field(HudModel.TIME).equals("09:05"), "24-hour time: a leading zero");
        e.battery(15, false); e.format(0);
        check(e.low, "15 % and not charging: low");
        e.battery(15, true);
        check(e.format(0) && !e.low, "charging: not low, and the change is a redraw");
        e.battery(16, false); e.format(0);
        check(!e.low, "16 %: not low");
        HudModel none = new HudModel();
        none.mode(HudModel.FULL);
        check(none.fields() == 0 && (none.format(0) || true) && none.fields() == 0, "nothing known yet: nothing drawn");
        check(e.text.length >= "999 FPS-99°C100%12:00".length() + 4, "the buffer holds the longest text");

        // Full shown: the frame rate's and temperature's places are kept until they come (the strip grows once, not
        // once per field), or until the wait is over
        HudModel r = new HudModel();
        r.mode(HudModel.FULL);
        r.battery(82, false); r.time(14, 5, true);
        r.expect(HudModel.FPS, 2000); r.expect(HudModel.TEMP, 2000);
        check(r.format(0) && r.fields() == 4 && r.reserved[HudModel.FPS] && r.reserved[HudModel.TEMP] && r.len[HudModel.FPS] == 0,
                "Full, nothing read yet: four places, two kept empty (" + r.fields() + ")");
        r.fps(60, 400);
        check(r.format(500) && r.fields() == 4 && !r.reserved[HudModel.FPS] && r.reserved[HudModel.TEMP], "the frame rate comes into its place");
        check(r.format(2000) && r.fields() == 3 && !r.reserved[HudModel.TEMP], "no temperature by the time: its place goes");
        r.mode(HudModel.BASIC);
        r.expect(HudModel.FPS, 9000); r.expect(HudModel.TEMP, 9000);
        r.format(2100);
        check(!r.reserved[HudModel.FPS] && !r.reserved[HudModel.TEMP], "Battery and time keeps no place for them");

        // when it is on screen, and what each mode asks for
        check(!HudModel.visible(HudModel.OFF, true, true), "Off is never on screen");
        check(HudModel.visible(HudModel.BASIC, true, true) && HudModel.visible(HudModel.FULL, true, true), "a mode, a game on top, the screen lit: shown");
        check(!HudModel.visible(HudModel.FULL, false, true), "no game on the top screen: hidden");
        check(!HudModel.visible(HudModel.FULL, true, false), "the screen off: hidden");
        // what it listens to (round 7): nothing hidden or dark, only what the mode shows otherwise
        for (int mode = HudModel.OFF; mode <= HudModel.FULL; mode++) {
            check(HudModel.listening(mode, false, true) == 0, "mode " + mode + ", not shown: listens to nothing");
            check(HudModel.listening(mode, true, false) == 0, "mode " + mode + ", the screen off: no tick, battery, frame rate or STATS");
        }
        check(HudModel.listening(HudModel.OFF, true, true) == 0, "Off: listens to nothing");
        check(HudModel.listening(HudModel.BASIC, true, true) == (HudModel.LISTEN_TICK | HudModel.LISTEN_BATTERY),
            "Battery and time: its tick and the battery, no frame rate, no STATS");
        check(HudModel.listening(HudModel.FULL, true, true) == (HudModel.LISTEN_TICK | HudModel.LISTEN_BATTERY
            | HudModel.LISTEN_FPS | HudModel.LISTEN_TEMP), "Full: tick, battery, frame rate, STATS");
        // an hour of Full with the screen off for its second half: the main thread's wakeups and hwd's reads stop
        // with it (as Hud schedules them: a tick a second, STATS every TEMP_EVERY ticks, only while listening)
        int ticks = 0, stats = 0;
        for (int s = 0; s < 3600; s++) {
            final int l = HudModel.listening(HudModel.FULL, true, s < 1800);
            if ((l & HudModel.LISTEN_TICK) == 0) continue;
            if ((l & HudModel.LISTEN_TEMP) != 0 && ticks % HudModel.TEMP_EVERY == 0) stats++;
            ticks++;
        }
        check(ticks == 1800 && stats == 600, "Full, an hour, dark for half of it: " + ticks + " ticks, " + stats + " STATS (1800, 600)");
        check(HudModel.wantsFps(HudModel.FULL) && !HudModel.wantsFps(HudModel.BASIC) && !HudModel.wantsFps(HudModel.OFF), "only Full asks for the frame rate");
        check(HudModel.wantsTemp(HudModel.FULL) && !HudModel.wantsTemp(HudModel.BASIC), "only Full asks hwd for the temperature");
        check(HudModel.LABELS.length == 3 && Str.t(HudModel.LABELS[HudModel.BASIC]).equals("Battery and time"), "the row's three choices");
        check(HudModel.TICK_MS >= 1000, "at most one tick a second");

        // hwd's STATS
        check(HudModel.tempOf("cpu=12 cpu_mhz=2016 cpu_c=47 gpu_c=45 gpu=30 battery=82") == 47, "the CPU's temperature");
        check(HudModel.tempOf("cpu_c=47 gpu_c=52") == 52, "the hotter of CPU and GPU");
        check(HudModel.tempOf("gpu_c=44") == 44 && HudModel.tempOf("cpu_c=61.7 fan_pct=40") == 61, "one of the two; a fraction dropped");
        check(HudModel.tempOf("cpu=12 battery=82") == HudModel.UNKNOWN && HudModel.tempOf(null) == HudModel.UNKNOWN && HudModel.tempOf("") == HudModel.UNKNOWN, "none given: unknown");
        check(HudModel.tempOf("xcpu_c=99 cpu_c=40") == 40, "a key is matched whole");
        check(HudModel.tempOf("cpu_c=47000") == HudModel.UNKNOWN && HudModel.tempOf("cpu_c=") == HudModel.UNKNOWN, "millidegrees or nothing: not a temperature");
        check(HudModel.tempOf("cpu_c=-3") == -3, "below zero");

        // the clock
        check(HudModel.minuteOfDay(0, 0) == 0 && HudModel.minuteOfDay(86_399_999L, 0) == 1439, "the day's first and last minute");
        check(HudModel.minuteOfDay(0, 3_600_000) == 60 && HudModel.minuteOfDay(0, -3_600_000) == 1380, "east and west of UTC");
        check(HudModel.minuteOfDay(1_780_000_000_000L, 19_800_000) == (int) (((1_780_000_000_000L + 19_800_000) / 60_000) % 1440), "a half-hour zone");

        // the ticks: Full each second; Battery and time when the minute turns (and just after, never just before)
        check(HudModel.nextTickMs(HudModel.FULL, 1_780_000_030_200L) == HudModel.TICK_MS, "Full: a tick each second");
        final long at = 1_780_000_020_000L - Math.floorMod(1_780_000_020_000L, 60_000L) + 30_200; // (hh:mm:30.2)
        check(HudModel.nextTickMs(HudModel.BASIC, at) == 29_800 + HudModel.TICK_SLACK_MS, "Battery and time: the next tick when the minute turns");
        int wakes = 0, wrong = 0, lastMinute = -1;
        for (long t = at; t < at + 600_000;) { // (ten minutes of ticks: each one shows the minute that has just begun)
            t += HudModel.nextTickMs(HudModel.BASIC, t);
            wakes++;
            final int mm = HudModel.minuteOfDay(t, 0);
            if (mm == lastMinute) wrong++;
            lastMinute = mm;
        }
        check(wakes <= 11 && wrong == 0, "Battery and time: ten minutes are " + wakes + " wakeups (600 at a tick a second), each a new minute");

        // the view: drawn only with something to show, and its pill fits the window at the longest text
        HudModel big = new HudModel();
        big.mode(HudModel.FULL);
        big.fps(999, 0); big.temp(-99); big.battery(100, true); big.time(23, 59, true);
        big.format(0);
        HudView v = view(big);
        BufferedImage img = new BufferedImage(Math.round(HudView.WINDOW_W * DP), Math.round(HudView.WINDOW_H * DP), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        v.hostDraw(new Canvas(g));
        g.dispose();
        check((img.getRGB(2, img.getHeight() / 2) >>> 24) == 0, "the longest text's pill leaves the window's left edge clear");
        check((img.getRGB(img.getWidth() - 20, img.getHeight() / 2) >>> 24) != 0, "the pill is at the window's right");
        // the words and the clock in other languages (Hud.words: the resources' templates, the locale's pattern and digits)
        HudModel w = new HudModel();
        w.mode(HudModel.FULL);
        w.fps(60, 0); w.temp(47); w.battery(82, false); w.time(14, 5, true);
        w.words(HudModel.Words.of("%1$s FPS", "%1$s °C", "%1$s %%", "HH:mm", "h:mm a", '0', '-'));
        w.format(0);
        check(shown(w).equals("60 FPS | 47 °C | 82 % | 14:05"), "German: a space before the unit (" + shown(w) + ")");
        w.words(HudModel.Words.of("%1$s FPS", "%1$s°C", "%1$s%%", "H.mm", "h.mm a", '0', '-'));
        w.time(9, 5, true); w.format(0);
        check(w.field(HudModel.TIME).equals("9.05"), "Finnish time: H.mm (" + w.field(HudModel.TIME) + ")");
        w.words(HudModel.Words.of("%1$s FPS", "%1$s°C", "%1$s%%", "HH:mm", "a h:mm", '0', '-'));
        w.time(21, 5, false); w.format(0);
        check(w.field(HudModel.TIME).equals("9:05"), "Korean 12-hour time: the AM/PM marker and its space left out (" + w.field(HudModel.TIME) + ")");
        w.words(HudModel.Words.of("%1$s FPS", "%1$s°C", "%1$s%%", "HH'h'mm", "h:mm a", '0', '-'));
        w.time(14, 5, true); w.format(0);
        check(w.field(HudModel.TIME).equals("14h05"), "a quoted letter in the pattern (" + w.field(HudModel.TIME) + ")");
        w.words(HudModel.Words.of("%1$s FPS", "%1$s°C", "%1$s%%", "HH:mm", "h:mm a", '\u0660', '-'));
        w.time(14, 5, true); w.temp(-5); w.format(0);
        check(w.field(HudModel.BATTERY).equals("\u0668\u0662%") && w.field(HudModel.TIME).equals("\u0661\u0664:\u0660\u0665")
            && w.field(HudModel.TEMP).equals("-\u0665°C"), "Arabic-Indic digits where the locale has them");
        HostStr.use("en-XA");
        HudModel xa = new HudModel();
        xa.mode(HudModel.FULL); xa.fps(60, 0); xa.battery(82, false); xa.time(14, 5, true); xa.format(0);
        check(!xa.field(HudModel.FPS).equals("60 FPS") && xa.field(HudModel.FPS).contains("60"), "en-XA: the words round the number from the resources (" + xa.field(HudModel.FPS) + ")");
        HudModel longest = new HudModel();
        longest.mode(HudModel.FULL); longest.fps(999, 0); longest.temp(-99); longest.battery(100, true); longest.time(23, 59, true);
        check(longest.format(0) && longest.fields() == 4, "en-XA: the longest text still fits the buffer");
        // the translations (res/values-<lang>), each in its script's font: the longest strip fits the buffer and the
        // window (its far edge clear), each glyph in the font, Arabic's strip at the window's left, nothing backwards
        Fonts.install();
        for (String lang : HostStr.LANGS) {
            HostStr.use(lang);
            HudModel lm = new HudModel();
            lm.mode(HudModel.FULL); lm.fps(999, 0); lm.temp(-99); lm.battery(100, true); lm.time(23, 59, true);
            check(lm.format(0) && lm.fields() == 4, lang + ": the longest text fits the buffer");
            final java.awt.Font font = android.graphics.Typeface.hostFont(false);
            for (int f = 0; f < 4; f++) {
                final String t = lm.field(f);
                check(font.canDisplayUpTo(t) < 0, lang + ": \"" + t + "\" drawn whole by its font");
            }
            HudView lv = view(lm);
            final boolean rtl = Str.rtl();
            lv.setRtl(rtl);
            BufferedImage li = new BufferedImage(Math.round(HudView.WINDOW_W * DP), Math.round(HudView.WINDOW_H * DP), BufferedImage.TYPE_INT_ARGB);
            Graphics2D lg = li.createGraphics();
            Canvas lc = new Canvas(lg);
            lv.hostDraw(lc);
            lg.dispose();
            final int clear = rtl ? li.getWidth() - 3 : 2;
            check((li.getRGB(clear, li.getHeight() / 2) >>> 24) == 0, lang + ": the longest strip fits the window, its far edge clear");
            check(lc.texts > 0 && lc.mirroredTexts == 0, lang + ": no text drawn backwards");
        }
        HostStr.onUse = null;
        HostStr.en();
        // right to left: the strip at the window's left (Gravity.END puts the window at the top left), time first, no
        // text backwards; high contrast: each text outlined
        HudView rv = view(big);
        rv.setRtl(true);
        BufferedImage ri = new BufferedImage(Math.round(HudView.WINDOW_W * DP), Math.round(HudView.WINDOW_H * DP), BufferedImage.TYPE_INT_ARGB);
        Graphics2D rg = ri.createGraphics();
        Canvas rc = new Canvas(rg);
        rv.hostDraw(rc);
        rg.dispose();
        check((ri.getRGB(ri.getWidth() - 3, ri.getHeight() / 2) >>> 24) == 0 && (ri.getRGB(20, ri.getHeight() / 2) >>> 24) != 0,
            "right to left: the pill at the window's left, its right edge clear");
        check(rc.texts == 4 && rc.mirroredTexts == 0, "right to left: no text drawn backwards (" + rc.mirroredTexts + " of " + rc.texts + ")");
        HudView hv = view(big);
        hv.setHighContrast(true);
        Canvas hc = new Canvas(null);
        hv.hostDraw(hc);
        check(hc.texts == 8, "high contrast: each field's text outlined, then filled (" + hc.texts + " texts drawn)");
        // (round 8) the system's colors changed while the strip shows (Hud.restyle): it is drawn again at once, in them,
        // not left in the old ones until its text changes (a minute away in Battery and time)
        HudView tv = view(big);
        tv.hostDraw(new Canvas(null));
        final int before = tv.invalidations;
        final int[] blue = Theme17.fallback().c.clone();
        blue[Theme17.PRIMARY] = 0xFF9ECAFF;
        tv.setTheme(new Theme17(blue));
        check(tv.invalidations > before, "a new palette while shown: the strip is drawn again at once");
        Canvas count = new Canvas(null);
        HudModel off = new HudModel();
        view(off).hostDraw(count);
        check(count.calls == 0, "Off draws nothing");
        System.out.println("Hud: " + run + " checks, " + failed + " failed");
        if (failed != 0) System.exit(1);
    }

    static HudView view(HudModel m) {
        HudView v = new HudView(new Context(), m, Theme17.fallback(), DP);
        v.hostLayout(Math.round(HudView.WINDOW_W * DP), Math.round(HudView.WINDOW_H * DP));
        return v;
    }

    // ---- allocation: a tick and a frame -------------------------------------------------------------------------------
    static void alloc(boolean control) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas none = new Canvas(null);
        long bytes = 0, ticks = 0, draws = 0;
        for (int pass = 0; pass < 2; pass++) {              // (the first pass warms up: classes loaded)
            Paint.realMetrics = pass == 1 && control;
            bytes = 0; ticks = 0; draws = 0;
            for (int mode = HudModel.OFF; mode <= HudModel.FULL; mode++) {
                HudModel m = new HudModel();
                m.mode(mode);
                HudView v = view(m);
                // (-Dstr.mode=ar-XB -Dhct=true: Arabic digits, the strip mirrored, outlined text)
                if (Str.rtl()) { m.words(HudModel.Words.of("%1$s FPS", "%1$s°C", "%1$s%%", "HH:mm", "h:mm a", '\u0660', '-')); v.setRtl(true); }
                v.setHighContrast(Boolean.getBoolean("hct"));
                for (int s = 0; s < 3600; s++) {
                    // as Hud's tick: the values as they come, format, a redraw only on a change
                    long now = s * 1000L;
                    long a = mx.getThreadAllocatedBytes(id);
                    if (s % 7 != 3) m.fps(30 + (s * 37 % 900) / 10f, now);      // (some seconds without a report)
                    if (s % 3 == 0) m.temp(40 + s % 45);
                    if (s % 60 == 0) m.battery(100 - s / 36, s % 600 < 60);
                    m.time(s / 3600 + 13, s / 60 % 60, s % 2 == 0 || mode == HudModel.FULL);
                    boolean changed = m.format(now);
                    if (changed) v.hostDraw(none);
                    long b = mx.getThreadAllocatedBytes(id), probe = mx.getThreadAllocatedBytes(id) - b;
                    bytes += Math.max(0, b - a - probe);
                    ticks++;
                    if (changed) draws++;
                }
            }
        }
        Paint.realMetrics = true;
        System.out.println("Hud: " + ticks + " ticks (HudModel.format), " + draws + " redraws (HudView.onDraw), " + bytes + " bytes allocated");
        if (control) {
            if (bytes == 0) { System.out.println("FAIL: the control saw no allocation: the check is blind"); System.exit(1); }
            System.out.println("(control: allocations are seen when there are some)");
            return;
        }
        // Battery and time changes once a minute (and with the percent): it must not be redrawn every second
        HudModel basic = new HudModel();
        basic.mode(HudModel.BASIC);
        basic.battery(80, false);
        int redraws = 0;
        for (int s = 0; s < 600; s++) { basic.time(10, s / 60, true); if (basic.format(s * 1000L)) redraws++; }
        System.out.println("Hud: Battery and time over 10 minutes: " + redraws + " redraws");
        if (bytes != 0 || draws < 3600 || draws > 2 * 3600 || redraws != 10) { System.out.println("FAIL: hud allocation check"); System.exit(1); }
    }

    // ---- renders ------------------------------------------------------------------------------------------------------
    /** a made-up game frame: a sky, hills, a sun (drawn here; no game's picture is used) */
    static BufferedImage scene() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x2B1B5A), 0, H, new Color(0xF0A070)));
        g.fillRect(0, 0, W, H);
        g.setColor(new Color(0xFFE2A8));
        g.fillOval(1280, 300, 300, 300);
        Color[] hills = { new Color(0x6B4A8C), new Color(0x4A3470), new Color(0x2C2050), new Color(0x171030) };
        for (int k = 0; k < hills.length; k++) {
            g.setColor(hills[k]);
            java.awt.Polygon p = new java.awt.Polygon();
            p.addPoint(0, H);
            for (int x = 0; x <= W; x += 16)
                p.addPoint(x, (int) (560 + k * 110 + 70 * Math.sin(x / (230.0 - k * 30) + k * 1.7) + 30 * Math.sin(x / 61.0 + k)));
            p.addPoint(W, H);
            g.fillPolygon(p);
        }
        g.setColor(new Color(0xFFFFFF));
        for (int i = 0; i < 70; i++) g.fillRect((i * 7919) % W, (i * 104729) % 380, 3, 3);
        g.dispose();
        return img;
    }

    static void strip(Graphics2D g, HudModel m, int x, int y) {
        HudView v = view(m);
        Graphics2D s = (Graphics2D) g.create();
        s.translate(x, y);
        v.hostDraw(new Canvas(s));
        s.dispose();
    }

    static void save(BufferedImage img, String dir, String name) throws Exception {
        File f = new File(dir, "overlay-r3-" + name + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
    }

    static void render(String dir) throws Exception {
        int ww = Math.round(HudView.WINDOW_W * DP), wh = Math.round(HudView.WINDOW_H * DP), mg = Math.round(HudView.MARGIN * DP);
        HudModel full = full();
        full.format(1000);
        HudModel basic = full();
        basic.mode(HudModel.BASIC);
        basic.format(1000);
        HudModel nofps = full();
        nofps.noFps();
        nofps.format(1000);
        HudModel low = full();
        low.fps(118.7f, 1000); low.temp(71); low.battery(12, false); low.time(23, 48, true);
        low.format(1000);
        HudModel charging = full();
        charging.fps(30.2f, 1000); charging.battery(64, true); charging.time(9, 5, false);
        charging.format(1000);
        String[] names = { "full", "basic", "full-no-fps" };
        HudModel[] ms = { full, basic, nofps };
        for (int i = 0; i < ms.length; i++) {
            BufferedImage img = scene();
            Graphics2D g = img.createGraphics();
            strip(g, ms[i], W - mg - ww, mg);
            g.dispose();
            save(img, dir, names[i]);
        }
        // the states, enlarged three times over a cut of the scene
        HudModel left = full();
        left.left(185);
        left.format(1000);
        HudModel[] all = { full, nofps, basic, low, charging, left };
        int rowH = wh + 2 * mg;
        BufferedImage small = new BufferedImage(ww + 2 * mg, rowH * all.length, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.drawImage(scene().getSubimage(W - small.getWidth(), 0, small.getWidth(), small.getHeight()), 0, 0, null);
        for (int i = 0; i < all.length; i++) strip(g, all[i], mg, mg + i * rowH);
        g.dispose();
        BufferedImage sheet = new BufferedImage(small.getWidth() * 3, small.getHeight() * 3, BufferedImage.TYPE_INT_RGB);
        g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(small, 0, 0, sheet.getWidth(), sheet.getHeight(), null);
        g.dispose();
        save(sheet, dir, "states");
    }

    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("checks")) checks();
        else if (mode.equals("render")) render(a[1]);
        else alloc(mode.equals("control"));
    }
}
