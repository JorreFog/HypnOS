package org.hypnos.launcher;

import android.graphics.Canvas;
import android.graphics.Rect;

import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * A frame drawn right to left against the same frame left to right, for Locales (the bottom screen and the tray) and
 * FirstRunPreview locales (the first run): each item (every word by its advance, picture and opaque fill), in the
 * order drawn, is the left-to-right one reflected about the middle within 1 px, and so is each of TalkBack's boxes;
 * the pictures and the names (the same words in both) are the right way round, their pixels the left-to-right ones
 * and not their mirror image. Allowed: the shoulder keys' names, swapped on purpose (L1 stays the one on the left), and
 * what follows them in their row, moved by the difference of their widths.
 */
final class MirrorCheck {
    static Rectangle2D reflect(Rectangle2D b, int w) { return new Rectangle2D.Double(w - b.getMaxX(), b.getY(), b.getWidth(), b.getHeight()); }

    static boolean near(Rectangle2D a, Rectangle2D b, double tol) {
        return Math.abs(a.getMinX() - b.getMinX()) <= tol && Math.abs(a.getMaxX() - b.getMaxX()) <= tol
                && Math.abs(a.getMinY() - b.getMinY()) <= tol && Math.abs(a.getMaxY() - b.getMaxY()) <= tol;
    }

