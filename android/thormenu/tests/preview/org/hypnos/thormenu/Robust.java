package org.hypnos.thormenu;

import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The menu and HypnOS settings under the conditions a player's Thor can be in: the font scale (Settings > Display >
 * Font size: 0.85, 1, 1.3, 2, Android 17's largest), very long names (a 60-character game, a German word with no
 * space, long emulators and folders), both palettes. Through tests/preview's stand-ins:
 *   checks              every screen at every font scale, with and without the long names: each text drawn whole
 *                       inside the view and inside the card, pill or chip it is drawn on, never cut by a clip at its
 *                       side (cut mid-glyph), never over another text; a text that doesn't fit is cut with an
 *                       ellipsis, at a character (never inside a surrogate pair)
 *   render <dir> [blue] a contact sheet per font scale (robust-<palette>-<scale>.png), the long names' too
 */
public final class Robust {
    static { HostStr.init(); }
    static final int W = Preview.W, H = Preview.H;
    static final float[] SCALES = { 0.85f, 1f, 1.3f, 2f };
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    static Map<String, Supplier<Nodes.Shot>> screens() {
        Map<String, Supplier<Nodes.Shot>> m = new LinkedHashMap<>();
        m.put("quick", () -> Nodes.menu(0, KeyEvent.KEYCODE_DPAD_DOWN, 1));
        m.put("apps", () -> Nodes.menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1));
        m.put("app-asks", () -> { Nodes.Shot s = Nodes.menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1); s.key(KeyEvent.KEYCODE_BUTTON_X); return s; });
        m.put("device", () -> Nodes.menu(2, 0, 0));
        m.put("device-end", () -> Nodes.menu(2, KeyEvent.KEYCODE_DPAD_DOWN, 30));
        m.put("bar", () -> Nodes.menu(0, KeyEvent.KEYCODE_DPAD_UP, 1));
        m.put("close-asks", () -> Nodes.menu(0, KeyEvent.KEYCODE_BUTTON_X, 1));
        m.put("dimmed", () -> { Preview.dimmed = true; try { return Nodes.menu(2, KeyEvent.KEYCODE_DPAD_DOWN, 3); } finally { Preview.dimmed = false; } });
        m.put("safe-mode", () -> { Preview.safeMode = true; try { return Nodes.menu(0, KeyEvent.KEYCODE_DPAD_DOWN, 8); } finally { Preview.safeMode = false; } });
        m.put("partial", () -> { Preview.failedParts = Preview.SOME_FAILED; try { return Nodes.menu(0, 0, 0); } finally { Preview.failedParts = null; } });
        m.put("no-game", () -> { Preview.noGame = true; try { return Nodes.menu(0, KeyEvent.KEYCODE_DPAD_UP, 1); } finally { Preview.noGame = false; } });
        // (empty and huge data: no app running but the game; sixty apps, the list scrolled to its end)
        m.put("apps-none", () -> { Preview.manyTasks = 0; try { return Nodes.menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1); } finally { Preview.manyTasks = -1; } });
        m.put("apps-many", () -> { Preview.manyTasks = 60; try { return Nodes.menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 60); } finally { Preview.manyTasks = -1; } });
        m.put("hub", () -> Nodes.hub(HubModel.HUB));
        m.put("hub-library", () -> Nodes.hub(HubModel.LIBRARY));
        m.put("hub-emulators", () -> Nodes.hub(HubModel.EMULATORS));
        m.put("hub-controller", () -> { Nodes.Shot s = Nodes.hub(HubModel.CONTROLLER); s.key(KeyEvent.KEYCODE_DPAD_DOWN); return s; });
        m.put("hub-controller-end", () -> { Nodes.Shot s = Nodes.hub(HubModel.CONTROLLER); for (int i = 0; i < 30; i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN); return s; });
        m.put("hub-remap", () -> {
            Nodes.Shot s = Nodes.hub(HubModel.CONTROLLER);
            for (int i = 0; i < 4; i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN);
            s.key(KeyEvent.KEYCODE_BUTTON_A);
            return s;
        });
        m.put("hub-screens", () -> Nodes.hub(HubModel.SCREENS));
        m.put("hub-help", () -> Nodes.hub(HubModel.HELP));
        m.put("hub-about", () -> Nodes.hub(HubModel.ABOUT));
        return m;
    }

    static void set(float scale, boolean longNames) {
        Preview.fontScale = scale;
        Preview.longNames = longNames;
        FakeHub.longNames = longNames;
    }

    // ---- the checks --------------------------------------------------------------------------------------------------
    /** a text's ink box: from its cap height to its descent (the whole box, as if nothing clipped it) */
    static Rectangle2D box(Object[] t) {
        Point2D p = (Point2D) t[2];
        float size = (Float) t[3], w = (Float) t[4];
        return new Rectangle2D.Double(p.getX(), p.getY() - 0.72 * size, w, 0.93 * size);
    }

    /** what of it can be seen: its box in its clip's bounds (a row scrolled out of the panel: nothing) */
    static Rectangle2D seen(Object[] t) {
        Rectangle2D b = box(t), clip = (Rectangle2D) t[5];
        return clip == null ? b : b.createIntersection(clip);
    }

    static void screenChecks(String name, Nodes.Shot s) {
        s.settle(); // (the foot's words fade through on the frame after a key: at rest, one line)
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        List<Object[]> rec = Nodes.drawn(s.v, img);
        List<Object[]> texts = new ArrayList<>();
        List<Rectangle2D> fills = new ArrayList<>();
        for (Object[] o : rec) {
            if (o[0].equals("text") && !((String) o[1]).trim().isEmpty() && !(Boolean) o[8]) {
                Rectangle2D v = seen(o);
                if (v.getWidth() > 1 && v.getHeight() > 2) texts.add(o);
            }
            if (o[0].equals("rect") && !(Boolean) o[2]) {
                // (what of it can be seen: a card scrolled out of the panel is no container)
                Rectangle2D f = (Rectangle2D) o[1], clip = (Rectangle2D) o[4];
                if (clip != null) f = f.createIntersection(clip);
                if (f.getWidth() > 1 && f.getHeight() > 1) fills.add(f);
            }
        }
        for (int i = 0; i < texts.size(); i++) {
            Object[] t = texts.get(i);
            String str = (String) t[1];
            Rectangle2D b = box(t);
            check(b.getMinX() >= -0.5 && b.getMaxX() <= W + 0.5 && b.getMinY() >= -0.5 && b.getMaxY() <= H + 0.5,
                name + ": \"" + str + "\" inside the view " + fmt(b));
            // (on the smallest card, pill or chip its start is drawn on: whole inside it)
            Rectangle2D on = null;
            Point2D p = (Point2D) t[2];
            Rectangle2D sv = seen(t);
            // (a start clipped away, a label scrolled under the foot, is on no card)
            if (sv.contains(p.getX() + 1, p.getY() - 1)) for (Rectangle2D f : fills) {
                if (f.getWidth() >= W - 1 || !f.contains(p.getX() + 1, p.getY() - 1)) continue;
                if (on == null || f.getWidth() * f.getHeight() < on.getWidth() * on.getHeight()) on = f;
            }
            if (on != null) check(b.getMinX() >= on.getMinX() - 0.5 && b.getMaxX() <= on.getMaxX() + 0.5,
                name + ": \"" + str + "\" inside its card " + fmt(on) + " " + fmt(b));
            // (a clip at its side would cut it mid-glyph: it must be cut with an ellipsis instead)
            Rectangle2D clip = (Rectangle2D) t[5];
            if (clip != null) check(b.getMinX() >= clip.getMinX() - 0.5 && b.getMaxX() <= clip.getMaxX() + 0.5,
                name + ": \"" + str + "\" not cut at its side by a clip " + fmt(clip) + " " + fmt(b));
            check(!str.isEmpty() && !Character.isHighSurrogate(str.charAt(str.length() - 1)), name + ": \"" + str + "\" not cut inside a character");
            for (int j = i + 1; j < texts.size(); j++) {
                Object[] u = texts.get(j);
                Rectangle2D c = seen(u);
                Rectangle2D x = seen(t).createIntersection(c);
                check(x.getWidth() <= 1 || x.getHeight() <= 1, name + ": \"" + str + "\" and \"" + u[1] + "\" don't overlap " + fmt(b) + " " + fmt(c));
            }
        }
    }

    /**
     * Round 5: the tabs' and the bar's pills hold their words whole (no ellipsis in them): a row of tabs too long for
     * the header scrolls, a bar whose labels don't fit one row takes two (MenuView.layTabs, layBar). Fails on round 4's
     * drawing, which cut them with an ellipsis in en-XA at font scale 1.3. Returns the pills seen cut.
     */
    static int pillsWhole(String name, Nodes.Shot s) {
        s.settle();
        List<Object[]> rec = Nodes.drawn(s.v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        final android.graphics.RectF r = new android.graphics.RectF();
        List<Rectangle2D> pills = new ArrayList<>();
        for (int i = 0; i < s.v.tabCount(); i++) { s.v.tabBounds(i, r); pills.add(new Rectangle2D.Float(r.left, r.top, r.width(), r.height())); }
        for (int i = 0; i < s.v.footerCount(); i++) { s.v.barBounds(i, r); pills.add(new Rectangle2D.Float(r.left, r.top, r.width(), r.height())); }
        int cut = 0;
        for (Object[] o : rec) {
            if (!o[0].equals("text") || !((String) o[1]).contains(MenuView.ELLIPSIS) || (Boolean) o[8]) continue;
            // (what of it shows: a row's text scrolled under the foot, clipped away, is not in the bar)
            Rectangle2D b = seen(o);
            if (b.getWidth() <= 1 || b.getHeight() <= 1) continue;
            for (Rectangle2D p : pills)
                if (p.contains(b.getCenterX(), b.getCenterY())) { cut++; System.out.println("  " + name + ": cut in " + fmt(p) + " at " + fmt(b)); break; }
        }
        return cut;
    }

    /**
     * The bar in two rows (en-XA at 1.3, the menu): the pad moves through it as drawn: up from the first row's button
     * leaves the bar for the rows, down from it is the button below it, up from there the one above; left and right
     * go along the bar in order. The tabs' row scrolls in the hub's Help at 1.3 and keeps the selected tab whole.
     */
    static void barTwoRows() {
        HostStr.use("en-XA");
        set(1.3f, false);
        Nodes.Shot s = Nodes.menu(0, KeyEvent.KEYCODE_DPAD_UP, 1);
        s.settle();
        check(s.v.barRows() == 2, "menu@1.3 en-XA: the bar in two rows (" + s.v.barRows() + ")");
        final int first = s.v.sel(), cols = (s.v.footerCount() + 1) / 2;
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(s.v.sel() == first + cols, "two-row bar: down from the first button is the one below it (" + (s.v.sel() - first) + ")");
        s.key(KeyEvent.KEYCODE_DPAD_UP);
        check(s.v.sel() == first, "two-row bar: up from there is the one above (" + (s.v.sel() - first) + ")");
        s.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(s.v.sel() == first + 1, "two-row bar: right is the next button along (" + (s.v.sel() - first) + ")");
        s.key(KeyEvent.KEYCODE_DPAD_UP);
        check(s.v.sel() < first, "two-row bar: up from its first row leaves it for the rows");
        // the bar's pills don't overlap, and each lies in the foot below the rows' box
        final android.graphics.RectF a = new android.graphics.RectF(), b = new android.graphics.RectF();
        for (int i = 0; i < s.v.footerCount(); i++) {
            s.v.barBounds(i, a);
            check(a.bottom <= H && a.top > H / 2, "two-row bar: button " + i + " in the foot " + a.top + "-" + a.bottom);
            for (int j = i + 1; j < s.v.footerCount(); j++) { s.v.barBounds(j, b); check(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top, "two-row bar: buttons " + i + " and " + j + " apart"); }
        }
        Nodes.Shot h = Nodes.hub(HubModel.HELP);
        h.settle();
        check(h.v.tabsScrolling(), "Help@1.3 en-XA: its tabs' row scrolls");
        // (each tab chosen in turn with R1: the row scrolls to it, its label drawn whole inside its pill)
        for (int t = 0; t < h.v.tabCount(); t++) {
            if (t > 0) h.key(KeyEvent.KEYCODE_BUTTON_R1);
            h.settle();
            h.v.tabBounds(t, a);
            int inside = 0;
            for (Object[] o : Nodes.drawn(h.v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB))) {
                if (!o[0].equals("text") || ((String) o[1]).trim().isEmpty() || (Boolean) o[8]) continue;
                final Rectangle2D bx = box(o);
                if (bx.getMinX() >= a.left - 0.5 && bx.getMaxX() <= a.right + 0.5 && bx.getCenterY() > a.top && bx.getCenterY() < a.bottom) inside++;
            }
            check(inside == 1, "Help@1.3 en-XA: tab " + t + " chosen, its label whole in view (" + inside + " texts in " + a + ")");
        }
        set(1f, false);
        HostStr.en();
    }

    /** each text drawn in a language's script font can be drawn by it (no missing glyph boxes: Thor's Noto has them all) */
    static void glyphs(String name, Nodes.Shot s) {
        s.settle();
        final Font f = android.graphics.Typeface.hostFont(false);
        for (Object[] o : Nodes.drawn(s.v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB))) {
            if (!o[0].equals("text")) continue;
            final String t = (String) o[1];
            // (the bidi controls Android's text layout acts on and draws nothing for)
            final String shown = t.replaceAll("[\\u200e\\u200f\\u2066-\\u2069\\u061c\\u202a-\\u202e]", "");
            check(shown.isEmpty() || f.canDisplayUpTo(shown) < 0, name + ": \"" + t + "\" drawn whole by its font");
        }
    }

    static String fmt(Rectangle2D r) { return String.format("[%.0f,%.0f-%.0f,%.0f]", r.getMinX(), r.getMinY(), r.getMaxX(), r.getMaxY()); }

    // ---- the renders --------------------------------------------------------------------------------------------------
    static void render(String dir, boolean blue) throws Exception {
        new File(dir).mkdirs();
        Preview.theme = blue ? new Theme17(Films.BLUE) : null;
        for (boolean longNames : new boolean[] { false, true }) {
            for (float scale : SCALES) {
                set(scale, longNames);
                Map<String, Supplier<Nodes.Shot>> m = screens();
                final int cols = 6, tw = W / 3, th = H / 3, rowsN = (m.size() + cols - 1) / cols;
                BufferedImage sheet = new BufferedImage(cols * tw, rowsN * (th + 24) + 40, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = sheet.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
                g.drawString((blue ? "blue" : "violet") + "  font scale " + scale + (longNames ? "  long names" : ""), 10, 28);
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
                int i = 0;
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : m.entrySet()) {
                    BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                    Nodes.drawn(e.getValue().get().v, img);
                    int x = (i % cols) * tw, y = 40 + (i / cols) * (th + 24);
                    g.drawImage(img, x, y + 20, tw, th, null);
                    g.setColor(Color.WHITE);
                    g.drawString(e.getKey(), x + 6, y + 16);
                    if (scale == 2f || longNames) Preview.save(img, dir, "robust-" + (blue ? "blue" : "violet") + "-" + scale + (longNames ? "-long" : "") + "-" + e.getKey());
                    i++;
                }
                g.dispose();
                Preview.save(sheet, dir, "robust-sheet-" + (blue ? "blue" : "violet") + "-" + scale + (longNames ? "-long" : ""));
            }
        }
        set(1f, false);
    }

    /** the size Help's labels are drawn at (each label's title on the first tab), by title */
    static Map<String, Float> helpSizes() {
        Map<String, Float> m = new LinkedHashMap<>();
        Nodes.Shot s = Nodes.hub(HubModel.HELP);
        s.settle();
        List<Object[]> rec = Nodes.drawn(s.v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        for (Guide.Label l : Guide.pages()[0])
            for (Object[] o : rec) {
                // (round the drawing its title alone; as a row "Home: Back to the game")
                if (o[0].equals("text") && (o[1].equals(l.title) || o[1].equals(Str.f(R.string.a11y_guide_label, l.key, l.title)))) {
                    m.put(l.title, (Float) o[3]);
                    break;
                }
            }
        return m;
    }

    /**
     * Help's labels at the full font scale (round 3 capped them at 1.15 so they fit round the drawing): at 1.3 and 2.0
     * each label's words are as large as the scale makes every other text, round the drawing where they have the
     * room, as rows beside it where they don't. Fails on round 3's drawing (1.15 / 1.3 = 0.88 of the size).
     */
    static void helpScale() {
        set(1f, false);
        Map<String, Float> one = helpSizes();
        for (Guide.Label l : Guide.pages()[0]) if (!one.containsKey(l.title)) System.out.println("  Help@1.0: not drawn whole: " + l.title);
        final java.util.Set<String> titles = new java.util.HashSet<>();
        for (Guide.Label l : Guide.pages()[0]) titles.add(l.title);
        check(one.size() == titles.size(), "Help at 1.0: every label drawn round the drawing (" + one.size() + " of " + titles.size() + ")");
        for (float scale : new float[] { 1.3f, 2f }) {
            set(scale, false);
            Map<String, Float> big = helpSizes();
            int small = 0;
            for (Map.Entry<String, Float> e : one.entrySet()) {
                Float b = big.get(e.getKey());
                if (b != null && b < e.getValue() * scale * 0.99f) {
                    small++;
                    System.out.println("  Help@" + scale + ": \"" + e.getKey() + "\" " + b + " px, want " + e.getValue() * scale);
                }
            }
            check(small == 0 && big.size() >= 4, "Help@" + scale + ": every label drawn at the full font scale (" + small + " smaller, "
                + big.size() + " on screen)");
            Nodes.Shot s = Nodes.hub(HubModel.HELP);
            final boolean rows = !s.hub.model.rows().isEmpty();
            // (as rows, those below the fold are a scroll away: each label is a row)
            if (rows) check(s.hub.model.rows().size() == Guide.pages()[0].length, "Help@" + scale + ": each label a row");
            else check(big.size() == titles.size(), "Help@" + scale + ": every label round the drawing");
            // round 5: at 1.3 the labels stay round the drawing (a long second line wraps into two: PadArt.wrap);
            // round 4 listed them as rows from 1.15 up
            if (scale == 1.3f) check(!rows, "Help@1.3: the labels round the drawing, not rows");
            System.out.println("Help@" + scale + ": " + (rows ? "the labels as rows beside the drawing" : "the labels round the drawing"));
        }
        set(1f, false);
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("render")) { render(a[1], a.length > 2 && a[2].equals("blue")); return; }
        helpScale();
        for (boolean longNames : new boolean[] { false, true }) {
            for (float scale : SCALES) {
                set(scale, longNames);
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : screens().entrySet())
                    screenChecks(e.getKey() + "@" + scale + (longNames ? " long" : ""), e.getValue().get());
            }
        }
        // the pseudo-locales (tests/strings HostStr, as aapt2 makes them): en-XA's accented words about 40% longer,
        // ar-XB right to left: the same checks at every font scale
        for (String lang : new String[] { "en-XA", "ar-XB" }) {
            HostStr.use(lang);
            for (float scale : SCALES) {
                set(scale, false);
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : screens().entrySet())
                    screenChecks(e.getKey() + "@" + scale + " " + lang, e.getValue().get());
            }
        }
        // round 5: the pills whole wherever there is a way to give them room (up to 1.3; at 2.0 a label may still
        // be wider than half the screen: cut with an ellipsis, the last resort)
        int pillsCut = 0, pillShots = 0;
        for (String lang : new String[] { "en", "en-XA", "ar-XB" }) {
            HostStr.use(lang);
            for (float scale : new float[] { 1f, 1.3f }) {
                set(scale, false);
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : screens().entrySet()) {
                    final int cut = pillsWhole(e.getKey(), e.getValue().get());
                    pillShots++; pillsCut += cut;
                    check(cut == 0, e.getKey() + "@" + scale + " " + lang + ": every tab and bar pill's words whole (" + cut + " cut)");
                }
            }
        }
        // the translations (res/values-<lang>, tests/strings HostStr), each in its script's font (tests/strings Fonts):
        // the same checks at font scales 1 and 1.3, the pills whole, every glyph in the font
        Fonts.install();
        int langShots = 0;
        for (String lang : HostStr.LANGS) {
            HostStr.use(lang);
            for (float scale : new float[] { 1f, 1.3f }) {
                set(scale, false);
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : screens().entrySet()) {
                    final String n = e.getKey() + "@" + scale + " " + lang;
                    screenChecks(n, e.getValue().get());
                    final int cut = pillsWhole(n, e.getValue().get());
                    pillShots++; pillsCut += cut;
                    check(cut == 0, n + ": every tab and bar pill's words whole (" + cut + " cut)");
                    glyphs(n, e.getValue().get());
                    langShots++;
                }
            }
        }
        HostStr.onUse = null;
        barTwoRows();
        Fonts.install();
        check(!Fonts.missing, "the host has the script fonts (Roboto, IPAGothic, WenQuanYi Zen Hei, DejaVu Sans)");
        System.out.println("languages: " + HostStr.LANGS.length + " translations x 2 font scales: " + langShots
            + " screens checked; pills: " + pillShots + " screens, " + pillsCut + " cut");
        HostStr.onUse = null;
        HostStr.en();
        set(1f, false);
        System.out.println("robust: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
