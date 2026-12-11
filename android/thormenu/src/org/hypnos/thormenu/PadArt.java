package org.hypnos.thormenu;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * A drawing of the Thor's lower half: the body, the bottom screen, the d-pad, the two sticks, A B X Y, the shoulder
 * buttons behind the top edge, Select, Start, Home, the Thor button under the screen and the two back buttons behind
 * the bottom edge. It is a diagram, not a portrait: the places are schematic (not measured on a Thor), what matters is
 * which control is which.
 *
 * Two uses, both in HypnOS settings (MenuView draws it inside the rows' container):
 *   - beside the Controller page's rows: the controls the focused row is about are lit (primary, with a glow), fading
 *     and popping a little as the focus moves;
 *   - as the Help page: larger, with a label for each button around it (Guide), joined to its control by a line. The
 *     labels follow the font scale: the drawing makes room for them (it is drawn smaller, down to MIN_ART), and where
 *     even that is not enough (guideScale says -1: a large font on the small screen) Help lists the labels as rows
 *     beside the drawing instead, the focused one's button lit (HubModel).
 *
 * Like MenuView it allocates nothing while drawing: the paints and the rectangle are fields, the texts are constants,
 * and the springs' values come from the caller.
 */
final class PadArt {
    // the controls, one bit each (Row.lit, Guide.Label.control)
    static final int DPAD = 1, LSTICK = 1 << 1, RSTICK = 1 << 2, A = 1 << 3, B = 1 << 4, X = 1 << 5, Y = 1 << 6,
        L1 = 1 << 7, R1 = 1 << 8, L2 = 1 << 9, R2 = 1 << 10, SELECT = 1 << 11, START = 1 << 12, HOME = 1 << 13,
        THOR = 1 << 14, M1 = 1 << 15, M2 = 1 << 16;
    static final int FACE = A | B | X | Y, STICKS = LSTICK | RSTICK, TRIGGERS = L2 | R2, BACK = M1 | M2;
    static final int COUNT = 17;

    /** the drawing's own units: W x H, the body from BODY_TOP to BODY_BOTTOM */
    static final float W = 320, H = 206, BODY_TOP = 24, BODY_BOTTOM = 194;
    // each control's centre, by bit number (in the drawing's units)
    private static final float[] CX = { 49, 49, 271, 271, 286, 256, 271, 54, 266, 53, 267, 36, 284, 66, 160, 62, 258 };
    private static final float[] CY = { 76, 138, 138, 91, 76, 76, 61, 23, 23, 12, 12, 176, 176, 176, 172, 196, 196 };
    private static final int[] FACE_NAME = { R.string.btn_a, R.string.btn_b, R.string.btn_x, R.string.btn_y };
    /** the drawing on the Help page is never smaller than this (dp wide; the Thor at 120 dp still shows where each button
     *  is): past it the labels become rows */
    static final float MIN_ART = 120;
    private final String[] faceName = new String[4];

    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG), keyP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titleP = new Paint(Paint.ANTI_ALIAS_FLAG), subP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    // per draw: where the drawing is and how big, the colors, what is lit
    private float x0, y0, s, alpha, lf, pop;
    private int lit, litFrom;
    private int[] k;
    /** "High contrast text" (MenuView.glyphs' rule) */
    private boolean hct;
    // the Help page's layout, worked out when the labels, the room or the words change (never each frame)
    private Guide.Label[] laidOut;
    private float laidL, laidT, laidR, laidB, laidScale;
    /** per label (Guide's order): its slot's middle from the top (px), and where its second line wraps (an index in
     *  sub, or -1: one line); each side's column width; room for CAP labels a page, never grown while drawing */
    private static final int CAP = 32;
    private final float[] slotY = new float[CAP];
    private final int[] wrapAt = new int[CAP];
    private float colL, colR;

    PadArt(float dp, float sp) {
        this.dp = dp;
        Typeface medium = Typeface.create(Theme17.FAMILY_MEDIUM, Typeface.NORMAL);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        glyph.setTypeface(medium);
        keyP.setTextSize(Theme17.LABEL_MEDIUM * sp); keyP.setTypeface(medium);
        titleP.setTextSize(Theme17.LABEL_LARGE * sp); titleP.setTypeface(medium);
        subP.setTextSize(Theme17.LABEL_MEDIUM * sp); subP.setTypeface(Typeface.DEFAULT);
        for (int i = 0; i < 4; i++) faceName[i] = Str.t(FACE_NAME[i]);
    }

    void setHighContrast(boolean on) { hct = on; }

    /** a badge's half height: 10 dp, more where the font scale makes its letters taller */
    private float badgeHalf() { return Math.max(10 * dp, keyP.getTextSize() * 0.8f); }
    private float badgeW(String key) { return Math.max(20 * dp, keyP.measureText(key) + 12 * dp); }

    /**
     * The drawing's scale for the Help page in (l, t, r, b) with these labels round it, or -1 when the labels can't
     * have their room at this font scale: each side's column is as wide as its widest label (its badge, its words),
     * the drawing takes what is left (at most a third of the width, at least MIN_ART), and each label's slot is tall
     * enough for its lines.
     */
    float guideScale(Guide.Label[] labels, float l, float t, float r, float b) {
        if (labels == laidOut && l == laidL && t == laidT && r == laidR && b == laidB) return laidScale;
        laidOut = labels; laidL = l; laidT = t; laidR = r; laidB = b;
        if (labels.length > CAP) return laidScale = -1;
        // first each label on its lines (a title, a second line under it); where the columns leave the drawing too
        // little room (a large font, a long language), a second line wider than its title wraps at a space into two:
        // the column narrower, the label taller (callouts, M3's two-line list item)
        float sc = -1;
        for (int pass = 0; pass < 2 && sc <= 0; pass++) {
            colL = colR = 0;
            for (int i = 0; i < labels.length; i++) {
                final Guide.Label g = labels[i];
                final boolean run = runEnd(labels, i) - runStart(labels, i) >= 2;
                final float tw = titleP.measureText(g.title);
                wrapAt[i] = pass == 1 && !run ? wrap(g.sub, tw) : -1;
                final float sw = g.sub.isEmpty() ? 0 : wrapAt[i] < 0 ? subP.measureText(g.sub)
                    : Math.max(subP.measureText(g.sub, 0, wrapAt[i]), subP.measureText(g.sub, wrapAt[i] + 1, g.sub.length()));
                final float need = badgeW(g.key) + 8 * dp + (run ? 8 * dp + tw : Math.max(tw, sw));
                if (g.left) colL = Math.max(colL, need); else colR = Math.max(colR, need);
            }
            // (wrapped, a column is as wide as its widest label: a label that fits that width on its lines stays so)
            if (pass == 1) for (int i = 0; i < labels.length; i++) {
                final Guide.Label g = labels[i];
                if (wrapAt[i] >= 0 && badgeW(g.key) + 8 * dp + subP.measureText(g.sub) <= (g.left ? colL : colR)) wrapAt[i] = -1;
            }
            // (the drawing between the two columns: each as wide as it needs, 14 dp to the drawing, 4 dp to the edge)
            sc = Math.min(Math.min((r - l) * 0.31f / W, (b - t - 16 * dp) / H), (r - l - colL - colR - 2 * (14 * dp + 4 * dp)) / W);
            if (sc * W < MIN_ART * dp || !slots(labels, true, t, b) || !slots(labels, false, t, b)) sc = -1;
        }
        return laidScale = sc;
    }

    /** where a second line wider than its title (tw) wraps: the space that makes its wider half narrowest, or -1 */
    private int wrap(String sub, float tw) {
        if (sub.isEmpty() || subP.measureText(sub) <= tw) return -1;
        int best = -1;
        float bestW = Float.MAX_VALUE;
        for (int i = sub.indexOf(' '); i > 0; i = sub.indexOf(' ', i + 1)) {
            final float w = Math.max(subP.measureText(sub, 0, i), subP.measureText(sub, i + 1, sub.length()));
            if (w < bestW) { bestW = w; best = i; }
        }
        return best;
    }

    /** a label's height: its lines, or its badge where that is taller */
    private float labelH(Guide.Label g, int i) {
        if (g.sub.isEmpty()) return Math.max(titleP.getTextSize() * 1.2f, 2 * badgeHalf());
        return Math.max(2 * badgeHalf(), titleP.getTextSize() * 0.9f + subP.getTextSize() * 1.15f * (wrapAt[i] < 0 ? 1 : 2));
    }

    /**
     * One side's slots, top to bottom: each label's height and an equal share of what is left (2 dp at least, else
     * false); slotY gets each slot's middle. A side whose labels are all one line has equal slots, as before.
     */
    private boolean slots(Guide.Label[] labels, boolean left, float t, float b) {
        float sum = 0;
        int n = 0;
        for (int i = 0; i < labels.length; i++) if (labels[i].left == left) { sum += labelH(labels[i], i); n++; }
        if (n == 0) return true;
        final float extra = (b - t - sum) / n;
        if (extra < 2 * dp) return false;
        float y = 0;
        for (int i = 0; i < labels.length; i++) {
            if (labels[i].left != left) continue;
            final float h = labelH(labels[i], i) + extra;
            slotY[i] = y + h / 2;
            y += h;
        }
        return true;
    }

    /** the glyphs, plain or under "High contrast text" (MenuView.glyphs) */
    private void glyphs(Canvas c, String s, float x, float y, Paint p) { glyphs(c, s, 0, s.length(), x, y, p); }

    private void glyphs(Canvas c, String s, int start, int end, float x, float y, Paint p) {
        if (!hct) { c.drawText(s, start, end, x, y, p); return; }
        // (a text meant to be read, at 2/3 of its opacity or more, reads at full; a dimmed row's stays dimmed: a fade
        // still fades, faster)
        final int col = p.getColor(), alpha = Math.min(255, (col >>> 24) * 3 / 2) << 24;
        final boolean light = 0.2126f * ((col >> 16) & 0xFF) + 0.7152f * ((col >> 8) & 0xFF) + 0.0722f * (col & 0xFF) >= 128;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp, p.getTextSize() * MenuView.HCT_OUTLINE));
        p.setColor(alpha | (light ? 0x000000 : 0xFFFFFF));
        c.drawText(s, start, end, x, y, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha | (light ? 0xFFFFFF : 0x000000));
        c.drawText(s, start, end, x, y, p);
        p.setColor(col);
    }

    /**
     * Draws into (l, t, r, b). lit: the controls lit now; litFrom: those lit before the last change; lf: the fade
     * between the two (0..1, effects); pop: the same on a spatial spring (it passes 1: the newly lit control swells
     * and settles); alpha: the whole drawing's opacity. labels: null beside rows, else the Help page's (Guide).
     */
    void draw(Canvas c, int[] k, float l, float t, float r, float b, int lit, int litFrom, float lf, float pop, float alpha,
            Guide.Label[] labels) {
        this.k = k; this.lit = lit; this.litFrom = litFrom; this.lf = lf; this.pop = pop; this.alpha = alpha;
        if (labels == null) {
            // beside the rows: a card of its own, the drawing in its middle
            rect.set(l, t, r, b);
            fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGH]));
            c.drawRoundRect(rect, Theme17.CARD_REST * dp, Theme17.CARD_REST * dp, fill);
            s = Math.min((r - l - 12 * dp) / W, (b - t - 12 * dp) / H);
            x0 = (l + r) / 2 - W * s / 2;
            y0 = (t + b) / 2 - H * s / 2;
            pad(c);
            return;
        }
        // the page: the drawing in the middle, a column of labels on each side, as wide as they need
        s = guideScale(labels, l, t, r, b);
        if (s <= 0) { // (HubModel shows the labels as rows then: not reached on the Help page)
            s = MIN_ART * dp / W;
            for (int i = 0; i < Math.min(CAP, labels.length); i++) { wrapAt[i] = -1; slotY[i] = (b - t) / 2; }
        }
        // the drawing between the columns, the three together in the middle (a wider column pushes it over)
        x0 = (l + r) / 2 + (colL - colR) / 2 - W * s / 2;
        y0 = (t + b) / 2 - H * s / 2;
        stroke.setStrokeWidth(dp);
        for (int i = 0; i < Math.min(CAP, labels.length); i++) {
            final Guide.Label g = labels[i];
            final float cy = t + slotY[i];
            // a run of labels on one side that say the same ("The game's"): the words once, beside a bracket that
            // joins their badges, not once a line
            final int first = runStart(labels, i), last = runEnd(labels, i);
            final boolean run = last - first >= 2;
            final float edge = g.left ? x0 - 14 * dp : x0 + W * s + 14 * dp;
            label(c, g, i, edge, cy, l + 4 * dp, r - 4 * dp, !run);
            if (run && i == last) bracket(c, g, labels, first, last, t, edge, l + 4 * dp);
        }
        pad(c);
    }

    /** the first and the last label of the run of same-worded labels on one side that label i is in */
    private static int runStart(Guide.Label[] ls, int i) {
        int j = i;
        while (j > 0 && alike(ls[j - 1], ls[i])) j--;
        return j;
    }

    private static int runEnd(Guide.Label[] ls, int i) {
        int j = i;
        while (j < ls.length - 1 && alike(ls[j + 1], ls[i])) j++;
        return j;
    }

    private static boolean alike(Guide.Label x, Guide.Label y) {
        return x.left == y.left && x.title.equals(y.title) && x.sub.isEmpty() && y.sub.isEmpty();
    }

    /** a run's words once: a thin bracket beyond the badges of labels first..last, the title by its middle */
    private void bracket(Canvas c, Guide.Label g, Guide.Label[] ls, int first, int last, float t, float edge, float minX) {
        // (past the run's widest badge)
        float kw = 0;
        for (int j = first; j <= last; j++) kw = Math.max(kw, badgeW(ls[j].key));
        final float y0 = t + slotY[first], y1 = t + slotY[last];
        final float bx = g.left ? edge - kw - 8 * dp : edge + kw + 8 * dp, tick = 4 * dp * (g.left ? 1 : -1);
        stroke.setColor(ink(k[Theme17.OUTLINE_VARIANT]));
        c.drawLine(bx, y0, bx, y1, stroke);
        c.drawLine(bx, y0, bx + tick, y0, stroke);
        c.drawLine(bx, y1, bx + tick, y1, stroke);
        final float cy = (y0 + y1) / 2, tx = g.left ? bx - 8 * dp : bx + 8 * dp;
        titleP.setColor(ink(k[Theme17.ON_SURFACE]));
        glyphs(c, g.title, g.left ? Math.max(minX, tx - titleP.measureText(g.title)) : tx, cy + titleP.getTextSize() / 3, titleP);
    }

    /** one label: the button's badge nearest the drawing, its words beyond (words: else a bracket says them), a line
     *  from the badge to the control */
    private void label(Canvas c, Guide.Label g, int i, float edge, float cy, float minX, float maxX, boolean words) {
        final int dir = g.left ? -1 : 1;
        final float kw = badgeW(g.key), hh = badgeHalf();
        final float bx0 = g.left ? edge - kw : edge, bx1 = bx0 + kw;
        // the line: from the badge's inner side to the control (the lettered buttons need none: the letter is on them)
        if ((g.control & FACE) == 0) {
            final int bit = Integer.numberOfTrailingZeros(g.control);
            final float tx = x0 + CX[bit] * s, ty = y0 + CY[bit] * s;
            stroke.setColor(ink(k[Theme17.OUTLINE]));
            c.drawLine(g.left ? bx1 + 3 * dp : bx0 - 3 * dp, cy, tx, ty, stroke);
            fill.setColor(ink(k[Theme17.OUTLINE]));
            c.drawCircle(tx, ty, 2.5f * dp, fill);
        }
        rect.set(bx0, cy - hh, bx1, cy + hh);
        fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGHEST]));
        c.drawRoundRect(rect, hh, hh, fill);
        keyP.setColor(ink(k[Theme17.ON_SURFACE]));
        glyphs(c, g.key, (bx0 + bx1) / 2 - keyP.measureText(g.key) / 2, cy + keyP.getTextSize() * 0.36f, keyP);
        if (!words) return;
        final float tx = g.left ? bx0 - 8 * dp : bx1 + 8 * dp;
        final boolean two = !g.sub.isEmpty();
        // (two lines: the title's baseline a little above the middle, the second line's under it, both by their sizes;
        // a wrapped second line: the three lines' block centred on the badge)
        final int wa = wrapAt[i];
        final float up = wa < 0 ? 0 : 0.575f * subP.getTextSize();
        final float ty = two ? cy - 0.1f * titleP.getTextSize() - up : cy + titleP.getTextSize() / 3;
        titleP.setColor(ink(k[Theme17.ON_SURFACE]));
        glyphs(c, g.title, 0, g.title.length(), g.left ? Math.max(minX, tx - titleP.measureText(g.title)) : tx, ty, titleP);
        if (two) {
            subP.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
            final int end1 = wa < 0 ? g.sub.length() : wa;
            final float sy = cy + 0.95f * subP.getTextSize() - up;
            glyphs(c, g.sub, 0, end1, g.left ? Math.max(minX, tx - subP.measureText(g.sub, 0, end1)) : tx, sy, subP);
            if (wa >= 0) glyphs(c, g.sub, wa + 1, g.sub.length(),
                g.left ? Math.max(minX, tx - subP.measureText(g.sub, wa + 1, g.sub.length())) : tx, sy + 1.15f * subP.getTextSize(), subP);
        }
    }

    private int ink(int color) { return Theme17.alpha(color, alpha); }

    /** how lit a control is: 1 lit, 0 not, between while the light moves */
    private float on(int bit) {
        final boolean now = (lit & bit) != 0, was = (litFrom & bit) != 0;
        return now ? (was ? 1 : lf) : was ? 1 - lf : 0;
    }

    /** a lit control's size: a newly lit one swells past its size and settles (the spatial spring) */
    private float size(int bit) {
        final boolean now = (lit & bit) != 0, was = (litFrom & bit) != 0;
        return 1 + 0.12f * (now ? (was ? 1 : pop) : was ? 1 - Math.min(1f, pop) : 0);
    }

    private float px(float x) { return x0 + x * s; }
    private float py(float y) { return y0 + y * s; }

    private void box(float l, float t, float r, float b) { rect.set(px(l), py(t), px(r), py(b)); }

    /** a control's fill: a dark well at rest, primary lit; its glow first */
    private int tone(Canvas c, int bit, float cx, float cy, float radius) {
        final float f = on(bit);
        if (f > 0.004f) {
            fill.setColor(Theme17.alpha(k[Theme17.PRIMARY], alpha * 0.22f * f));
            c.drawCircle(px(cx), py(cy), radius * 1.55f * s * size(bit), fill);
        }
        return ink(Theme17.blend(k[Theme17.SURFACE_CONTAINER_LOW], k[Theme17.PRIMARY], f));
    }

    private void pad(Canvas c) {
        final float line = Math.max(dp, 1.6f * s);
        stroke.setStrokeWidth(line);
        // behind the body: the triggers, then the shoulder buttons, and the back buttons under the bottom edge
        slab(c, L2, 30, 2, 76, 30, 9);
        slab(c, R2, 244, 2, 290, 30, 9);
        slab(c, L1, 14, 12, 94, 40, 11);
        slab(c, R1, 226, 12, 306, 40, 11);
        slab(c, M1, 40, 176, 84, 204, 8);
        slab(c, M2, 236, 176, 280, 204, 8);
        // the body and the bottom screen
        box(0, BODY_TOP, W, BODY_BOTTOM);
        fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGHEST]));
        c.drawRoundRect(rect, 28 * s, 28 * s, fill);
        stroke.setColor(ink(k[Theme17.OUTLINE]));
        c.drawRoundRect(rect, 28 * s, 28 * s, stroke);
        box(98, 42, 222, 150);
        fill.setColor(ink(k[Theme17.SURFACE_DIM]));
        c.drawRoundRect(rect, 7 * s, 7 * s, fill);
        stroke.setColor(ink(k[Theme17.OUTLINE_VARIANT]));
        c.drawRoundRect(rect, 7 * s, 7 * s, stroke);

        // the d-pad: a cross
        final float dz = size(DPAD);
        int col = tone(c, DPAD, CX[0], CY[0], 22);
        fill.setColor(col);
        stroke.setColor(ink(Theme17.blend(k[Theme17.OUTLINE], k[Theme17.PRIMARY], on(DPAD))));
        rect.set(px(CX[0]) - 7 * s * dz, py(CY[0]) - 21 * s * dz, px(CX[0]) + 7 * s * dz, py(CY[0]) + 21 * s * dz);
        c.drawRoundRect(rect, 3 * s, 3 * s, fill);
        c.drawRoundRect(rect, 3 * s, 3 * s, stroke);
        rect.set(px(CX[0]) - 21 * s * dz, py(CY[0]) - 7 * s * dz, px(CX[0]) + 21 * s * dz, py(CY[0]) + 7 * s * dz);
        c.drawRoundRect(rect, 3 * s, 3 * s, fill);
        c.drawRoundRect(rect, 3 * s, 3 * s, stroke);
        rect.set(px(CX[0]) - 7 * s * dz + line / 2, py(CY[0]) - 21 * s * dz + line / 2, px(CX[0]) + 7 * s * dz - line / 2, py(CY[0]) + 21 * s * dz - line / 2);
        c.drawRoundRect(rect, 3 * s, 3 * s, fill); // (the cross's middle: one shape, not two outlines crossing)

        stick(c, LSTICK, 1);
        stick(c, RSTICK, 2);
        for (int i = 0; i < 4; i++) round(c, A << i, 3 + i, 9.5f, faceName[i]);
        pill(c, SELECT, 11, 9, 4.5f);
        pill(c, START, 12, 9, 4.5f);
        round(c, HOME, 13, 6, null);
        pill(c, THOR, 14, 13, 5);
    }

    /** a button behind the body's edge: only its outer part shows */
    private void slab(Canvas c, int bit, float l, float t, float r, float b, float radius) {
        final int col = tone(c, bit, (l + r) / 2, t < 100 ? t + 8 : b - 8, 20);
        box(l, t, r, b);
        fill.setColor(col);
        c.drawRoundRect(rect, radius * s, radius * s, fill);
        stroke.setColor(ink(Theme17.blend(k[Theme17.OUTLINE], k[Theme17.PRIMARY], on(bit))));
        c.drawRoundRect(rect, radius * s, radius * s, stroke);
    }

    private void stick(Canvas c, int bit, int i) {
        final float cx = px(CX[i]), cy = py(CY[i]), z = size(bit), f = on(bit);
        fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_LOW]));
        c.drawCircle(cx, cy, 19 * s, fill);
        stroke.setColor(ink(k[Theme17.OUTLINE]));
        c.drawCircle(cx, cy, 19 * s, stroke);
        if (f > 0.004f) {
            fill.setColor(Theme17.alpha(k[Theme17.PRIMARY], alpha * 0.22f * f));
            c.drawCircle(cx, cy, 27 * s * z, fill);
        }
        fill.setColor(ink(Theme17.blend(k[Theme17.SURFACE_CONTAINER], k[Theme17.PRIMARY], f)));
        c.drawCircle(cx, cy, 13 * s * z, fill);
        stroke.setColor(ink(Theme17.blend(k[Theme17.OUTLINE], k[Theme17.PRIMARY], f)));
        c.drawCircle(cx, cy, 13 * s * z, stroke);
    }

    private void round(Canvas c, int bit, int i, float radius, String name) {
        final float cx = px(CX[i]), cy = py(CY[i]), z = size(bit), f = on(bit);
        fill.setColor(tone(c, bit, CX[i], CY[i], radius));
        c.drawCircle(cx, cy, radius * s * z, fill);
        stroke.setColor(ink(Theme17.blend(k[Theme17.OUTLINE], k[Theme17.PRIMARY], f)));
        c.drawCircle(cx, cy, radius * s * z, stroke);
        if (name == null || radius * s < 7 * dp) return; // (too small to read: the shape alone)
        glyph.setTextSize(radius * s * 1.15f);
        glyph.setColor(ink(Theme17.blend(k[Theme17.ON_SURFACE_VARIANT], k[Theme17.ON_PRIMARY], f)));
        glyphs(c, name, cx - glyph.measureText(name) / 2, cy + glyph.getTextSize() * 0.36f, glyph);
    }

    private void pill(Canvas c, int bit, int i, float hw, float hh) {
        final float z = size(bit), f = on(bit);
        final int col = tone(c, bit, CX[i], CY[i], hw);
        rect.set(px(CX[i]) - hw * s * z, py(CY[i]) - hh * s * z, px(CX[i]) + hw * s * z, py(CY[i]) + hh * s * z);
        fill.setColor(col);
        c.drawRoundRect(rect, hh * s * z, hh * s * z, fill);
        stroke.setColor(ink(Theme17.blend(k[Theme17.OUTLINE], k[Theme17.PRIMARY], f)));
        c.drawRoundRect(rect, hh * s * z, hh * s * z, stroke);
    }
}
