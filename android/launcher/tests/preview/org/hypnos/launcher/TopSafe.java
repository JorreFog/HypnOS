package org.hypnos.launcher;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.List;

/**
 * The top screen's fail-soft states (tests only; docs/gaming-lineage/launcher.md, Fail soft): what it says when the
 * start went wrong, calm and in the person's language.
 *   - safe      safe mode after two crashes within a minute: the notice under the status, "Restart normally" first
 *               among the options;
 *   - full      the storage full: the notice (play times and favourites can't be saved);
 *   - access    no all-files access: the empty panel says so, its pill "Allow";
 *   - unread    the games' read failed: the empty panel says so, its pill "Try again";
 *   - tv        safe mode with no bottom screen (a TV, the bottom screen off): the top screen's own notice, with the
 *               empty panel of no access beside it.
 * checks: in English, the 12 languages, en-XA and ar-XB, at font scales 1, 1.3 and 2, in both palettes: no word over
 * another, off the screen or cut (the notice's title and its two lines whole), the notice clear of the hero's half and
 * above the row, TalkBack reading the notice and the panel's reason, high contrast text pure black or white, the
 * notice's pairs 4.5:1 (its ring 3:1). alloc: the notice fading in and out, 0 bytes a frame (-Xint; control).
 * render DIR: safe-<state>-<lang>-<palette>-<scale>.png, and before-after-sheet.png (each state as it was before
 * round 9: no notice, the panel saying no games were found).
 */
