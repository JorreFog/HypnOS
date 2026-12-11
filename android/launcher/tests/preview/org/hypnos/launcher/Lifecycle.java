package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The bottom screen and its tray surviving what Android does to an app (docs/gaming-lineage/launcher.md, "Languages and the lifecycle"):
 *   process death   each state (a tab, the focus deep in the grid, a search with its field open, a card in the Running
 *                   row, the tabs, the search pill) saved (BottomView.save) and a fresh view made from the Bundle alone,
 *                   its lists coming later as from the system (the running ones in another order): the same tab, focus
 *                   on the same item, scrolls, words, and the same frame to the pixel. The Bundle: a few numbers and
 *                   words, no pictures. A control (a fresh view not restored) differs.
 *   in place        a new language, a new layout direction, night mode (nothing of the view's changes), High contrast
 *                   text: the view told as the framework tells it (configChanges); its state kept, and its frame the
 *                   same as a view made fresh in that configuration with that state (no stale word, nothing cached
 *                   from before). Told twice: the same (nothing registered or added twice).
 *   remade          a new density or font scale (BottomView.remake says so; BottomActivity makes the view again with
 *                   its state) and a new palette (the activity made again): the state kept at the new size and colours.
 *   the tray        GestureView told of a new language with the tray out: its chips and selection kept.
 *   sh tests/preview.sh (Lifecycle)
 */
public final class Lifecycle {
    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    static final String[] SCENES = { "grid-deep", "search-open", "search-game", "running-small", "tabs", "pill", "running-clear" };

    // ---- the lists, as the system gives them ---------------------------------------------------------------------------
    static List<Tile> apps() {
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < 60; i++) l.add(Preview.app(Preview.APPS[i % Preview.APPS.length] + " " + (i / Preview.APPS.length + 1), 128, true));
        return l;
    }
    static List<Tile> games() {
        List<Tile> l = new ArrayList<>();
        for (int s = 0; s < Preview.SYSTEMS.length; s++) for (String g : Preview.GAMES[s]) l.add(Preview.game(g, Preview.SYSTEMS[s], null, 96, 128, true));
        return l;
    }
    static List<Tile> running(boolean shuffled) {
        List<Tile> l = new ArrayList<>();
        Tile t = new Tile(Preview.RUNNING[0], "Pocket Dual", null);
        t.meta = "12 h played";
        t.image = Preview.art(t.title, 1144, 408);
        l.add(t);
        String[] more = { Preview.RUNNING[1], Preview.RUNNING[2], Preview.RUNNING[3], "Notes", "Music", "Calculator", "Camera" };
        List<Tile> small = new ArrayList<>();
        for (String m : more) { Tile s = new Tile(m, null, null); s.image = Preview.art(m, 328, 152); small.add(s); }
        // (a list made again comes in its own order: the small cards reordered, the large one first as always)
        if (shuffled) Collections.reverse(small);
        l.addAll(small);
        return l;
    }

    static BottomView fresh(float dp, float fs, int[] palette) {
        return new BottomView(new Context(), Preview.tokens(palette), dp, fs);
    }

    /** a view as BottomActivity has it running, driven into a scene, settled */
    static BottomView scene(String s, float dp, float fs, int[] palette) {
        BottomView v = fresh(dp, fs, palette);
        v.setListener(Robust.NONE);
        v.setApps(apps());
        v.setGames(games());
        v.setRunning(running(false));
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        switch (s) {
            case "grid-deep": for (int i = 0; i < 4; i++) Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "search-open": v.setQuery("ca"); v.searchField(true); Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "search-game": v.setQuery("mo"); Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "running-small": Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1); Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN); for (int i = 0; i < 4; i++) Preview.key(v, KeyEvent.KEYCODE_DPAD_RIGHT); break;
            case "running-clear": Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1); Preview.key(v, KeyEvent.KEYCODE_DPAD_UP); break;
            case "tabs": Preview.key(v, KeyEvent.KEYCODE_DPAD_UP); Preview.key(v, KeyEvent.KEYCODE_DPAD_UP); break;
            case "pill": Preview.key(v, KeyEvent.KEYCODE_DPAD_UP); break;
        }
        Preview.settle(v);
        return v;
    }

    /**
     * A view made from a Bundle as BottomActivity makes it after the process's death: restored before its lists; the
     * search's words put back in the field (which tells the view); the games read with the library, then laid out; the
     * apps and the running tasks later (each a binder call on a thread), the tasks in another order if shuffled.
     */
    static BottomView restored(Bundle b, float dp, float fs, int[] palette, boolean restore) { return restored(b, dp, fs, palette, restore, true); }
    static BottomView restored(Bundle b, float dp, float fs, int[] palette, boolean restore, boolean shuffled) {
        BottomView v = fresh(dp, fs, palette);
        v.setListener(Robust.NONE);
        if (restore) v.restore(b);
        v.setGames(games());
        if (restore && !v.query().isEmpty()) v.setQuery(v.query());
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.run(v, 120);
        v.setApps(apps());
        v.setRunning(running(shuffled));
        Preview.settle(v);
        return v;
    }

    static int[] frame(View v) {
        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** how many pixels differ (by more than 2 in a channel: anti-aliasing of the same shape the same) */
    static int dumps;
    static int differ(int[] a, int[] b) {
        // (LIFECYCLE_DUMP=<dir>: both frames of each comparison as PNGs there, to look at)
        String dir = System.getenv("LIFECYCLE_DUMP");
        if (dir != null) try {
            for (int[] x : new int[][] { a, b }) {
                BufferedImage im = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                im.setRGB(0, 0, Preview.BOTTOM_W, Preview.BOTTOM_H, x, 0, Preview.BOTTOM_W);
                javax.imageio.ImageIO.write(im, "png", new java.io.File(dir, "d" + dumps++ + ".png"));
            }
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = b[i];
            if (Math.abs((x >> 16 & 255) - (y >> 16 & 255)) > 2 || Math.abs((x >> 8 & 255) - (y >> 8 & 255)) > 2 || Math.abs((x & 255) - (y & 255)) > 2) n++;
        }
        return n;
    }

    static String state(BottomView v) {
        Tile f = v.focusedItem();
        return "tab " + v.tab() + ", focus " + v.focus() + (f != null ? " (" + f.title + ")" : "") + ", query \"" + v.query() + "\", field "
                + (v.pillWords() ? "closed" : "open") + ", scroll " + Math.round(v.scrolled()) + ", hints " + v.hintLine();
    }

    /** the focus by what it is on: the index may differ when a list came in another order */
    static String what(BottomView v) {
        Tile f = v.focusedItem();
        return "tab " + v.tab() + ", focus " + (f != null ? f.title : v.focus()) + ", query \"" + v.query() + "\", field " + (v.pillWords() ? "closed" : "open");
    }

    // ---- process death -------------------------------------------------------------------------------------------------
    static void processDeath() {
        int compared = 0;
        for (String s : SCENES) {
            BottomView v = scene(s, Preview.DENSITY, 1f, null);
            Bundle b = new Bundle();
            v.save(b);
            // (small: numbers and words, nothing else; no picture)
            boolean small = b.keySet().size() <= 12;
            for (String k : b.keySet()) { Object o = b.get(k); small &= o == null || o instanceof Integer || o instanceof Float || o instanceof Boolean || o instanceof String; }
            check(small, "process death, " + s + ": the Bundle is a few numbers and words (" + b.keySet().size() + " keys)");
            // (the lists back as they were: the frame compared to the pixel)
            BottomView r = restored(b, Preview.DENSITY, 1f, null, true, false);
            check(what(r).equals(what(v)), "process death, " + s + ": " + what(v) + " came back as " + what(r));
            int d = differ(frame(v), frame(r));
            compared++;
            check(d == 0, "process death, " + s + ": the restored frame is the one saved (" + d + " pixels differ)");
            check(Math.abs(r.scrolled() - v.scrolled()) < 0.5f, "process death, " + s + ": the grid's scroll kept (" + v.scrolled() + ", " + r.scrolled() + ")");
            // (the running tasks listed again in another order: the focus found on the same card by what it is)
            BottomView rs = restored(b, Preview.DENSITY, 1f, null, true, true);
            check(what(rs).equals(what(v)), "process death, " + s + ", the tasks in another order: " + what(rs));
            // a second death straight after the first (the view saved before its lists came back): the same again
            if (s.equals("grid-deep")) {
                BottomView early = fresh(Preview.DENSITY, 1f, null);
                early.setListener(Robust.NONE);
                early.restore(b);
                Bundle b2 = new Bundle();
                early.save(b2);
                BottomView r2 = restored(b2, Preview.DENSITY, 1f, null, true);
                check(what(r2).equals(what(v)), "process death twice (saved before the lists came): " + what(r2));
            }
            // the control: a fresh view, not restored, is not the one saved (the check sees a lost state)
            if (s.equals("grid-deep")) {
                BottomView c = restored(b, Preview.DENSITY, 1f, null, false);
                check(!what(c).equals(what(v)) && differ(frame(v), frame(c)) > 0, "control: a view not restored differs (" + what(c) + ")");
            }
        }
        // a restored item that is gone (uninstalled while the process was dead): the focus where it was, not lost
        BottomView v = scene("grid-deep", Preview.DENSITY, 1f, null);
        Bundle b = new Bundle();
        v.save(b);
        String gone = v.focusedItem().title;
        BottomView r = fresh(Preview.DENSITY, 1f, null);
        r.setListener(Robust.NONE);
        r.restore(b);
        r.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        List<Tile> less = apps();
        less.removeIf(t -> t.title.equals(gone));
        r.setApps(less);
        Preview.settle(r);
        check(r.focusedItem() != null && r.focus().equals(v.focus()), "process death, the focused app gone meanwhile: the focus where it was (" + r.focus() + ")");
        System.out.println("lifecycle: " + SCENES.length + " states saved and restored, " + compared + " frames compared to the pixel");
    }

    // ---- configuration changes in place --------------------------------------------------------------------------------
    /** a view in s told of the configuration now (configChanges), against one made fresh in it with the same state */
    static void inPlace(String what, Runnable change, Runnable undo) {
        for (String s : new String[] { "grid-deep", "search-open", "running-small" }) {
            BottomView v = scene(s, Preview.DENSITY, 1f, null);
            String before = what(v);
            Bundle b = new Bundle();
            v.save(b);
            change.run();
            v.hostConfigurationChanged();
            v.hostConfigurationChanged();	// (told twice: nothing doubles)
            Preview.settle(v);
            check(what(v).equals(before), what + ", " + s + ": the state kept in place (" + what(v) + ")");
            // the reference: a view made in the new configuration, its state from the same Bundle, its lists as v's
            BottomView r = fresh(Preview.DENSITY, 1f, null);
            r.setListener(Robust.NONE);
            r.restore(b);
            r.setGames(games());
            if (!r.query().isEmpty()) r.setQuery(r.query());
            r.setStatus("9:41", 82, false, 3);
            r.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
            r.setApps(apps());
            r.setRunning(running(false));
            Preview.settle(r);
            check(v.hintLine().equals(r.hintLine()), what + ", " + s + ": the foot's words the new ones (" + v.hintLine() + ")");
            int d = differ(frame(v), frame(r));
            check(d == 0, what + ", " + s + ": the frame is a fresh view's in the new configuration (" + d + " pixels differ: nothing stale)");
            undo.run();
        }
    }

    static void configChanges() {
        inPlace("a new language (en-XA)", () -> Resources.hostLocale("en-XA"), () -> Resources.hostLocale("en"));
        inPlace("a new language (de)", () -> Resources.hostLocale("de"), () -> Resources.hostLocale("en"));
        inPlace("a new layout direction (Force RTL)", () -> Resources.hostForceRtl(true), () -> Resources.hostLocale("en"));
        inPlace("night mode (uiMode: nothing of the view's)", () -> { }, () -> { });
        // High contrast text: no configuration change; read as the window has the focus again
        BottomView v = scene("grid-deep", Preview.DENSITY, 1f, null);
        String before = what(v);
        AccessibilityManager.highTextContrast = true;
        v.onWindowFocusChanged(true);
        Preview.settle(v);
        BottomView r = scene("grid-deep", Preview.DENSITY, 1f, null);
        check(what(v).equals(before) && differ(frame(v), frame(r)) == 0, "High contrast text turned on: the state kept, the frame a fresh view's with it on");
        AccessibilityManager.highTextContrast = false;
        v.onWindowFocusChanged(true);
        Preview.settle(v);
        check(differ(frame(v), frame(scene("grid-deep", Preview.DENSITY, 1f, null))) == 0, "High contrast text off again: as before");
        // a new density or font scale: remade (the activity), the state kept at the new size
        check(!BottomView.remake(v, Preview.DENSITY, 1f), "remake: not for the same density and font scale (a language, night mode)");
        check(BottomView.remake(v, 2.5f, 1f) && BottomView.remake(v, Preview.DENSITY, 1.3f), "remake: for a new density, a new font scale");
        for (float[] dfs : new float[][] { { 2.5f, 1f }, { 1.75f, 1f }, { Preview.DENSITY, 1.3f }, { Preview.DENSITY, 2f } })
            for (String s : SCENES) {
                BottomView o = scene(s, Preview.DENSITY, 1f, null);
                Bundle b = new Bundle();
                o.save(b);
                BottomView n = restored(b, dfs[0], dfs[1], null, true);
                Tile f = n.focusedItem();
                boolean shown = f == null || !s.startsWith("grid") || (n.focusedDrawnY() >= 0 && n.focusedDrawnY() < Preview.BOTTOM_H);
                check(what(n).equals(what(o)) && shown, "remade at density " + dfs[0] + ", font scale " + dfs[1] + ", " + s + ": " + what(n) + (shown ? "" : ", the focus off the screen"));
            }
        // a new palette (a wallpaper's colours: the activity made again): the state kept in the new colours
        for (String s : SCENES) {
            BottomView o = scene(s, Preview.DENSITY, 1f, null);
            Bundle b = new Bundle();
            o.save(b);
            BottomView n = restored(b, Preview.DENSITY, 1f, Preview.BLUE, true);
            check(what(n).equals(what(o)), "a new palette, " + s + ": " + what(n));
        }
    }

    // ---- the tray ------------------------------------------------------------------------------------------------------
    static void tray() {
        GestureView g = Robust.tray(1f, null);
        g.select(3);
        Preview.settle(g);
        int[] before = frame(g);
        Resources.hostLocale("en-XA");
        g.hostConfigurationChanged();
        Preview.settle(g);
        Resources.hostLocale("en");
        g.hostConfigurationChanged();
        Preview.settle(g);
        check(differ(before, frame(g)) == 0, "the tray: a language and back in place: its chips and selection as they were");
    }

    public static void main(String[] a) {
        processDeath();
        configChanges();
        tray();
        System.out.println("lifecycle: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
