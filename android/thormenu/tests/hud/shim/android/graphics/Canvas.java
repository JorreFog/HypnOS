// Host stand-in (tests/hud only, never packaged): just enough of the Android class for HudView, drawn with Java2D,
// so its onDraw runs unchanged on the host (the renders and the allocation check). g == null: nothing is drawn.
package android.graphics;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
public class Canvas {
    public final Graphics2D g;
    public int calls;
    public Canvas(Graphics2D g) {
        this.g = g;
        if (g == null) return;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }
    private boolean paint(Paint p) {
        calls++;
        if (g == null) return false;
        g.setColor(new Color(p.color, true));
        if (p.style == Paint.Style.STROKE) g.setStroke(new BasicStroke(p.strokeWidth));
        return true;
    }
    public void drawRect(float l, float t, float r, float b, Paint p) {
        if (!paint(p)) return;
        Rectangle2D.Float s = new Rectangle2D.Float(l, t, r - l, b - t);
        if (p.style == Paint.Style.STROKE) g.draw(s); else g.fill(s);
    }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        if (!paint(p)) return;
        RoundRectangle2D.Float s = new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, 2 * rx, 2 * ry);
        if (p.style == Paint.Style.STROKE) g.draw(s); else g.fill(s);
    }
    /** texts drawn under a mirroring transform (backwards: never, in a right-to-left strip either) */
    public int mirroredTexts, texts;
    public void drawText(char[] s, int start, int count, float x, float y, Paint p) {
        texts++;
        if (sx < 0) mirroredTexts++;
        if (!paint(p)) return;
        g.setFont(p.font());
        if (p.style != Paint.Style.STROKE) { g.drawString(new String(s, start, count), x, y); return; }
        // (an outlined text: "High contrast text")
        java.awt.font.TextLayout t = new java.awt.font.TextLayout(new String(s, start, count), p.font(), g.getFontRenderContext());
        g.setStroke(new BasicStroke(p.strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(t.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y)));
    }
    /** the transforms saved (a right-to-left strip is drawn mirrored); nothing kept when nothing is drawn */
    private final java.awt.geom.AffineTransform[] saved = new java.awt.geom.AffineTransform[8];
    private int depth;
    /** the x scale now (-1: mirrored), for the checks */
    public float sx = 1;
    private final float[] sxs = new float[8];
    public int save() { sxs[depth] = sx; if (g != null) saved[depth] = g.getTransform(); return depth++; }
    public void restore() { depth--; sx = sxs[depth]; if (g != null) g.setTransform(saved[depth]); }
    public void scale(float x, float y, float px, float py) {
        sx *= x;
        if (g == null) return;
        g.translate(px, py); g.scale(x, y); g.translate(-px, -py);
    }
}