public final class TopSafe {
    static int fails, passed;
    static final int W = Preview.TOP_W, H = Preview.TOP_H;
    static final String[] STATES = { "safe", "full", "access", "unread", "tv" };
    static final String[] LOCALES = { "en", "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar", "en-XA", "ar-XB" };

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top safe: " + what);
    }

    static String s(int id, Object... a) { return Resources.HOST.getString(id, a); }

    /** the view in a state (before: as round 8 showed it, no notice and "no games found") */
    static TopView state(String st, Tokens tk, float fs, boolean before) {
        boolean games = st.equals("safe") || st.equals("full");
        TopView v = TopLang.top(tk, fs, games, null);
        if (st.equals("tv")) v.setOther(false);
        if (st.equals("safe") || st.equals("tv")) {
            // (the options as HomeActivity.optionIds makes them in safe mode: Restart normally first)
            String[] opts = { s(R.string.safe_mode_restart), s(R.string.top_option_rescan),
                s(R.string.top_option_state, s(R.string.top_option_backdrops), s(R.string.state_on)),
                s(R.string.top_option_state, s(R.string.top_option_screen_care), s(R.string.state_on)),
                s(R.string.top_option_hub, s(R.string.product_name)), s(R.string.top_option_android) };
            v.setOptions(opts, new int[] { -1, -1, 1, 1, -1, -1 },
                    new String[] { null, null, s(R.string.top_option_backdrops), s(R.string.top_option_screen_care), null, null });
        }
        if (!before) {
            if (st.equals("access") || st.equals("tv")) v.setEmpty(TopView.EMPTY_NO_ACCESS);
            if (st.equals("unread")) v.setEmpty(TopView.EMPTY_UNREAD);
            if (st.equals("safe") || st.equals("tv")) v.setNotice(s(R.string.safe_mode), s(R.string.safe_mode_body));
            if (st.equals("full")) v.setNotice(s(R.string.top_notice_full), s(R.string.top_notice_full_body));
        }
        Preview.settle(v);
        return v;
    }

    static boolean notices(String st) { return st.equals("safe") || st.equals("full") || st.equals("tv"); }

    static void one(String loc, Tokens tk, String pal, float fs, String st) {
        String what = loc + " " + pal + " " + st + " at " + fs;
        TopView v = state(st, tk, fs, false);
        List<Canvas.Logged> log = TopLang.draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        TopLang.words(what, log);
        String cut = TopLang.ellipsized(log, true);
        check(cut == null, what + ": no word cut with an ellipsis (" + cut + ")");
        int flipped = 0;
        for (Canvas.Logged l : log) if (l.flipped && !l.cover) flipped++;
        check(flipped == 0, what + ": nothing drawn back to front (" + flipped + ")");
        AccessibilityManager.enabled = true;
        List<AccessibilityNodeInfo> nodes = NodeCheck.tree(v);
        AccessibilityManager.enabled = false;
        if (notices(st)) {
            String title = v.notice();
            check(title != null && v.drawnNotice, what + ": the notice shown (" + title + ")");
            check(v.noticeWhole(), what + ": the notice's title and its body whole, on two lines at most");
            float[] b = v.noticeBox();
            // (its own half: the hero's words are on the start side, the notice ends under the status at the end side;
            // in the layout's own coordinates, which right to left draws mirrored as a whole)
            float heroEdge = W * Tokens.SCENE_TEXT;
            boolean clear = b[0] >= heroEdge - 1;
            check(clear && b[0] >= 0 && b[2] <= W, what + ": the notice clear of the hero's half [" + (int) b[0] + ".." + (int) b[2] + "]");
            check(b[3] <= H * 0.55f, what + ": the notice above the row (bottom " + (int) b[3] + ", row from " + (int) (H * 0.55f) + ")");
            String said = null;
            for (AccessibilityNodeInfo n : nodes) if (NodeCheck.label(n).contains(title)) said = NodeCheck.label(n);
            check(said != null, what + ": TalkBack reads the notice (" + said + ")");
        }
        if (st.equals("access") || st.equals("unread") || st.equals("tv")) {
            int why = st.equals("unread") ? TopView.EMPTY_UNREAD : TopView.EMPTY_NO_ACCESS;
            check(v.emptyWhy() == why, what + ": the panel's reason " + v.emptyWhy());
            String want = s(why == TopView.EMPTY_UNREAD ? R.string.top_empty_failed_title : R.string.top_empty_access_title);
            String action = s(why == TopView.EMPTY_UNREAD ? R.string.top_empty_failed_action : R.string.top_empty_access_action);
            boolean drawn = false, pill = false;
            for (Canvas.Logged l : log) if (l.text != null) { drawn |= l.text.contains(want); pill |= l.text.equals(action); }
            float[] pb = v.emptyPill();
            check(pb[3] <= v.emptyBottom() - 8 * Preview.DENSITY && pb[1] > 0, what + ": the pill inside the panel (its bottom " + (int) pb[3]
                    + ", the panel's " + (int) v.emptyBottom() + (v.emptyFolderShown ? "" : ", the folder's line left out") + ")");
            check(drawn && pill, what + ": the panel says why (\"" + want + "\": " + drawn + ") and its pill (\"" + action + "\": " + pill + ")");
            String said = null;
            for (AccessibilityNodeInfo n : nodes) if (NodeCheck.label(n).contains(want)) said = NodeCheck.label(n);
            check(said != null, what + ": TalkBack reads the reason");
            boolean button = false;
            for (AccessibilityNodeInfo n : nodes) button |= NodeCheck.label(n).equals(action);
            check(button, what + ": the pill is a button TalkBack names \"" + action + "\"");
        }
        if (st.equals("safe") && fs == 1f) {
            // the options: Restart normally first, the sheet over the notice and not beside it in words
            TopLang.key(v, 108);
            List<Canvas.Logged> opt = TopLang.draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
            TopLang.words(what + " options", opt);
            boolean first = false;
            for (AccessibilityNodeInfo n : NodeCheck.tree(v)) if (NodeCheck.label(n).startsWith(s(R.string.safe_mode_restart))) first = true;
            AccessibilityManager.enabled = true;
            List<AccessibilityNodeInfo> on = NodeCheck.tree(v);
            AccessibilityManager.enabled = false;
            for (AccessibilityNodeInfo n : on) if (NodeCheck.label(n).contains(s(R.string.safe_mode_restart))) first = true;
            check(first, what + ": the options offer \"" + s(R.string.safe_mode_restart) + "\"");
        }
    }

    static void contrast(Tokens tk, String pal) {
        check(Draw.contrast(tk.onSurface, tk.surfaceContainerHigh) >= 4.5f, pal + ": the notice's title on its surface 4.5:1 ("
                + Draw.contrast(tk.onSurface, tk.surfaceContainerHigh) + ")");
        check(Draw.contrast(tk.onSurfaceVariant, tk.surfaceContainerHigh) >= 4.5f, pal + ": the notice's body on its surface 4.5:1 ("
                + Draw.contrast(tk.onSurfaceVariant, tk.surfaceContainerHigh) + ")");
        check(Draw.contrast(tk.tertiary, tk.surfaceContainerHigh) >= 3f, pal + ": the notice's ring on its surface 3:1 ("
                + Draw.contrast(tk.tertiary, tk.surfaceContainerHigh) + ")");
        // the surface against the scene behind it (a dark backdrop): the notice is seen as a shape
        AccessibilityManager.highTextContrast = true;
        for (String st : STATES) {
            TopView v = state(st, tk, 1f, false);
            int other = 0;
            for (Canvas.Logged l : TopLang.draw(v, null)) if (l.text != null && (l.color & 0xFFFFFF) != 0 && (l.color & 0xFFFFFF) != 0xFFFFFF) other++;
            check(other == 0, pal + " " + st + ": high contrast text, every word pure black or white (" + other + " not)");
        }
        AccessibilityManager.highTextContrast = false;
    }

    static void checks() {
        Paint.realMetrics = true;
        for (int pal = 0; pal < 2; pal++) {
            Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE);
            String p = pal == 0 ? "violet" : "blue";
            for (String loc : LOCALES) {
                Resources.hostLocale(loc);
                for (float fs : new float[] { 1f, 1.3f, 2f }) for (String st : STATES) one(loc, tk, p, fs, st);
            }
            Resources.hostLocale("en");
            contrast(tk, p);
        }
        // the words differ from English in each language (Translations checks every string; here: what is shown)
        Resources.hostLocale("en");
        String en = s(R.string.safe_mode_body), full = s(R.string.top_notice_full_body), acc = s(R.string.top_empty_access_body);
        for (String loc : LOCALES) {
            if (loc.equals("en") || loc.startsWith("en-")) continue;
            Resources.hostLocale(loc);
            check(!s(R.string.safe_mode_body).equals(en) && !s(R.string.top_notice_full_body).equals(full) && !s(R.string.top_empty_access_body).equals(acc),
                    loc + ": the notices and the panel in the language");
        }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        // (the words' checks are TopLang's: its failures count here too)
        fails += TopLang.fails;
        passed += TopLang.passed;
        System.out.println("top safe: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : "") + " (" + STATES.length
                + " states, " + LOCALES.length + " locales, font scales 1 to 2, both palettes)");
        if (fails > 0) System.exit(1);
    }

    /** the notice fading in and out over a row in motion: 0 bytes a frame (control: widths measured again) */
    static long alloc(boolean control) {
        Paint.realMetrics = false;
        Paint.hostFreshFaces = control;
        Tokens tk = Preview.tokens(null);
        TopView v = Preview.top(tk, true, true);
        Preview.drawn(v);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas none = new Canvas(null, 0, 0);
        long total = 0;
        int frames = 0;
        String[][] words = { { "Safe mode", "Restarted after a problem: some extras are off" }, { "Storage full", "Play times and favourites can't be saved until there's room" } };
        for (int pass = 0; pass < 2; pass++) {
            for (String[] n : words) {
                v.setNotice(n[0], n[1]);
                for (int f = 0; f < 60; f++) {
                    if (f == 20) v.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
                    SystemClock.now += Preview.FRAME;
                    long s0 = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(none);
                    long d = mx.getThreadAllocatedBytes(id) - s0;
                    if (pass == 1) { total += Math.max(0, d); frames++; }
                }
                v.setNotice(null, null);
                for (int f = 0; f < 40; f++) {
                    SystemClock.now += Preview.FRAME;
                    long s0 = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(none);
                    long d = mx.getThreadAllocatedBytes(id) - s0;
                    if (pass == 1) { total += Math.max(0, d); frames++; }
                }
            }
        }
        Paint.hostFreshFaces = false;
        if (!control) check(total == 0 && frames > 0, "the notice fading in and out, onDraw allocates nothing (" + total + " bytes over " + frames + " frames)");
        return total;
    }

    // ---- renders --------------------------------------------------------------------------------------------------------
    static BufferedImage shot(TopView v) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(new Canvas(g, W, H));
        g.dispose();
        return img;
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        Paint.realMetrics = true;
        String[][] cases = { { "en", "violet", "1" }, { "de", "blue", "1.3" }, { "ar", "violet", "1" }, { "ja", "blue", "2" }, { "en-XA", "violet", "2" } };
        for (String[] c : cases) {
            Resources.hostLocale(c[0]);
            Tokens tk = Preview.tokens(c[1].equals("violet") ? null : Preview.BLUE);
            float fs = Float.parseFloat(c[2]);
            for (String st : STATES) {
                File f = new File(dir, "safe-" + st + "-" + c[0] + "-" + c[1] + "-" + c[2] + ".png");
                javax.imageio.ImageIO.write(shot(state(st, tk, fs, false)), "png", f);
            }
        }
        // the sheet: each state before (round 8: nothing said, or "no games found") and after, English, violet
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        Tokens tk = Preview.tokens(null);
        int sw = W / 2, sh = H / 2, gap = 24, label = 34, head = 56;
        BufferedImage sheet = new BufferedImage(2 * sw + 3 * gap, head + STATES.length * (sh + label + gap) + gap, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x1B1B21));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Before (round 8)", gap, 38);
        g.drawString("After (round 9): calm, said", sw + 2 * gap, 38);
        String[] what = { "safe mode (two crashes in a minute)", "storage full", "no all-files access", "the games' read failed",
            "safe mode, no bottom screen (TV)" };
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
        for (int i = 0; i < STATES.length; i++) {
            int y = head + i * (sh + label + gap);
            g.setColor(new Color(0xC9C5D0));
            g.drawString(what[i], gap, y + 22);
            g.drawImage(shot(state(STATES[i], tk, 1f, true)), gap, y + label, sw, sh, null);
            g.drawImage(shot(state(STATES[i], tk, 1f, false)), sw + 2 * gap, y + label, sw, sh, null);
        }
        g.dispose();
        File f = new File(dir, "before-after-sheet.png");
        javax.imageio.ImageIO.write(sheet, "png", f);
        System.out.println(f);
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("render")) render(a[1]);
        else if (mode.equals("alloc")) {
            alloc(false);
            long seen = alloc(true);
            check(seen > 0, "the control (the widths measured again each frame) is counted: " + seen + " bytes");
            System.out.println("top safe alloc: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
            if (fails > 0) System.exit(1);
        } else checks();
    }
}
