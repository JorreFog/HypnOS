package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * The first run's pages (FirstRunView over FirstRun) on a PC, through the same Java2D stand-ins as Preview
 * (tests/preview/shim, never packaged). It lives in tests/firstrun and uses nothing of Preview: preview.sh compiles
 * tests/preview whole, and the two can change apart. docs/gaming-lineage/firstrun.md.
 *   checks           the view driven with the pad and by touch: the pages in order, Skip (Y and its button) on every
 *                    page, B and the Back hint, a row tapped, the list scrolled to keep the focus in view.
 *   alloc            onDraw allocates 0 bytes per frame through every page, its slide, the focus and its squeeze, a
 *                    scroll and a busy row; and asks for no frame once settled. Run with -Xint.
 *   control          the same with an allocating text measure: the count sees allocations.
 *   contrast         the pages' text on their surfaces, 4.5:1 or more in two palettes.
 *   render <dir>     firstrun-r3-*.png: each page at the top screen's size (1920x1080, density 2), and the states
 *                    worth seeing (Wi-Fi connected, the erase question, formatting).
 *   film <dir>       the pages walked through at 60 fps, numbered PNGs (frame-NNNN.png).
 * Host renders of the real onDraw with made-up networks and a made-up card: not device screenshots.
 */
public final class FirstRunPreview {
    /** the top screen: 1920x1080 at density 2 */
    static final int W = 1920, H = 1080;
    static final float DP = 2f;
    /** a dark scheme from a blue seed, in android.R.color.system_*_dark's order (the shim's ids), as tests/preview's */
    static final int[] BLUE = {
        0xFF9ECAFF, 0xFF003258, 0xFF00497D, 0xFFD1E4FF, 0xFFBBC7DB, 0xFF3B4858, 0xFFD7E3F7, 0xFFD6BEE4, 0xFF523F5F,
        0xFFF2DAFF, 0xFF101418, 0xFF101418, 0xFF0B0E13, 0xFF191C20, 0xFF1D2024, 0xFF272A2F, 0xFF32353A, 0xFFE1E2E8,
        0xFFC3C7CF, 0xFF8D9199, 0xFF43474E, 0xFFFFB4AB, 0xFF000000 };

    static Tokens tokens(int[] palette) {
        Context c = new Context();
        c.palette = palette;	// (null: Tokens.from falls back to the HypnOS violet, as the host renders do)
        return Tokens.from(c);
    }
    static final long FRAME60 = 1_000_000_000L / 60;
    static final Canvas NONE = new Canvas(null, W, H);
    static int run, failed;

    static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    /** a Host that answers at once, as a Thor with the helper would after a moment */
    static final class Fake implements FirstRun.Host {
        FirstRun m;
        final List<String> calls = new ArrayList<>();
        boolean wifiOn;
        String joined = "";
        @Override public void setLocale(String tag) { calls.add("locale " + tag); }
        @Override public void localeSettings() { }
        @Override public void setWifi(boolean on) { wifiOn = on; if (!on) joined = ""; m.wifi(on, joined); if (on) nets(); }
        @Override public void connect(String ssid) { calls.add("connect " + ssid); }
        @Override public void wifiPanel() { calls.add("panel"); }
        @Override public void setTimeZone(String id) { calls.add("zone " + id); }
        @Override public void dateSettings() { }
        @Override public void setAutoTime(boolean on) { }
        @Override public void useCard() { calls.add("useCard"); m.card(FirstRun.CARD_READY, "SD card", "128 GB", "SD card > roms", true); }
        @Override public void formatCard() { calls.add("format"); }
        @Override public void guide() { calls.add("guide"); }
        @Override public void finish() { calls.add("finish"); }
        @Override public void page(int page) { }
        @Override public void autoLaunch(String choice) { calls.add("autostart " + choice); }
        @Override public String word(int id, Object... args) { return android.content.res.Resources.HOST.getString(id, args); }
        void nets() {
            m.networks(new String[] { "Bananenrepublik", "Canopy 5G", "Cafe Mango (guests)", "Peel-Net", "Starfruit", "printer-setup" },
                new String[] { "sae", "psk", "open", "psk", "psk", "open" }, new int[] { 4, 4, 3, 2, 2, 1 });
        }
    }

