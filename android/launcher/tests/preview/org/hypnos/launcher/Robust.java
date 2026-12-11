package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen (BottomView) at the edges of what it is given, on a PC through the Java2D stand-ins: the system's
 * font scale (0.85, 1, 1.3 and Android 17's largest, 2.0), names far longer than the made-up ones (a 60-character game,
 * an app's long label, a German word with no space, emoji), no apps and one, 300 apps and 2000 games, a long search,
 * nothing found, nothing running, the clock in 12 and 24 hours, the battery empty, low, full and charging.
 *   checks          every state at every font scale, drawn: no words over other words, every word on the screen, an
 *                   app's label inside its cell and off the icons, the small cards above the foot, no word cut in
 *                   the middle of a character (a surrogate pair), the search's words cut to the pill
 *   render <dir>    each state as a PNG (bottom-<state>-<scale>[-blue].png) for the contact sheets
 * Made-up names and generated pictures only.
 */
public final class Robust {
    static final float[] SCALES = { 0.85f, 1f, 1.3f, 2f };
    static final String LONG_GAME = "The Legend of Mangrove Bay: The Extraordinary Midnight Voyage", LONG_SYSTEM = "Pocket Dual Entertainment System Deluxe Edition",
            LONG_APP = "Very Long Application Name For Testing How Labels Wrap Ok", GERMAN = "Donaudampfschifffahrtsgesellschaftskapitänsmütze",
            EMOJI = "🎮🎮🎮🎮🎮🎮🎮🎮🎮🎮🎮🎮 Party",
            LONG_QUERY = "a search far longer than the pill that holds it, typed on and on and on, never stopping";
    static final String[] STATES = { "apps", "long", "search", "nothing", "loading", "one", "huge", "running", "running-long", "running-empty", "apps-failed", "apps-none", "running-off", "safe", "status-low", "status-full", "status-empty" };

    static int failed, passed;

    /** the pad's sides swapped as a person facing a right-to-left screen presses them (Locales: the same place on it) */
    static boolean rtlKeys;

    static int k(int code) { return rtlKeys ? Locales.mirrorKey(code) : code; }

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static List<Tile> apps(String... names) {
        List<Tile> l = new ArrayList<>();
        for (String a : names) l.add(Preview.app(a, 128, true));
        return l;
    }

    static List<Tile> games(int n) {
        List<Tile> l = new ArrayList<>();
        l.add(Preview.game(LONG_GAME, LONG_SYSTEM, null, 96, 128, true));
        for (int s = 0; s < Preview.SYSTEMS.length; s++) for (String g : Preview.GAMES[s]) l.add(Preview.game(g, Preview.SYSTEMS[s], null, 96, 128, true));
        for (int i = l.size(); i < n; i++) l.add(Preview.game("Game number " + i, "System " + (i % 20), null, 96, 128, false));
        return l;
    }

    static final BottomView.Listener NONE = new BottomView.Listener() {
        @Override public void openApp(Tile t) { }
        @Override public void resume(Tile t) { }
        @Override public void close(Tile t) { }
        @Override public void closeAll() { }
        @Override public void search() { }
        @Override public void pin(Tile t) { }
        @Override public void tabChanged(int tab) { }
    };

    /** a state whose Running tab has nothing: none running, or the system not letting it see them */
    static boolean emptyRun(String s) { return s.equals("running-empty") || s.equals("running-off"); }

    /** the bottom screen in one of STATES at a font scale, settled */
    static BottomView state(String s, float fs, int[] palette) {
        Tokens tk = Preview.tokens(palette);
        BottomView v = new BottomView(new Context(), tk, Preview.DENSITY, fs);
        List<Tile> a;
        switch (s) {
            case "loading": case "apps-failed": case "apps-none": a = new ArrayList<>(); break;
            case "one": a = apps("Settings"); break;
            case "long": a = apps("Browser", LONG_APP, GERMAN, EMOJI, "Calculator", "Calendar", "Camera", "Clock", "Files"); break;
            case "huge": {
                a = new ArrayList<>();
                for (int i = 0; i < 300; i++) a.add(Preview.app(Preview.APPS[i % Preview.APPS.length] + " " + (i / Preview.APPS.length + 1), 128, i < 60));
                break;
            }
            default: a = apps(Preview.APPS);
        }
        v.setApps(a);
        // (the list's state as the activity tells it: failed, none installed, or still loading; else made)
        v.setAppsState(s.equals("apps-failed") ? BottomView.APPS_FAILED : s.equals("loading") ? BottomView.APPS_LOADING : BottomView.APPS_READY);
        v.setRunState(s.equals("running-off") ? BottomView.RUN_UNAVAILABLE : BottomView.RUN_OK);
        v.setSafe(s.equals("safe"));
        v.setGames(games(s.equals("huge") ? 2000 : 0));
        List<Tile> run = new ArrayList<>();
        if (s.startsWith("running") && !emptyRun(s)) {
            boolean lng = s.equals("running-long");
            Tile t = new Tile(lng ? LONG_GAME : Preview.RUNNING[0], lng ? LONG_SYSTEM : "Pocket Dual", null);
            t.meta = lng ? "1,234 h played in all, since a very long time ago" : android.content.res.Resources.HOST.getQuantityString(R.plurals.top_played_hours, 12, java.text.NumberFormat.getIntegerInstance().format(12));	// (the language's words: "12 h played" in en)
            t.image = Preview.art(t.title, 1144, 408);
            run.add(t);
            String[] more = lng ? new String[] { LONG_APP, GERMAN, EMOJI, "Files" } : new String[] { Preview.RUNNING[1], Preview.RUNNING[2], Preview.RUNNING[3] };
            for (int i = 0; i < more.length; i++) {
                Tile m = new Tile(more[i], null, null);
                if (i != 1) m.image = Preview.art(more[i], 328, 152);
                run.add(m);
            }
        }
        v.setRunning(run);
        v.setListener(NONE);
        switch (s) {
            case "status-low": v.setStatus("12:59 PM", 5, false, 1); break;
            case "status-full": v.setStatus("23:59", 100, true, 4); break;
            case "status-empty": v.setStatus("12:00 AM", 0, false, 0); break;
            default: v.setStatus("9:41", 82, false, 3);
        }
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        switch (s) {
            case "long": Preview.key(v, k(KeyEvent.KEYCODE_DPAD_RIGHT)); break;
            case "search": v.setQuery("the"); break;
            case "nothing": v.setQuery(LONG_QUERY); break;
            case "huge": for (int i = 0; i < 40; i++) Preview.key(v, 105); break;	// (R2: a page down, to the end)
            default:
                if (s.startsWith("running")) { Preview.key(v, k(KeyEvent.KEYCODE_BUTTON_R1)); if (!emptyRun(s)) Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); }
        }
        Preview.settle(v);
        return v;
    }

    /** the bottom screen's tray of minimized apps, seven chips with long names, the pad's selection on the first, settled */
    static GestureView tray(float fs, int[] palette) {
        GestureView g = new GestureView(new Context(), Preview.tokens(palette), Preview.DENSITY, fs, EdgeGesture.HINGE_TOP);
        g.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        g.insets(0, 48 * Preview.DENSITY);
        String[] names = { LONG_GAME, LONG_APP, GERMAN, EMOJI, "Files", "Browser", "Mango Kart Turbo" };
        Tile[] chips = new Tile[names.length];
        for (int i = 0; i < names.length; i++) {
            chips[i] = new Tile(names[i], android.content.res.Resources.HOST.getString(i % 2 == 0 ? R.string.bottom_screen_top : R.string.bottom_screen_bottom), null);
            chips[i].image = Preview.art(names[i], 96, 96);
        }
        g.chips(chips, chips.length);
        g.showTray(0);
        g.select(0);
        Preview.settle(g);
        return g;
    }

    /** the view drawn once with every text, opaque fill and picture logged */
    static List<Canvas.Logged> draw(BottomView v, BufferedImage img) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    /** every word a frame drew, one line each */
    static String drawnText(List<Canvas.Logged> log) {
        StringBuilder b = new StringBuilder();
        for (Canvas.Logged l : log) if (l.text != null) b.append(l.text).append('\n');
        return b.toString();
    }

    static boolean overlap(Rectangle2D a, Rectangle2D b, double tol) {
        return a.getMaxX() - tol > b.getMinX() && b.getMaxX() - tol > a.getMinX() && a.getMaxY() - tol > b.getMinY() && b.getMaxY() - tol > a.getMinY();
    }

    static boolean whole(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch) && (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1)))) return false;
            if (Character.isLowSurrogate(ch) && (i == 0 || !Character.isHighSurrogate(s.charAt(i - 1)))) return false;
        }
        return true;
    }

    /** the words of a drawn frame: none over another, all on the screen, none over a picture where noted */
    static void words(String what, List<Canvas.Logged> log, int w, int h, boolean noTextOnPictures) { words(what, log, w, h, noTextOnPictures, 0, 0); }

    /** a list scrolled under an opaque cover drawn after it: the part of r it covers does not show */
    static boolean coveredAfter(List<Canvas.Logged> log, int after, Rectangle2D r) {
        for (int k = after + 1; k < log.size(); k++) if (log.get(k).cover && log.get(k).box.contains(r)) return true;
        return false;
    }

    /**
     * rowT..rowB (px): a row that scrolls sideways (the Running tab's small cards, three and a part of the fourth): a
     * card's words cut by the screen's side there are the row going on, not words off the screen
     */
    static void words(String what, List<Canvas.Logged> log, int w, int h, boolean noTextOnPictures, float rowT, float rowB) {
        List<Canvas.Logged> texts = new ArrayList<>();
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < log.size(); i++) {
            Canvas.Logged l = log.get(i);
            if (l.text == null) continue;
            boolean side = l.box.getMinY() >= rowT && l.box.getMaxY() <= rowB;
            // (words past the foot are a list scrolled under it: only what shows is looked at; words cut by the top are not)
            if ((side || l.box.getMinX() >= -1 && l.box.getMaxX() <= w + 1) && (l.box.getMaxY() < 0 || l.box.getMaxY() > h || side)) {
                Rectangle2D in = l.box.createIntersection(new Rectangle2D.Double(-1, 0, w + 2, h));
                if (in.isEmpty()) continue;
                l = new Canvas.Logged(l.text, in, false, l.alpha);
            }
            if (!coveredAfter(log, i, l.box) && l.alpha > 0.3f) { texts.add(l); at.add(i); }
        }
        int over = 0, off = 0, cut = 0, onPic = 0;
        String first = null;
        for (int i = 0; i < texts.size(); i++) {
            Canvas.Logged a = texts.get(i);
            Rectangle2D b = a.box;
            if (b.getMinX() < -1 || b.getMaxX() > w + 1 || b.getMinY() < -1 || b.getMaxY() > h + 1) { off++; if (first == null) first = "off the screen: \"" + a.text + "\" " + fmt(b); }
            if (!whole(a.text)) { cut++; if (first == null) first = "cut mid-character: \"" + a.text + "\""; }
            for (int k = i + 1; k < texts.size(); k++) {
                Canvas.Logged o = texts.get(k);
                if (overlap(b, o.box, 1.5) && !coveredAfter(log, Math.min(at.get(i), at.get(k)), b.createIntersection(o.box))) {
                    over++;
                    if (first == null) first = "\"" + a.text + "\" " + fmt(b) + " over \"" + o.text + "\" " + fmt(o.box);
                }
            }
            if (noTextOnPictures)
                for (int k = 0; k < log.size(); k++) {
                    Canvas.Logged p = log.get(k);
                    if (p.text != null || p.cover || !overlap(b, p.box, 1.5) || coveredAfter(log, Math.min(k, at.get(i)), b.createIntersection(p.box))) continue;
                    onPic++;
                    if (first == null) first = "\"" + a.text + "\" over a picture " + fmt(p.box);
                    break;
                }
        }
        check(over == 0 && off == 0 && cut == 0 && onPic == 0, what + ": " + texts.size() + " words, " + over + " over others, " + off + " off the screen, "
                + cut + " cut mid-character, " + onPic + " over a picture" + (first != null ? " (" + first + ")" : ""));
    }

    static String fmt(Rectangle2D r) { return String.format("[%.0f,%.0f %.0fx%.0f]", r.getX(), r.getY(), r.getWidth(), r.getHeight()); }

    static void checks() {
        for (float fs : SCALES) {
            for (String s : STATES) {
                BottomView v = state(s, fs, null);
                BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                List<Canvas.Logged> log = draw(v, img);
                String what = "bottom " + s + " at font scale " + fs;
                words(what, log, Preview.BOTTOM_W, Preview.BOTTOM_H, !s.startsWith("running") && !s.equals("search"),
                        s.startsWith("running") ? v.runBottom() - 80 * fs * Preview.DENSITY : 0, s.startsWith("running") ? v.runBottom() : 0);
                if (s.startsWith("running") && !emptyRun(s))
                    check(v.runBottom() <= v.footTop(), what + ": the small cards (to " + v.runBottom() + ") end above the foot (" + v.footTop() + ")");
                if (s.equals("apps"))
                    check(v.labelBaseline2() + 0.3f * Tokens.LABEL_LARGE * v.fs * Preview.DENSITY <= v.cellHeight(), what + ": a label's second line inside its cell");
                if (s.equals("apps") || s.equals("long")) {
                    int broken = 0;
                    String which = "";
                    for (int i = 0; i < v.shownCount(); i++) {
                        Tile t = v.shownAt(i);
                        if (t.line1 == null || t.line1.endsWith("…")) continue;
                        String full = t.title.trim();
                        if (!(full.startsWith(t.line1) && (full.length() == t.line1.length() || full.charAt(t.line1.length()) == ' '))) { broken++; which = t.line1 + "/" + t.line2; }
                    }
                    check(broken == 0, what + ": no label's first line ends in the middle of a word (" + broken + (broken > 0 ? ": " + which : "") + ")");
                }
                // the empty states say why (round 9, fail soft and tell): the list not given by the system, none
                // installed, the open apps not seen; never "Loading" for ever, never "Nothing running" while unknown
                String said = drawnText(log);
                android.content.res.Resources r = android.content.res.Resources.HOST;
                if (s.equals("apps-failed"))
                    check(said.contains(r.getString(R.string.bottom_apps_failed)) && !said.contains(r.getString(R.string.bottom_apps_loading)), what + ": says the apps can't be listed, not Loading");
                if (s.equals("apps-none"))
                    check(said.contains(r.getString(R.string.bottom_apps_none)) && !said.contains(r.getString(R.string.bottom_apps_loading)), what + ": says there are no apps, not Loading");
                if (s.equals("loading"))
                    check(said.contains(r.getString(R.string.bottom_apps_loading)), what + ": still loading: says Loading");
                if (s.equals("running-off"))
                    check(said.contains(r.getString(R.string.bottom_running_unavailable)) && !said.contains(r.getString(R.string.bottom_running_none)), what + ": says the open apps can't be seen, not Nothing running");
                if (s.equals("running-empty"))
                    check(said.contains(r.getString(R.string.bottom_running_none)), what + ": nothing running: says so");
                if (s.equals("safe")) {
                    check(said.contains(r.getString(R.string.safe_mode)), what + ": the safe mode chip says so");
                    check(fs > 1.3f || said.contains(r.getString(R.string.safe_mode_body).substring(0, 6)), what + ": what it means beside it (font scale 1.3 and under)");
                }
                if (!s.equals("safe")) check(!said.contains(r.getString(R.string.safe_mode)), what + ": no safe mode chip in a normal start");
                if (s.equals("nothing")) {
                    String q = v.queryShown();
                    check(q.endsWith("…") && q.length() < LONG_QUERY.length(), what + ": a long search cut to the pill (\"" + q + "\")");
                }
            }
        }
        // a two-line label ("Dual Screen Player") at every font scale, 1.5 and 1.7 too: its second line inside its own
        // cell's plate when it has the focus, and above the plate of the cell under it when that one has
        for (float fs : new float[] { 0.85f, 1f, 1.15f, 1.3f, 1.5f, 1.7f, 2f }) {
            for (int below = 0; below < 2; below++) {
                BottomView v = state("apps", fs, null);
                int dual = -1;
                for (int i = 0; i < v.shownCount(); i++) if (v.shownAt(i).title.equals("Dual Screen Player")) dual = i;
                int cols = 0;
                for (int i = 0; i < v.shownCount(); i++) if (v.cellTop(i) == v.cellTop(0)) cols++;
                int target = dual + below * cols;
                for (int i = 0; i < target / cols; i++) Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN);
                for (int i = 0; i < target % cols; i++) Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
                Preview.settle(v);
                BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                Tile t = v.shownAt(dual);
                double bottom = -1;
                for (Canvas.Logged l : draw(v, img)) if (l.text != null && l.text.equals(t.line2) && l.box.getMinY() > v.cellTop(dual)) bottom = Math.max(bottom, l.box.getMaxY());
                String what = "\"" + t.line1 + "/" + t.line2 + "\" at font scale " + fs;
                if (below == 0) check(t.line2 != null && bottom > 0 && bottom <= v.cellTop(dual) + v.plateBelow() - Preview.DENSITY,
                        what + ", focused: its second line (to " + Math.round(bottom - v.cellTop(dual)) + " px) inside its plate (to " + Math.round(v.plateBelow()) + ")");
                else check(t.line2 != null && bottom > 0 && bottom + 2 * Preview.DENSITY <= v.cellTop(dual) + v.cellHeight() - v.plateAbove(),
                        what + ", the cell under it focused: its second line (to " + Math.round(bottom - v.cellTop(dual)) + " px) above that cell's plate (from "
                        + Math.round(v.cellHeight() - v.plateAbove()) + ")");
            }
        }
        // the window gestures' tray (GestureView on the bottom screen): seven chips with long names, the pad's selection
        // and its keys' line, at every font scale
        for (float fs : SCALES) {
            GestureView g = tray(fs, null);
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            Graphics2D gr = img.createGraphics();
            Canvas c = new Canvas(gr, img.getWidth(), img.getHeight());
            c.log = new ArrayList<>();
            SystemClock.now += Preview.FRAME;
            g.hostDraw(c);
            gr.dispose();
            words("the tray at font scale " + fs, c.log, Preview.BOTTOM_W, Preview.BOTTOM_H, false);
        }
        // an app's options (the sheet, its four rows, Open at startup's two lines) at every font scale, in English and the
        // longer pseudo-locale: whole on the screen, its foot over the hints' line (at 2.0 it rose past the top: the rows
        // give back the room around their words, never the words' size)
        for (String lang : new String[] { "en", "en-XA" }) {
            android.content.res.Resources.hostLocale(lang);
            for (float fs : SCALES) {
                BottomView v = state("apps", fs, null);
                Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN);
                Preview.key(v, 108);	// (START: the options)
                Preview.settle(v);
                draw(v, new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB));
                check(v.sheetOpen() && v.sheetDrawnT >= 8 * Preview.DENSITY && v.sheetDrawnB <= v.footTop(), lang + " at font scale " + fs
                        + ": the options sheet on the screen (" + Math.round(v.sheetDrawnT) + ".." + Math.round(v.sheetDrawnB) + ", the foot from " + Math.round(v.footTop()) + ")");
            }
        }
        android.content.res.Resources.hostLocale("en");
        // the system's font scale is honoured: the tab's word is drawn twice as tall at 2.0 as at 1.0
        double[] tall = new double[2];
        for (int i = 0; i < 2; i++) {
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            for (Canvas.Logged l : draw(state("apps", i == 0 ? 1f : 2f, null), img)) if ("Running".equals(l.text)) tall[i] = l.box.getHeight();
        }
        check(tall[0] > 0 && tall[1] > 1.8 * tall[0], "font scale 2.0: the tab's word " + Math.round(tall[1]) + " px tall, at 1.0 " + Math.round(tall[0]) + " px");
        // the cuts themselves: never between a surrogate pair's halves, whatever the width
        Draw d = new Draw(Preview.tokens(null), Preview.DENSITY, 1f);
        d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
        int bad = 0;
        for (float wdt = 8; wdt < 400; wdt += 3) {
            if (!whole(d.cut(EMOJI, wdt))) bad++;
            String[] out = new String[2];
            d.split(EMOJI, wdt, out);
            if (!whole(out[0]) || (out[1] != null && !whole(out[1]))) bad++;
            Tile t = new Tile(EMOJI, null, null);
            d.lines(t, wdt);
            if (!whole(t.line1) || (t.line2 != null && !whole(t.line2))) bad++;
        }
        check(bad == 0, "emoji names cut at 131 widths: " + bad + " cut between a surrogate pair's halves");
        System.out.println("robustness: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        for (int pal = 0; pal < 2; pal++)
            for (float fs : SCALES)
                for (String s : STATES) {
                    if (pal == 1 && fs != 1f && fs != 2f) continue;
                    BottomView v = state(s, fs, pal == 1 ? Preview.BLUE : null);
                    BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                    draw(v, img);
                    File f = new File(dir, "bottom-" + s + "-" + fs + (pal == 1 ? "-blue" : "") + ".png");
                    javax.imageio.ImageIO.write(img, "png", f);
                }
        for (float fs : SCALES) {
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            Graphics2D gr = img.createGraphics();
            gr.setColor(new java.awt.Color(Preview.tokens(null).surfaceContainerLowest));
            gr.fillRect(0, 0, img.getWidth(), img.getHeight());
            SystemClock.now += Preview.FRAME;
            tray(fs, null).hostDraw(new Canvas(gr, img.getWidth(), img.getHeight()));
            gr.dispose();
            javax.imageio.ImageIO.write(img, "png", new File(dir, "tray-" + fs + ".png"));
        }
        System.out.println("rendered to " + dir);
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 0 && a[0].equals("render")) render(a[1]);
        else checks();
    }
}
