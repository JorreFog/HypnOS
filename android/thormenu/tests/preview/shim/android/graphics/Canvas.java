// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView, drawn with
// Java2D, so MenuView.onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.graphics;
import java.awt.*;
import java.awt.geom.*;
public class Canvas {
    /** null: count calls only, draw nothing (the allocation check) */
    public final Graphics2D g;
    public int calls;
    private final Shape[] clips = new Shape[16];
    private final AffineTransform[] xf = new AffineTransform[16];
    private int depth;
    /** (host checks: tests/preview Nodes.java) when set, every rounded rectangle and text drawn on a canvas that draws is
     *  noted here in the view's coordinates: { "rect", Rectangle2D, Boolean stroke, Integer color, Rectangle2D clip } or
     *  { "text", String, Point2D baseline start, Float size, Float width, Rectangle2D clip, Boolean mirrored, Integer color,
     *  Boolean stroke } (clip: the clip's bounds, or null; the start is the text's left end on screen, mirrored or not;
     *  mirrored: drawn under a mirroring transform, its glyphs backwards) */
    public static java.util.List<Object[]> record;
    /** (host checks) false: texts are not drawn (what is behind the words: the high contrast check's background) */
    public static boolean drawText = true;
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
    private void draw(Shape s, Paint p) { if (p.style == Paint.Style.STROKE) g.draw(s); else g.fill(s); }
    public void drawRect(float l, float t, float r, float b, Paint p) { if (paint(p)) draw(new Rectangle2D.Float(l, t, r - l, b - t), p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        if (!paint(p)) return;
        Shape s = new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, 2 * rx, 2 * ry);
        draw(s, p);
        if (record != null) {
            Shape clip = g.getClip();
            record.add(new Object[] { "rect", g.getTransform().createTransformedShape(s.getBounds2D()).getBounds2D(),
                p.style == Paint.Style.STROKE, p.color, clip == null ? null : g.getTransform().createTransformedShape(clip).getBounds2D() });
        }
    }
    public void drawCircle(float cx, float cy, float rad, Paint p) { if (paint(p)) draw(new Ellipse2D.Float(cx - rad, cy - rad, 2 * rad, 2 * rad), p); }
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) { if (paint(p)) g.draw(new Line2D.Float(x0, y0, x1, y1)); }
    public void drawPath(Path path, Paint p) { if (paint(p)) draw(path.p, p); }
    public void drawText(String s, int start, int end, float x, float y, Paint p) { if (paint(p)) drawText(s.substring(start, end), x, y, p); }
    public void drawText(String s, float x, float y, Paint p) {
        if (!paint(p)) return;
        g.setFont(p.font());
        if (drawText) {
            if (p.style == Paint.Style.STROKE && !Paint.shown(s).isEmpty()) {
                // (an outlined text: "High contrast text")
                java.awt.font.TextLayout t = new java.awt.font.TextLayout(Paint.shown(s), p.font(), g.getFontRenderContext());
                g.setStroke(new BasicStroke(p.strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(t.getOutline(AffineTransform.getTranslateInstance(x, y)));
            } else if (p.style != Paint.Style.STROKE) g.drawString(Paint.shown(s), x, y);
        }
        if (record != null) {
            Shape clip = g.getClip();
            final AffineTransform t = g.getTransform();
            final float w = p.measureText(s);
            final boolean mirrored = t.getScaleX() < 0;
            record.add(new Object[] { "text", s, t.transform(new Point2D.Float(mirrored ? x + w : x, y), null),
                (float) (p.size * t.getScaleY()), (float) (w * Math.abs(t.getScaleX())),
                clip == null ? null : t.createTransformedShape(clip).getBounds2D(), mirrored, p.color, p.style == Paint.Style.STROKE });
        }
    }
    public int save() {
        if (g != null) { clips[depth] = g.getClip(); xf[depth] = g.getTransform(); }
        return ++depth;
    }
    public void restore() {
        depth--;
        if (g != null) { g.setTransform(xf[depth]); g.setClip(clips[depth]); }
    }
    public void translate(float dx, float dy) { if (g != null) g.translate(dx, dy); }
    public void scale(float sx, float sy, float px, float py) {
        if (g == null) return;
        g.translate(px, py);
        g.scale(sx, sy);
        g.translate(-px, -py);
    }
    public boolean clipPath(Path path) { if (g != null) g.clip(path.p); return true; }
    public boolean clipRect(float l, float t, float r, float b) { if (g != null) g.clip(new Rectangle2D.Float(l, t, r - l, b - t)); return true; }
}
