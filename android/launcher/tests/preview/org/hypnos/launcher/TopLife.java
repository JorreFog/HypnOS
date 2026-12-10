package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * The top screen surviving what Android does to an app (docs/gaming-lineage/launcher.md, Surviving the lifecycle),
 * tests only:
 *   - process death: each state (a row scrolled, a system's tab, the dock, the game page on a pill, the options sheet
 *     on a row, an error) saved (TopView.save: a small Bundle, names and numbers only), a fresh view made from it as
 *     Home's onCreate does (restore first, the library given after, in two steps as it is read), and compared: the
 *     same tab, game, page, pill and sheet row, and the same frame drawn (every word and its place within 1 px);
 *     a control (no Bundle) shows the comparison would see the difference;
 *   - configuration changes while running: the language (to German, to Arabic), Force RTL, high contrast text in
 *     place (the view's onConfigurationChanged and the data given again, as Home does), and the font size, the
 *     display size and the palette by the view made again in place (save, the old one detached, restore): the state
 *     kept, no English left after German, nothing left posted for the old view, a change told twice changes nothing
 *     more (no second anything);
 *   - the other screen gone and back: Select's hint leaves the foot and TalkBack's foot when the bottom screen is off
 *     or missing and returns with it, as many times as it happens.
 *   checks          (preview.sh)
 *   render <dir>    life-<state>.png: before and after a process death, side by side
 */
public final class TopLife {
    static int passed, fails;
    static final int W = Preview.TOP_W, H = Preview.TOP_H;
    static final int R1 = KeyEvent.KEYCODE_BUTTON_R1, L1 = KeyEvent.KEYCODE_BUTTON_L1, X = KeyEvent.KEYCODE_BUTTON_X, START = 108,
            RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    static final String[] STATES = { "row-scrolled", "system", "dock", "page-pill", "options-row", "first" };

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top life: " + what);
    }

    static void key(TopView v, int code) { TopLang.key(v, code); }

    static void drive(TopView v, String st) {
        switch (st) {
            case "row-scrolled": key(v, RIGHT); key(v, RIGHT); key(v, RIGHT); break;
            case "system": key(v, R1); key(v, R1); key(v, RIGHT); key(v, RIGHT); break;
            case "dock": key(v, L1); key(v, RIGHT); break;
            case "page-pill": key(v, R1); key(v, R1); key(v, RIGHT); key(v, X); key(v, RIGHT); key(v, RIGHT); break;
            case "options-row": key(v, R1); key(v, RIGHT); key(v, START); key(v, DOWN); key(v, DOWN); break;
            default: break;
        }
        Preview.settle(v);
    }

    /** a view as Home makes it: listener, options, the state given back (or null) before the library, then the data */
    static TopView made(Tokens tk, float density, float fs, Bundle state, boolean late) {
        Resources.hostFontScale(fs);
        TopView v = new TopView(new Context(), tk, density, fs);
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return TopLang.facts(); }
        });
        v.setOther(true);
        options(v);
        v.setFolder(TopLang.s(R.string.top_storage_card) + "/roms");
        v.restore(state);
        // (the library is read on a thread: at first the dock alone, then the games)
        if (late) v.setData(new ArrayList<>(), TopStress.dock(false));
        v.setData(TopLang.rows(true, null), TopStress.dock(false));
        TopLang.status(v, 82, false, 3);
        v.hostLayout(W, H);
        Preview.settle(v);
        return v;
    }

    static void options(TopView v) {
        String[] opts = { TopLang.s(R.string.top_option_rescan), TopLang.s(R.string.top_option_state, TopLang.s(R.string.top_option_backdrops), TopLang.s(R.string.state_on)),
            TopLang.s(R.string.top_option_state, TopLang.s(R.string.top_option_screen_care), TopLang.s(R.string.state_on)),
            TopLang.s(R.string.top_option_hub, TopLang.s(R.string.product_name)), TopLang.s(R.string.top_option_android) };
        v.setOptions(opts, new int[] { -1, 1, 1, -1, -1 }, new String[] { null, TopLang.s(R.string.top_option_backdrops), TopLang.s(R.string.top_option_screen_care), null, null });
    }

    /** what the screen is on: tab, game, column, page and pill, sheet row */
    static String state(TopView v) {
        Tile f = v.focusedTile();
        return "tab " + v.tab() + "/" + v.tabCount() + ", " + (f == null ? "none" : f.title + " (" + f.subtitle + ")") + " at " + v.column()
                + (v.pageOpen() ? ", page on pill " + v.pill() : "") + (v.sheetOpen() ? ", sheet on row " + v.sheetChosen() : "");
    }

    static List<Canvas.Logged> frame(TopView v) { return TopLang.draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)); }

    /** null: the frames show the same words at the same places (within 1 px), the same number of things; else the first difference */
    static String sameFrame(List<Canvas.Logged> a, List<Canvas.Logged> b) {
        List<Canvas.Logged> ta = texts(a), tb = texts(b);
        if (ta.size() != tb.size()) return ta.size() + " words before, " + tb.size() + " after";
        for (int i = 0; i < ta.size(); i++) {
            Canvas.Logged p = ta.get(i), q = tb.get(i);
            if (!p.text.equals(q.text) || Math.abs(p.box.getMinX() - q.box.getMinX()) > 1 || Math.abs(p.box.getMinY() - q.box.getMinY()) > 1
                    || Math.abs(p.box.getMaxX() - q.box.getMaxX()) > 1 || Math.abs(p.box.getMaxY() - q.box.getMaxY()) > 1)
                return "\"" + p.text + "\" " + Robust.fmt(p.box) + " became \"" + q.text + "\" " + Robust.fmt(q.box);
        }
        return null;
    }

    static List<Canvas.Logged> texts(List<Canvas.Logged> l) {
        List<Canvas.Logged> out = new ArrayList<>();
        for (Canvas.Logged x : l) if (x.text != null && x.alpha > 0.3f) out.add(x);
        return out;
    }

    // ---- process death --------------------------------------------------------------------------------------------
    static void death(Tokens tk, String pal) {
        int seen = 0;
        for (String st : STATES) {
            TopView v = made(tk, Preview.DENSITY, 1f, null, false);
            drive(v, st);
            String before = state(v);
            List<Canvas.Logged> fa = frame(v);
            Bundle b = new Bundle();
            v.save(b);
            boolean small = b.size() <= 12;
            for (Object o : b.hostValues())
                small &= o == null || o instanceof String || o instanceof Integer || o instanceof Boolean || o instanceof String[] || o instanceof int[];
            check(small, pal + " " + st + ": the saved state is small, names and numbers only (" + b.size() + " values)");
            for (boolean late : new boolean[] { false, true }) {
                TopView r = made(tk, Preview.DENSITY, 1f, b, late);
                String after = state(r);
                check(before.equals(after), pal + " " + st + (late ? " (the library read after)" : "") + ": back as it was (" + before + " -> " + after + ")");
                String diff = sameFrame(fa, frame(r));
                check(diff == null, pal + " " + st + (late ? " (the library read after)" : "") + ": the same frame drawn (" + diff + ")");
            }
            // (the control: a fresh view without the state is not the same, where the state is not the first screen's)
            TopView c = made(tk, Preview.DENSITY, 1f, null, false);
            if (!st.equals("first")) { check(!state(c).equals(before), pal + " " + st + ": control, without the Bundle it is not (" + state(c) + ")"); seen++; }
        }
        check(seen == STATES.length - 1, pal + ": the control ran for every state but the first screen's");
    }

    // ---- configuration changes --------------------------------------------------------------------------------------
    /** the view made again in place for a new font size, display size or palette, as Home does */
    static TopView remade(TopView old, Tokens tk, float density, float fs) {
        Bundle b = new Bundle();
        old.save(b);
        old.hostDetach();
        return made(tk, density, fs, b, false);
    }

    static void config(Tokens tk, Tokens other, String pal) {
        for (String st : new String[] { "system", "page-pill", "options-row" }) {
            Resources.hostLocale("en");
            TopView v = made(tk, Preview.DENSITY, 1f, null, false);
            drive(v, st);
            String before = state(v);
            // the language, in place: the view told, the activity gives the rows and the options again (fill, setOptions)
            for (String lang : new String[] { "de", "ar", "en" }) {
                Resources.hostLocale(lang);
                v.hostConfigurationChanged();
                options(v);
                v.setData(TopLang.rows(true, null), TopStress.dock(false));
                TopLang.status(v, 82, false, 3);
                Preview.settle(v);
                check(state(v).equals(before), pal + " " + st + ": to " + lang + " in place, the state kept (" + before + " -> " + state(v) + ")");
                check(Lang.rtl(v.getContext()) == lang.equals("ar"), pal + " " + st + ": " + lang + "'s direction");
                if (lang.equals("de")) {
                    List<String> english = TopLang.englishFor("de");
                    String left = null;
                    for (Canvas.Logged l : frame(v)) if (l.text != null) for (String e : english) if (TopLang.containsWord(l.text, e)) left = l.text;
                    AccessibilityManager.enabled = true;
                    for (AccessibilityNodeInfo n : NodeCheck.tree(v)) for (String e : english) if (TopLang.containsWord(NodeCheck.label(n), e)) left = NodeCheck.label(n);
                    AccessibilityManager.enabled = false;
                    check(left == null, pal + " " + st + ": no stale English word after the change to German (" + left + ")");
                }
            }
            // the same change told twice: nothing more happens (the second finds the same words)
            List<Canvas.Logged> once = frame(v);
            AccessibilityManager.enabled = true;
            int nodes = NodeCheck.tree(v).size();
            v.hostConfigurationChanged();
            int nodes2 = NodeCheck.tree(v).size();
            AccessibilityManager.enabled = false;
            Preview.settle(v);
            check(sameFrame(once, frame(v)) == null && nodes == nodes2, pal + " " + st + ": a change told twice changes nothing more (" + nodes + " -> " + nodes2 + " nodes)");
            // Force RTL (the layout direction) and back
            Resources.hostForceRtl(true);
            v.hostConfigurationChanged();
            Preview.settle(v);
            check(state(v).equals(before) && Lang.rtl(v.getContext()), pal + " " + st + ": Force RTL in place, the state kept (" + state(v) + ")");
            Resources.hostForceRtl(false);
            v.hostConfigurationChanged();
            Preview.settle(v);
            // high contrast text (a setting read on resume)
            AccessibilityManager.highTextContrast = true;
            v.contrastCheck();
            int notBw = 0;
            for (Canvas.Logged l : frame(v)) if (l.text != null && (l.color & 0xFFFFFF) != 0 && (l.color & 0xFFFFFF) != 0xFFFFFF) notBw++;
            AccessibilityManager.highTextContrast = false;
            v.contrastCheck();
            check(state(v).equals(before) && notBw == 0, pal + " " + st + ": high contrast text in place, the state kept, every word black or white (" + notBw + " not)");
            // the error chip posts its end: detached, the old view keeps nothing posted
            v.failed(TopLang.s(R.string.top_error_start), false);
            int waiting = v.hostWaiting();
            // font size, display size, palette: made again in place
            TopView f = remade(v, tk, Preview.DENSITY, 1.3f);
            check(waiting > 0 && v.hostWaiting() == 0, pal + " " + st + ": the old view detached keeps nothing posted (" + waiting + " -> " + v.hostWaiting() + ")");
            check(state(f).equals(before), pal + " " + st + ": font scale 1.3, made again in place, the state kept (" + state(f) + ")");
            TopView dn = remade(f, tk, 2.5f, 1.3f);
            check(state(dn).equals(before), pal + " " + st + ": display size (density 2.5), the state kept (" + state(dn) + ")");
            TopView p = remade(dn, other, Preview.DENSITY, 1f);
            check(state(p).equals(before), pal + " " + st + ": the other palette (dark theme, colours), the state kept (" + state(p) + ")");
            Resources.hostFontScale(1f);
        }
        Resources.hostLocale("en");
    }

    // ---- the other screen ----------------------------------------------------------------------------------------------
    static boolean selectShown(TopView v) {
        String sel = TopLang.s(R.string.button_select);
        for (Canvas.Logged l : frame(v)) if (sel.equals(l.text)) return true;
        return false;
    }

    static void displays(Tokens tk, String pal) {
        TopView v = made(tk, Preview.DENSITY, 1f, null, false);
        String sel = TopLang.s(R.string.button_select);
        boolean[] seq = { true, false, false, true, false, true, true, false, true };
        int ok = 0;
        for (boolean on : seq) {
            v.setOther(on);
            Preview.settle(v);
            boolean drawn = selectShown(v), said = v.hintLine().contains(sel);
            if (drawn == on && said == on) ok++;
            else check(false, pal + ": the other screen " + (on ? "back" : "gone") + ": Select's hint " + (on ? "shown" : "not shown") + " (drawn " + drawn + ", said " + said + ")");
        }
        check(ok == seq.length, pal + ": Select's hint follows the other screen through " + seq.length + " changes, drawn and said");
    }

    static void checks() {
        android.graphics.Paint.realMetrics = true;
        for (int pal = 0; pal < 2; pal++) {
            Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE), other = Preview.tokens(pal == 0 ? Preview.BLUE : null);
            String p = pal == 0 ? "violet" : "blue";
            death(tk, p);
            config(tk, other, p);
            displays(tk, p);
        }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        System.out.println("top life: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : "")
                + " (process death in " + STATES.length + " states, language, direction, contrast, font and display size, palette, the other screen)");
        if (fails > 0) System.exit(1);
    }

    /** before and after a process death, side by side, for each state */
    static void render(String dir) throws Exception {
        new java.io.File(dir).mkdirs();
        Tokens tk = Preview.tokens(null);
        for (String st : STATES) {
            TopView v = made(tk, Preview.DENSITY, 1f, null, false);
            drive(v, st);
            BufferedImage a = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB), b = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            TopLang.draw(v, a);
            Bundle s = new Bundle();
            v.save(s);
            TopLang.draw(made(tk, Preview.DENSITY, 1f, s, true), b);
            BufferedImage out = new BufferedImage(W, H / 2, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = out.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(a, 0, 0, W / 2, H / 2, null);
            g.drawImage(b, W / 2, 0, W / 2, H / 2, null);
            g.dispose();
            javax.imageio.ImageIO.write(out, "png", new java.io.File(dir, "life-" + st + ".png"));
        }
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 0 && a[0].equals("render")) render(a[1]);
        else checks();
    }
}
