// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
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
    private final int w, h;
    public Canvas(Graphics2D g, int w, int h) {
        this.g = g; this.w = w; this.h = h;
        if (g == null) return;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }
    private boolean paint(Paint p) {
        calls++;
        if (g == null) return false;
        // (as on Android, a shader is modulated by the paint's alpha)
        int a = p.color >>> 24;
        g.setComposite(p.shader != null && a < 255 ? AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a / 255f) : AlphaComposite.SrcOver);
        if (p.shader != null) g.setPaint(p.shader.paint); else g.setColor(new Color(p.color, true));
        if (p.style == Paint.Style.STROKE) {
            boolean round = p.cap == Paint.Cap.ROUND;
            g.setStroke(new BasicStroke(p.strokeWidth, round ? BasicStroke.CAP_ROUND : BasicStroke.CAP_BUTT, round ? BasicStroke.JOIN_ROUND : BasicStroke.JOIN_MITER));
        }
        return true;
    }
    private void draw(Shape s, Paint p) { if (p.style == Paint.Style.STROKE) g.draw(s); else g.fill(s); }
    public void drawColor(int color) {
        calls++;
        if (g == null) return;
        g.setColor(new Color(color, true));
        AffineTransform t = g.getTransform();
        g.setTransform(new AffineTransform());
        g.fillRect(0, 0, w, h);
        g.setTransform(t);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) { if (paint(p)) { draw(new Rectangle2D.Float(l, t, r - l, b - t), p); cover(l, t, r, b, p); } }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        if (paint(p)) draw(new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, 2 * rx, 2 * ry), p);
    }
    public void drawCircle(float cx, float cy, float rad, Paint p) { if (paint(p)) draw(new Ellipse2D.Float(cx - rad, cy - rad, 2 * rad, 2 * rad), p); }
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) { if (paint(p)) g.draw(new Line2D.Float(x0, y0, x1, y1)); }
    public void drawArc(RectF r, float start, float sweep, boolean center, Paint p) {
        // (Android's angles go clockwise from 3 o'clock, Java2D's counter-clockwise)
        if (paint(p)) draw(new Arc2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, -start, -sweep, center ? Arc2D.PIE : Arc2D.OPEN), p);
    }
    public void drawPath(Path path, Paint p) { if (paint(p)) draw(path.p, p); }
    private String strokeS;
    private float strokeX, strokeY;
    private int strokeColor;
    public void drawText(String s, float x, float y, Paint p) {
        if (paint(p)) {
            g.setFont(p.font());
            if (p.style == Paint.Style.STROKE) {
                // (text's outline, as a stroke paint draws it: high contrast text's halo; the words are logged by their fill)
                if (!s.isEmpty()) g.draw(new java.awt.font.TextLayout(s, p.font(), Paint.FRC).getOutline(AffineTransform.getTranslateInstance(x, y)));
                // (kept for the fill drawn next at the same place: its outline's color, HighTextCheck)
                strokeS = s; strokeX = x; strokeY = y; strokeColor = p.color;
                return;
            }
            g.drawString(s, x, y);
            if (log != null && (p.color >>> 24) > 8 && !s.isEmpty()) {
                // (the ink's own bounds, on the screen: the robustness checks look for words over words or off it)
                Rectangle2D b = p.font().createGlyphVector(Paint.FRC, s).getVisualBounds();
                b.setRect(b.getX() + x, b.getY() + y, b.getWidth(), b.getHeight());
                Logged l = new Logged(s, g.getTransform().createTransformedShape(b).getBounds2D(), false, (p.color >>> 24) / 255f, g.getTransform().getScaleX() < 0);
                l.color = p.color;
                if (s.equals(strokeS) && x == strokeX && y == strokeY) l.outline = strokeColor;
                // (its advance, the pen's way from x: the ink's sides are the letters' own, not mirrored right to left)
                Rectangle2D a = p.font().createGlyphVector(Paint.FRC, s).getLogicalBounds();
                a.setRect(a.getX() + x, b.getY(), a.getWidth(), b.getHeight());
                l.advance = g.getTransform().createTransformedShape(a).getBounds2D();
                log.add(l);
            }
        }
    }

    // ---- what was drawn where (tests only: Robust's checks) ----------------------------------------------------------
    /** one text drawn (its ink's bounds on the screen) or an opaque rectangle over what was drawn before */
    public static final class Logged {
        public final String text; public final Rectangle2D box; public final boolean cover; public final float alpha;
        /** drawn mirrored (the canvas's transform turns x around): text or a picture shown back to front */
        public final boolean flipped;
        /** a text's color (its paint's, alpha included) */
        public int color;
        /** a text's outline's color (a stroke of the same words at the same place just before it), 0: none */
        public int outline;
        /** a text's advance (x to x plus its width, the ink's height), on the screen */
        public Rectangle2D advance;
        public Logged(String t, Rectangle2D b, boolean c, float a) { this(t, b, c, a, false); }
        public Logged(String t, Rectangle2D b, boolean c, float a, boolean f) { text = t; box = b; cover = c; alpha = a; flipped = f; }
    }
    /** non-null: every text and opaque fill drawn is added (drawn with a Graphics2D only) */
    public java.util.List<Logged> log;
    private void cover(float l, float t, float r, float b, Paint p) {
        if (log != null && p.shader == null && p.style == Paint.Style.FILL && (p.color >>> 24) == 255)
            log.add(new Logged(null, g.getTransform().createTransformedShape(new Rectangle2D.Float(l, t, r - l, b - t)).getBounds2D(), true, 1f));
    }
    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) {
        calls++;
        if (g == null) return;
        Composite old = g.getComposite();
        int a = p == null ? 255 : (p.color >>> 24);
        if (a < 255) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a / 255f));
        AffineTransform t = g.getTransform();
        g.translate(dst.left, dst.top);
        g.scale((dst.right - dst.left) / (src.right - src.left), (dst.bottom - dst.top) / (src.bottom - src.top));
        g.drawImage(b.img.getSubimage(src.left, src.top, src.right - src.left, src.bottom - src.top), 0, 0, null);
        g.setTransform(t);
        // (a picture: text over it is checked apart from text over plain surfaces)
        if (log != null && a > 8) log.add(new Logged(null, t.createTransformedShape(new Rectangle2D.Float(dst.left, dst.top, dst.right - dst.left, dst.bottom - dst.top)).getBounds2D(), false, a / 255f, t.getScaleX() < 0));
        g.setComposite(old);
    }
    public int save() {
        if (g != null) { clips[depth] = g.getClip(); xf[depth] = g.getTransform(); }
        return ++depth;
    }
    public void restore() {
        depth--;
        if (g != null) { g.setTransform(xf[depth]); g.setClip(clips[depth]); }
    }
    public void restoreToCount(int count) { while (depth >= count) restore(); }
    public void translate(float dx, float dy) { if (g != null) g.translate(dx, dy); }
    public void scale(float sx, float sy) { if (g != null) g.scale(sx, sy); }
    public final void scale(float sx, float sy, float px, float py) { if (g != null) { g.translate(px, py); g.scale(sx, sy); g.translate(-px, -py); } }
    public boolean clipPath(Path path) { if (g != null) g.clip(path.p); return true; }
    public boolean clipRect(float l, float t, float r, float b) { if (g != null) g.clip(new Rectangle2D.Float(l, t, r - l, b - t)); return true; }
}
