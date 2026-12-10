package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.view.KeyEvent;

import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Every hint the bottom screen's foot owes fits it (docs/gaming-lineage/launcher.md, The bottom screen): with the real
 * fonts (preview.sh passes Roboto; the host's Noto and CJK fonts draw what Roboto lacks), at font scales 1.0 to 2.0, in
 * English, the 12 languages and the pseudo-locales en-XA and ar-XB, with the pad's names and a keyboard's, in each
 * place the focus can be: an app in a grid longer than the screen (A Open, X Pin, START Options, L2 R2 Page, SELECT
 * Games), a game found by the search (A Play, START Options), the search pill, a Running card (A Resume, X Close, START
 * Close all) and an item's options (A Choose, B Back). Each one is in the foot's line (none dropped for room) and drawn
 * whole: inside the screen, none over another; the foot two lines at most, its words never under the default size, and
 * one line on the Thor as it comes (en, the pad, font scale 1). Before round 7 the hints that did not fit were dropped
 * (L2 R2 Page first, since START Options took Y Search's place), which this check fails.
 *   (no argument)   the checks       -v  each place's line as well       render <dir>  some places as PNGs
 */
public final class FootFit {
    static final float[] SCALES = { 1f, 1.15f, 1.3f, 1.5f, 1.75f, 2f };
    static final String[] LOCALES = { "en", "en-XA", "ar-XB", "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };
    static final String[] PLACES = { "app", "game", "pill", "running", "sheet", "bell", "quick" };
    static int passed, failed, worstShort;
    static String worst = "";

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; if (failed <= 40) System.out.println("FAIL " + what); }
    }

    static String s(int id) { return Resources.HOST.getString(id); }

    /** the bottom screen at a place, the focus there, settled (keys: the keyboard's names instead of the pad's) */
    static BottomView place(String p, float fs, boolean keys) {
        BottomView v = new BottomView(new Context(), Preview.tokens(null), Preview.DENSITY, fs);
        List<Tile> a = new ArrayList<>();
        for (int i = 0; i < 400; i++) a.add(Preview.app(Preview.APPS[i % Preview.APPS.length] + " " + (i / Preview.APPS.length + 1), 128, false));
        v.setApps(a);
        v.setGames(Robust.games(0));
        List<Tile> run = new ArrayList<>();
        for (int i = 0; i < 4; i++) run.add(new Tile(Preview.RUNNING[i], i == 0 ? "Pocket Dual" : null, null));
        v.setRunning(run);
        v.setListener(Robust.NONE);
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        // (a key with nothing to do here tells the view which kind is in use: Shift on a keyboard, the left stick's press)
        if (keys) BottomInput.kb(v, 59);
        else BottomInput.pad(v, 106);
        switch (p) {
            case "app": Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "game": v.setQuery(Preview.GAMES[0][0].substring(0, 4)); Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); break;
            case "pill": Preview.key(v, KeyEvent.KEYCODE_DPAD_UP); break;
            case "running": Preview.key(v, Lang.rtl(v.getContext()) ? 102 : 103); Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); break;
            case "sheet": Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); Preview.key(v, 108); break;
            // (the status row, up from the tabs: the bell first, the quick settings at the end)
            case "bell": case "quick":
                v.setNotices(true, 3);
                for (int i = 0; i < 6 && !v.focus().startsWith("status"); i++) Preview.key(v, KeyEvent.KEYCODE_DPAD_UP);
                if (p.equals("quick")) Preview.key(v, Lang.rtl(v.getContext()) ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
                break;
        }
        Preview.settle(v);
        return v;
    }

    public static void main(String[] args) {
        boolean verbose = args.length > 0 && args[0].equals("-v");
        // (render <dir>: the app and Running places in en, de, ru and en-XA at font scale 1 and 2 as PNGs there)
        java.io.File dir = args.length > 1 && args[0].equals("render") ? new java.io.File(args[1]) : null;
        if (dir != null) dir.mkdirs();
        int states = 0;
        for (String loc : LOCALES) {
            for (float fs : SCALES) {
                Resources.hostLocale(loc);
                Resources.hostFontScale(fs);
                for (boolean keys : new boolean[] { false, true }) {
                    // (the names as they are drawn: the pad's or a keyboard's)
                    String nA = keys ? s(R.string.key_enter) : s(R.string.button_a), nB = keys ? s(R.string.key_esc) : s(R.string.button_b),
                            nX = keys ? s(R.string.key_shift_f10) : s(R.string.button_x), nStart = keys ? s(R.string.key_menu) : s(R.string.button_start),
                            nL2 = keys ? s(R.string.key_page_up) : s(R.string.button_l2), nSel = keys ? s(R.string.key_f6) : s(R.string.button_select);
                    for (String p : PLACES) {
                        BottomView v = place(p, fs, keys);
                        states++;
                        String what = loc + " " + p + " at font scale " + fs + (keys ? " (keyboard)" : " (pad)");
                        String line = v.hintLine();
                        if (verbose) System.out.println(what + ": " + v.footLines() + " lines at " + v.footScale() + ": " + line);
                        List<String> want = new ArrayList<>();
                        switch (p) {
                            case "app": want.add(nA + " " + s(R.string.action_open)); if (nX != null) want.add(nX + " " + s(R.string.bottom_pin)); want.add(nStart + " " + s(R.string.bottom_options));
                                if (nL2 != null) want.add(s(R.string.action_page)); break;
                            case "game": want.add(nA + " " + s(R.string.action_play)); want.add(nStart + " " + s(R.string.bottom_options)); break;
                            case "pill": want.add(nA + " " + s(R.string.bottom_search)); break;
                            case "running": want.add(nA + " " + s(R.string.action_resume)); if (nX != null) want.add(nX + " " + s(R.string.action_close)); want.add(nStart + " " + s(R.string.bottom_close_all)); break;
                            case "sheet": want.add(nA + " " + s(R.string.action_select)); want.add(nB + " " + s(R.string.action_back)); break;
                            case "bell": want.add(nA + " " + s(R.string.bottom_notices)); break;
                            case "quick": want.add(nA + " " + s(R.string.bottom_quick)); break;
                        }
                        if (nSel != null && !p.equals("sheet")) want.add(nSel + " " + s(R.string.games));
                        String missing = null;
                        for (String w : want) if (!line.contains(w) && missing == null) missing = w;
                        check(missing == null, what + ": every hint in the foot (" + line + ")" + (missing == null ? "" : ", not " + missing));
                        // (drawn whole: each of the foot's words inside the screen, none over another)
                        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                        List<Canvas.Logged> log = Locales.draw(v, img);
                        List<Rectangle2D> foot = new ArrayList<>();
                        // (the foot's words: those drawn after its scrim, which covers the grid's labels scrolled under it)
                        int from = 0;
                        for (int i = 0; i < log.size(); i++) if (log.get(i).cover && log.get(i).box.getMinY() <= v.footTop() + 1 && log.get(i).box.getMaxY() >= Preview.BOTTOM_H - 1 && log.get(i).box.getMinY() >= v.footTop() - 200 * Preview.DENSITY) from = i;
                        for (int i = from; i < log.size(); i++) { Canvas.Logged l = log.get(i); if (l.text != null && l.alpha > 0.5f && l.box.getMinY() >= v.footTop() - 1) foot.add(l.advance != null ? l.advance : l.box); }
                        String bad = null;
                        for (int i = 0; i < foot.size(); i++) {
                            Rectangle2D r = foot.get(i);
                            if (r.getMinX() < -0.5 || r.getMaxX() > Preview.BOTTOM_W + 0.5 || r.getMaxY() > Preview.BOTTOM_H + 0.5) bad = "a word off the screen at " + r;
                            for (int j = i + 1; j < foot.size(); j++)
                                if (r.intersects(foot.get(j)) && bad == null) bad = "two words over each other at " + r + " and " + foot.get(j);
                        }
                        check(bad == null, what + ": the foot's words drawn whole" + (bad == null ? "" : ": " + bad));
                        // (two lines at most, its words never under the default size; one line on the Thor as it comes)
                        check(v.footLines() <= 2 && v.footScale() >= (keys ? 0.85f : 1f) - 1e-4f, what + ": the foot has " + v.footLines() + " lines at font scale " + v.footScale());
                        if (loc.equals("en") && fs == 1f && !keys) check(v.footLines() == 1, what + ": one line");
                        if (img != null && dir != null && (p.equals("app") || p.equals("running")) && (fs == 1f || fs == 2f) && (loc.equals("en") || loc.equals("de") || loc.equals("ru") || loc.equals("en-XA")))
                            try { javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, "foot-" + loc + "-" + p + "-" + fs + (keys ? "-keys" : "") + ".png")); } catch (java.io.IOException e) { throw new RuntimeException(e); }
                        
                    }
                }
            }
        }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        System.out.println("FootFit: " + states + " places (" + LOCALES.length + " locales, font scales 1 to 2, pad and keyboard): " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
