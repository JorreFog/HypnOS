package org.hypnos.launcher;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen and its tray in the pseudo-locales (Resources.hostLocale): en-XA (every word accented and ~40%
 * longer) and ar-XB (right to left), at font scale 1 and 1.3.
 *   checks         en-XA and ar-XB: Robust's word checks (none over another, off the screen, cut mid-character, over a
 *                  picture where noted). Mirrored: each state drawn right to left with the en words (Developer
 *                  options' Force RTL layout direction, so the same words: ar-XB's are other strings) is the en frame
 *                  reflected item by item
 *                  (every word, picture and opaque fill, within 1 px), TalkBack's boxes too, and the pictures and the
 *                  names (words not translated) are the right way round (their pixels match the en frame's, not
 *                  their mirror image); the pad's left right to left goes where its right goes in en (the sides keep their
 *                  place on the screen). A control: an en frame against itself, unmirrored, fails the check.
 *   render <dir>   each state in en-XA and ar-XB, both palettes, font scale 1 and 1.3, as <locale>-<state>-<scale>[-blue].png
 */
public final class Locales {
    static final String[] STATES = { "apps", "long", "search", "nothing", "running", "running-long", "status-low", "tray" };
    /** the pad's keys pressed from the state (en), and their mirror (ar-XB) */
    static final int[][] KEYS = {
        { KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT },
        { KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT },
    };

    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static View view(String s, float fs, int[] palette) {
        return s.equals("tray") ? Robust.tray(fs, palette) : Robust.state(s, fs, palette);
    }

    static List<Canvas.Logged> draw(View v, BufferedImage img) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    static int mirrorKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return KeyEvent.KEYCODE_DPAD_RIGHT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return KeyEvent.KEYCODE_DPAD_LEFT;
            case KeyEvent.KEYCODE_BUTTON_L1: return KeyEvent.KEYCODE_BUTTON_R1;
            case KeyEvent.KEYCODE_BUTTON_R1: return KeyEvent.KEYCODE_BUTTON_L1;
            default: return code;
        }
    }

    /** a state in a locale, the keys pressed (mirrored right to left), drawn */
    static final class Frame {
        final View v;
        final BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
        final List<Canvas.Logged> log;
        final List<Rect> nodes = new ArrayList<>();
        /** locale "en-rtl": the en words laid out right to left (Resources.hostLayoutDirection, Force RTL layout direction) */
        Frame(String locale, String s, float fs, int[] palette, int[] keys) {
            boolean rtl = !locale.equals("en") && !locale.equals("en-XA");
            Resources.hostLocale(locale.equals("en-rtl") ? "en" : locale);
            if (locale.equals("en-rtl")) Resources.hostLayoutDirection(1);
            Robust.rtlKeys = rtl;
            v = view(s, fs, palette);
            Robust.rtlKeys = false;
            if (keys != null) { for (int k : keys) Preview.key(v, rtl ? mirrorKey(k) : k); Preview.settle(v); }
            log = draw(v, img);
            for (AccessibilityNodeInfo i : NodeCheck.tree(v)) {
                if (i.hostVirtualId == -1 || !i.isVisibleToUser()) continue;
                Rect r = new Rect();
                i.getBoundsInParent(r);
                nodes.add(r);
            }
            Resources.hostLocale("en");
        }
    }

    static List<String> mirrored(Frame a, Frame b) {
        return M.mirrored(a.log, a.img, a.nodes, b.log, b.img, b.nodes, Preview.BOTTOM_W, Preview.BOTTOM_H);
    }

    static final MirrorCheck M = new MirrorCheck();

    static void words(String what, String s, View v, List<Canvas.Logged> log, float fs) {
        if (s.equals("tray")) { Robust.words(what, log, Preview.BOTTOM_W, Preview.BOTTOM_H, false); return; }
        BottomView b = (BottomView) v;
        boolean run = s.startsWith("running");
        Robust.words(what, log, Preview.BOTTOM_W, Preview.BOTTOM_H, !run && !s.equals("search"), run ? b.runBottom() - 80 * fs * Preview.DENSITY : 0, run ? b.runBottom() : 0);
    }

    static void checks() {
        // the pseudo-locales' words: none over another, off the screen or cut (Robust's checks)
        for (String loc : new String[] { "en-XA", "ar-XB" })
            for (float fs : new float[] { 1f, 1.3f })
                for (String s : STATES) {
                    Frame f = new Frame(loc, s, fs, null, null);
                    words(loc + " " + s + " at font scale " + fs, s, f.v, f.log, fs);
                }
        passed += Robust.passed; failed += Robust.failed;
        int words = Robust.passed;
        Robust.passed = Robust.failed = 0;
        // mirrored: the en words right to left (Force RTL layout direction: the same words, so item by item) against en
        int frames = 0;
        for (float fs : new float[] { 1f, 1.3f })
            for (int[] pal : new int[][] { null, Preview.BLUE })
                for (String s : STATES)
                    for (int k = -1; k < (s.equals("apps") || s.equals("running") ? KEYS.length : 0); k++) {
                        int[] keys = k < 0 ? null : KEYS[k];
                        Frame en = new Frame("en", s, fs, pal, keys), ar = new Frame("en-rtl", s, fs, pal, keys);
                        List<String> p = mirrored(en, ar);
                        frames++;
                        String what = "right to left " + s + (keys == null ? "" : " after keys " + k) + " at font scale " + fs + (pal == null ? "" : " blue");
                        check(p.isEmpty(), what + ": the en frame mirrored" + (p.isEmpty() ? "" : ": " + p.size() + " differences, " + p.subList(0, Math.min(4, p.size()))));
                    }
        // the control: an en frame is not its own mirror (the check sees a layout left as it was)
        Frame a = new Frame("en", "apps", 1f, null, null), b = new Frame("en", "apps", 1f, null, null);
        int r0 = M.reflected, n0 = M.nodes, s0 = M.right;
        boolean control = !mirrored(a, b).isEmpty();
        M.reflected = r0; M.nodes = n0; M.right = s0;
        check(control, "control: an unmirrored frame fails the mirror check");
        System.out.println("locales: " + words + " word checks in en-XA and ar-XB; " + frames + " right-to-left frames the en ones mirrored: " + M.summary() + "; control seen: " + control);
        System.out.println("locales: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        for (String loc : new String[] { "en-XA", "ar-XB" })
            for (float fs : new float[] { 1f, 1.3f })
                for (int[] pal : new int[][] { null, Preview.BLUE })
                    for (String s : new String[] { "apps", "search", "running", "tray" }) {
                        Frame f = new Frame(loc, s, fs, pal, null);
                        javax.imageio.ImageIO.write(f.img, "png", new File(dir, loc + "-" + s + "-" + fs + (pal == null ? "" : "-blue") + ".png"));
                    }
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("render")) render(a[1]); else checks();
    }
}
