// Host stand-in (tests/hud only, never packaged): just enough of the Android class for HudView, drawn with Java2D,
// so its onDraw runs unchanged on the host (the renders and the allocation check). g == null: nothing is drawn.
package android.graphics;
import java.awt.Font;
public class Typeface {
    public static final int NORMAL = 0;
    static Font load(String f) {
        if (f == null || f.isEmpty()) return new Font(Font.SANS_SERIF, Font.PLAIN, 1);
        try { return Font.createFont(Font.TRUETYPE_FONT, new java.io.File(f)); } catch (Exception e) { throw new RuntimeException(e); }
    }
    public static final Typeface DEFAULT = new Typeface(load(System.getProperty("font.regular")));
    static final Typeface MEDIUM = new Typeface(load(System.getProperty("font.medium")));
    Font font;
    Typeface(Font f) { font = f; }
    public static Typeface create(String family, int style) { return "sans-serif-medium".equals(family) ? MEDIUM : DEFAULT; }
    /** (host only: tests/strings Fonts) the fonts in use now, regular and medium: another script's */
    public static void host(Font regular, Font medium) { DEFAULT.font = regular; MEDIUM.font = medium; generation++; }
    /** (host only) the font in use */
    public static Font hostFont(boolean medium) { return medium ? MEDIUM.font : DEFAULT.font; }
    /** (host only) moves on when host() changes the fonts: a paint's derived font is made again */
    static int generation;
}
