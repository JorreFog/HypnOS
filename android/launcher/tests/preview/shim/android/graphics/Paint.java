// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.graphics;
import java.awt.Font;
import java.awt.font.FontRenderContext;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2;
    public enum Style { FILL, STROKE }
    public enum Cap { BUTT, ROUND }
    public enum Join { MITER, ROUND, BEVEL }
    /** false: text widths estimated without Java2D (the allocation check: Java2D's own measuring allocates) */
    public static boolean realMetrics = true;
    static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    int color = 0xFF000000; float size = 12, strokeWidth; Typeface tf = Typeface.DEFAULT; Style style = Style.FILL;
    Shader shader; Cap cap = Cap.BUTT;
    public Paint() { }
    public Paint(int flags) { }
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setStrokeJoin(Join j) { }
    public void setAlpha(int a) { color = (a << 24) | (color & 0xffffff); }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public void setStrokeCap(Cap c) { cap = c; }
    public void setTextSize(float s) { size = s; }
    public float getTextSize() { return size; }
    /** the allocation check's control: each typeface asked for a new one (it allocates, and no width is found again) */
    public static boolean hostFreshFaces;
    public Typeface getTypeface() { return hostFreshFaces ? new Typeface(tf.font) : tf; }
    public void setTypeface(Typeface t) { tf = t; }
    public Shader setShader(Shader s) { shader = s; return s; }
    Font font() { return tf.at(size); }
    /** text measured (measureText, breakText: each a call into the text stack on a device), counted for TopFilm */
    public static long hostMeasured;
    public float measureText(String s) {
        hostMeasured++;
        return width(s, 0, s.length());
    }
    public float measureText(String s, int start, int end) {
        hostMeasured++;
        return width(s, start, end);
    }
    private float width(String s, int start, int end) {
        if (!realMetrics) return (end - start) * size * 0.5f;
        // (the bidi isolates FSI, LRI, RLI, PDI are as wide as nothing, as on Android; Java2D measures them as boxes)
        float w = 0;
        for (int i = start; i < end; ) {
            int j = i;
            while (j < end && !(s.charAt(j) >= '\u2066' && s.charAt(j) <= '\u2069')) j++;
            if (j > i) w += tf.covers(s, i, j) ? (float) font().getStringBounds(s, i, j, FRC).getWidth() : tf.layout(s, i, j, size).getAdvance();
            i = j + 1;
        }
        return w;
    }
    public int breakText(String s, boolean forwards, float max, float[] measured) {
        hostMeasured++;
        int n = 0;
        while (n < s.length() && width(s, 0, n + 1) <= max) n++;
        return n;
    }
}