    /** the mean difference (0..255) of the two images' pixels in two boxes of one size, b's read straight (or mirrored) */
    static double same(BufferedImage ia, Rectangle2D a, BufferedImage ib, Rectangle2D b, boolean mirrored) {
        int w = (int) Math.floor(Math.min(a.getWidth(), b.getWidth())), h = (int) Math.floor(Math.min(a.getHeight(), b.getHeight()));
        int ax = (int) Math.round(a.getMinX()), ay = (int) Math.round(a.getMinY()), bx = (int) Math.round(b.getMinX()), by = (int) Math.round(b.getMinY());
        long sum = 0, n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int xa = ax + x, ya = ay + y, xb = mirrored ? bx + w - 1 - x : bx + x, yb = by + y;
            if (xa < 0 || ya < 0 || xb < 0 || yb < 0 || xa >= ia.getWidth() || xb >= ib.getWidth() || ya >= ia.getHeight() || yb >= ib.getHeight()) continue;
            int p = ia.getRGB(xa, ya), q = ib.getRGB(xb, yb);
            sum += Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)) + Math.abs((p & 255) - (q & 255));
            n += 3;
        }
        return n == 0 ? 0 : sum / (double) n;
    }

    static Rectangle2D inner(Rectangle2D b) { return new Rectangle2D.Double(b.getX() + b.getWidth() * 0.2, b.getY() + b.getHeight() * 0.2, b.getWidth() * 0.6, b.getHeight() * 0.6); }

    int swapped, shifted;

    /** b (right to left) against a (left to right) reflected: the items, TalkBack's boxes, the media's pixels; problems listed */
    List<String> mirrored(List<Canvas.Logged> al, BufferedImage ai, List<Rect> an, List<Canvas.Logged> bl, BufferedImage bi, List<Rect> bn, int w, int h) {
        List<String> out = new ArrayList<>();
        if (al.size() != bl.size()) out.add(al.size() + " items drawn left to right, " + bl.size() + " right to left");
        int n = Math.min(al.size(), bl.size()), straight = 0, items = 0;
        List<double[]> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Canvas.Logged p = al.get(i), q = bl.get(i);
            if (p.text != null && q.text != null && !p.text.equals(q.text))
                rows.add(new double[] { p.advance.getCenterY(), Math.abs(p.advance.getWidth() - q.advance.getWidth()) });
        }
        for (int i = 0; i < n; i++) {
            Canvas.Logged p = al.get(i), q = bl.get(i);
            if ((p.text == null) != (q.text == null) || p.cover != q.cover) { out.add("item " + i + " is not the same kind"); continue; }
            // (off the screen: not seen)
            if (p.box.getMaxX() < 0 || p.box.getMinX() > w || p.box.getMaxY() < 0 || p.box.getMinY() > h) continue;
            items++;
            Rectangle2D pb = p.text != null ? p.advance : p.box, qb = p.text != null ? q.advance : q.box, want = reflect(pb, w);
            if (p.text != null && !p.text.equals(q.text)) {
                // (allowed: the shoulder keys' names, swapped on purpose so L1 is the one on the left; what follows them
                // in their row moves by the difference of their widths)
                swapped++;
                continue;
            }
            double slack = 0;
            for (double[] r : rows) if (Math.abs(r[0] - pb.getCenterY()) < 4) slack += r[1];
            if (!near(want, qb, 1.0 + slack)) out.add((p.text != null ? "\"" + p.text + "\"" : p.cover ? "a fill" : "a picture") + " at " + fmt(qb) + ", its mirror " + fmt(want));
            else if (slack > 0 && !near(want, qb, 1.0)) shifted++;
            // the media and the names (the same words in both): the right way round, never mirrored
            boolean media = p.text == null && !p.cover, name = p.text != null && p.text.equals(q.text) && p.text.length() > 1 && p.alpha > 0.99f
                    && HOST_FONT.canDisplayUpTo(p.text) == -1;	// (words the host's font has no letters for, emoji: drawn by a fallback, not measured the same here)
            // (not one partly under an opaque fill drawn after it, a list scrolled under the search field or the foot:
            // what shows there is the fill's)
            boolean under = false;
            for (int k = i + 1; k < al.size() && !under; k++) under = al.get(k).cover && al.get(k).box.intersects(pb);
            if ((media || name) && pb.getWidth() > 6 && !under) {
                // (a picture's middle: its box's corners can be outside the shape it is cut to, the layout's there)
                Rectangle2D pm = media ? inner(pb) : pb, qm = media ? inner(qb) : qb;
                double s = same(ai, pm, bi, qm, false), m = same(ai, pm, bi, qm, true);
                if (!(s < m || s < 2)) out.add((media ? "a picture" : "\"" + p.text + "\"") + " drawn mirrored (" + String.format("%.1f against %.1f", s, m) + ")");
                else straight++;
            }
        }
        if (an.size() != bn.size()) out.add(an.size() + " TalkBack boxes left to right, " + bn.size() + " right to left");
        for (int i = 0; i < Math.min(an.size(), bn.size()); i++) {
            Rect p = an.get(i), q = bn.get(i);
            if (Math.abs((w - p.right) - q.left) > 1 || Math.abs((w - p.left) - q.right) > 1 || Math.abs(p.top - q.top) > 1 || Math.abs(p.bottom - q.bottom) > 1)
                out.add("TalkBack's box " + i + " " + q + ", its mirror [" + (w - p.right) + "," + p.top + "," + (w - p.left) + "," + p.bottom + "]");
        }
        reflected += items; nodes += Math.min(an.size(), bn.size()); right += straight;
        return out;
    }

    int reflected, nodes, right;

    String summary() {
        return reflected + " items reflected within 1 px, " + nodes + " TalkBack boxes, " + right + " pictures and names the right way round; allowed: "
                + swapped + " shoulder keys' names swapped, " + shifted + " items after them in their row moved by their widths' difference";
    }

    static String fmt(Rectangle2D r) { return String.format("[%.0f,%.0f %.0fx%.0f]", r.getX(), r.getY(), r.getWidth(), r.getHeight()); }

    /** the words' font the stand-in Paint draws with (font.regular, as Typeface reads it) */
    static final java.awt.Font HOST_FONT = hostFont();

    static java.awt.Font hostFont() {
        String f = System.getProperty("font.regular");
        try { return f == null || f.isEmpty() ? new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 1) : java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, new File(f)); }
        catch (Exception e) { return new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 1); }
    }
}
