// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.graphics;
import java.awt.image.BufferedImage;
public class Bitmap {
    public enum Config { ARGB_8888, RGB_565, HARDWARE }
    public final BufferedImage img;
    public Bitmap(BufferedImage img) { this.img = img; }
    public int getWidth() { return img.getWidth(); }
    public int getHeight() { return img.getHeight(); }
    public int getPixel(int x, int y) { return img.getRGB(x, y); }
    public Config getConfig() { return Config.ARGB_8888; }
    public int getAllocationByteCount() { return img.getWidth() * img.getHeight() * 4; }
    public boolean recycled;
    public void recycle() { recycled = true; }
    /** (Decode: scaled with Java2D's area averaging) */
    public static Bitmap createScaledBitmap(Bitmap b, int w, int h, boolean filter) {
        if (w == b.getWidth() && h == b.getHeight()) return b;
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = o.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(b.img, 0, 0, w, h, null);
        g.dispose();
        return new Bitmap(o);
    }
}