    static final class Scene {
        final Fake host = new Fake();
        final FirstRun m;
        final FirstRunView v;
        Scene(Tokens tk) { this(tk, 0); }
        Scene(Tokens tk, int page) { this(tk, page, 1f); }
        /** fs: the system's font scale the view lays out for */
        Scene(Tokens tk, int page, float fs) { this(tk, page, fs, null, null); }
        /** made from a saved state (FirstRunActivity after the process's death): the page and each page's row kept */
        Scene(Tokens tk, int page, float fs, int[] rowIds, String[] rowArgs) {
            m = new FirstRun(host, page);
            host.m = m;
            if (rowIds != null) m.restoreFocus(rowIds, rowArgs);
            String[] tags = { "ca-ES", "cs-CZ", "da-DK", "de-DE", "en-AU", "en-GB", "en-US", "es-ES", "es-US", "fr-CA", "fr-FR", "it-IT",
                "nl-NL", "nb-NO", "pl-PL", "pt-BR", "pt-PT", "fi-FI", "sv-SE", "tr-TR", "el-GR", "ru-RU", "uk-UA", "ja-JP", "ko-KR", "zh-CN" };
            String[] names = new String[tags.length];
            for (int i = 0; i < tags.length; i++) {
                java.util.Locale l = java.util.Locale.forLanguageTag(tags[i]);
                String n = l.getDisplayName(l);
                names[i] = n.substring(0, 1).toUpperCase(l) + n.substring(1);
            }
            m.locales(tags, names, "en-US");
            long now = 1_780_000_000_000L;
            List<String> ids = new ArrayList<>();
            for (String id : java.util.TimeZone.getAvailableIDs()) if (FirstRun.zoneListed(id)) ids.add(id);
            ids.sort((x, y) -> {
                int a = java.util.TimeZone.getTimeZone(x).getOffset(now), b = java.util.TimeZone.getTimeZone(y).getOffset(now);
                return a != b ? Integer.compare(a, b) : x.substring(x.lastIndexOf('/') + 1).compareTo(y.substring(y.lastIndexOf('/') + 1));
            });
            String[] z = ids.toArray(new String[0]), zl = new String[z.length];
            for (int i = 0; i < z.length; i++) zl[i] = FirstRun.zoneLabel(z[i], java.util.TimeZone.getTimeZone(z[i]).getOffset(now) / 60000, "GMT%1$s");
            m.zones(z, zl, "Europe/Berlin");
            m.autoTime(true);
            m.wifi(false, "");
            m.card(FirstRun.CARD_PLAIN, "SD card", "128 GB", "", true);
            m.guideAvailable(true);
            m.startups(new String[] { "app:org.example.player/.Main", "app:org.example.emu/.Main", "app:org.example.music/.Main" },
                new String[] { "Banana Player", "Emu Station", "Peel Music" }, null);
            v = new FirstRunView(new Context(), tk, DP, fs, m);
            v.hostLayout(W, H);
            v.changed();
        }
        void key(int code) { v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code)); }
        void tap(float x, float y) {
            v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
            v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
        }
        void frame(Canvas c) { SystemClock.now += FRAME60; v.hostDraw(c); }
        void settle() {
            for (int i = 0; i < 900; i++) { frame(NONE); if (v.settled()) return; }
            throw new IllegalStateException("the first run's view never settles");
        }
    }

    // ---- checks -------------------------------------------------------------------------------------------------------
    static void checks() {
        Scene s = new Scene(tokens(null));
        s.settle();
        check(s.m.page() == 0 && s.v.settled(), "the language page, at rest");
        // the pad: down past the fold scrolls; the focus stays in view (drawn frames settle)
        for (int i = 0; i < 12; i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(s.m.focus() == 18, "down twelve rows from the current language");
        check(!s.v.settled(), "moving asks for frames");
        s.settle();
        s.key(KeyEvent.KEYCODE_BUTTON_R1);
        check(s.m.focus() == Math.min(25, 18 + s.v.screenful()), "R1 a screenful down");
        for (int i = 0; i < 8; i++) s.key(KeyEvent.KEYCODE_BUTTON_L1);
        check(s.m.focus() == 0, "L1 back to the top");
        // A squeezes the pill on its spring, in and back out: never a step to the squeezed size
        {
            Scene p = new Scene(tokens(null), FirstRun.WIFI);
            p.settle();
            p.key(KeyEvent.KEYCODE_BUTTON_A);
            float step = 0, was = p.v.pressShown(), deepest = 0;
            for (int i = 0; i < 40; i++) {
                p.frame(NONE);
                step = Math.max(step, Math.abs(p.v.pressShown() - was));
                was = p.v.pressShown();
                deepest = Math.max(deepest, was);
            }
            check(deepest > 0.6f && step < 0.5f && Math.abs(was) < 0.01f,
                "A squeezes the pill on a spring (" + step + " a frame at most, " + deepest + " deep) and lets it go");
        }
        // a row that says something else ("Open" to "Connecting", the erase asked) fades through, never cut in a frame;
        // the focus pill takes the error tone on a spring
        {
            Scene q = new Scene(tokens(null), FirstRun.STORAGE);
            q.m.card(FirstRun.CARD_UNREADABLE, "SD card", "64 GB", "", true);
            q.v.changed();
            q.settle();
            q.key(KeyEvent.KEYCODE_DPAD_UP);
            q.frame(NONE); q.frame(NONE);	// (the first frame after a rest has no time yet)
            float tone = q.v.dangerShown();
            q.settle();
            check(tone > 0.01f && tone < 0.6f && q.v.dangerShown() > 0.99f, "the focus onto the erase row: the pill's error tone comes on a spring ("
                + tone + " a frame in)");
            q.key(KeyEvent.KEYCODE_BUTTON_A);
            int mid = 0;
            for (int i = 0; i < 40; i++) { q.frame(NONE); float w = q.v.swapShown(); if (w > 0.02f && w < 0.98f) mid++; }
            check(q.m.row(0).label.startsWith("Press A again") && mid >= 5, "the erase asked: its words fade through (" + mid + " frames between)");
            q.settle();
            check(q.v.swapShown() == 1f, "... and settle");
        }
        // a key while the pill is moving: it goes on from where it is at the speed it has (never a stop for a frame)
        {
            Scene q = new Scene(tokens(null));
            q.settle();
            q.key(KeyEvent.KEYCODE_DPAD_DOWN);
            float y0 = q.v.pillDrawnY;
            for (int i = 0; i < 3; i++) q.frame(NONE);
            float y1 = q.v.pillDrawnY;
            q.frame(NONE);
            float v1 = q.v.pillDrawnY - y1;
            q.key(KeyEvent.KEYCODE_DPAD_DOWN);
            q.frame(NONE);
            float v2 = q.v.pillDrawnY - (y1 + v1);
            check(y1 > y0 && v1 > 0 && v2 >= v1 * 0.9f, "a second key mid-move: the pill keeps its speed (" + v1 + " then " + v2 + " px a frame)");
        }
        // a page change crossfades: every frame shows the page going or the one coming (never neither)
        float least = 1f;
        s.key(KeyEvent.KEYCODE_BUTTON_Y);
        for (int i = 0; i < 40; i++) { s.frame(NONE); least = Math.min(least, s.v.pageShown()); }
        check(least > 0.5f, "a page change: never a frame without a page (" + least + " at least)");
        check(s.m.page() == FirstRun.WIFI && s.host.calls.isEmpty(), "Y skips the page and sets nothing");
        {
            // Y and B quickly (a page change overtaken by the next): each page fades from how it is drawn, never popping
            // to full or to nothing; no worse a frame than a page change on its own
            s.settle();
            float alone = 0, worst = 0;
            for (int late = 0; late <= 24; late += 3) {
                int[] seq = late == 0 ? new int[] { KeyEvent.KEYCODE_BUTTON_B } : new int[] { KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_B };
                float a0 = s.v.pageOf(FirstRun.LANGUAGE), w0 = s.v.pageOf(FirstRun.WIFI), most = 0;
                for (int k = 0; k < seq.length; k++) {
                    s.key(seq[k]);
                    for (int f = 0; f < (k == seq.length - 1 ? 60 : late); f++) {
                        s.frame(NONE);
                        float a = s.v.pageOf(FirstRun.LANGUAGE), w = s.v.pageOf(FirstRun.WIFI);
                        most = Math.max(most, Math.max(Math.abs(a - a0), Math.abs(w - w0)));
                        a0 = a; w0 = w;
                    }
                }
                s.settle();
                if (late == 0) alone = most; else worst = Math.max(worst, most);
                if (s.m.page() != FirstRun.LANGUAGE) { s.key(KeyEvent.KEYCODE_BUTTON_B); s.settle(); }
            }
            check(worst <= alone * 1.05f, "a page change overtaken by the next: each page fades from how it is drawn (worst step "
                + worst + " a frame; a change on its own " + alone + ")");
            s.key(KeyEvent.KEYCODE_BUTTON_Y);
            s.settle();
        }
        s.key(KeyEvent.KEYCODE_BUTTON_B);
        check(s.m.page() == FirstRun.LANGUAGE, "B goes back a page");
        s.key(KeyEvent.KEYCODE_BUTTON_B);
        check(s.m.page() == FirstRun.LANGUAGE, "B on the first page stays");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        check(s.m.page() == FirstRun.WIFI && s.host.calls.contains("locale ca-ES"), "A sets the focused language and goes on");
        s.settle();
        // touch: the Wi-Fi switch (the first row), a network, the Skip button, the Back hint
        float listX = W - 400, row0 = (FirstRunView.MARGIN + FirstRunView.PAD + FirstRunView.ROW_H / 2) * DP;
        float pitch = (FirstRunView.ROW_H + FirstRunView.ROW_GAP) * DP;
        s.tap(listX, row0);
        check(s.host.wifiOn && s.m.rows() == 8, "a tap on the switch turns Wi-Fi on; the networks come");
        s.tap(listX, row0 + 1 * pitch);
        check(s.host.calls.contains("panel"), "a tap on a network with a password opens the panel");
        s.tap(listX, row0 + 3 * pitch);
        check(s.host.calls.contains("connect Cafe Mango (guests)"), "a tap on an open network joins it");
        for (int i = 0; i < 30; i++) s.frame(NONE);
        check(!s.v.settled(), "a joining network's indicator keeps moving");
        // the join fails (the Host's word, or the time out): the row is retryable and the screen comes to rest
        s.m.tick(0);
        s.m.tick(FirstRun.JOIN_TIMEOUT_MS);
        s.v.changed();
        s.settle();
        check(s.m.row(3).failed && !s.m.row(3).busy && s.m.focus() == 3, "a join that never ends fails: the row says so, the focus stays");
        s.host.calls.clear();
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        check(s.host.calls.contains("connect Cafe Mango (guests)") && s.m.row(3).busy, "A on the failed network tries again");
        s.m.wifi(true, "Cafe Mango (guests)");
        s.v.changed();
        // joined, the network goes first: the focus pill goes with its row, not ahead of it
        float apart = 0;
        for (int i = 0; i < 40; i++) { s.frame(NONE); apart = Math.max(apart, Math.abs(s.v.pillDrawnY - s.v.rowDrawnY)); }
        check(s.m.focus() == 1 && apart < 1f, "the network joined goes first: the focus pill rides on its row (" + apart + " px apart at worst)");
        s.settle();
        {
            // a new scan turns the list round, and a second one turns it back while the rows are still moving: each row
            // goes on from where it is drawn, at the speed it was moving (no jump, no frame standing still)
            // (first the strongest drops to the end; then, mid-move, it is one place higher: it keeps going down)
            String[] rs = { "Canopy 5G", "Cafe Mango (guests)", "Peel-Net", "Starfruit", "printer-setup", "Bananenrepublik" };
            String[] rsec = { "psk", "open", "psk", "psk", "open", "sae" };
            String[] ss = { "Canopy 5G", "Cafe Mango (guests)", "Peel-Net", "Starfruit", "Bananenrepublik", "printer-setup" };
            String[] sec = { "psk", "open", "psk", "psk", "sae", "open" };
            int[] rlv = { 4, 3, 2, 2, 1, 1 }, lv = rlv;
            s.m.networks(rs, rsec, rlv); s.v.changed();
            float[] was = new float[rs.length], step = new float[rs.length];
            for (int f = 0; f < 6; f++) {
                s.frame(NONE);
                for (int k = 0; k < rs.length; k++) { float p = rowOf(s, rs[k]); step[k] = p - was[k]; was[k] = p; }
            }
            s.m.networks(ss, sec, lv); s.v.changed();
            float worstJump = 0, slowest = 9;
            s.frame(NONE);
            for (int k = 0; k < rs.length; k++) {
                float p = rowOf(s, rs[k]), d = p - was[k];
                worstJump = Math.max(worstJump, Math.abs(d) - Math.abs(step[k]));
                // (a row whose way is the same as before keeps most of its speed)
                if (Math.abs(step[k]) > 0.05f && Math.signum(d) == Math.signum(step[k])) slowest = Math.min(slowest, Math.abs(d) / Math.abs(step[k]));
            }
            check(worstJump < 0.25f && slowest > 0.45f, "a scan turning the list back mid-reorder: rows go on from where they are drawn ("
                + worstJump + " rows more than a frame's move at worst, " + slowest + " of their speed at least)");
            s.settle();
        }
        float footY = H - FirstRunView.FOOT * DP / 2;
        s.tap(W - FirstRunView.MARGIN * DP - 40, footY);
        check(s.m.page() == FirstRun.TIMEZONE, "a tap on Skip goes on");
        s.settle();
        // the time zone page opens with the current zone in view, far down a long list
        check(s.m.row(s.m.focus()).label.startsWith("Berlin") && s.m.focus() > 20, "the current zone has the focus");
        // (the Back hint is the third thing at the foot: found by walking its x from the left, as the view lays it out)
        float bx = FirstRunView.MARGIN * DP + s.v.d.updownWidth("Choose") + 24 * DP + s.v.d.hintWidth("A", "Select") + 24 * DP + 10 * DP;
        s.tap(bx, footY);
        check(s.m.page() == FirstRun.WIFI, "a tap on the Back hint goes back");
        // a drag scrolls and is not a tap
        s.key(KeyEvent.KEYCODE_BUTTON_Y);
        s.settle();
        int f = s.m.focus();
        s.v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, listX, 600));
        s.v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, listX, 400));
        s.v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, listX, 400));
        check(s.m.focus() == f && s.m.page() == FirstRun.TIMEZONE, "a drag in the list scrolls it and picks nothing");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        check(s.m.page() == FirstRun.STORAGE, "A picks the zone");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        check(s.host.calls.contains("useCard") && s.m.done(), "A makes the games folder on the card");
        s.key(KeyEvent.KEYCODE_BUTTON_Y);
        check(s.m.page() == FirstRun.DONE && !s.m.finished(), "Next: the last page");
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        check(s.m.finished() && s.host.calls.contains("finish") && !s.host.calls.contains("guide"), "Start playing ends the first run");
        s.settle();
        // a held A (repeats) acts once
        Scene r = new Scene(tokens(null));
        r.v.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A));
        r.v.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 1));
        r.v.onKeyDown(KeyEvent.KEYCODE_BUTTON_Y, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y, 2));
        check(r.m.page() == FirstRun.WIFI, "a held button acts once");
        System.out.println("FirstRunView: " + run + " checks, " + failed + " failed");
        if (failed != 0) System.exit(1);
    }

    // ---- allocation ---------------------------------------------------------------------------------------------------
    /** where the row with this label is drawn, in rows */
    static float rowOf(Scene s, String label) {
        for (int i = 0; i < s.m.rows(); i++) if (s.m.row(i).label.equals(label)) return s.v.rowAt(i);
        throw new IllegalStateException("no row " + label);
    }

    static void measured(Scene s, int n, long[] totals, com.sun.management.ThreadMXBean mx, long id) {
        for (int i = 0; i < n; i++) {
            SystemClock.now += FRAME60;
            long a = totals == null ? 0 : mx.getThreadAllocatedBytes(id);
            int before = s.v.animationFrames;
            s.v.hostDraw(NONE);
            if (totals == null) continue;
            long b = mx.getThreadAllocatedBytes(id), probe = mx.getThreadAllocatedBytes(id) - b;
            if (b - a - probe > 0 && System.getenv("FIRSTRUN_DEBUG") != null) System.out.println("frame " + totals[1] + " (page " + s.m.page() + "): " + (b - a - probe) + " bytes");
            totals[0] += Math.max(0, b - a - probe);
            totals[1]++;
            if (s.v.animationFrames > before) totals[2]++;
        }
    }

    static void script(Scene s, long[] totals, com.sun.management.ThreadMXBean mx, long id) {
        measured(s, 40, totals, mx, id);                                    // the entrance
        for (int i = 0; i < 6; i++) { s.key(KeyEvent.KEYCODE_DPAD_DOWN); measured(s, 6, totals, mx, id); }
        s.key(KeyEvent.KEYCODE_BUTTON_R1); measured(s, 30, totals, mx, id); // a scroll
        s.key(KeyEvent.KEYCODE_BUTTON_A); measured(s, 40, totals, mx, id);  // the squeeze, the page's slide
        s.key(KeyEvent.KEYCODE_BUTTON_A); measured(s, 30, totals, mx, id);  // Wi-Fi on: rows come
        s.key(KeyEvent.KEYCODE_DPAD_DOWN); s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        s.key(KeyEvent.KEYCODE_BUTTON_A); measured(s, 40, totals, mx, id);  // an open network joining: a busy row
        s.m.wifi(true, "Cafe Mango (guests)"); s.v.changed(); measured(s, 30, totals, mx, id);
        s.key(KeyEvent.KEYCODE_BUTTON_Y); measured(s, 40, totals, mx, id);  // the zones: a long list
        s.key(KeyEvent.KEYCODE_BUTTON_L1); measured(s, 30, totals, mx, id);
        s.key(KeyEvent.KEYCODE_BUTTON_B); measured(s, 30, totals, mx, id);
        s.key(KeyEvent.KEYCODE_BUTTON_Y); s.key(KeyEvent.KEYCODE_BUTTON_Y); measured(s, 40, totals, mx, id); // storage
        s.m.card(FirstRun.CARD_FORMATTING, "SD card", "128 GB", "", true); s.v.changed(); measured(s, 60, totals, mx, id);
        s.m.card(FirstRun.CARD_READY, "SD card", "128 GB", "SD card > roms", true); s.v.changed(); measured(s, 30, totals, mx, id);
        s.key(KeyEvent.KEYCODE_BUTTON_Y); measured(s, 60, totals, mx, id);  // you're set
        s.key(KeyEvent.KEYCODE_BUTTON_B); measured(s, 30, totals, mx, id);
    }

    static void alloc(boolean control) {
        Tokens tk = tokens(null);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Paint.realMetrics = false;
        script(new Scene(tk), null, mx, id);            // warm up: classes loaded
        Scene s = new Scene(tk);
        s.frame(NONE);                                  // (a view's very first frame sizes its paths' buffers, once)
        Paint.realMetrics = control;
        long[] totals = new long[3];
        script(s, totals, mx, id);
        Paint.realMetrics = false;
        s.settle();
        int before = s.v.animationFrames;
        SystemClock.now += 2_000_000_000L;
        s.v.hostDraw(NONE);
        boolean stops = s.v.animationFrames == before && s.v.settled();
        System.out.println("FirstRunView.onDraw: " + totals[1] + " frames (" + totals[2] + " mid-animation), " + totals[0]
            + " bytes allocated, no frame asked for once settled: " + stops);
        if (control) {
            if (totals[0] == 0) { System.out.println("FAIL: the control saw no allocation: the check is blind"); System.exit(1); }
            System.out.println("(control: allocations are seen when there are some)");
            return;
        }
        if (totals[0] != 0 || totals[2] < 100 || !stops) { System.out.println("FAIL: first run allocation check"); System.exit(1); }
    }

    // ---- contrast -----------------------------------------------------------------------------------------------------
    static void contrast() {
        boolean bad = false;
        for (int[] pal : new int[][] { null, BLUE }) {
            Tokens t = tokens(pal);
            int shape = Draw.mix(t.surface, t.primaryContainer, 0.55f), danger = FirstRunView.dangerFill(t);
            int[][] pairs = {
                { t.onSurface, t.surface }, { t.onSurfaceVariant, t.surface }, { t.primary, t.surface },
                { t.onSurface, shape }, { t.onSurfaceVariant, shape }, { t.primary, shape },
                { t.onSurface, t.surfaceContainerLow }, { t.onSurfaceVariant, t.surfaceContainerLow }, { t.error, t.surfaceContainerLow },
                { t.onPrimaryContainer, t.primaryContainer }, { FirstRunView.ON_ERROR_CONTAINER, danger }, { FirstRunView.ON_ERROR_CONTAINER, danger },
                { t.onSecondaryContainer, t.secondaryContainer }, { t.onPrimary, t.primary },
            };
            String[] names = { "text on the surface", "body on the surface", "the step on the surface", "title on the shape", "body on the shape",
                "the step on the shape", "a row", "a row's value", "the erase row", "the focused row", "the focused erase row", "its value",
                "Skip", "Next" };
            for (int i = 0; i < pairs.length; i++) {
                float c = Draw.contrast(pairs[i][0], pairs[i][1]);
                if (c < 4.5f) { bad = true; System.out.println("FAIL contrast " + names[i] + ": " + c + (pal == null ? " (violet)" : " (blue)")); }
            }
        }
        System.out.println("FirstRunView: 14 text and surface pairs in two palettes, 4.5:1 or more: " + !bad);
        if (bad) System.exit(1);
    }

    // ---- renders ------------------------------------------------------------------------------------------------------
    static void save(Scene s, String dir, String name) throws Exception {
        s.settle();
        // (a busy row never settles: a few frames on, so its indicator is mid-morph)
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        s.frame(new Canvas(g, W, H));
        g.dispose();
        File f = new File(dir, "firstrun-r3-" + name + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
    }

    static void busySettle(Scene s) { for (int i = 0; i < 90; i++) s.frame(NONE); }

    static void render(String dir) throws Exception {
        Tokens tk = tokens(null);
        Scene s = new Scene(tk);
        save(s, dir, "1-language");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        save(s, dir, "2-wifi-off");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        save(s, dir, "2-wifi-networks");
        s.host.joined = "Cafe Mango (guests)";
        s.m.wifi(true, s.host.joined);
        s.v.changed();
        save(s, dir, "2-wifi-connected");
        s.key(KeyEvent.KEYCODE_BUTTON_Y);
        save(s, dir, "3-timezone");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        save(s, dir, "4-storage-card");
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        save(s, dir, "4-storage-ready");
        s.key(KeyEvent.KEYCODE_BUTTON_Y);
        save(s, dir, "5-done");
        // Open at startup: its list, then the row saying the app chosen
        s.key(KeyEvent.KEYCODE_DPAD_UP);
        s.key(KeyEvent.KEYCODE_DPAD_UP);
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        save(s, dir, "5-done-autostart-list");
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        s.key(KeyEvent.KEYCODE_BUTTON_A);
        save(s, dir, "5-done-autostart-chosen");
        // the other card states
        Scene c = new Scene(tk, FirstRun.STORAGE);
        c.m.card(FirstRun.CARD_NONE, "the card", "", "", false);
        c.v.changed();
        save(c, dir, "4-storage-none");
        c.m.card(FirstRun.CARD_UNREADABLE, "SD card", "64 GB", "", true);
        c.v.changed();
        c.key(KeyEvent.KEYCODE_DPAD_UP);
        c.key(KeyEvent.KEYCODE_BUTTON_A);
        save(c, dir, "4-storage-erase-question");
        c.key(KeyEvent.KEYCODE_BUTTON_A);
        busySettle(c);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        c.frame(new Canvas(g, W, H));
        g.dispose();
        File f = new File(dir, "firstrun-r3-4-storage-formatting.png");
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
        // another palette (the system's dynamic colors), and the page mid-slide
        Scene b = new Scene(tokens(BLUE), FirstRun.TIMEZONE);
        save(b, dir, "3-timezone-blue");
        Scene mid = new Scene(tk);
        mid.settle();
        mid.key(KeyEvent.KEYCODE_BUTTON_Y);
        for (int i = 0; i < 5; i++) mid.frame(NONE);
        img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        g = img.createGraphics();
        mid.frame(new Canvas(g, W, H));
        g.dispose();
        f = new File(dir, "firstrun-r3-motion-page.png");
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
    }

    // ---- film ---------------------------------------------------------------------------------------------------------
    static int frameNo;

    static void film(Scene s, String dir, int frames) throws Exception {
        for (int i = 0; i < frames; i++) {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            s.frame(new Canvas(g, W, H));
            g.dispose();
            javax.imageio.ImageIO.write(img, "png", new File(dir, String.format("frame-%04d.png", frameNo++)));
        }
    }

    static void film(String dir) throws Exception {
        new File(dir).mkdirs();
        Scene s = new Scene(tokens("blue".equals(System.getProperty("film.palette", "")) ? BLUE : null));	// (film.palette=blue)
        int D = KeyEvent.KEYCODE_DPAD_DOWN, U = KeyEvent.KEYCODE_DPAD_UP, A = KeyEvent.KEYCODE_BUTTON_A, B = KeyEvent.KEYCODE_BUTTON_B,
            Y = KeyEvent.KEYCODE_BUTTON_Y;
        film(s, dir, 70);                                   // the entrance, a rest
        for (int i = 0; i < 3; i++) { s.key(U); film(s, dir, 12); }
        for (int i = 0; i < 3; i++) { s.key(D); film(s, dir, 12); }
        film(s, dir, 20);
        s.key(A); film(s, dir, 60);                         // English: Wi-Fi
        s.key(A); film(s, dir, 45);                         // on
        s.key(D); film(s, dir, 14); s.key(D); film(s, dir, 14); s.key(D); film(s, dir, 24); // (the focus stays on the switch)
        s.key(A); film(s, dir, 70);                         // an open network: joining
        s.host.joined = "Cafe Mango (guests)";
        s.m.wifi(true, s.host.joined); s.v.changed(); film(s, dir, 60);
        s.key(A); film(s, dir, 60);                         // connected: on to the time zone
        s.key(D); film(s, dir, 12); s.key(D); film(s, dir, 12); s.key(U); film(s, dir, 12); s.key(U); film(s, dir, 25);
        s.key(B); film(s, dir, 45);                         // B: back a page
        s.key(Y); film(s, dir, 45);                         // Next
        s.key(A); film(s, dir, 60);                         // Berlin: storage
        s.key(A); film(s, dir, 70);                         // use the card
        s.key(A); film(s, dir, 70);                         // continue: you're set
        s.key(D); film(s, dir, 30);
        s.key(A); film(s, dir, 30);
        System.out.println(frameNo + " frames in " + dir);
    }

    /**
     * FILM-STATES <dir>: what the walk-through film leaves out, at 60 fps: the Wi-Fi page turned on, a network with a
     * password (the panel), an open one joining and failing, Wi-Fi turned off again (the networks going); Skip and Back
     * tapped; the storage page through every card state (checking, none, inserted and unreadable, the erase asked, B
     * taking it back, asked again and confirmed, formatting, ready); the last page with the button guide offered and
     * the guide picked. film.palette=blue: the blue system palette.
     */
    static void filmStates(String dir) throws Exception {
        new File(dir).mkdirs();
        Tokens tk = tokens("blue".equals(System.getProperty("film.palette", "")) ? BLUE : null);
        int D = KeyEvent.KEYCODE_DPAD_DOWN, U = KeyEvent.KEYCODE_DPAD_UP, A = KeyEvent.KEYCODE_BUTTON_A, B = KeyEvent.KEYCODE_BUTTON_B,
            Y = KeyEvent.KEYCODE_BUTTON_Y;
        Scene s = new Scene(tk, FirstRun.WIFI);
        film(s, dir, 60);
        s.key(A); film(s, dir, 50);                         // Wi-Fi on: the networks come
        s.key(D); film(s, dir, 14);
        s.key(A); film(s, dir, 30);                         // a network with a password: the panel (nothing changes here)
        s.key(D); film(s, dir, 14); s.key(D); film(s, dir, 14); s.key(A); film(s, dir, 60); // an open one: joining (the focus stayed on the switch: two down)
        s.m.joinFailed("Cafe Mango (guests)"); s.v.changed(); film(s, dir, 60); // it failed: "Couldn't connect"
        s.key(A); film(s, dir, 40);                         // A tries again
        s.m.tick(0); s.m.tick(FirstRun.JOIN_TIMEOUT_MS); s.v.changed(); film(s, dir, 40); // no answer in time: failed again
        s.key(U); film(s, dir, 14); s.key(U); film(s, dir, 14); s.key(U); film(s, dir, 14);
        s.key(A); film(s, dir, 50);                         // Wi-Fi off: the networks go
        float footY = H - FirstRunView.FOOT * DP / 2;
        s.tap(W - FirstRunView.MARGIN * DP - 40, footY); film(s, dir, 50);      // Skip, tapped
        float bx = FirstRunView.MARGIN * DP + s.v.d.updownWidth("Choose") + 24 * DP + s.v.d.hintWidth("A", "Select") + 24 * DP + 10 * DP;
        s.tap(bx, footY); film(s, dir, 50);                 // Back, tapped
        s.key(Y); film(s, dir, 30); s.key(Y); film(s, dir, 50); // on to storage
        s.m.card(FirstRun.CARD_CHECKING, "SD card", "", "", true); s.v.changed(); film(s, dir, 50);
        s.m.card(FirstRun.CARD_NONE, "the card", "", "", false); s.v.changed(); film(s, dir, 50);
        s.m.card(FirstRun.CARD_UNREADABLE, "SD card", "64 GB", "", true); s.v.changed(); film(s, dir, 40);
        s.key(U); film(s, dir, 14);
        s.key(A); film(s, dir, 50);                         // erase? asked
        s.key(B); film(s, dir, 40);                         // taken back
        s.key(A); film(s, dir, 40); s.key(A); film(s, dir, 80); // asked again, confirmed: formatting
        s.m.card(FirstRun.CARD_READY, "SD card", "64 GB", "SD card > roms", true); s.v.changed(); film(s, dir, 50);
        s.key(Y); film(s, dir, 50);                         // the last page: the guide offered, the focus on Start playing
        s.key(U); film(s, dir, 20);
        s.key(A); film(s, dir, 40);                         // the guide
        System.out.println(frameNo + " frames in " + dir);
    }

    /**
     * FILM-AUTOSTART <dir>: Open at startup on the last page, at 60 fps: the page with the row (Off), its list opened
     * (Nothing ticked), an app picked (the row names it), the list again with B taking it back unchanged, Nothing
     * picked (Off again), then an app for good and Start playing. film.palette=blue: the blue system palette.
     */
    static void filmAutostart(String dir) throws Exception {
        new File(dir).mkdirs();
        Tokens tk = tokens("blue".equals(System.getProperty("film.palette", "")) ? BLUE : null);
        int D = KeyEvent.KEYCODE_DPAD_DOWN, U = KeyEvent.KEYCODE_DPAD_UP, A = KeyEvent.KEYCODE_BUTTON_A, B = KeyEvent.KEYCODE_BUTTON_B,
            Y = KeyEvent.KEYCODE_BUTTON_Y;
        Scene s = new Scene(tk, FirstRun.STORAGE);
        s.m.card(FirstRun.CARD_READY, "SD card", "128 GB", "SD card > roms", true);
        s.v.changed();
        film(s, dir, 50);
        s.key(Y); film(s, dir, 70);                         // the last page: Open at startup (Off), the focus on Start playing
        s.key(U); film(s, dir, 16); s.key(U); film(s, dir, 30);
        s.key(A); film(s, dir, 70);                         // its list: Nothing ticked and focused, then the apps
        s.key(D); film(s, dir, 16); s.key(D); film(s, dir, 30);
        s.key(A); film(s, dir, 70);                         // Emu Station: the row names it
        s.key(A); film(s, dir, 50);                         // the list again, the focus on the one chosen
        s.key(D); film(s, dir, 30);
        s.key(B); film(s, dir, 60);                         // B: taken back, nothing changed
        s.key(A); film(s, dir, 40);
        s.key(U); film(s, dir, 16); s.key(U); film(s, dir, 30);
        s.key(A); film(s, dir, 60);                         // Nothing: Off again
        s.key(A); film(s, dir, 40);
        s.key(D); film(s, dir, 30);
        s.key(A); film(s, dir, 60);                         // Banana Player, for good
        s.key(D); film(s, dir, 16); s.key(D); film(s, dir, 40);
        s.key(A); film(s, dir, 40);                         // Start playing
        System.out.println(frameNo + " frames in " + dir + "; chosen: " + s.host.calls);
    }

    // ---- robustness: the system's font scale, long names --------------------------------------------------------------
    static final float[] SCALES = { 0.85f, 1f, 1.3f, 2f };
    static final String LONG_SSID = "The-Neighbours-Extremely-Long-Wi-Fi-Name", GERMAN_SSID = "Donaudampfschifffahrtsgesellschaft",
            EMOJI_SSID = "\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C\uD83C\uDF4C home";

    /** a page (Wi-Fi with long names, one of them joined; the card with a long name) at a font scale, drawn with every word logged */
    /** the view page() drew last (its TalkBack boxes) */
    static FirstRunView lastView;

    static List<Canvas.Logged> page(int page, float fs, String dir) throws Exception { return page(page, fs, dir, null, null, "firstrun-"); }

    static List<Canvas.Logged> page(int page, float fs, String dir, int[] palette, BufferedImage[] drawn, String prefix) throws Exception {
        Scene s = new Scene(tokens(palette), page, fs);
        if (page == FirstRun.WIFI) {
            s.host.wifiOn = true;
            s.m.wifi(true, LONG_SSID);
            s.m.networks(new String[] { LONG_SSID, GERMAN_SSID, EMOJI_SSID, "Canopy 5G" }, new String[] { "psk", "psk", "open", "sae" }, new int[] { 4, 3, 2, 1 });
            s.v.changed();
        }
        if (page == FirstRun.STORAGE) { s.m.card(FirstRun.CARD_READY, "A card with a very long name for its volume label", "1 TB", "A card with a very long name > roms", true); s.v.changed(); }
        s.settle();
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, W, H);
        c.log = new ArrayList<>();
        s.frame(c);
        g.dispose();
        if (dir != null) javax.imageio.ImageIO.write(img, "png", new File(dir, prefix + page + "-" + fs + (palette == null ? "" : "-blue") + ".png"));
        if (drawn != null) drawn[0] = img;
        lastView = s.v;
        return c.log;
    }

    /**
     * Every page with the system's High contrast text on, both palettes, font scale 1 and 1.3 (HighTextCheck: every word
     * pure white or black, outlined, 7:1 from the surface around it); the setting off as the control. dir: each as a PNG.
     */
    static void hightext(String dir) throws Exception {
        if (dir != null) new File(dir).mkdirs();
        HighTextCheck k = new HighTextCheck();
        BufferedImage[] img = new BufferedImage[1];
        android.view.accessibility.AccessibilityManager.highTextContrast = false;
        for (int p = 0; p <= FirstRun.DONE; p++) { List<Canvas.Logged> log = page(p, 1f, null, null, img, ""); k.check("control " + p, log, img[0], DP); }
        boolean control = k.sees();
        System.out.println("first run High contrast text, control (setting off): " + k.pure + " of " + k.words + " words pure: the check sees it: " + control);
        k.reset();
        android.view.accessibility.AccessibilityManager.highTextContrast = true;
        int frames = 0;
        for (int[] pal : new int[][] { null, BLUE }) for (float fs : new float[] { 1f, 1.3f }) for (int p = 0; p <= FirstRun.DONE; p++) {
            List<Canvas.Logged> log = page(p, fs, dir, pal, img, "hightext-firstrun-");
            k.check("page " + p + " " + fs + (pal == null ? "" : " blue"), log, img[0], DP);
            frames++;
        }
        android.view.accessibility.AccessibilityManager.highTextContrast = false;
        System.out.println("first run High contrast text: " + frames + " frames, " + k.summary());
        if (!control || !k.ok()) { System.out.println("first run High contrast text: FAILED"); System.exit(1); }
    }

    static boolean whole(String t) {
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (Character.isHighSurrogate(ch) && (i + 1 >= t.length() || !Character.isLowSurrogate(t.charAt(i + 1)))) return false;
            if (Character.isLowSurrogate(ch) && (i == 0 || !Character.isHighSurrogate(t.charAt(i - 1)))) return false;
        }
        return true;
    }

    /**
     * a drawn page's words: none over another, off the screen, cut mid-character or across into the rows' container;
     * rtl: the page mirrored (the rows on the left)
     */
    static void words(String what, List<Canvas.Logged> log, float fs, boolean rtl) {
        List<Canvas.Logged> words = new ArrayList<>();
        float g = Math.max(0f, Math.min(1f, fs - 1f)), listL = (FirstRunView.MARGIN + FirstRunView.LEFT_W + 128 * g + 32) * DP;
        int over = 0, off = 0, cut = 0, across = 0;
        String first = null;
        for (Canvas.Logged l : log) {
            if (l.text == null || l.alpha < 0.3f) continue;
            // (rows scrolled out of the container are clipped there: only words whose ink is in it)
            boolean inRows = rtl ? l.box.getMaxX() <= W - listL : l.box.getMinX() >= listL;
            if (inRows && (l.box.getMaxY() < FirstRunView.MARGIN * DP || l.box.getMinY() > H - (FirstRunView.FOOT + 16 + 16 * g) * DP)) continue;
            words.add(l);
        }
        for (int i = 0; i < words.size(); i++) {
            java.awt.geom.Rectangle2D b = words.get(i).box;
            String t = words.get(i).text;
            if (b.getMinX() < 0 || b.getMaxX() > W || b.getMinY() < 0 || b.getMaxY() > H) { off++; if (first == null) first = "off: " + t; }
            if (!whole(t)) { cut++; if (first == null) first = "cut: " + t; }
            // (the page's words, above the foot: the foot's keys run the screen's width, under the rows)
            boolean into = b.getMinY() < H - (FirstRunView.FOOT + 16 + 16 * g) * DP
                    && (rtl ? b.getMaxX() > W - listL + 32 * DP && b.getMinX() < W - listL : b.getMinX() < listL - 32 * DP && b.getMaxX() > listL);
            if (into) { across++; if (first == null) first = "into the rows: " + t; }
            for (int k = i + 1; k < words.size(); k++) {
                java.awt.geom.Rectangle2D o = words.get(k).box;
                if (b.getMaxX() - 1.5 > o.getMinX() && o.getMaxX() - 1.5 > b.getMinX() && b.getMaxY() - 1.5 > o.getMinY() && o.getMaxY() - 1.5 > b.getMinY()) {
                    over++;
                    if (first == null) first = "\"" + t + "\" over \"" + words.get(k).text + "\"";
                }
            }
        }
        check(over + off + cut + across == 0, what + ": " + words.size() + " words, " + over + " over others, "
                + off + " off the screen, " + cut + " cut mid-character, " + across + " into the rows" + (first != null ? " (" + first + ")" : ""));
    }

    /** a page drawn in a locale ("en-rtl": the en words right to left, Force RTL layout direction): its words, picture and TalkBack's boxes */
    static final class Frame {
        final BufferedImage[] img = new BufferedImage[1];
        final List<Canvas.Logged> log;
        final List<android.graphics.Rect> nodes = new ArrayList<>();
        Frame(String locale, int page, float fs, int[] pal, String dir) throws Exception {
            android.content.res.Resources.hostLocale(locale.equals("en-rtl") ? "en" : locale);
            if (locale.equals("en-rtl")) android.content.res.Resources.hostForceRtl(true);
            log = page(page, fs, dir, pal, img, "firstrun-" + locale + "-");
            for (android.view.accessibility.AccessibilityNodeInfo i : NodeCheck.tree(lastView)) {
                if (i.hostVirtualId == -1 || !i.isVisibleToUser()) continue;
                android.graphics.Rect r = new android.graphics.Rect();
                i.getBoundsInParent(r);
                nodes.add(r);
            }
            android.content.res.Resources.hostLocale("en");
        }
    }

    /**
     * The pseudo-locales: every page in en-XA (accented, ~40% longer) and ar-XB (right to left) at font scale 1 and 1.3,
     * their words checked (words()); mirrored: each page with the en words right to left is the en page reflected item
     * by item (MirrorCheck: within 1 px, TalkBack's boxes too, the words the right way round), both palettes; a control
     * (the en page against itself) fails it. dir: en-XA and ar-XB as PNGs, both palettes.
     */
    static void locales(String dir) throws Exception {
        if (dir != null) new File(dir).mkdirs();
        int before = failed, words = 0;
        for (String loc : new String[] { "en-XA", "ar-XB" })
            for (float fs : new float[] { 1f, 1.3f })
                for (int[] pal : new int[][] { null, BLUE })
                    for (int p = 0; p <= FirstRun.DONE; p++) {
                        Frame f = new Frame(loc, p, fs, pal, dir);
                        if (pal != null) continue;
                        words(loc + " first run page " + p + " at font scale " + fs, f.log, fs, loc.startsWith("ar"));
                        words++;
                    }
        MirrorCheck m = new MirrorCheck();
        int frames = 0;
        for (float fs : new float[] { 1f, 1.3f })
            for (int[] pal : new int[][] { null, BLUE })
                for (int p = 0; p <= FirstRun.DONE; p++) {
                    Frame a = new Frame("en", p, fs, pal, null), b = new Frame("en-rtl", p, fs, pal, null);
                    List<String> d = m.mirrored(a.log, a.img[0], a.nodes, b.log, b.img[0], b.nodes, W, H);
                    frames++;
                    check(d.isEmpty(), "first run page " + p + " right to left at font scale " + fs + (pal == null ? "" : " blue") + ": the en page mirrored"
                            + (d.isEmpty() ? "" : ": " + d.size() + " differences, " + d.subList(0, Math.min(4, d.size()))));
                }
        Frame a = new Frame("en", FirstRun.WIFI, 1f, null, null), b = new Frame("en", FirstRun.WIFI, 1f, null, null);
        boolean control = !new MirrorCheck().mirrored(a.log, a.img[0], a.nodes, b.log, b.img[0], b.nodes, W, H).isEmpty();
        check(control, "control: an unmirrored page fails the mirror check");
        System.out.println("first run locales: " + words + " pages' words in en-XA and ar-XB; " + frames + " right-to-left pages the en ones mirrored: "
                + m.summary() + "; control seen: " + control + "; " + (failed - before) + " failed");
        if (failed > before) System.exit(1);
    }

    /** the 12 languages with translations (docs/gaming-lineage/firstrun.md, Languages), as locale tags */
    static final String[] LANGS = { "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };

    /** the first run's words and the shared ones it draws (R.string's firstrun_*, action_*) in the host's language, without placeholders */
    static java.util.Map<String, String> strings() throws Exception {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (java.lang.reflect.Field f : R.string.class.getFields()) {
            String n = f.getName();
            if (!n.startsWith("firstrun_") && !n.startsWith("action_")) continue;
            String s = android.content.res.Resources.HOST.getString(f.getInt(null));
            if (!s.contains("%")) m.put(n, s);
        }
        return m;
    }

    /**
     * Every page (the games storage page in each of its card states) in the 12 languages at font scale 1 and 1.3:
     * words() (none over another, off the screen, cut mid-character or into the rows; Arabic with the page mirrored, the
     * step and title on the right), none of the page's words cut short with an ellipsis, none left in English. dir: a
     * contact sheet per language (firstrun-lang-<tag>.png: the pages at font scale 1 above 1.3).
     */
    static void languages(String dir) throws Exception {
        if (dir != null) new File(dir).mkdirs();
        int before = failed, frames = 0;
        android.content.res.Resources.hostLocale("en");
        java.util.Map<String, String> en = strings();
        int[] cards = { -1, FirstRun.CARD_PLAIN, FirstRun.CARD_UNREADABLE, FirstRun.CARD_FORMATTING, FirstRun.CARD_CHECKING, FirstRun.CARD_NONE };
        int per = FirstRun.DONE + cards.length;
        for (String lang : LANGS) {
            android.content.res.Resources.hostLocale(lang);
            java.util.Map<String, String> tr = strings();
            String theCard = android.content.res.Resources.HOST.getString(R.string.firstrun_the_card);
            BufferedImage sheet = dir == null ? null : new BufferedImage(per * W / 6, 2 * H / 6, BufferedImage.TYPE_INT_RGB);
            for (int si = 0; si < 2; si++) {
                float fs = si == 0 ? 1f : 1.3f;
                for (int i = 0; i < per; i++) {
                    int p = i < FirstRun.DONE ? i : i == FirstRun.DONE ? FirstRun.DONE : FirstRun.STORAGE, card = i <= FirstRun.DONE ? -1 : cards[i - FirstRun.DONE];
                    BufferedImage[] img = new BufferedImage[1];
                    List<Canvas.Logged> log;
                    {
                        // (names as a person's would be: robust() has the long ones, which the rows' values give way to)
                        Scene s = new Scene(tokens(null), p, fs);
                        if (p == FirstRun.WIFI) {
                            s.host.wifiOn = true;
                            s.m.wifi(true, "Canopy");
                            s.m.networks(new String[] { "Canopy", "Home 5G", "Café", "Library" }, new String[] { "psk", "psk", "open", "sae" }, new int[] { 4, 3, 2, 1 });
                        }
                        if (p == FirstRun.STORAGE && card < 0) s.m.card(FirstRun.CARD_READY, "SanDisk SD card", "128 GB", "SanDisk SD card > roms", true);
                        else if (card == FirstRun.CARD_NONE) s.m.card(card, theCard, "", "", false);
                        else if (card >= 0) s.m.card(card, "SanDisk SD card", card == FirstRun.CARD_CHECKING ? "" : "128 GB", "", true);
                        s.v.changed();
                        for (int k = 0; k < 600 && !s.v.settled(); k++) s.frame(NONE);	// (formatting, checking: a spinner that turns on)
                        img[0] = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = img[0].createGraphics();
                        Canvas c = new Canvas(g, W, H);
                        c.log = new ArrayList<>();
                        s.frame(c);
                        g.dispose();
                        log = c.log;
                    }
                    frames++;
                    String what = lang + " first run page " + p + (card < 0 ? "" : " card " + card) + " at font scale " + fs;
                    boolean rtl = lang.equals("ar");
                    words(what, log, fs, rtl);
                    String left = null, cut = null, step = null;
                    double stepX = -1, stepY = 0;
                    String stepWord = android.content.res.Resources.HOST.getString(p == FirstRun.DONE ? R.string.firstrun_step_done : R.string.firstrun_step,
                            java.text.NumberFormat.getIntegerInstance().format(p + 1), java.text.NumberFormat.getIntegerInstance().format(FirstRun.DONE));
                    for (Canvas.Logged l : log) {
                        if (l.text == null) continue;
                        String t = l.text.trim();
                        if (t.equals(stepWord) && (stepX < 0 || l.box.getMinY() < stepY)) { stepX = l.box.getCenterX(); stepY = l.box.getMinY(); }	// (the topmost: "Done" may be the foot's word too)
                        for (java.util.Map.Entry<String, String> e : en.entrySet())
                            if (e.getValue().equals(t) && !t.equals(tr.get(e.getKey())) && left == null) left = t + " (" + e.getKey() + ")";
                        if (t.endsWith("…") && t.length() > 1 && !tr.containsValue(t)) {
                            String q = t.substring(0, t.length() - 1).trim();
                            for (java.util.Map.Entry<String, String> e : tr.entrySet())
                                if (e.getValue().startsWith(q) && e.getValue().length() > q.length() && cut == null) cut = t + " (" + e.getKey() + ")";
                        }
                    }
                    check(left == null, what + ": no word left in English" + (left == null ? "" : ": " + left));
                    check(cut == null, what + ": none of the page's words cut short" + (cut == null ? "" : ": " + cut));
                    check(stepX >= 0 && (rtl ? stepX > W / 2f : stepX < W / 2f), what + ": the step (\"" + stepWord + "\") drawn on the " + (rtl ? "right" : "left") + " (" + Math.round(stepX) + ")");
                    if (sheet != null) {
                        Graphics2D g = sheet.createGraphics();
                        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(img[0], i * W / 6, si * H / 6, W / 6, H / 6, null);
                        g.dispose();
                    }
                }
            }
            android.content.res.Resources.hostLocale("en");
            if (sheet != null) javax.imageio.ImageIO.write(sheet, "png", new File(dir, "firstrun-lang-" + lang + ".png"));
        }
        System.out.println("first run languages: " + LANGS.length + " languages, " + frames + " pages (font scale 1 and 1.3, every card state): "
                + (frames * 4) + " checks, " + (failed - before) + " failed");
        if (failed > before) System.exit(1);
    }

    /**
     * Every page at 0.85, 1, 1.3 and 2.0 with long network and card names: no words over words, all on the screen and
     * of whole characters, the page's words left of the rows' container; dir: each as a PNG there too
     */
    static void robust(String dir) throws Exception {
        if (dir != null) new File(dir).mkdirs();
        for (float fs : SCALES)
            for (int p = 0; p <= FirstRun.DONE; p++) {
                List<Canvas.Logged> log = page(p, fs, dir);
                words("first run page " + p + " at font scale " + fs, log, fs, false);
            }
        // the system's font scale is honoured: the foot's words are twice as tall at 2.0
        double[] tall = new double[2];
        for (int i = 0; i < 2; i++) for (Canvas.Logged l : page(0, i == 0 ? 1f : 2f, null)) if ("Choose".equals(l.text)) tall[i] = l.box.getHeight();
        check(tall[0] > 0 && tall[1] > 1.8 * tall[0], "font scale 2.0: the foot's words " + Math.round(tall[1]) + " px tall, at 1.0 " + Math.round(tall[0]));
        System.out.println("first run robustness: " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /**
     * The first run as TalkBack sees it: each page's node tree at font scale 1 and 2 (NodeCheck: roles, words, parents,
     * bounds, 48 dp targets), the rows' roles and states (a switch, a choice), TalkBack's focus and the pad's in step,
     * a click doing what A does, Skip and Back. dir: each page's tree as text and a render with the nodes outlined.
     */
    static void a11y(String dir) throws Exception {
        android.view.accessibility.AccessibilityManager.enabled = true;
        android.view.accessibility.AccessibilityManager.touchExploration = true;
        int before = failed;
        for (float fs : new float[] { 1f, 2f })
            for (int p = 0; p <= FirstRun.DONE; p++) {
                Scene sc = new Scene(tokens(null), p, fs);
                sc.settle();
                sc.frame(new Canvas(null, 0, 0));
                for (String b : NodeCheck.problems("first run page " + p + " @" + fs, sc.v)) check(false, b);
                for (String b : NodeCheck.small("first run page " + p + " @" + fs, sc.v, (int) (48 * DP))) check(false, b);
                if (dir != null && fs == 1f) {
                    new File(dir).mkdirs();
                    java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_RGB);
                    java.awt.Graphics2D g = img.createGraphics();
                    SystemClock.now += 8_333_333L;
                    sc.v.hostDraw(new Canvas(g, W, H));
                    g.dispose();
                    NodeCheck.outline(img, sc.v, 0, 0);
                    javax.imageio.ImageIO.write(img, "png", new File(dir, "a11y-firstrun-" + p + ".png"));
                    java.nio.file.Files.writeString(new File(dir, "a11y-firstrun-" + p + ".txt").toPath(), NodeCheck.dump(sc.v));
                }
            }
        // the Wi-Fi page: its switch says on or off; a click on it does what A does there
        Scene sc = new Scene(tokens(null), FirstRun.WIFI, 1f);
        sc.settle();
        sc.frame(new Canvas(null, 0, 0));
        android.view.accessibility.AccessibilityNodeInfo sw = null, title = null, skip = null;
        for (android.view.accessibility.AccessibilityNodeInfo i : NodeCheck.tree(sc.v)) {
            if (i.hostVirtualId < 0) continue;
            if (sw == null && "Switch".equals(NodeCheck.role(i))) sw = i;
            if (title == null && i.isHeading()) title = i;
            if ("Skip".equals(NodeCheck.label(i))) skip = i;
        }
        check(sw != null && sw.isCheckable() && !sw.isChecked(), "first run a11y: Wi-Fi's switch, off");
        check(title != null && "Wi-Fi".equals(NodeCheck.label(title)) && String.valueOf(title.getStateDescription()).startsWith("Step 2 of"), "first run a11y: the title a heading, with its step");
        boolean clicked = sw != null && sc.v.nodes().performAction(sw.hostVirtualId, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
        check(clicked && sc.host.wifiOn, "first run a11y: a click on the switch turns Wi-Fi on");
        // TalkBack to the time zone page's sixth row: the pad's focus follows; the pad moves: TalkBack's goes with it
        sc = new Scene(tokens(null), FirstRun.TIMEZONE, 1f);
        sc.settle();
        sc.frame(new Canvas(null, 0, 0));
        int row = -1, want = sc.m.focus() - 2;
        for (android.view.accessibility.AccessibilityNodeInfo i : NodeCheck.tree(sc.v))
            if (i.isVisibleToUser() && i.getCollectionItemInfo() != null && i.getCollectionItemInfo().getRowIndex() == want) row = i.hostVirtualId;
        sc.v.nodes().performAction(row, android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        check(row >= 0 && sc.m.focus() == want, "first run a11y: TalkBack on a row moves the pad's focus there (" + sc.m.focus() + ")");
        sc.key(KeyEvent.KEYCODE_DPAD_DOWN);
        android.view.accessibility.AccessibilityNodeInfo a = sc.v.nodes().findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        check(a != null && a.getCollectionItemInfo() != null && a.getCollectionItemInfo().getRowIndex() == want + 1, "first run a11y: the pad moves, TalkBack's focus goes with it");
        int page = sc.m.page();
        if (skip == null) check(false, "first run a11y: Skip is a node");
        for (android.view.accessibility.AccessibilityNodeInfo i : NodeCheck.tree(sc.v))
            if ("Skip".equals(NodeCheck.label(i))) sc.v.nodes().performAction(i.hostVirtualId, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
        check(sc.m.page() == page + 1, "first run a11y: Skip's click goes on");
        android.view.accessibility.AccessibilityManager.enabled = false;
        android.view.accessibility.AccessibilityManager.touchExploration = false;
        System.out.println("first run a11y: " + (failed == before ? "all passed" : (failed - before) + " failed"));
    }

    // ---- the lifecycle (docs/gaming-lineage/firstrun.md, "Lifecycle") --------------------------------------------------
    static int[] pixels(Scene s) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        s.frame(new Canvas(g, W, H));
        g.dispose();
        return img.getRGB(0, 0, W, H, null, 0, W);
    }

    static int differ(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = b[i];
            if (Math.abs((x >> 16 & 255) - (y >> 16 & 255)) > 2 || Math.abs((x >> 8 & 255) - (y >> 8 & 255)) > 2 || Math.abs((x & 255) - (y & 255)) > 2) n++;
        }
        return n;
    }

    /** a page as the system reports it: the Wi-Fi page with Wi-Fi on and its networks scanned */
    static void reported(Scene s, int page) {
        if (page == FirstRun.WIFI) { s.host.wifiOn = true; s.m.wifi(true, ""); s.host.nets(); }
        s.v.changed();
    }

    /** a page with the focus moved down some rows, settled */
    static Scene moved(int page, String locale) {
        android.content.res.Resources.hostLocale(locale);
        Scene s = new Scene(tokens(null), page, 1f);
        reported(s, page);
        s.settle();
        for (int i = 0; i < (page == FirstRun.LANGUAGE || page == FirstRun.TIMEZONE ? 9 : 3); i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        s.settle();
        return s;
    }

    /**
     * Process death: each page with its focus moved (deep in a long list where it has one), its state saved as the
     * activity saves it (the page, each page's row by what it is) and a fresh model and view made from that alone, its
     * lists reported again by the system: the same page, row and scroll, the same frame to the pixel; a control (not
     * restored) differs. In place: a new language told to the view (configChanges) keeps the page and row, and draws what a
     * view made fresh in that language with that state draws. Remade: a new density or font scale (FirstRunView.remake).
     */
    static void lifecycle() {
        int before = failed, frames = 0;
        for (int p = 0; p <= FirstRun.DONE; p++) {
            Scene a = moved(p, "en");
            int[] ids = a.m.focusIds();
            String[] args = a.m.focusArgs();
            Scene b = new Scene(tokens(null), a.m.page(), 1f, ids, args);
            reported(b, p);
            b.settle();
            String ra = a.m.row(a.m.focus()).label, rb = b.m.row(b.m.focus()).label;
            check(a.m.page() == b.m.page() && ra.equals(rb), "first run, process death, page " + p + ": the row " + ra + " came back as " + rb);
            int d = differ(pixels(a), pixels(b));
            frames++;
            check(d == 0, "first run, process death, page " + p + ": the restored frame is the one saved (" + d + " pixels differ)");
            if (p == FirstRun.LANGUAGE) {
                Scene c = new Scene(tokens(null), a.m.page(), 1f);
                reported(c, p);
                c.settle();
                check(differ(pixels(a), pixels(c)) > 0, "control: a first run not restored differs");
            }
            // a new language in place: the same page and row, the frame a fresh one's in that language
            android.content.res.Resources.hostLocale("en-XA");
            a.v.hostConfigurationChanged();
            a.v.hostConfigurationChanged();	// (told twice: nothing doubles)
            a.settle();
            Scene r = new Scene(tokens(null), a.m.page(), 1f, ids, args);
            reported(r, p);
            r.settle();
            String la = a.m.row(a.m.focus()).arg == null ? a.m.row(a.m.focus()).label : a.m.row(a.m.focus()).arg;
            String lr = r.m.row(r.m.focus()).arg == null ? r.m.row(r.m.focus()).label : r.m.row(r.m.focus()).arg;
            check(la.equals(lr) && a.m.row(a.m.focus()).label.equals(r.m.row(r.m.focus()).label), "first run, a new language in place, page " + p + ": the row kept (" + a.m.row(a.m.focus()).label + ")");
            d = differ(pixels(a), pixels(r));
            frames++;
            check(d == 0, "first run, a new language in place, page " + p + ": the frame a fresh view's in it (" + d + " pixels differ: nothing stale)");
            android.content.res.Resources.hostLocale("en");
            check(!FirstRunView.remake(a.v, DP, 1f) && FirstRunView.remake(a.v, 2.5f, 1f) && FirstRunView.remake(a.v, DP, 1.3f),
                    "first run, page " + p + ": made again for a new density or font scale only");
        }
        System.out.println("first run lifecycle: " + frames + " frames compared to the pixel; " + (failed - before) + " failed");
        if (failed > before) System.exit(1);
    }

    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("lifecycle")) { lifecycle(); return; }
        if (mode.equals("checks")) checks();
        else if (mode.equals("contrast")) contrast();
        else if (mode.equals("render")) render(a[1]);
        else if (mode.equals("film")) film(a[1]);
        else if (mode.equals("film-states")) filmStates(a[1]);
        else if (mode.equals("film-autostart")) filmAutostart(a[1]);
        else if (mode.equals("robust")) robust(a.length > 1 ? a[1] : null);
        else if (mode.equals("hightext")) hightext(a.length > 1 ? a[1] : null);
        else if (mode.equals("locales")) locales(a.length > 1 ? a[1] : null);
        else if (mode.equals("languages")) languages(a.length > 1 ? a[1] : null);
        else if (mode.equals("a11y")) { a11y(a.length > 1 ? a[1] : null); if (failed > 0) System.exit(1); }
        else alloc(mode.equals("control"));
    }
}
