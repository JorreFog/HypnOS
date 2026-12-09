// Host stand-in (tests/preview only, never packaged): BitmapFactory.decodeFile on javax.imageio, as Android's behaves
// for what Decode asks: inJustDecodeBounds reads the header alone (outWidth/outHeight -1 when the file is not a
// picture), inSampleSize subsamples while reading (no full-size copy), inScaled with inDensity/inTargetDensity scales,
// and a file that fails to decode is null, never an exception. decoded/largest count what it made (the checks).
package android.graphics;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

public class BitmapFactory {
    public static class Options {
        public boolean inJustDecodeBounds, inScaled;
        public int inSampleSize = 1, inDensity, inTargetDensity, outWidth = -1, outHeight = -1;
        public Bitmap.Config inPreferredConfig;
    }
    /** full decodes run, and the most pixels one read (the checks: a refused file is never read) */
    public static int decoded;
    public static long largest;

    public static Bitmap decodeFile(String path, Options o) {
        if (o == null) o = new Options();
        o.outWidth = o.outHeight = -1;
        try (ImageInputStream in = ImageIO.createImageInputStream(new File(path))) {
            if (in == null) return null;
            Iterator<ImageReader> rs = ImageIO.getImageReaders(in);
            if (!rs.hasNext()) return null;
            ImageReader r = rs.next();
            try {
                r.setInput(in, true, true);
                int w = r.getWidth(0), h = r.getHeight(0);
                o.outWidth = w; o.outHeight = h;
                if (o.inJustDecodeBounds) return null;
                ImageReadParam p = r.getDefaultReadParam();
                int s = Math.max(1, o.inSampleSize);
                if (s > 1) p.setSourceSubsampling(s, s, 0, 0);
                decoded++;
                largest = Math.max(largest, (long) w * h);
                BufferedImage img = r.read(0, p);
                Bitmap b = new Bitmap(argb(img));
                if (o.inScaled && o.inDensity > 0 && o.inTargetDensity > 0 && o.inDensity != o.inTargetDensity) {
                    float k = o.inTargetDensity / (float) o.inDensity;
                    b = Bitmap.createScaledBitmap(b, Math.max(1, (int) (b.getWidth() * k + 0.5f)), Math.max(1, (int) (b.getHeight() * k + 0.5f)), true);
                }
                o.outWidth = b.getWidth(); o.outHeight = b.getHeight();
                return b;
            } finally { r.dispose(); }
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage argb(BufferedImage i) {
        if (i.getType() == BufferedImage.TYPE_INT_ARGB) return i;
        BufferedImage o = new BufferedImage(i.getWidth(), i.getHeight(), BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = o.createGraphics();
        g.drawImage(i, 0, 0, null);
        g.dispose();
        return o;
    }
}
