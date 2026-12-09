package org.hypnos.launcher;

import android.graphics.Canvas;

import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * High contrast text in a drawn frame (Draw.say), for HighText (the bottom screen and its tray) and FirstRunPreview
 * hightext (the first run): every word settled on the screen is pure white or black, drawn over an outline of the
 * other color (21:1 between the two), and the color around each outlined word (a ring just past the outline, its
 * lower quartile) is 7:1 or more from the word. Words on a picture's scrim are counted apart: the outline holds them.
 */
final class HighTextCheck {
    int words, pure, outlined, surface, low, onPictures;
    float lowest = 21, lowestOnPicture = 21;
    String first = "";

    void reset() { words = pure = outlined = surface = low = onPictures = 0; lowest = lowestOnPicture = 21; first = ""; }

    /** the control: the setting off, the words keep their colors and the check sees it */
    boolean sees() { return words > 0 && pure < words && outlined == 0; }

    boolean ok() { return words > 0 && pure == words && outlined == words && low == 0; }

    String summary() {
        return words + " words: " + pure + " pure white or black, " + outlined + " outlined (21:1), " + surface + " on a surface, the lowest "
                + String.format("%.1f", lowest) + ":1 (7:1 or more: " + (low == 0) + "), " + onPictures + " on a picture's scrim (outlined; the lowest there "
                + String.format("%.1f", lowestOnPicture) + ":1)" + (first.isEmpty() ? "" : "; first: " + first);
    }

    void check(String what, List<Canvas.Logged> log, BufferedImage img, float dp) {
        for (int i = 0; i < log.size(); i++) {
            Canvas.Logged l = log.get(i);
            if (l.text == null || l.text.trim().isEmpty() || l.alpha < 0.99f) continue;
            Rectangle2D b = l.box;
            if (b.getMaxX() < 0 || b.getMinX() > img.getWidth() || b.getMaxY() < 0 || b.getMinY() > img.getHeight()) continue;
            // (the outline is drawn first, the same words at the same place: the fill is the one after it)
            Canvas.Logged next = i + 1 < log.size() ? log.get(i + 1) : null;
            if (next != null && next.text != null && next.text.equals(l.text) && next.box.equals(b)) continue;
            Canvas.Logged before = i > 0 ? log.get(i - 1) : null;
            words++;
            int c = l.color | 0xFF000000;
            boolean p = c == 0xFFFFFFFF || c == 0xFF000000;
            if (p) pure++;
            boolean o = before != null && before.text != null && before.text.equals(l.text) && (before.color | 0xFF000000) == (c ^ 0x00FFFFFF);
            if (o) outlined++;
            if (!p || !o) {
                if (first.isEmpty()) first = what + ": \"" + l.text + "\" " + String.format("#%08X", l.color) + (o ? "" : ", no outline");
                continue;
            }
            // (just past the outline: half of max(1.5 dp, 0.16 of the size) beyond the ink, a letter's ink about 0.7 of the size)
            float ring = ring(img, b, Math.max(0.75f * dp, 0.115f * (float) b.getHeight()) + 1f, c);
            if (Float.isNaN(ring)) continue;
            // (words on a picture, under its scrim: the outline is what holds them, the picture's colors are anything)
            if (onPicture(log, i, b)) { onPictures++; lowestOnPicture = Math.min(lowestOnPicture, ring); continue; }
            surface++;
            lowest = Math.min(lowest, ring);
            if (ring < 7f) { low++; System.out.println("  below 7:1 (" + String.format("%.1f", ring) + "): " + what + " \"" + l.text + "\""); }
        }
    }

    static boolean onPicture(List<Canvas.Logged> log, int i, Rectangle2D b) {
        for (int k = 0; k < i; k++) {
            Canvas.Logged l = log.get(k);
            if (l.text == null && !l.cover && l.box.intersects(b)) return true;
        }
        return false;
    }

    /** the lower quartile of the contrast between c and the pixels on a 2 px ring at d px around b, on the image */
    static float ring(BufferedImage img, Rectangle2D b, float d, int c) {
        List<Float> cs = new ArrayList<>();
        int l = (int) Math.floor(b.getMinX() - d - 2), t = (int) Math.floor(b.getMinY() - d - 2), r = (int) Math.ceil(b.getMaxX() + d + 2), bt = (int) Math.ceil(b.getMaxY() + d + 2);
        for (int y = t; y <= bt; y++) for (int x = l; x <= r; x++) {
            boolean in = x > l + 1 && x < r - 1 && y > t + 1 && y < bt - 1;
            if (in || x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) continue;
            int px = img.getRGB(x, y) | 0xFF000000;
            // (other words' own pure white or black: not the surface)
            if (px == 0xFFFFFFFF || px == 0xFF000000) continue;
            cs.add(Draw.contrast(c, px));
        }
        if (cs.size() < 8) return Float.NaN;
        cs.sort(null);
        return cs.get(cs.size() / 4);
    }
}
