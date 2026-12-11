package org.hypnos.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/**
 * A picture file (box art) decoded safely to the size it is drawn at: what Art.cover runs on its worker.
 *
 * Safe: whatever is in the file, it costs at most the picture, never the process, and never more than the box's worth
 * of memory. A file that is not a picture (empty, noise, text, cut short before its size) is told by its header alone
 * and not decoded at all; one whose header claims more than MAX_SOURCE_PIXELS (a 30000 x 30000 "cover", a
 * decompression bomb) is refused before any pixel is read, and so is a strip (MAX_ASPECT); a huge real one (a 4000
 * x 4000 scan) is sampled and scaled while decoding, so only about the box is ever held; an exception or an out-of-memory error from the decoder is a
 * missing picture. A picture cut short after its header decodes to what was there (BitmapFactory's partial decode).
 *
 * Plain Java on BitmapFactory and Bitmap, so the host checks (tests/preview Pictures) run it on real broken and huge
 * files through a BitmapFactory stand-in that decodes with javax.imageio.
 */
final class Decode {
    /** the most pixels a file may say it has: 64 M (an 8000 x 8000 scan); beyond, it is not decoded */
    static final long MAX_SOURCE_PIXELS = 64L << 20;

    /** the longest a picture may be for its width, or wide for its height: a strip past it would be a hairline in a card */
    static final int MAX_ASPECT = 8;

    /**
     * whether a header's size is one to decode: a real size (not -1, a file that isn't a picture), not absurd, and not
     * a strip (a 4000 x 90 banner drawn whole in a card is a line two pixels high: the card's plate says more)
     */
    static boolean decodable(int w, int h) {
        return w > 0 && h > 0 && (long) w * h <= MAX_SOURCE_PIXELS && w <= (long) h * MAX_ASPECT && h <= (long) w * MAX_ASPECT;
    }

    /** the cover at path, decoded to about w x h (Covers.decoded), or null: not a picture, too large, or the decoder failed */
    static Bitmap cover(String path, int w, int h) {
        if (path == null || w <= 0 || h <= 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (!decodable(o.outWidth, o.outHeight)) return null;
            // (to the size it is drawn at: sampled by a power of two, then scaled while decoding, Covers.decoded)
            int s = Covers.sample(o.outWidth, o.outHeight, w, h);
            int[] dens = Covers.density(Math.max(1, o.outWidth / s), Math.max(1, o.outHeight / s), w, h);
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            if (dens[0] != 0) { o.inScaled = true; o.inDensity = dens[0]; o.inTargetDensity = dens[1]; }
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(path, o);
            if (b == null || b.getWidth() <= 0 || b.getHeight() <= 0) return null;
            return fill(b, w, h);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * A game's screenshot (media/snap, media/title) for the hero's backdrop: sampled by a power of two until it is at
     * most maxW x maxH, in RGB_565 (2 bytes a pixel: a backdrop is never more than maxW * maxH * 2 bytes), or null. The
     * same header checks as a cover's (not a picture, a bomb, a strip: nothing read); before, Art decoded a
     * screenshot's whole file whatever its header claimed.
     */
    static Bitmap backdrop(String path, int maxW, int maxH) {
        if (path == null || maxW <= 0 || maxH <= 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            if (!decodable(o.outWidth, o.outHeight)) return null;
            int s = 1;
            while (o.outWidth / s > maxW || o.outHeight / s > maxH) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(path, o);
            return b == null || b.getWidth() <= 0 || b.getHeight() <= 0 ? null : b;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * b scaled down to the least that still fills w x h (its shape kept), when the power-of-two sampling left it over
     * half as large again (up to 4x the bytes a cover needs); else b itself
     */
    static Bitmap fill(Bitmap b, int w, int h) {
        if (b == null || w <= 0 || h <= 0) return b;
        float k = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        if (k * k > 1 / 1.5f) return b;
        Bitmap s = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
        if (s != b) b.recycle();
        return s;
    }

    private Decode() { }
}
