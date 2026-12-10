package org.hypnos.thormenu;

import android.graphics.Canvas;
import android.graphics.RectF;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The menu and HypnOS settings in other languages and for other eyes (docs/gaming-lineage/thormenu.md, "Languages"),
 * on every screen Robust has:
 *   checks   right to left (HostStr "rtl": the English words, the layout mirrored): each text and each card, pill and
 *            outline drawn at the place the left-to-right layout's is reflected to, within 1 px, in the same order;
 *            only the pad's drawing (never mirrored: its L1 is on its left) keeps its own layout, inside its mirrored
 *            box; no text is drawn backwards (its glyphs mirrored) in rtl or ar-XB.
 *            High contrast text (MenuView.setHighContrast): every text, violet and blue, its fill against what is
 *            behind it 7:1 or more (an outline of the other color drawn under it); off, the same screens fall short
 *            (the check's control: the old drawing)
 *            Arabic (res/values-ar, an Arabic font): the same mirror check against its words laid out left to right
 *            (HostStr "ar-ltr"), at font scales 1 and 1.3, nothing drawn backwards
 *   render <dir>  contact sheets: en-XA and ar-XB at font scales 1 and 1.3 in both palettes, high contrast in both
 *            palettes (locale-<lang>-<palette>-<scale>.png, contrast-<palette>.png); each translation at font scales 1
 *            and 1.3 in both palettes, in its script's font (lang-<lang>-<palette>-<scale>.png, the sheets only)
 * en-XA's and ar-XB's own text checks (inside the view, its card, no overlap, at every font scale) are Robust's.
 */
public final class Locales {
    static { HostStr.init(); }
    static final int W = Preview.W, H = Preview.H;
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    static List<Object[]> draw(Nodes.Shot s, BufferedImage img) {
        s.settle();
        return Nodes.drawn(s.v, img);
    }

    static boolean isText(Object[] o) { return o[0].equals("text") && !((String) o[1]).trim().isEmpty() && !(Boolean) o[8]; }

    static Rectangle2D textBox(Object[] t) {
        Point2D p = (Point2D) t[2];
        float size = (Float) t[3], w = (Float) t[4];
        return new Rectangle2D.Double(p.getX(), p.getY() - 0.72 * size, w, 0.93 * size);
    }

    /** what of a drawn thing shows (in its clip): a row scrolled away is nothing */
    static Rectangle2D shown(Object[] o) {
        if (o[0].equals("text")) {
            Rectangle2D b = textBox(o), clip = (Rectangle2D) o[5];
            return clip == null ? b : b.createIntersection(clip);
        }
        Rectangle2D b = (Rectangle2D) o[1], clip = (Rectangle2D) o[4];
        return clip == null ? b : b.createIntersection(clip);
    }

    // ---- right to left ------------------------------------------------------------------------------------------------
    static int mirrorItems, mirrorArt, arMirrored;

    static void mirror(String name, Supplier<Nodes.Shot> shot) { mirror(name, shot, "en", "rtl"); }

    /** ltr's screen and rtl's (the same words, one layout the other's reflection): item by item */
    static void mirror(String name, Supplier<Nodes.Shot> shot, String ltrMode, String rtlMode) {
        HostStr.use(ltrMode);
        Nodes.Shot l = shot.get();
        List<Object[]> ltr = draw(l, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        RectF art = new RectF();
        boolean hasArt = l.v.artBounds(art);
        HostStr.use(rtlMode);
        Nodes.Shot r = shot.get();
        List<Object[]> rtl = draw(r, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        RectF artR = new RectF();
        r.v.artBounds(artR);
        HostStr.en();
        List<Object[]> a = keep(ltr), b = keep(rtl);
        check(a.size() == b.size(), name + ": as many texts and cards mirrored (" + a.size() + " left to right, " + b.size() + " right to left)");
        int bad = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            Object[] x = a.get(i), y = b.get(i);
            Rectangle2D bx = shown(x), by = shown(y);
            // the pad's drawing: its own layout inside its box, the box mirrored (the drawing is never mirrored)
            if (hasArt && art.width() > 0 && bx.getCenterX() >= art.left && bx.getCenterX() <= art.right
                    && bx.getCenterY() >= art.top && bx.getCenterY() <= art.bottom) {
                mirrorArt++;
                if (x[0].equals("text")) check(x[1].equals(y[1]), name + ": the drawing's label " + x[1] + " is " + y[1]);
                if (x[0].equals("text")) check(!(Boolean) y[6], name + ": the drawing's label " + y[1] + " is drawn the right way round");
                double dx = (bx.getMinX() - art.left) - (by.getMinX() - artR.left);
                if (Math.abs(dx) > 1 || Math.abs(bx.getMinY() - by.getMinY()) > 1) bad++;
                continue;
            }
            if (x[0].equals("text")) {
                // (the shoulder buttons keep their place on the pad: the badge at the left of the tabs is L1 either way)
                final String want = x[1].equals("L1") ? "R1" : x[1].equals("R1") ? "L1" : (String) x[1];
                check(want.equals(y[1]), name + ": the same text in the same order (" + x[1] + " / " + y[1] + ")");
                check(!(Boolean) y[6], name + ": \"" + y[1] + "\" is drawn the right way round");
            }
            mirrorItems++;
            // (L1 and R1 trade places: two words of their own widths in a font, each centred on its badge: the centres)
            final boolean swapped = x[0].equals("text") && !x[1].equals(y[1]);
            boolean ok = swapped ? Math.abs(by.getCenterX() - (W - bx.getCenterX())) <= 1 && Math.abs(by.getCenterY() - bx.getCenterY()) <= 1
                : Math.abs(by.getMinX() - (W - bx.getMaxX())) <= 1 && Math.abs(by.getMaxX() - (W - bx.getMinX())) <= 1
                && Math.abs(by.getMinY() - bx.getMinY()) <= 1 && Math.abs(by.getMaxY() - bx.getMaxY()) <= 1;
            if (!ok && bad++ < 4) System.out.println("  " + name + ": " + (x[0].equals("text") ? "\"" + x[1] + "\"" : "card") + " "
                + Robust.fmt(bx) + " mirrored is " + Robust.fmt(by) + ", want [" + Math.round(W - bx.getMaxX()) + "," + Math.round(bx.getMinY()) + "-...]");
        }
        check(bad == 0, name + ": right to left is left to right reflected, item by item within 1 px (" + bad + " off)");
        if (hasArt) check(Math.abs(artR.left - (W - art.right)) <= 1 && Math.abs(artR.right - (W - art.left)) <= 1,
            name + ": the pad's drawing sits in its mirrored place");
    }

    /**
     * Texts and cards that show (a card or a text scrolled out of its panel is not compared). A text cut with an
     * ellipsis is one item, its words and the ellipsis together: an English line in a mirrored layout keeps its
     * reading order inside its box, the box is what is mirrored.
     */
    static List<Object[]> keep(List<Object[]> rec) {
        List<Object[]> k = new ArrayList<>();
        for (Object[] o : rec) {
            if (o[0].equals("text") && !isText(o)) continue;
            Rectangle2D s = shown(o);
            if (!(s.getWidth() > 1 && s.getHeight() > 1)) continue;
            Object[] last = k.isEmpty() ? null : k.get(k.size() - 1);
            if (o[0].equals("text") && last != null && last[0].equals("text")
                    && Math.abs(((Point2D) o[2]).getY() - ((Point2D) last[2]).getY()) < 0.5
                    && (o[1].equals("\u2026") || last[1].equals("\u2026"))) {
                // (merged: from the left end of the two to the right end, as one text)
                Rectangle2D u = textBox(last).createUnion(textBox(o));
                Object[] m = last.clone();
                m[1] = o[1].equals("\u2026") ? last[1] + "\u2026" : "\u2026" + o[1];
                m[2] = new Point2D.Double(u.getMinX(), ((Point2D) o[2]).getY());
                m[4] = (float) u.getWidth();
                k.set(k.size() - 1, m);
                continue;
            }
            k.add(o);
        }
        return k;
    }

    /** ar-XB: nothing drawn backwards */
    static void noneBackwards(String name, Supplier<Nodes.Shot> shot) { noneBackwards(name, shot, "ar-XB"); }

    static void noneBackwards(String name, Supplier<Nodes.Shot> shot, String mode) {
        HostStr.use(mode);
        List<Object[]> rec = draw(shot.get(), new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
        HostStr.en();
        int back = 0;
        for (Object[] o : rec) if (o[0].equals("text") && (Boolean) o[6]) back++;
        check(back == 0, name + ": " + mode + " draws no text backwards (" + back + ")");
    }

    // ---- high contrast ------------------------------------------------------------------------------------------------
    static double lum(int c) {
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            double s = ((c >> (16 - 8 * i)) & 0xFF) / 255.0;
            v[i] = s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    static double ratio(int a, int b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /** a over b at a's opacity */
    static int over(int a, int b) {
        float al = (a >>> 24) / 255f;
        int r = Math.round(((a >> 16) & 0xFF) * al + ((b >> 16) & 0xFF) * (1 - al));
        int g = Math.round(((a >> 8) & 0xFF) * al + ((b >> 8) & 0xFF) * (1 - al));
        int bl = Math.round((a & 0xFF) * al + (b & 0xFF) * (1 - al));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** the worst ratio of a text's fill to the pixels behind it (the screen drawn without its words) */
    static double worst(Object[] t, BufferedImage bg) {
        Rectangle2D b = shown(t);
        int fill = (Integer) t[7];
        double w = Double.MAX_VALUE;
        for (int y = (int) Math.max(0, b.getMinY()); y < Math.min(H, b.getMaxY()); y += 2)
            for (int x = (int) Math.max(0, b.getMinX()); x < Math.min(W, b.getMaxX()); x += 2) {
                int back = bg.getRGB(x, y);
                w = Math.min(w, ratio(over(fill, back), back));
            }
        return w;
    }

    static double minOn = Double.MAX_VALUE, minOff = Double.MAX_VALUE;
    static int contrastTexts, offShort, faded;

    static void contrast(String name, Supplier<Nodes.Shot> shot, boolean on) {
        Preview.highContrast = on;
        try {
            Nodes.Shot s = shot.get();
            List<Object[]> rec = draw(s, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
            BufferedImage bg = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Canvas.drawText = false;
            try { Nodes.drawn(s.v, bg); } finally { Canvas.drawText = true; }
            int outlines = 0;
            for (Object[] o : rec) if (o[0].equals("text") && (Boolean) o[8]) outlines++;
            if (on) check(outlines > 0, name + ": high contrast draws its outlines");
            for (Object[] o : rec) {
                if (!isText(o)) continue;
                Rectangle2D sh = shown(o);
                if (sh.getWidth() <= 1 || sh.getHeight() <= 2) continue;
                // (a text mid-fade or dimmed with its row, under 60% opacity, is no text to read: M3's disabled 38%)
                if (((Integer) o[7] >>> 24) < 153) { if (on) faded++; continue; }
                double r = worst(o, bg);
                if (on) {
                    contrastTexts++;
                    minOn = Math.min(minOn, r);
                    check(r >= 7, name + ": \"" + o[1] + "\" " + String.format("%.1f", r) + ":1 against what is behind it (7:1)");
                } else {
                    minOff = Math.min(minOff, r);
                    if (r < 7) offShort++;
                }
            }
        } finally { Preview.highContrast = false; }
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("render")) { render(a[1]); return; }
        Robust.set(1f, false);
        for (Map.Entry<String, Supplier<Nodes.Shot>> e : Robust.screens().entrySet()) {
            mirror(e.getKey(), e.getValue());
            noneBackwards(e.getKey(), e.getValue());
        }
        // Arabic (res/values-ar, in an Arabic font: tests/strings Fonts): its layout is the left-to-right one with the
        // same words (ar-ltr) reflected, item by item, at font scales 1 and 1.3
        Fonts.install();
        final int before = mirrorItems;
        for (float scale : new float[] { 1f, 1.3f }) {
            Robust.set(scale, false);
            for (Map.Entry<String, Supplier<Nodes.Shot>> e : Robust.screens().entrySet())
            {
                mirror(e.getKey() + "@" + scale + " ar", e.getValue(), "ar-ltr", "ar");
                noneBackwards(e.getKey() + "@" + scale, e.getValue(), "ar");
            }
        }
        HostStr.onUse = null;
        HostStr.en();
        Robust.set(1f, false);
        arMirrored = mirrorItems - before;
        System.out.println("mirror: " + mirrorItems + " texts and cards reflected item by item, " + mirrorArt
            + " inside the pad's drawing kept as drawn; Arabic: " + arMirrored + " of them");
        for (boolean blue : new boolean[] { false, true }) {
            Preview.theme = blue ? new Theme17(Films.BLUE) : null;
            for (float scale : new float[] { 1f, 2f }) {
                Robust.set(scale, false);
                for (Map.Entry<String, Supplier<Nodes.Shot>> e : Robust.screens().entrySet()) {
                    contrast(e.getKey() + "@" + scale + (blue ? " blue" : " violet"), e.getValue(), true);
                    contrast(e.getKey(), e.getValue(), false);
                }
            }
        }
        Preview.theme = null;
        Robust.set(1f, false);
        System.out.println(String.format("high contrast: %d texts, the lowest %.1f:1 (7:1 asked; %d faded or dimmed left out); "
            + "off, the lowest is %.1f:1 and %d texts fall short of 7:1", contrastTexts, minOn, faded, minOff, offShort));
        check(offShort > 0, "control: without high contrast some texts are under 7:1 (the check isn't blind)");
        System.out.println("locales: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- the renders --------------------------------------------------------------------------------------------------
    static void sheet(String dir, String file, String title, Map<String, Supplier<Nodes.Shot>> m) throws Exception { sheet(dir, file, title, m, true); }

    /** a contact sheet of the screens (and each screen's own PNG when each) */
    static void sheet(String dir, String file, String title, Map<String, Supplier<Nodes.Shot>> m, boolean each) throws Exception {
        final int cols = 6, tw = W / 3, th = H / 3, rowsN = (m.size() + cols - 1) / cols;
        BufferedImage sheet = new BufferedImage(cols * tw, rowsN * (th + 24) + 40, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString(title, 10, 28);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        int i = 0;
        for (Map.Entry<String, Supplier<Nodes.Shot>> e : m.entrySet()) {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            draw(e.getValue().get(), img);
            int x = (i % cols) * tw, y = 40 + (i / cols) * (th + 24);
            g.drawImage(img, x, y + 20, tw, th, null);
            g.setColor(Color.WHITE);
            g.drawString(e.getKey(), x + 6, y + 16);
            if (each) Preview.save(img, dir, file + "-" + e.getKey());
            i++;
        }
        g.dispose();
        Preview.save(sheet, dir, file);
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        for (boolean blue : new boolean[] { false, true }) {
            Preview.theme = blue ? new Theme17(Films.BLUE) : null;
            final String pal = blue ? "blue" : "violet";
            for (String lang : new String[] { "en-XA", "ar-XB" }) {
                for (float scale : new float[] { 1f, 1.3f }) {
                    HostStr.use(lang);
                    Robust.set(scale, false);
                    sheet(dir, "locale-" + lang + "-" + pal + "-" + scale, lang + "  " + pal + "  font scale " + scale, Robust.screens());
                }
            }
            // the translations, each in its script's font: a sheet per language, palette and font scale
            Fonts.install();
            for (String lang : HostStr.LANGS)
                for (float scale : new float[] { 1f, 1.3f }) {
                    HostStr.use(lang);
                    Robust.set(scale, false);
                    sheet(dir, "lang-" + lang + "-" + pal + "-" + scale, lang + "  " + pal + "  font scale " + scale, Robust.screens(), false);
                }
            HostStr.onUse = null;
            HostStr.en();
            Robust.set(1f, false);
            Preview.highContrast = true;
            sheet(dir, "contrast-" + pal, "high contrast text  " + pal + "  font scale 1", Robust.screens());
            Preview.highContrast = false;
            sheet(dir, "en-" + pal, "English  " + pal + "  font scale 1", Robust.screens());
        }
        Preview.theme = null;
    }
}
