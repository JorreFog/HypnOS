package android.graphics;

public final class Bitmap {
    public enum Config { ARGB_8888, RGB_565 }
    final int w, h;
    Bitmap(int w, int h) { this.w = w; this.h = h; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getByteCount() { return w * h * 4; }
    public void recycle() { }
    public Bitmap copy(Config c, boolean m) { return new Bitmap(w, h); }
    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(w, h); }
    public static Bitmap createScaledBitmap(Bitmap b, int w, int h, boolean f) { return new Bitmap(w, h); }
    public static Bitmap wrapHardwareBuffer(android.hardware.HardwareBuffer b, ColorSpace c) { return null; }
}
