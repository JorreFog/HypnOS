package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The top screen under stress (tests only): the system font scale from 0.85 to 2, very long names (a 60-character
 * title, long systems, German-length words with no spaces), no games, one, 2000; missing and huge covers; a 12 and a
 * 24 hour clock; the battery empty, low, full and charging.
 *   render <dir>   one PNG per case (stress-<case>.png), in both palettes
 */
public final class TopStress {
    static final String LONG_TITLE = "The Legend of the Extraordinarily Long Adventure: Director's Cut";	// (64)
    static final String GERMAN = "Donaudampfschifffahrtsgesellschaftskapitänsmützenabenteuer";
    static final String LONG_SYSTEM = "Nintendo Entertainment System Classic Edition";

    /** a top view as Preview.top makes one, at a font scale, with these rows */
    static TopView top(Tokens tk, float fontScale, List<TopView.Row> rows, List<Tile> dock) {
        TopView v = new TopView(new Context(), tk, Preview.DENSITY, fontScale);
        v.setOther(true);
        v.setData(rows, dock);
        v.setOptions(Preview.OPTIONS, Preview.SWITCHES, Preview.SWITCH_NAMES);
        v.setFolder("SD card/roms");
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return Preview.facts(); }
        });
        v.setStatus("9:41", "Sun, Dec 6", "Sunday, December 6", 82, false, 3);
        v.hostLayout(Preview.TOP_W, Preview.TOP_H);
        return v;
    }

    static List<Tile> dock(boolean longLabels) {
        List<Tile> d = new ArrayList<>();
        for (String a : Preview.DOCK) d.add(Preview.app(longLabels ? a + " " + GERMAN.substring(0, 20) : a, 224, true));
        return d;
    }

    /** the made-up library, its first system's first game renamed, its first system renamed (null: kept) */
    static List<TopView.Row> rows(String firstTitle, String system) {
        List<TopView.Row> rows = Preview.rows(true, true);
        if (firstTitle == null && system == null) return rows;
        List<TopView.Row> out = new ArrayList<>();
        for (TopView.Row r : rows) {
            List<Tile> l = new ArrayList<>();
            for (Tile t : r.tiles) {
                String title = firstTitle != null && t == r.tiles.get(0) ? firstTitle : t.title;
                String sub = system != null && Preview.SYSTEMS[0].equals(t.subtitle) ? system : t.subtitle;
                Tile n = new Tile(title, sub, t.payload);
                n.image = t.image; n.average = t.average; n.meta = t.meta; n.tone = t.tone; n.favourite = t.favourite;
                l.add(n);
            }
            out.add(new TopView.Row(system != null && r.title.equals(Preview.SYSTEMS[0]) ? system : r.title, r.big, l));
        }
        return out;
    }

    /** one system of n games (no covers past the first 40: a big library's covers come as the row nears them) */
    static List<TopView.Row> many(int n) {
        List<TopView.Row> rows = new ArrayList<>();
        rows.add(new TopView.Row("Jump back in", true, new ArrayList<>()));
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String title = (char) ('A' + i * 26 / n) + " Game " + i;
            Tile t = new Tile(title, "Super 16", null);
            t.meta = "Not played yet";
            if (i < 40) { t.image = Preview.art(title, 276, 368); t.average = Preview.average(t.image); }
            l.add(t);
        }
        rows.add(new TopView.Row("Super 16", false, l));
        return rows;
    }

    static void key(TopView v, int code) { v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code)); Preview.settle(v); }

    static void shot(TopView v, String dir, String name) throws Exception {
        Preview.settle(v);
        BufferedImage img = new BufferedImage(Preview.TOP_W, Preview.TOP_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(new Canvas(g, Preview.TOP_W, Preview.TOP_H));
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", new File(dir, "stress-" + name + ".png"));
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        int X = KeyEvent.KEYCODE_BUTTON_X, B = KeyEvent.KEYCODE_BUTTON_B, R1 = KeyEvent.KEYCODE_BUTTON_R1, START = 108;
        for (int pal = 0; pal < 2; pal++) {
            Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE);
            String p = pal == 0 ? "violet" : "blue";
            for (float fs : new float[] { 0.85f, 1f, 1.3f, 2f }) {
                String f = "fs" + (int) (fs * 100) + "-" + p;
                TopView v = top(tk, fs, Preview.rows(true, true), dock(false));
                shot(v, dir, f + "-row");
                key(v, KeyEvent.KEYCODE_BUTTON_L1);
                shot(v, dir, f + "-dock");
                key(v, R1);
                key(v, R1); key(v, R1);
                key(v, X);
                shot(v, dir, f + "-page");
                key(v, B);
                key(v, START);
                shot(v, dir, f + "-options");
                key(v, B);
                v.failed("No emulator for Disc Station", true);
                shot(v, dir, f + "-error");
                shot(top(tk, fs, Preview.rows(true, false), dock(false)), dir, f + "-empty");
                if (pal == 1 && fs != 1f && fs != 2f) continue;
                // long names
                TopView l = top(tk, fs, rows(LONG_TITLE, LONG_SYSTEM), dock(true));
                key(l, R1); key(l, R1);
                shot(l, dir, f + "-long");
                key(l, X);
                shot(l, dir, f + "-long-page");
                TopView gm = top(tk, fs, rows(GERMAN, null), dock(true));
                key(gm, R1); key(gm, R1);
                shot(gm, dir, f + "-german");
                key(gm, X);
                shot(gm, dir, f + "-german-page");
                TopView dk = top(tk, fs, Preview.rows(true, true), dock(true));
                key(dk, KeyEvent.KEYCODE_BUTTON_L1);
                shot(dk, dir, f + "-dock-long");
            }
        }
        Tokens tk = Preview.tokens(null);
        // the status: a 12 hour clock, the battery empty, low, full and charging; no Wi-Fi
        String[][] clocks = { { "12:59 PM", "Wed, Sep 30" }, { "23:59", "Mi., 30. Sept." } };
        int[][] batt = { { 0, 0 }, { 5, 0 }, { 100, 1 }, { 47, 1 } };
        for (int i = 0; i < 4; i++) {
            TopView v = top(tk, i == 3 ? 2f : 1f, Preview.rows(true, true), dock(false));
            v.setStatus(clocks[i % 2][0], clocks[i % 2][1], "Wednesday, September 30", batt[i][0], batt[i][1] == 1, i == 0 ? -1 : i);
            shot(v, dir, "status-" + i);
        }
        // data: one game, 2000 games (the middle of the row, at the end)
        List<TopView.Row> one = new ArrayList<>();
        List<Tile> l1 = new ArrayList<>();
        l1.add(Preview.game("Mango Kart Turbo", "Pocket Dual", "Not played yet", 276, 368, true));
        one.add(new TopView.Row("Jump back in", true, new ArrayList<>()));
        one.add(new TopView.Row("Pocket Dual", false, l1));
        shot(top(tk, 1f, one, new ArrayList<>()), dir, "one-game");
        TopView m = top(tk, 1f, many(2000), dock(false));
        shot(m, dir, "2000-start");
        for (int i = 0; i < 40; i++) key(m, KeyEvent.KEYCODE_BUTTON_R2);
        shot(m, dir, "2000-middle");
        // covers: none, a huge one (4000 x 4000), a very wide one and a very tall one
        List<TopView.Row> art = new ArrayList<>();
        List<Tile> la = new ArrayList<>();
        String[] names = { "No Cover At All", "Huge Cover", "Very Wide Cover", "Very Tall Cover", "Tiny Cover" };
        int[][] size = { { 0, 0 }, { 4000, 4000 }, { 1200, 200 }, { 200, 1400 }, { 16, 16 } };
        for (int i = 0; i < names.length; i++) {
            Tile t = new Tile(names[i], "Super 16", null);
            t.meta = "Not played yet";
            if (size[i][0] > 0) { t.image = Preview.art(names[i], size[i][0], size[i][1]); t.average = Preview.average(t.image); }
            la.add(t);
        }
        art.add(new TopView.Row("Jump back in", true, new ArrayList<>()));
        art.add(new TopView.Row("Super 16", false, la));
        TopView a = top(tk, 1f, art, new ArrayList<>());
        shot(a, dir, "covers");
        key(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(a, X);
        shot(a, dir, "covers-huge-page");
    }

    // ---- the checks (preview.sh): each failed before its fix ----------------------------------------------------------
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top stress: " + what);
    }

    static void checks() {
        android.graphics.Paint.realMetrics = true;
        Tokens tk = Preview.tokens(null);
        // Android 14's non-linear font scale: small words grow by the whole scale, a headline by much less
        check(Math.abs(Draw.scaled(14, 1f) - 14) < 0.01f && Math.abs(Draw.scaled(14, 0.85f) - 11.9f) < 0.01f, "the font scale at 1 and 0.85 is linear");
        check(Math.abs(Draw.scaled(14, 2f) - 26) < 0.01f && Draw.scaled(57, 2f) < 64 && Draw.scaled(57, 2f) > 57, "at 2: 14 sp is 26, 57 sp under 64 (" + Draw.scaled(57, 2f) + ")");
        check(Draw.scaled(16, 1.4f) > Draw.scaled(16, 1.3f) && Draw.scaled(16, 1.4f) < Draw.scaled(16, 1.5f), "between two scales' tables, between their sizes");
        for (float fs : new float[] { 0.85f, 1f, 1.3f, 2f }) {
            String at = " at font scale " + fs;
            TopView v = top(tk, fs, Preview.rows(true, true), dock(false));
            Preview.settle(v);
            Preview.drawn(v);
            check(v.drawnTabs >= Math.min(v.tabCount(), 4) && v.drawnOpenTabs == 1, "the strip holds four tabs or more, the shown one open" + at + " (" + v.drawnTabs + ", " + v.drawnOpenTabs + ")");
            check(v.drawnFootLeft + 16 * Preview.DENSITY <= v.drawnFootRight + 28 * Preview.DENSITY,
                    "the foot's words at the left end before those at the right begin" + at + " (" + v.drawnFootLeft + " vs " + (v.drawnFootRight + 28 * Preview.DENSITY) + ")");
            // a failed start that can be set up ("Set up" where "Play" was, a little wider) in a long row: the optional
            // L2 R2 Page hint gives way, never the words of the right's buttons (before: all three bare, Page kept)
            for (int t = 0; t < 4; t++) v.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R1));
            for (String chip : new String[] { null, "No emulator for Disc Station" }) {
                if (chip != null) v.failed(chip, true);
                Preview.settle(v);
                check(!(v.footBare() && v.pageHinted()), "the foot keeps its words rather than the Page hint" + at + (chip != null ? ", Set up shown" : "")
                        + " (bare " + v.footBare() + ", Page " + v.pageHinted() + ": " + v.hintLine() + ")");
            }
            for (int t = 0; t < 4; t++) v.onKeyDown(KeyEvent.KEYCODE_BUTTON_L1, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L1));
            v.onKeyDown(108, new KeyEvent(KeyEvent.ACTION_DOWN, 108));
            Preview.settle(v);
            check(v.sheetGap() >= 0.25f * v.textPx(Tokens.HEADLINE_SMALL) + 0.75f * v.textPx(Tokens.BODY_MEDIUM) + 2 * Preview.DENSITY,
                    "the options' date clear of their heading" + at + " (" + v.sheetGap() + ")");
            check(v.sheetRow() >= 2 * v.textPx(Tokens.TITLE_MEDIUM) && v.sheetRow() >= 48 * Preview.DENSITY, "an option's row holds its words" + at);
            v.onKeyDown(KeyEvent.KEYCODE_BUTTON_B, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B));
            // the game page of the longest name: its facts above its pills
            TopView l = top(tk, fs, rows(LONG_TITLE, LONG_SYSTEM), dock(false));
            key(l, KeyEvent.KEYCODE_BUTTON_R1); key(l, KeyEvent.KEYCODE_BUTTON_R1);
            // the hero's name of 64 characters whole: two lines, the size stepped down the M3 way (headline large,
            // medium, small), three lines at font scale 2; never cut with an ellipsis, each line inside the hero's half
            Preview.drawn(l);
            Tile ht = l.focusedTile();
            String hl = ht.hero + (ht.hero2 != null ? " " + ht.hero2 : "") + (ht.hero3 != null ? " " + ht.hero3 : "");
            float hw = Math.max(l.textWidth(ht.hero, ht.heroSize), Math.max(ht.hero2 == null ? 0f : l.textWidth(ht.hero2, ht.heroSize),
                    ht.hero3 == null ? 0f : l.textWidth(ht.hero3, ht.heroSize)));
            check(hl.equals(LONG_TITLE) && hw <= l.getWidth() * Tokens.SCENE_TEXT - 48 * Preview.DENSITY + 0.5f,
                    "a 64-character name whole on the hero" + at + " (" + ht.hero + " / " + ht.hero2 + (ht.hero3 != null ? " / " + ht.hero3 : "") + " at " + ht.heroSize + " sp, " + hw + " px)");
            key(l, KeyEvent.KEYCODE_BUTTON_X);
            check(l.pageOpen() && l.pageRoom() >= 0.25f * l.textPx(Tokens.BODY_LARGE) + 4 * Preview.DENSITY, "a long name's page: its facts above its pills" + at + " (" + l.pageRoom() + ")");
            Preview.drawn(l);
            check(l.drawnTabs >= 3, "a long system name's tab leaves the strip room for the others" + at + " (" + l.drawnTabs + " tabs)");
            // no games: the sentence fits the panel
            TopView e = top(tk, fs, Preview.rows(true, false), dock(false));
            Preview.drawn(e);
            String[] el = e.emptyLines();
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTextSize(e.textPx(Tokens.BODY_LARGE));
            check(el[0] != null && p.measureText(el[0]) <= e.emptyRoom() && (el[1] == null || p.measureText(el[1]) <= e.emptyRoom()),
                    "no games: the sentence fits the panel" + at);
        }
        // words cut and broken: never in the middle of a character, a word too long broken with a hyphen
        Draw d = new Draw(tk, 2f, 2f);
        d.text.setTextSize(24);
        String emoji = "\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE\uD83C\uDFAE";
        boolean whole = true;
        for (int w = 20; w < 300; w += 7) {
            String c = d.cut(emoji, w);
            for (int i = 0; i < c.length(); i++) if (Character.isHighSurrogate(c.charAt(i)) && (i + 1 >= c.length() || !Character.isLowSurrogate(c.charAt(i + 1)))) whole = false;
        }
        check(whole, "a name of emoji is cut between characters, never inside one");
        String[] two = new String[2];
        d.split(GERMAN, 300, two);
        check(two[0].endsWith("-") && two[1] != null && !two[0].contains(" "), "a word longer than the line is broken with a hyphen (" + two[0] + ")");
        check(new Tile("\uD83C\uDFAE Party", null, null).initial.equals("\uD83C\uDFAE"), "a tile's initial is a whole character");
        System.out.println("top stress: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 0 && a[0].equals("render")) render(a[1]);
        else checks();
    }
}
