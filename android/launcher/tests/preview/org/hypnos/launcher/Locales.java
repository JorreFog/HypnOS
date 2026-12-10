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
    static final String[] STATES = { "apps", "long", "search", "nothing", "running", "running-long", "apps-failed", "running-off", "safe", "status-low", "tray" };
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
        /** locale "en-rtl": the en words laid out right to left (Resources.hostForceRtl, Force RTL layout direction) */
        Frame(String locale, String s, float fs, int[] palette, int[] keys) {
            boolean rtl = locale.equals("en-rtl") || locale.startsWith("ar");
            Resources.hostLocale(locale.equals("en-rtl") ? "en" : locale);
            if (locale.equals("en-rtl")) Resources.hostForceRtl(true);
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

    /** the 12 languages with translations (docs/gaming-lineage/launcher.md, Languages), as locale tags */
    static final String[] LANGS = { "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };
    /** every state of the bottom screen and its tray with words of its own */
    static final String[] LANG_STATES = { "apps", "long", "search", "nothing", "loading", "running", "running-long", "running-empty", "apps-failed", "apps-none", "running-off", "safe", "status-low", "tray" };

    /** the bottom screen's and the shared words (R.string's bottom_*, and what BottomView draws from strings.xml) in the host's language */
    static java.util.Map<String, String> strings() throws Exception {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        java.util.Locale l = Resources.HOST.getConfiguration().getLocales().get(0);
        for (java.lang.reflect.Field f : R.string.class.getFields()) {
            String n = f.getName();
            if (!n.startsWith("bottom_") && !n.startsWith("action_") && !n.equals("apps") && !n.equals("games")) continue;
            String s = Resources.HOST.getString(f.getInt(null));
            if (s.contains("%")) continue;
            m.put(n, s);
            if (n.startsWith("bottom_")) m.put(n + "#caps", s.toUpperCase(l));	// (the badges, drawn in capitals)
        }
        return m;
    }

    /**
     * Every state of the bottom screen and the tray in the 12 languages at font scale 1 and 1.3: Robust's word checks
     * (none over another, off the screen, cut mid-character), none of the screen's words cut short with an ellipsis,
     * none left in English; Arabic mirrored (its pictures where Force RTL puts them, the step from en's) and the
     * shoulder keys' names on the sides of the keys that have them (the hardware's L1 on the left whatever the language).
     * dir: a contact sheet per language (lang-<tag>.png: every state at font scale 1 above 1.3).
     */
    static void languages(String dir) throws Exception {
        if (dir != null) new File(dir).mkdirs();
        Resources.hostLocale("en");
        java.util.Map<String, String> en = strings();
        int frames = 0, english = 0, cuts = 0, pics = 0;
        for (String lang : LANGS) {
            Resources.hostLocale(lang);
            java.util.Map<String, String> tr = strings();
            Resources.hostLocale("en");
            BufferedImage sheet = dir == null ? null : new BufferedImage(LANG_STATES.length * Preview.BOTTOM_W / 4, 2 * Preview.BOTTOM_H / 4, BufferedImage.TYPE_INT_RGB);
            for (int si = 0; si < 2; si++) {
                float fs = si == 0 ? 1f : 1.3f;
                for (int i = 0; i < LANG_STATES.length; i++) {
                    String s = LANG_STATES[i];
                    Frame f = new Frame(lang, s, fs, null, null);
                    frames++;
                    String what = lang + " " + s + " at font scale " + fs;
                    words(what, s, f.v, f.log, fs);
                    // (no word of the screen's left in English, none cut short)
                    String left = null, cut = null;
                    for (Canvas.Logged l : f.log) {
                        if (l.text == null) continue;
                        String t = l.text.trim();
                        for (java.util.Map.Entry<String, String> e : en.entrySet())
                            if (e.getValue().equals(t) && !t.equals(tr.get(e.getKey())) && left == null) left = t + " (" + e.getKey() + ")";
                        if (t.endsWith("…") && t.length() > 1 && !tr.containsValue(t)) {
                            String p = t.substring(0, t.length() - 1).trim();
                            for (java.util.Map.Entry<String, String> e : tr.entrySet())
                                if (e.getValue().startsWith(p) && e.getValue().length() > p.length() && cut == null) cut = t + " (" + e.getKey() + ": " + e.getValue() + ")";
                        }
                    }
                    english++;
                    check(left == null, what + ": no word left in English" + (left == null ? "" : ": " + left));
                    cuts++;
                    check(cut == null, what + ": none of the screen's words cut short" + (cut == null ? "" : ": " + cut));
                    if (lang.equals("ar")) {
                        // (right to left: each picture where the en words right to left put it, Force RTL)
                        Frame e = new Frame("en-rtl", s, fs, null, null);
                        List<Rectangle2D> a = new ArrayList<>(), b = new ArrayList<>();
                        for (Canvas.Logged l : f.log) if (l.text == null && !l.cover) a.add(l.box);
                        for (Canvas.Logged l : e.log) if (l.text == null && !l.cover) b.add(l.box);
                        int off = a.size() == b.size() ? 0 : -1;
                        for (int k = 0; off >= 0 && k < a.size(); k++)
                            if (Math.abs(a.get(k).getX() - b.get(k).getX()) > 1 || Math.abs(a.get(k).getMaxX() - b.get(k).getMaxX()) > 1) off++;
                        pics += a.size();
                        check(off == 0,
                                what + ": mirrored, " + a.size() + " pictures where right to left puts them (" + b.size() + " there, " + off + " elsewhere)");
                    }
                    if (sheet != null) {
                        Graphics2D g = sheet.createGraphics();
                        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(f.img, i * Preview.BOTTOM_W / 4, si * Preview.BOTTOM_H / 4, Preview.BOTTOM_W / 4, Preview.BOTTOM_H / 4, null);
                        g.dispose();
                    }
                }
            }
            if (sheet != null) javax.imageio.ImageIO.write(sheet, "png", new File(dir, "lang-" + lang + ".png"));
        }
        // the control: the en screen read as if it were Japanese has its words left in English (the check sees them)
        Resources.hostLocale("ja");
        java.util.Map<String, String> ja = strings();
        Resources.hostLocale("en");
        int seen = 0;
        for (Canvas.Logged l : new Frame("en", "apps", 1f, null, null).log)
            if (l.text != null) for (java.util.Map.Entry<String, String> e : en.entrySet()) if (e.getValue().equals(l.text.trim()) && !l.text.trim().equals(ja.get(e.getKey()))) seen++;
        check(seen > 0, "control: the en screen as Japanese has words left in English (" + seen + ")");
        // the shoulder keys keep their names: the hardware's L1 is on the left in every language (Android names the
        // keys, never mirrors them), so right to left the name beside the tab drawn on the left is still L1, and the
        // key of that name brings that tab
        for (String lang : new String[] { "de", "ar" }) {
            Frame f = new Frame(lang, "apps", 1f, null, null);
            Resources.hostLocale(lang);
            String l1 = Resources.HOST.getString(R.string.button_l1), r1 = Resources.HOST.getString(R.string.button_r1);
            Resources.hostLocale("en");
            double lx = -1, rx = -1;
            for (Canvas.Logged l : f.log) if (l.text != null) { if (l.text.equals(l1)) lx = l.box.getCenterX(); if (l.text.equals(r1)) rx = l.box.getCenterX(); }
            check(lx >= 0 && rx >= 0 && lx < Preview.BOTTOM_W / 2f && rx > Preview.BOTTOM_W / 2f, lang + ": L1's name drawn on the left (" + Math.round(lx) + "), R1's on the right (" + Math.round(rx) + ")");
            // (the tab beside L1: Apps left to right, Running right to left; L1 brings it)
            BottomView v = (BottomView) f.v;
            Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1);
            Preview.key(v, KeyEvent.KEYCODE_BUTTON_L1);
            Preview.settle(v);
            int want = lang.equals("ar") ? 1 : 0;
            check(v.tab() == want, lang + ": L1 brings the tab drawn on the left (" + (want == 0 ? "Apps" : "Running") + "): tab " + v.tab());
        }
        System.out.println("languages: " + LANGS.length + " languages, " + frames + " frames (bottom and tray, font scale 1 and 1.3): " + Robust.passed
                + " word checks, " + english + " none in English, " + cuts + " none cut short, " + pics + " Arabic pictures mirrored");
        passed += Robust.passed; failed += Robust.failed;
        Robust.passed = Robust.failed = 0;
        System.out.println("languages: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("render")) render(a[1]);
        else if (a.length > 0 && a[0].equals("languages")) languages(a.length > 1 ? a[1] : null);
        else checks();
    }
}
