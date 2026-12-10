package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

/**
 * The first run's pages on one screen (docs/gaming-lineage/firstrun.md), drawn with the launcher's own kit (Draw,
 * Tokens, Shapes, Spring): at the left the HypnOS mark, the step, the page's title and what it is for over a large
 * shape that morphs into another with each page; at the right the page's rows in a container; at the foot the pad's
 * hints and the Skip button every page has. Pad and touch both: up and down (L1 and R1 a screenful), A, B back a page,
 * Y skip; a tap on a row, on Skip, on Back; a drag scrolls the rows.
 *
 * Motion is Material 3 Expressive springs only, stepped in onDraw: the focus pill follows the focus and squeezes when
 * pressed, the rows scroll, a page's content slides in from the side it comes from, the step's pill widens, the shape
 * morphs. Frames are asked for only while one of them moves (a busy row's indicator counts as moving). Nothing is
 * allocated per frame: the text is cut and wrapped when the model's version changes (sync(), from input and from the
 * activity), never in onDraw.
 */
public final class FirstRunView extends View {
    static final float MARGIN = 48, LEFT_W = 352, ROW_H = 56, ROW_GAP = 4, PAD = 12, FOOT = 72, PILL_H = 40, SHAPE_R = 164;
    /** the most the page's title grows with the font (a display size: Android's own scaling grows large type less) */
    static final float HERO_FONT_MAX = 1.35f;
    /**
     * The font scale (the system's, 0.85 to 2.0) and what it lays out (dp): at 1 the constants above; a larger font
     * grows the rows, the foot and Skip's pill with their words, widens the left column (the list gives it room: its
     * rows are short) and starts the page's words higher, so a page's words still fit above the foot at 2.0
     */
    final float fs;
    private final float rowH, foot, leftW, pillH, wordsTop;

    /**
     * The focused erase row: Material's error container and its ink (dark scheme; the error palette is the same
     * whatever the wallpaper's colours), not a grey tint of the error colour
     */
    static final int ERROR_CONTAINER = 0xFF93000A, ON_ERROR_CONTAINER = 0xFFFFDAD6;
    static int dangerFill(Tokens t) { return ERROR_CONTAINER; }
    private static final int MAX_LINES = 5;

    final Draw d;
    private final FirstRun m;
    private int seen = -1, seenPage = -1;
    private long lastFrame;
    private boolean dirty = true;       // something changed since the last frame drawn
    private float time;                 // seconds of animation, for the busy indicator

    // text, made in sync() (and what the rows were then: the page going is drawn from it)
    private String[] label = new String[0], value = new String[0];
    private int[] levels = new int[0];
    private int rowsShown, focusShown = -1;
    private boolean dangerShown;
    private final String[] body = new String[MAX_LINES];
    private int bodyLines;
    private String skip = "", step = "", title = "";
    /** the role TalkBack reads for a choice among several */
    private static final String RADIO = "android.widget.RadioButton";
    private float skipW;

    // motion
    private final Spring focusY = new Spring(0, Tokens.SPATIAL_FAST), scroll = new Spring(0, Tokens.SPATIAL_DEFAULT),
        slide = new Spring(0, Tokens.SPATIAL_DEFAULT), in = new Spring(0, Tokens.EFFECTS_DEFAULT),
        press = new Spring(0, Tokens.SPATIAL_FAST), enter = new Spring(0, Tokens.EFFECTS_SLOW),
        shapeT = new Spring(0, Tokens.EFFECTS_SLOW), skipTone = new Spring(0, Tokens.EFFECTS_DEFAULT);
    private final Spring[] dot = new Spring[FirstRun.PAGES];
    // the page before, going (a page change crossfades, never a frame with neither): its words and rows as they were,
    // fading out (out: effects, fast) and sliding the other way while the new page comes in under it
    private final Spring out = new Spring(0, Tokens.EFFECTS_FAST);
    private String oldStep = "", oldTitle = "";
    private final String[] oldBody = new String[MAX_LINES];
    private String[] oldLabel = new String[0], oldValue = new String[0];
    private int[] oldLevel = new int[0];
    private int oldLines, oldRows, oldFocus = -1, oldDir = 1;
    private float oldScroll, oldFocusY;
    private boolean oldDanger;
    // the rows changing on a page (the networks coming, one joined moving to the top, Wi-Fi off): each row's identity
    // (keys), where each was (from: its index before, -1 new), the new ones' order (newAt, for their stagger), the
    // rows that went (oldGoing, drawn fading from the kept arrays above); oldWords: the page's words are going too
    private String[] keys = new String[0];
    private int[] from = new int[0], newAt = new int[0];
    private boolean[] oldGoing = new boolean[0];
    private boolean oldWords;
    // a page change overtaking the one before: the page going fades from how opaque it is drawn and from where it is
    // slid to (oldFrom, oldOff, in 40dp); the page coming back, if it was the one going, starts from how it is drawn
    private float oldFrom = 1f, oldOff = 0f, backFrom = 0f, backOff = 0f;
    private int oldPage = -1;
    /** the focused row is moving to its new place (reorder) and the focus pill goes with it, not ahead of it */
    private boolean pillRides;
    /** where the focus pill and the focused row were last drawn (px; the checks ask) */
    float pillDrawnY, rowDrawnY;

    /** where row i is drawn, in rows (host checks: a reorder in flight) */
    float rowAt(int i) { return i < from.length && from[i] >= 0 ? i + (fromPos[i] - i) * (1f - reorder.value) : i; }
    private int newCount;
    private float rowsT = 10f;		// seconds since the rows changed (the new ones' stagger)
    /** reorders and the container's height: as fast as the spatial default, critically damped (rows never cross) */
    static final float[] SETTLE = { 1f, Tokens.SPATIAL_DEFAULT[1] };
    static final float ROW_STAGGER = 0.035f;
    private final Spring reorder = new Spring(1, SETTLE).precision(0.0005f), boxB = new Spring(0, SETTLE), thumbIn = new Spring(0, Tokens.EFFECTS_DEFAULT);
    private boolean boxPlaced;
    /** where each row was drawn when the rows changed, in rows (a reorder in flight goes on from there, no jump) */
    private float[] fromPos = new float[0];
    // (the reorder before this one, read while from/fromPos are written again)
    private int[] fromWas = new int[0];
    private float[] fromPosWas = new float[0];
    // a row that stays but says something else ("Open" to "Connecting", the erase asked): its words before (swapLabel,
    // swapValue) and what was at its end (swapTrail: TRAIL_*) fade through to the new on the swap spring; a switch's
    // thumb slides across on it
    private final Spring swap = new Spring(1, Tokens.EFFECTS_DEFAULT);
    private String[] swapLabel = new String[0], swapValue = new String[0], prevLabel = new String[0], prevValue = new String[0];
    private int[] trail = new int[0], swapTrail = new int[0], prevTrail = new int[0];
    private boolean[] swapping = new boolean[0];
    static final int TRAIL_NONE = 0, TRAIL_BUSY = 1, TRAIL_FAILED = 2, TRAIL_OFF = 3, TRAIL_ON = 4, TRAIL_TICK = 5, TRAIL_CHEVRON = 6;
    /** the focus pill's tone: 0 the primary container, 1 the error container (on the erase row), on an effects spring */
    private final Spring danger = new Spring(0, Tokens.EFFECTS_DEFAULT);
    /** the foot: A's disc lit (1) or grey, B's word Cancel (1) or Back */
    private final Spring aTone = new Spring(1, Tokens.EFFECTS_DEFAULT), cancelT = new Spring(0, Tokens.EFFECTS_DEFAULT);

    /** the rows' container from clear to solid: a list that goes on past its box fades out at that edge */
    private final android.graphics.Paint edge;
    static final float EDGE = 32;

    // touch
    private float downX, downY, downScroll;
    private boolean dragging, downInList;
    // the hit boxes of the foot's two buttons (px), set while drawing
    private float skipL, skipR, backL, backR;

    public FirstRunView(Context c, Tokens t, float density, FirstRun model) { this(c, t, density, 1f, model); }

    /**
     * Whether a configuration change needs the view made again (its sizes are worked out from the density and the font
     * scale when it is made): a new density (Display size) or font scale; a language, a direction, night mode do not.
     * The model keeps every state: the new view shows the same page, row and scroll.
     */
    public static boolean remake(FirstRunView v, float density, float fontScale) {
        return Math.abs(v.d.dp - density) > 1e-3f || Math.abs(v.fs - Math.max(0.5f, fontScale)) > 1e-3f;
    }

    /** fontScale: the system's (Configuration.fontScale) */
    public FirstRunView(Context c, Tokens t, float density, float fontScale, FirstRun model) {
        super(c);
        fs = Math.max(0.5f, fontScale);
        float g = Math.max(0f, Math.min(1f, fs - 1f));
        rowH = ROW_H + 16 * g;
        foot = FOOT + 16 * g;
        leftW = LEFT_W + 128 * g;
        pillH = PILL_H + 16 * g;
        wordsTop = 168 - 48 * g;
        d = new Draw(t, density, fs);
        words();
        nodes = new Nodes(this, nodeHost);
        a11yRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        a11yRing.setStyle(Paint.Style.STROKE);
        a11yRing.setStrokeWidth(Tokens.FOCUS_OUTLINE * density);
        a11yRing.setColor(t.onSurface);
        m = model;
        edge = Draw.gradient(0, 1, new int[] { Draw.withAlpha(t.surfaceContainerLow, 0f), t.surfaceContainerLow }, new float[] { 0f, 1f });
        for (int i = 0; i < dot.length; i++) dot[i] = new Spring(i == m.page() ? 1 : 0, Tokens.SPATIAL_DEFAULT);
        shapeT.snap(shapeAt(m.page()));
        enter.to(1);
        setFocusable(true);
        setFocusableInTouchMode(true);
        sync();
    }

    // ---- the words (strings_firstrun.xml, strings.xml): when the view is made and on a configuration change (never in
    // onDraw); the buttons' names are the hardware's
    private String wProduct, wChoose, wSelect, wBack, wCancel, wDone, bA, bB, bY, kA, kB, kY;

    /**
     * The system's High contrast text (Draw.say): read with the words and whenever the window has the focus again (the
     * setting is changed on another screen, and changing it is no configuration change).
     */
    private void highText() {
        boolean h = Lang.highTextContrast(getContext());
        if (h != d.highContrast) { d.highContrast = h; invalidate(); }
    }
    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) highText();
    }


    /** right to left (Lang.rtl; with the words): the page drawn mirrored (Draw.mirror), touches with it */
    private boolean rtl;

    private void words() {
        android.content.res.Resources r = getResources();
        highText();
        rtl = Lang.rtl(getContext());
        wProduct = r.getString(R.string.product_name);
        wChoose = r.getString(R.string.firstrun_choose);
        wSelect = r.getString(R.string.action_select);
        wBack = r.getString(R.string.action_back);
        wCancel = r.getString(R.string.action_cancel);
        wDone = r.getString(R.string.firstrun_step_done);
        bA = r.getString(R.string.button_a); bB = r.getString(R.string.button_b); bY = r.getString(R.string.button_y);
        kA = r.getString(R.string.key_enter); kB = r.getString(R.string.key_esc); kY = r.getString(R.string.key_ctrl_d);
        modeNames();
    }

    /** "Step 2 of 4", the locale's numbers */
    private String stepWords(int page, int of) {
        return getResources().getString(R.string.firstrun_step, Lang.number(getContext(), page), Lang.number(getContext(), of));
    }

    /** a new language (or layout direction): the words again, the model's rows too, laid out again (outside onDraw) */
    @Override protected void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        words();
        m.relabel();
        changed();
    }

    /** the model changed (the activity's reports): the text is laid out again and a frame drawn */
    public void changed() { sync(); dirty = true; invalidate(); nodes.padMoved(); nodes.changed(); nodes.pane(m.title()); }

    // ---- accessibility: the page as TalkBack sees it (Nodes): its title (a heading, the step), its words, the list of
    // its rows (a switch, a choice, an action, a fact; each row's value its state) and those in the list's view, then
    // Back and Skip (or Next, Finish). The pad's focus is the row it is on; TalkBack's follows it, and the reverse.
    private final Nodes nodes;
    private final Paint a11yRing;
    private static final int N_TITLE = 0, N_BODY = 1, N_LIST = 2, N_ROWS = 3;

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }
    @Override public boolean dispatchHoverEvent(MotionEvent e) { return nodes.hover(e) || super.dispatchHoverEvent(e); }
    Nodes nodes() { return nodes; }

    // the rows in the list's view (by its scroll's target: they hold still while it moves): the first, how many
    // (a time zone list of 489 is 489 rows, not 489 nodes)
    private int rowFirst() { return Math.max(0, Math.min(m.rows() - 1, (int) ((scroll.target - PAD * d.dp) / rowPitch()))); }
    private int rowCount() { return Math.max(0, Math.min(m.rows() - rowFirst(), (int) Math.ceil((listB() - listT()) / rowPitch()) + 1)); }
    private int nBack() { return backL >= 0 ? N_ROWS + rowCount() : -1; }
    private int nSkip() { return N_ROWS + rowCount() + (backL >= 0 ? 1 : 0); }

    private final Nodes.Host nodeHost = new Nodes.Host() {
        @Override public int nodeCount() { return getWidth() == 0 || m.finished() ? 0 : nSkip() + 1; }

        @Override public void bounds(int id, Rect r) {
            where(id, r);
            // (right to left: the box as drawn, mirrored about the middle)
            if (rtl) { int w = getWidth(), l = r.left; r.left = w - r.right; r.right = w - l; }
        }

        private void where(int id, Rect r) {
            float dp = d.dp, l = MARGIN * dp, lw = leftW * dp, h = getHeight();
            if (id == N_TITLE) r.set(Math.round(l), Math.round(titleBase() - titleSize() * d.sp * 1.1f), Math.round(l + lw), Math.round(titleBase() + 10 * dp));
            else if (id == N_BODY) r.set(Math.round(l), Math.round(bodyBase() - bodyPitch()), Math.round(l + lw), Math.round(Math.min(h - foot * dp, dotsTop())));
            else if (id == N_LIST) r.set(Math.round(listL()), Math.round(listT()), Math.round(listR()), Math.round(listB()));
            else if (id == nBack()) { r.set(Math.round(backL), Math.round(h - foot * dp), Math.round(backR), Math.round(h)); Nodes.atLeast(r, Math.round(48 * dp)); }
            else if (id == nSkip()) {
                float fy = h - foot * dp / 2;
                r.set(Math.round(skipL), Math.round(fy - pillH * dp / 2), Math.round(skipR), Math.round(fy + pillH * dp / 2));
                Nodes.atLeast(r, Math.round(48 * dp));
            } else {
                int i = rowFirst() + id - N_ROWS;
                float y = listT() + PAD * dp + i * rowPitch() - scroll.value;
                // (clipped to the list's box; under 48 dp left of it: not shown)
                r.set(Math.round(listL()), Math.round(Math.max(y, listT())), Math.round(listR()), Math.round(Math.min(y + rowH * dp, listB())));
                if (r.bottom - r.top < 48 * dp) r.set(0, 0, 0, 0);
            }
        }

        @Override public void node(int id, Nodes.Node n) {
            bounds(id, n.r);
            if (id == N_TITLE) { n.text = m.title(); n.state = stepWords(m.page() + 1, FirstRun.PAGES); n.flags = Nodes.HEADING; }
            else if (id == N_BODY) n.text = m.body();
            else if (id == N_LIST) {
                n.role = Nodes.LIST; n.text = m.title(); n.rows = m.rows(); n.cols = 1;
                if (scroll.target < maxScroll() - 1) n.flags |= Nodes.SCROLL_FORWARD;
                if (scroll.target > 1) n.flags |= Nodes.SCROLL_BACKWARD;
            } else if (id == nBack()) { n.role = Nodes.BUTTON; n.text = m.asking() ? wCancel : wBack; n.flags = Nodes.CLICK; }
            else if (id == nSkip()) { n.role = Nodes.BUTTON; n.text = m.skipLabel(); n.flags = Nodes.CLICK; }
            else {
                int i = rowFirst() + id - N_ROWS;
                FirstRun.Row r = m.row(i);
                n.parent = N_LIST; n.row = i; n.col = 0;
                n.text = r.label;
                android.content.res.Resources res = getResources();
                String v = r.busy ? (r.value.isEmpty() ? res.getString(R.string.firstrun_working) : r.value) : r.value;
                n.state = v == null || v.isEmpty() ? null : v;
                if (r.level >= 0) {
                    String sig = res.getString(R.string.firstrun_signal, Lang.number(getContext(), r.level), Lang.number(getContext(), 4));
                    n.state = n.state == null ? sig : res.getString(R.string.firstrun_state_and_signal, n.state, sig);
                }
                n.flags = Nodes.FOCUS | (i == m.focus() ? Nodes.SELECTED : 0) | (r.enabled ? 0 : Nodes.DISABLED);
                switch (r.kind) {
                    case FirstRun.TOGGLE: n.role = Nodes.SWITCH; n.flags |= Nodes.CLICK | Nodes.CHECKABLE | (r.checked ? Nodes.CHECKED : 0); break;
                    case FirstRun.PICK: n.role = RADIO; n.flags |= Nodes.CLICK | Nodes.CHECKABLE | (r.checked ? Nodes.CHECKED : 0); break;
                    case FirstRun.INFO: n.role = Nodes.TEXT; break;
                    default: n.role = Nodes.BUTTON; n.flags |= Nodes.CLICK;
                }
            }
        }

        @Override public int nodeAt(float x, float y) {
            Rect r = new Rect();
            for (int id = nodeCount() - 1; id >= 0; id--) {
                if (id == N_LIST) continue;
                bounds(id, r);
                if (x >= r.left && x < r.right && y >= r.top && y < r.bottom) return id;
            }
            return Nodes.HOST;
        }

        @Override public int padFocus() {
            int k = m.focus() - rowFirst();
            return m.focus() < 0 || m.finished() || k < 0 || k >= rowCount() ? Nodes.HOST : N_ROWS + k;
        }

        @Override public boolean act(int id, int action, float value) {
            boolean click = action == AccessibilityNodeInfo.ACTION_CLICK;
            if (id == nBack()) { if (!click) return false; m.back(); changed(); return true; }
            if (id == nSkip()) { if (!click) return false; m.skip(); changed(); return true; }
            if (id == N_LIST) {
                if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) m.move(screenful());
                else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) m.move(-screenful());
                else return false;
                changed();
                return true;
            }
            int i = rowFirst() + id - N_ROWS;
            if (id < N_ROWS || i >= m.rows()) return false;
            if (action == AccessibilityNodeInfo.ACTION_FOCUS) { m.move(i - m.focus()); changed(); return true; }
            if (!click) return false;
            if (m.tap(i)) squeeze();
            changed();
            return true;
        }
    };

    /** the loading shapes' clock at which a page's shape has settled (one shape per page) */
    private static float shapeAt(int page) { return (page + 0.999f) * Tokens.MORPH_MS / 1000f; }

    // ---- layout (px) ------------------------------------------------------------------------------------------------
    private float listL() { return (MARGIN + leftW + 32) * d.dp; }
    private float listR() { return getWidth() - MARGIN * d.dp; }
    private float listT() { return MARGIN * d.dp; }
    private float listB() { return getHeight() - (foot + 16) * d.dp; }
    private float rowPitch() { return (rowH + ROW_GAP) * d.dp; }
    /** the page's words (px): the title's baseline, the body's first, the body's line pitch, the steps' dots' top */
    private float titleBase() { return (wordsTop + 16 + 36 * Math.min(fs, HERO_FONT_MAX)) * d.dp; }
    private float bodyBase() { return titleBase() + 16 * d.dp + 24 * d.sp; }
    private float bodyPitch() { return (8 + 16 * fs) * d.dp; }
    private float dotsTop() { return bodyBase() + bodyMax() * bodyPitch(); }
    /** how many lines of the body fit above the steps' dots and the foot (MAX_LINES at most) */
    private int bodyMax() {
        int n = (int) ((getHeight() - (foot + 24) * d.dp - bodyBase()) / bodyPitch());
        return Math.max(1, Math.min(MAX_LINES, n));
    }
    /** the title's size, for Draw.label (which scales by the font): DISPLAY_SMALL grown at most HERO_FONT_MAX */
    private float titleSize() { return Tokens.DISPLAY_SMALL * Math.min(fs, HERO_FONT_MAX) / fs; }
    private float content() { return m.rows() * rowPitch() - ROW_GAP * d.dp + 2 * PAD * d.dp; }
    private float maxScroll() { return Math.max(0, content() - (listB() - listT())); }
    /** how many rows a screenful is (L1/R1) */
    int screenful() { return Math.max(1, (int) ((listB() - listT() - 2 * PAD * d.dp) / rowPitch()) - 1); }

    /** the text of the page as it is now: cut and wrapped once per change, and the springs' targets */
    private void sync() {
        if (getWidth() == 0) return;
        boolean pageChanged = seenPage != m.page();
        if (seen == m.version && !pageChanged) { aim(false); dangerTo(); return; }
        seen = m.version;
        if (pageChanged && seenPage >= 0) {
            // (the page going back to is the one still going: it comes in from how it is drawn, not from nothing)
            float g = oldWords ? out.value * oldFrom : 0f;
            boolean back = oldWords && oldPage == m.page() && g > 0.004f;
            backFrom = back ? g : 0f;
            backOff = back ? oldOff - oldDir * (1f - out.value) : 0f;
            keepOld();
        }
        int n = m.rows();
        // each row by what it is: where it was before, or new
        String[] nk = new String[n];
        // (a row is what it is for: its id and argument (the network, the zone), not its words, which may change in place)
        for (int i = 0; i < n; i++) {
            FirstRun.Row r = m.row(i);
            String k = r.id + "\u0000" + (r.arg != null ? r.arg : "");
            for (int j = 0; j < i; j++) if (k.equals(nk[j])) { k = k + "\u0000" + i; break; }
            nk[i] = k;
        }
        if (from.length < n) {
            // (grown keeping what is there: a reorder in flight reads where its rows were coming from)
            int had = from.length;
            from = java.util.Arrays.copyOf(from, n + 8); fromPos = java.util.Arrays.copyOf(fromPos, n + 8); newAt = new int[n + 8];
            for (int i = had; i < from.length; i++) from[i] = -1;
        }
        // the same rows as before (the focus moved, a value changed): they go on as they were moving
        boolean same = !pageChanged && seenPage >= 0 && java.util.Arrays.equals(nk, keys);
        if (same && pillRides && m.focus() != focusShown) {
            // the focus moved off the row it rode: the pill goes on from where it is drawn
            int of = focusShown;
            // (from where it is drawn, keeping its speed: Spring.to keeps the velocity; value moved, target unchanged)
            if (of >= 0 && of < from.length && from[of] >= 0) focusY.value += (fromPos[of] - of) * rowPitch() * (1f - reorder.value);
            pillRides = false;
        }
        if (!same && !pageChanged && seenPage >= 0) {
            newCount = 0;
            boolean moved = false;
            float r0 = 1f - reorder.value, rv = reorder.velocity;
            if (fromWas.length < from.length) { fromWas = new int[from.length]; fromPosWas = new float[from.length]; }
            System.arraycopy(from, 0, fromWas, 0, from.length);
            System.arraycopy(fromPos, 0, fromPosWas, 0, from.length);
            float num = 0f, den = 0f;
            for (int i = 0; i < n; i++) {
                int was = -1;
                for (int j = 0; j < keys.length && was < 0; j++) if (nk[i].equals(keys[j])) was = j;
                // (where it is drawn now: a reorder still in flight goes on from there, not from its row's old index)
                boolean flying = was >= 0 && was < fromWas.length && fromWas[was] >= 0;
                float pos = flying ? was + (fromPosWas[was] - was) * r0 : was;
                // (and at the speed it is drawn moving: the new reorder starts with the speed that fits them best)
                float speed = flying ? (was - fromPosWas[was]) * rv : 0f;
                num += speed * (i - pos);
                den += (i - pos) * (i - pos);
                from[i] = was;
                fromPos[i] = pos;
                if (was < 0) newAt[i] = newCount++;
                moved |= was != i || Math.abs(pos - i) > 0.001f;
            }
            keepGone(nk);
            if (moved) { reorder.snap(0); reorder.velocity = den > 1e-6f ? Math.max(0f, num / den) : 0f; reorder.to(1); }
            // the focused row moved with the focus on it (the network joined goes first): the pill rides on it
            int nf = m.focus();
            pillRides = moved && nf >= 0 && from[nf] >= 0 && from[nf] != nf && from[nf] == focusShown;
            if (newCount > 0) rowsT = 0f;
        } else if (!same) {
            newCount = 0;
            for (int i = 0; i < n; i++) { from[i] = i; fromPos[i] = i; }
        }
        // what each row said and showed at its end before (a row that stays and changes them fades through)
        int had = Math.min(rowsShown, label.length);
        if (prevLabel.length < had) { prevLabel = new String[had + 8]; prevValue = new String[had + 8]; prevTrail = new int[had + 8]; }
        for (int i = 0; i < had; i++) { prevLabel[i] = label[i]; prevValue[i] = value[i]; prevTrail[i] = trail[i]; }
        keys = nk;
        if (label.length < n) {
            label = new String[n + 8]; value = new String[n + 8]; levels = new int[n + 8]; trail = new int[n + 8];
            swapLabel = new String[n + 8]; swapValue = new String[n + 8]; swapTrail = new int[n + 8]; swapping = new boolean[n + 8];
        }
        rowsShown = n;
        focusShown = m.focus();
        dangerShown = focusShown >= 0 && m.row(focusShown).kind == FirstRun.DANGER;
        float w = listR() - listL() - 2 * PAD * d.dp - 2 * 20 * d.dp;
        for (int i = 0; i < n; i++) {
            FirstRun.Row r = m.row(i);
            d.text.setTypeface(d.medium);
            d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
            // (the name comes first: the value gives way to it, down to a quarter of the row, so a long network's
            // name stays readable at a large font instead of both being cut to a letter)
            float room = w - 56 * d.dp - (r.level >= 0 ? 36 * d.dp : 0), vMax = w * 0.45f;
            if (r.value != null && !r.value.isEmpty()) {
                d.text.setTextSize(Tokens.TITLE_MEDIUM * d.sp);
                float lw = d.text.measureText(r.label == null ? "" : r.label);
                d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
                vMax = Math.min(vMax, Math.max(room * 0.25f, room - lw - 16 * d.dp));
            }
            value[i] = d.cut(r.value, vMax);
            // (a value cut to a letter or two says nothing: it goes, and its room is the name's; the row's end, a
            // tick or a busy mark, still shows its state, and the node read aloud has the value whole)
            if (value[i].endsWith("…") && value[i].length() < 5) value[i] = "";
            float vw = value[i].isEmpty() ? 0 : d.text.measureText(value[i]) + 16 * d.dp;
            d.text.setTextSize(Tokens.TITLE_MEDIUM * d.sp);
            label[i] = d.cut(r.label, room - vw);
            levels[i] = r.level;
            trail[i] = trailOf(r);
        }
        // the rows that stay and say or show something else: a fade through on the swap spring (a page change: none)
        boolean anySwap = false;
        for (int i = 0; i < n; i++) {
            int j = pageChanged || seenPage < 0 ? -1 : same ? i : i < from.length ? from[i] : -1;
            boolean sw = j >= 0 && j < had && (!label[i].equals(prevLabel[j]) || !value[i].equals(prevValue[j]) || trail[i] != prevTrail[j]);
            if (sw) {
                // (a swap still in flight on this row: it goes on from the words shown most)
                boolean wasSwapping = swap.value < 1f && j < swapping.length && swapping[j];
                swapLabel[i] = wasSwapping && swap.value < 0.5f ? swapLabel[j] : prevLabel[j];
                swapValue[i] = wasSwapping && swap.value < 0.5f ? swapValue[j] : prevValue[j];
                swapTrail[i] = wasSwapping && swap.value < 0.5f ? swapTrail[j] : prevTrail[j];
            }
            anySwap |= sw;
        }
        if (anySwap) {
            for (int i = 0; i < n; i++) {
                int j = pageChanged ? -1 : same ? i : i < from.length ? from[i] : -1;
                swapping[i] = j >= 0 && j < had && (!label[i].equals(prevLabel[j]) || !value[i].equals(prevValue[j]) || trail[i] != prevTrail[j]);
            }
            swap.snap(0);
            swap.to(1);
        } else if (pageChanged || n != had) {
            for (int i = 0; i < n; i++) swapping[i] = false;
            swap.snap(1);
        }
        wrap(m.body(), leftW * d.dp);
        d.text.setTypeface(d.medium);
        d.text.setTextSize(titleSize() * d.sp);
        title = d.cut(m.title(), leftW * d.dp);
        skip = m.skipLabel();
        skipW = d.width(skip, Tokens.LABEL_LARGE, d.medium);
        step = m.page() < FirstRun.DONE ? stepWords(m.page() + 1, FirstRun.DONE) : wDone;
        if (pageChanged) {
            boolean first = seenPage < 0;
            seenPage = m.page();
            for (int i = 0; i < dot.length; i++) dot[i].to(i == seenPage ? 1 : 0);
            shapeT.to(shapeAt(seenPage));
            if (!first) {
                slide.snap(backFrom > 0f ? backOff : m.direction);
                slide.to(0);
                in.snap(backFrom);
            }
            in.to(1);
            aim(true);
            pillRides = false;
            danger.snap(dangerShown ? 1 : 0);
        } else {
            aim(false);
            if (pillRides) focusY.snap(focusY.target);
        }
        skipTone.to(m.done() || m.page() == FirstRun.DONE ? 1 : 0);
        dangerTo();
        // the container holds its rows (no empty box under one row), its height on a spring
        float box = Math.min(listB(), listT() + content());
        if (!boxPlaced) { boxB.snap(box); boxPlaced = true; } else boxB.to(box);
        thumbIn.to(maxScroll() > 0 ? 1 : 0);
    }

    /** the tones go to the focused row's: the pill's (the error container on the erase row), the foot's A and B */
    private void dangerTo() {
        int f = m.focus();
        FirstRun.Row r = f >= 0 && f < m.rows() ? m.row(f) : null;
        danger.to(r != null && r.kind == FirstRun.DANGER ? 1 : 0);
        aTone.to(r != null && r.enabled && !r.busy ? 1 : 0);
        cancelT.to(m.asking() ? 1 : 0);
    }

    /** the rows that went from the page (their names as they were), kept to be drawn fading where they were */
    private void keepGone(String[] nk) {
        int n = Math.min(label.length, rowsShown);
        boolean any = false;
        if (oldGoing.length < n) oldGoing = new boolean[n + 8];
        for (int j = 0; j < n; j++) {
            boolean stays = false;
            for (int i = 0; i < nk.length && !stays; i++) stays = j < keys.length && nk[i].equals(keys[j]);
            oldGoing[j] = !stays;
            any |= !stays;
        }
        if (!any) return;
        if (oldLabel.length < n) { oldLabel = new String[n + 8]; oldValue = new String[n + 8]; oldLevel = new int[n + 8]; }
        for (int i = 0; i < n; i++) { oldLabel[i] = label[i]; oldValue[i] = value[i]; oldLevel[i] = levels[i]; }
        oldRows = n;
        oldFocus = -1;
        oldWords = false;
        oldScroll = scroll.value;
        oldDir = 0;
        oldFrom = 1f;
        oldOff = 0f;
        out.snap(1);
        out.to(0);
    }

    /** the page shown until now, kept to be drawn going (before its text is made again for the new page) */
    private void keepOld() {
        // (how it is drawn now: its fade in, held back while the one before it still goes)
        oldFrom = Math.min(1f, in.value * through(oldWords ? out.value * oldFrom : 0f));
        oldOff = slide.value;
        oldPage = seenPage;
        oldWords = true;
        if (oldGoing.length < rowsShown) oldGoing = new boolean[rowsShown + 8];
        for (int i = 0; i < rowsShown; i++) oldGoing[i] = true;
        oldStep = step;
        oldTitle = title;
        oldLines = bodyLines;
        System.arraycopy(body, 0, oldBody, 0, MAX_LINES);
        int n = Math.min(label.length, rowsShown);
        if (oldLabel.length < n) { oldLabel = new String[n + 8]; oldValue = new String[n + 8]; oldLevel = new int[n + 8]; }
        for (int i = 0; i < n; i++) { oldLabel[i] = label[i]; oldValue[i] = value[i]; oldLevel[i] = levels[i]; }
        oldRows = n;
        oldFocus = focusShown;
        oldDanger = dangerShown;
        oldScroll = scroll.value;
        oldFocusY = focusY.value;
        oldDir = m.direction;
        out.snap(1);
        out.to(0);
    }

    /** the focus pill and the scroll go to the focused row; jump: without moving there (a new page) */
    private void aim(boolean jump) {
        int f = Math.max(0, m.focus());
        float y = PAD * d.dp + f * rowPitch();
        float view = listB() - listT(), s = scroll.target;
        float lead = rowPitch();        // (a row beyond the focus stays in view, so the list reads as longer)
        if (y - lead < s) s = y - lead;
        if (y + rowH * d.dp + lead > s + view) s = y + rowH * d.dp + lead - view;
        s = Math.max(0, Math.min(maxScroll(), s));
        if (jump) { focusY.snap(y); scroll.snap(s); } else { focusY.to(y); scroll.to(s); }
    }

    /**
     * The foot with a kind of input's names (a: Select's, b: Back's, y: Skip's; null: none, a mouse's foot), at
     * d.fade; boxes: this is the one drawn for now (Back's and Skip's hit boxes are its)
     */
    private void drawFoot(Canvas c, float r, String a, String b, String y, boolean boxes) {
        if (d.fade <= 0.004f && !boxes) return;
        float dp = d.dp, sp = d.sp, h = getHeight(), e = d.fade;
        Tokens t = d.t;
        float fy = h - foot * dp / 2 - 4 * dp, hx = MARGIN * dp;
        if (a != null) hx += d.updown(c, wChoose, hx, fy) + 24 * dp;
        // (A on a row that is working or dimmed does nothing: its disc goes grey; B takes an erase question back)
        // (A's disc goes grey on a row it can't act on, and B's word between Back and Cancel, each on an effects
        // spring: never a colour or a word cut in a frame)
        if (a != null) {
            float aw = d.button(c, a, hx, fy, 24 * sp, Draw.mix(t.surfaceContainerHighest, t.primary, aTone.value),
                Draw.mix(t.onSurface, t.onPrimary, aTone.value));
            d.label(c, wSelect, hx + aw + 8 * dp, fy + 5 * sp, Tokens.LABEL_LARGE, d.medium, t.onSurface);
            hx += aw + 8 * dp + d.width(wSelect, Tokens.LABEL_LARGE, d.medium) + 24 * dp;
        }
        if (m.page() > 0 || m.asking()) {
            float bl = hx - 12 * dp;
            // (a mouse: Back's word alone, a button with the pointer's state layer)
            if (hov == HOVER_BACK && hoverIn.value > 0.004f && boxes) {
                float bwAll = (b != null ? glyphW(b) + 8 * dp : 0) + d.width(cancelT.value > 0.5f ? wCancel : wBack, Tokens.LABEL_LARGE, d.medium);
                d.fade = e * hoverIn.value;
                d.round(c, bl, fy - pillH * dp / 2, hx + bwAll + 12 * dp, fy + pillH * dp / 2, Tokens.PILL, Draw.withAlpha(t.onSurface, HOVER));
                d.fade = e;
            }
            float bw = b != null ? d.button(c, b, hx, fy, 24 * sp, t.surfaceContainerHighest, t.onSurface) + 8 * dp : 0, k = cancelT.value;
            float wx = hx + bw;
            if (k < 0.999f) { d.fade = e * Math.max(0f, 1f - k / SWAP_OUT); d.label(c, wBack, wx, fy + 5 * sp, Tokens.LABEL_LARGE, d.medium, t.onSurface); }
            if (k > 0.001f) { d.fade = e * Math.max(0f, Math.min(1f, (k - SWAP_IN) / (1f - SWAP_IN))); d.label(c, wCancel, wx, fy + 5 * sp, Tokens.LABEL_LARGE, d.medium, t.onSurface); }
            d.fade = e;
            hx += bw + d.width(k > 0.5f ? wCancel : wBack, Tokens.LABEL_LARGE, d.medium) + 24 * dp;
            if (boxes) { backL = bl; backR = hx - 12 * dp; }
        } else if (boxes) backL = backR = -1;
        float yw = y == null ? 0 : glyphW(y) + 8 * dp;
        float bw = skipW + yw + 2 * 20 * dp, sl = r - bw;
        if (boxes) { skipR = r; skipL = sl; }
        float tone = skipTone.value;
        d.round(c, sl, fy - pillH * dp / 2, r, fy + pillH * dp / 2, Tokens.PILL, Draw.mix(t.secondaryContainer, t.primary, tone));
        int on = Draw.mix(t.onSecondaryContainer, t.onPrimary, tone);
        if (hov == HOVER_SKIP && hoverIn.value > 0.004f && boxes) {
            d.fade = e * hoverIn.value;
            d.round(c, sl, fy - pillH * dp / 2, r, fy + pillH * dp / 2, Tokens.PILL, Draw.withAlpha(on, HOVER));
            d.fade = e;
        }
        // (with High contrast text the key's disc stays nearer the pill's tone: its letter keeps 7:1)
        if (y != null) d.button(c, y, sl + 20 * dp, fy, 24 * sp, Draw.withAlpha(on, d.highContrast ? Tokens.HIGH_TEXT_DISC : 0.16f), on);
        d.label(c, skip, sl + 20 * dp + yw, fy + 5 * sp, Tokens.LABEL_LARGE, d.medium, on);
    }

    /** a key's disc or pill as d.button draws it at 24 sp (px wide) */
    private float glyphW(String name) { return name.length() > 1 ? d.width(name, Tokens.LABEL_MEDIUM, d.medium) + 14 * d.dp : 24 * d.sp; }

    private void wrap(String s, float width) {
        d.text.setTypeface(d.regular);
        d.text.setTextSize(Tokens.BODY_LARGE * d.sp);
        bodyLines = 0;
        String rest = s;
        int max = bodyMax();
        while (!rest.isEmpty() && bodyLines < max) {
            if (d.text.measureText(rest) <= width) { body[bodyLines++] = rest; break; }
            int n = Math.max(1, d.text.breakText(rest, true, width, null));
            int space = rest.lastIndexOf(' ', n);
            int at = space > 0 ? space : n;
            boolean last = bodyLines == max - 1;
            body[bodyLines++] = last ? d.cut(rest, width) : rest.substring(0, at).trim();
            rest = rest.substring(at).trim();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        seen = -1;
        sync();
        aim(true);
    }

    // ---- input -------------------------------------------------------------------------------------------------------
    private static final int KEY_MENU = 82, KEY_L2 = 104, KEY_R2 = 105;

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        kindCheck();
        // a keyboard (Input): Tab and Shift+Tab down and up the rows, Home and End the first and the last, Space and
        // Enter as A, Esc as B, Ctrl+D (the launcher's Y) and the menu key (the pad's START) skip; the rest as the pad's
        int meta = e == null ? 0 : e.getMetaState(), mods = meta & (Input.META_CTRL_ON | Input.META_ALT_ON | Input.META_META_ON);
        if (code == Input.KEYCODE_TAB && mods == 0) { m.move((meta & Input.META_SHIFT_ON) != 0 ? -1 : 1); changed(); return true; }
        if ((code == Input.KEYCODE_MOVE_HOME || code == Input.KEYCODE_MOVE_END) && (mods & ~Input.META_CTRL_ON) == 0) {
            m.move(code == Input.KEYCODE_MOVE_END ? m.rows() : -m.rows());
            changed();
            return true;
        }
        if (code == KEY_MENU && mods == 0) { if (e == null || e.getRepeatCount() == 0) skip(); return true; }
        if (e != null) code = Input.pad(code, meta, rtl);
        // (a controller that sends its analog triggers as keys too: its axis left alone from now on)
        if (e != null && (code == KEY_L2 || code == KEY_R2)) (code == KEY_L2 ? trigL : trigR).keyed(e.getDeviceId());
        boolean took = true;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: m.move(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: m.move(1); break;
            case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_PAGE_UP: m.move(-screenful()); break;
            case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_BUTTON_R2: case KeyEvent.KEYCODE_PAGE_DOWN: m.move(screenful()); break;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if ((e == null || e.getRepeatCount() == 0) && m.press()) squeeze();
                break;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (e == null || e.getRepeatCount() == 0) m.back();
                break;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (e == null || e.getRepeatCount() == 0) m.skip();
                break;
            default: took = false;
        }
        if (took) changed();
        return took;
    }

    // ---- every kind of input (Input; docs/gaming-lineage/firstrun.md, Input) ------------------------------------------
    // The foot names the keys of what is in use: the pad's buttons (the pad, touch), a keyboard's (Enter, Esc, Ctrl+D),
    // or none while a mouse is used (its clicks need none: Back and Skip stay, their glyphs go). A change of kind
    // crossfades the foot: the one before fades out where it was as the new one fades in.
    static final int MODE_PAD = 0, MODE_KEYS = 1, MODE_NONE = 2;
    private int hintMode = MODE_PAD, kindSeen = -1, prevMode = MODE_PAD;
    private String nA, nB, nY;
    private final Spring footIn = new Spring(1, Tokens.EFFECTS_DEFAULT);
    private final Input.Trigger trigL = new Input.Trigger(KEY_L2), trigR = new Input.Trigger(KEY_R2);
    // the pointer: the row under it (or Back, Skip) gets a state layer (onSurface at 8%), not the pad's focus
    static final int HOVER_NONE = -1, HOVER_BACK = -2, HOVER_SKIP = -3;
    static final float HOVER = 0.08f, WHEEL_DP = 64;
    private int hov = HOVER_NONE;
    private final Spring hoverIn = new Spring(0, Tokens.EFFECTS_FAST);

    int hintMode() { return hintMode; }
    float footShown() { return footIn.value; }
    /** what the pointer is over (the checks ask): a row's index, HOVER_BACK, HOVER_SKIP or HOVER_NONE */
    int hovered() { return hov; }
    float scrolled() { return scroll.value; }
    /** a row's middle on the screen as drawn now (px, unmirrored), the list's x for the pointer, Skip's and Back's middle */
    float rowMid(int i) { return listT() + PAD * d.dp + i * rowPitch() - scroll.value + rowH * d.dp / 2; }
    float listX() { return listL() + 40 * d.dp; }
    float skipMid() { return (skipL + skipR) / 2; }
    float backMid() { return backL < 0 ? Float.NaN : (backL + backR) / 2; }
    float footMid() { return getHeight() - foot * d.dp / 2 - 4 * d.dp; }

    private void modeNames() {
        nA = hintMode == MODE_PAD ? bA : hintMode == MODE_KEYS ? kA : null;
        nB = hintMode == MODE_PAD ? bB : hintMode == MODE_KEYS ? kB : null;
        nY = hintMode == MODE_PAD ? bY : hintMode == MODE_KEYS ? kY : null;
    }
    private String nameA(int mode) { return mode == MODE_PAD ? bA : mode == MODE_KEYS ? kA : null; }
    private String nameB(int mode) { return mode == MODE_PAD ? bB : mode == MODE_KEYS ? kB : null; }
    private String nameY(int mode) { return mode == MODE_PAD ? bY : mode == MODE_KEYS ? kY : null; }

    /** Input.kind may have changed: the foot follows it, crossfading (from the input handlers, never while drawing) */
    void kindCheck() {
        if (kindSeen == Input.changes) return;
        kindSeen = Input.changes;
        int k = Input.kind, mode = k == Input.KEYS ? MODE_KEYS : k == Input.MOUSE ? MODE_NONE : MODE_PAD;
        if (mode == hintMode) return;
        prevMode = hintMode;
        hintMode = mode;
        modeNames();
        footIn.snap(0);
        footIn.to(1);
        if (mode != MODE_NONE) hoverTo(HOVER_NONE);
        invalidate();
    }

    /** what is at x, y (layout px, unmirrored): a row, Back, Skip, or HOVER_NONE */
    private int hit(float x, float y) {
        if (x >= listL() && x <= listR() && y >= listT() && y <= listB()) {
            float in = y - listT() + scroll.value - PAD * d.dp;
            int i = (int) Math.floor(in / rowPitch());
            return in >= 0 && i < m.rows() && in - i * rowPitch() <= rowH * d.dp ? i : HOVER_NONE;
        }
        if (y < getHeight() - foot * d.dp) return HOVER_NONE;
        if (x >= skipL && x <= skipR) return HOVER_SKIP;
        if (backL >= 0 && x >= backL && x <= backR) return HOVER_BACK;
        return HOVER_NONE;
    }

    private void hoverTo(int h) {
        if (h == hov) return;
        hov = h;
        hoverIn.snap(0);
        if (h != HOVER_NONE) hoverIn.to(1);
        invalidate();
    }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        if (!Input.pointer(e.getSource())) return super.onHoverEvent(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_EXIT) { hoverTo(HOVER_NONE); return true; }
        if (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) {
            if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f))) kindCheck();
            hoverTo(hit(rtl ? getWidth() - e.getX() : e.getX(), e.getY()));
            return true;
        }
        return super.onHoverEvent(e);
    }

    /** a hand over what a click acts on */
    @Override
    public android.view.PointerIcon onResolvePointerIcon(MotionEvent e, int pointer) {
        if (hit(rtl ? getWidth() - e.getX() : e.getX(), e.getY()) != HOVER_NONE)
            return android.view.PointerIcon.getSystemIcon(getContext(), android.view.PointerIcon.TYPE_HAND);
        return super.onResolvePointerIcon(e, pointer);
    }

    /**
     * The wheel and a trackpad's two fingers scroll the rows on their spring (WHEEL_DP a notch); a controller's analog
     * triggers past half way are L2 and R2 (a screenful), never twice with their keys; its sticks are Android's (D-pad
     * keys with repeat).
     */
    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        int src = e.getSource();
        if (Input.joystick(src)) {
            float l = Input.trigger(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)),
                    r = Input.trigger(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
            int dl = trigL.update(e.getDeviceId(), l), dr = trigR.update(e.getDeviceId(), r);
            if (dl != 0 || dr != 0) { Input.seen(Input.PAD); kindCheck(); }
            if (dl == 1) onKeyDown(KEY_L2, null);
            if (dr == 1) onKeyDown(KEY_R2, null);
            return false;
        }
        if (!Input.pointer(src) || e.getActionMasked() != Input.ACTION_SCROLL) return super.onGenericMotionEvent(e);
        if (Input.seen(Input.kindOfMotion(src, e.getToolType(0), 0f))) kindCheck();
        float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
        scroll.to(Math.max(0, Math.min(maxScroll(), scroll.target - v * WHEEL_DP * d.dp)));
        invalidate();
        return true;
    }

    /** Skip from a key the view does not know by its code (Start: the activity's) */
    public void skip() { m.skip(); changed(); }

    /** the pill squeezes in and springs back out (both on the spring: never a step to the squeezed size) */
    private void squeeze() { press.to(1); }
    /** how far a row's words have gone over to the new (1: no swap on; the checks ask), the pill's error tone */
    float swapShown() { return swap.value; }
    float dangerShown() { return danger.value; }
    /** how far the pill is squeezed now (0..1; the checks ask) */
    float pressShown() { return press.value; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = rtl ? getWidth() - e.getX() : e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f))) kindCheck();
                downX = x; downY = y; downScroll = scroll.target; dragging = false;
                downInList = x >= listL() && x <= listR() && y >= listT() && y <= listB();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!downInList) return true;
                if (!dragging && Math.abs(y - downY) > 12 * d.dp) dragging = true;
                if (dragging) {
                    scroll.snap(Math.max(0, Math.min(maxScroll(), downScroll - (y - downY))));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) { dragging = false; return true; }
                if (Math.abs(x - downX) > 16 * d.dp || Math.abs(y - downY) > 16 * d.dp) return true;
                if (downInList) {
                    float in = y - listT() + scroll.value - PAD * d.dp;
                    int i = (int) Math.floor(in / rowPitch());
                    if (in >= 0 && i < m.rows() && in - i * rowPitch() <= rowH * d.dp && m.tap(i)) squeeze();
                } else if (y >= getHeight() - foot * d.dp) {
                    if (x >= skipL && x <= skipR) m.skip();
                    else if (x >= backL && x <= backR) m.back();
                }
                changed();
                return true;
            default:
                return false;
        }
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------
    @Override
    protected void onDraw(Canvas c) {
        if (!rtl) { paint(c); return; }
        // right to left: the page mirrored about the middle, its words the right way round (Draw.mirror)
        int save = c.save();
        c.scale(-1f, 1f, getWidth() / 2f, 0f);
        d.mirrored = true;
        paint(c);
        d.mirrored = false;
        c.restoreToCount(save);
    }

    private void paint(Canvas c) {
        dirty = false;
        long now = SystemClock.elapsedRealtimeNanos();
        float dt = lastFrame == 0 ? 0 : (now - lastFrame) / 1e9f;
        lastFrame = now;
        boolean moving = focusY.step(dt) | scroll.step(dt) | slide.step(dt) | in.step(dt) | press.step(dt) | enter.step(dt)
            | shapeT.step(dt) | skipTone.step(dt) | out.step(dt) | reorder.step(dt) | boxB.step(dt) | thumbIn.step(dt)
            | swap.step(dt) | danger.step(dt) | aTone.step(dt) | cancelT.step(dt) | footIn.step(dt) | hoverIn.step(dt);
        if (press.target == 1 && press.value >= 0.8f) { press.to(0); moving = true; }	// (the squeeze's bottom: it springs back out)
        if (newCount > 0 && rowsT < newCount * ROW_STAGGER + 0.5f) {
            rowsT += dt / Math.max(0.01f, Spring.durationScale <= 0 ? 1f : Spring.durationScale);
            if (Spring.durationScale <= 0) rowsT = 10f;
            moving = true;
        }
        for (int i = 0; i < dot.length; i++) moving |= dot[i].step(dt);
        Tokens t = d.t;
        float dp = d.dp, w = getWidth(), h = getHeight();
        float e = enter.value;

        // the ground: black at first (the launcher fades under it), then the surface
        c.drawColor(Draw.mix(0xFF000000, t.surface, e));
        d.fade = e;

        // the shape: one per page, morphing on (Material's loading shapes, held still at each page's)
        // (whole above the foot: its lobes never reach the hints or the screen's edge)
        float sx = (MARGIN + 200) * dp, sy = h - (foot + 24 + SHAPE_R) * dp, sp = d.sp;
        d.loading(c, shapeT.value, sx, sy, SHAPE_R * dp, Draw.mix(t.surface, t.primaryContainer, 0.55f));

        // the mark and the name
        d.mark(c, (MARGIN + 16) * dp, (MARGIN + 16) * dp, 16 * dp);
        d.label(c, wProduct, (MARGIN + 44) * dp, (MARGIN + 23) * dp, Tokens.TITLE_LARGE, d.medium, t.onSurface);

        // the page going: its words fade out fast, sliding away the other way; the new one's come in as they go (a fade
        // through: the new page waits for the old to be mostly gone, so text never sits over text at like strength)
        float gone = out.value, g = gone * oldFrom, come = in.value * through(oldWords ? g : 0f);
        if (g > 0.004f && oldWords) {
            float o = (oldOff - oldDir * (1f - gone)) * 40 * dp;
            d.fade = e * g;
            float ty = wordsTop * dp;
            d.label(c, oldStep, MARGIN * dp + o, ty, Tokens.LABEL_LARGE, d.medium, t.primary);
            d.label(c, oldTitle, MARGIN * dp + o, titleBase(), titleSize(), d.medium, t.onSurface);
            for (int i = 0; i < oldLines; i++)
                d.label(c, oldBody[i], MARGIN * dp + o, bodyBase() + i * bodyPitch(), Tokens.BODY_LARGE, d.regular, t.onSurfaceVariant);
        }
        // the page's words slide in with the page
        float off = slide.value * 40 * dp;
        d.fade = e * come;
        float ty = wordsTop * dp;
        d.label(c, step, MARGIN * dp + off, ty, Tokens.LABEL_LARGE, d.medium, t.primary);
        d.label(c, title, MARGIN * dp + off, titleBase(), titleSize(), d.medium, t.onSurface);
        for (int i = 0; i < bodyLines; i++)
            d.label(c, body[i], MARGIN * dp + off, bodyBase() + i * bodyPitch(), Tokens.BODY_LARGE, d.regular, t.onSurfaceVariant);
        d.fade = e;

        // the steps: a pill for the page, dots for the others (four: "You're set" is not a step, all four done there)
        float dx = MARGIN * dp, dy = dotsTop();
        for (int i = 0; i < FirstRun.DONE; i++) {
            float dw = (8 + 24 * dot[i].value) * dp;
            d.round(c, dx, dy, dx + Math.max(8 * dp, dw), dy + 8 * dp, Tokens.PILL,
                Draw.mix(i < m.page() ? t.primary : t.outlineVariant, t.primary, Math.max(0, Math.min(1, dot[i].value))));
            dx += Math.max(8 * dp, dw) + 8 * dp;
        }

        // the rows
        float l = listL(), r = listR(), top = listT(), bottom = Math.max(top + 2 * Tokens.CONTAINER * dp, boxB.value);
        d.round(c, l, top, r, bottom, Tokens.CONTAINER * dp, t.surfaceContainerLow);
        int save = c.save();
        // (a list longer than its box: its rows end at the box's padding, where they fade out; not in its corners)
        boolean longer = maxScroll() > 0;
        c.clipRect(l, longer ? top + PAD * dp : top, r, longer ? bottom - PAD * dp : bottom);
        if (g > 0.004f && oldRows > 0) {
            // the rows going: as they were (their focus pill, names and values), fading and sliding away
            float ob = top - oldScroll + (oldOff - oldDir * (1f - gone)) * 40 * dp * 0.6f;
            d.fade = e * g;
            if (oldFocus >= 0 && oldWords)
                d.round(c, l + PAD * dp, ob + oldFocusY, r - PAD * dp, ob + oldFocusY + rowH * dp, Tokens.CORNER_LARGE_INCREASED * dp,
                    oldDanger ? dangerFill(t) : t.primaryContainer);
            for (int i = 0; i < oldRows; i++) {
                if (!oldGoing[i]) continue;
                float ry = ob + PAD * dp + i * rowPitch();
                if (ry > bottom || ry + rowH * dp < top) continue;
                boolean foc = i == oldFocus;
                float cy = ry + rowH * dp / 2, x = l + PAD * dp + 20 * dp, rx = r - PAD * dp - 20 * dp;
                int fi = oldDanger ? ON_ERROR_CONTAINER : t.onPrimaryContainer;
                int ink = foc ? fi : t.onSurface, soft = foc ? fi : t.onSurfaceVariant;
                if (oldLevel[i] >= 0) { d.wifi(c, x + 11 * dp, cy + 9 * dp, 22 * dp, Math.min(3, oldLevel[i]), ink); x += 36 * dp; }
                d.label(c, oldLabel[i], x, cy + 5.5f * sp, Tokens.TITLE_MEDIUM, d.medium, ink);
                if (!oldValue[i].isEmpty())
                    d.label(c, oldValue[i], rx - 36 * dp - d.width(oldValue[i], Tokens.LABEL_LARGE, d.medium), cy + 5 * sp, Tokens.LABEL_LARGE, d.medium, soft);
            }
        }
        float base = top - scroll.value + off * 0.6f;
        d.fade = e * come;
        int f = m.focus();
        int n = m.rows();
        boolean busy = false;
        // where the pill is (the rows' ink follows it)
        if (f >= 0) {
            float py = base + focusY.value;
            if (pillRides && f < from.length && from[f] >= 0) py += (fromPos[f] - f) * rowPitch() * (1f - reorder.value);
            pillDrawnY = py;
        }
        // the pointer's row: its state layer, under the pill
        if (hov >= 0 && hov < n && hoverIn.value > 0.004f) {
            float hy = base + PAD * dp + hov * rowPitch();
            d.fade = e * come * hoverIn.value;
            d.round(c, l + PAD * dp, hy, r - PAD * dp, hy + rowH * dp, Tokens.CORNER_LARGE_INCREASED * dp, Draw.withAlpha(t.onSurface, HOVER));
            d.fade = e * come;
        }
        // the other rows first, then the pill and its row over them: a row moving past others (the network joined going
        // first) passes over them, its pill hiding what it passes, never text through text
        for (int k = 0; k <= n; k++) {
            int i = k < n ? (k < f || f < 0 ? k : k + 1) : f;
            if (i >= n || i < 0) continue;
            if (i == f) {
                float sq = press.value * (1 - Tokens.PRESS_SCALE) * (r - l) / 2;
                float fy = pillDrawnY;
                d.fade = e * come;
                d.round(c, l + PAD * dp + sq, fy + sq * 0.2f, r - PAD * dp - sq, fy + rowH * dp - sq * 0.2f, Tokens.CORNER_LARGE_INCREASED * dp,
                    Draw.mix(t.primaryContainer, dangerFill(t), danger.value));
            }
            float ry = base + PAD * dp + i * rowPitch(), rowA = 1f;
            // a row that moved (one joined goes first): from where it was drawn; a new one: in, one after another
            if (i < from.length && from[i] >= 0) ry += (fromPos[i] - i) * rowPitch() * (1f - reorder.value);
            else if (i < from.length) {
                rowA = Spring.at(rowsT - newAt[i] * ROW_STAGGER, Tokens.EFFECTS_DEFAULT);
                ry += (1f - rowA) * 12 * dp;
            }
            if (i == f) rowDrawnY = ry;
            if (ry > bottom || ry + rowH * dp < top || rowA <= 0.004f) continue;
            float a = e * come * rowA;
            d.fade = a;
            FirstRun.Row row = m.row(i);
            // the ink follows the pill: a row's words take the pill's ink as much as the pill covers the row (the pill
            // gliding from one row to the next carries its ink along, never a colour switched ahead of it)
            float cover = f < 0 ? 0f : Math.max(0f, Math.min(1f, 1f - Math.abs(pillDrawnY - ry) / rowPitch()));
            boolean danger = row.kind == FirstRun.DANGER;
            int focInk = Draw.mix(t.onPrimaryContainer, ON_ERROR_CONTAINER, this.danger.value);
            int ink = !row.enabled ? Draw.withAlpha(t.onSurface, 0.38f) : Draw.mix(danger ? t.error : t.onSurface, focInk, cover);
            int soft = !row.enabled ? Draw.withAlpha(t.onSurface, 0.38f) : Draw.mix(row.failed ? t.error : t.onSurfaceVariant, focInk, cover);
            float cy = ry + rowH * dp / 2, x = l + PAD * dp + 20 * dp, rx = r - PAD * dp - 20 * dp;
            if (row.level >= 0) {
                d.wifi(c, x + 11 * dp, cy + 9 * dp, 22 * dp, Math.min(3, row.level), ink);
                x += 36 * dp;
            }
            // what it said before and what it says now: a fade through (the old out first, the new in after it)
            boolean sw = i < swapping.length && swapping[i] && swap.value < 1f;
            float p = swap.value, outA = sw ? Math.max(0f, 1f - p / SWAP_OUT) : 0f, inA = sw ? Math.max(0f, Math.min(1f, (p - SWAP_IN) / (1f - SWAP_IN))) : 1f;
            boolean labelSw = sw && !label[i].equals(swapLabel[i]), valueSw = sw && !value[i].equals(swapValue[i]);
            boolean thumb = sw && (trail[i] == TRAIL_ON || trail[i] == TRAIL_OFF) && (swapTrail[i] == TRAIL_ON || swapTrail[i] == TRAIL_OFF);
            boolean trailSw = sw && !thumb && trail[i] != swapTrail[i];
            if (labelSw && outA > 0.004f) { d.fade = a * outA; d.label(c, swapLabel[i], x, cy + 5.5f * sp, Tokens.TITLE_MEDIUM, d.medium, ink); }
            d.fade = a * (labelSw ? inA : 1f);
            d.label(c, label[i], x, cy + 5.5f * sp, Tokens.TITLE_MEDIUM, d.medium, ink);
            float vx = rx;
            if (trailSw && outA > 0.004f) {
                d.fade = a * outA;
                float ox = rx - trailW(swapTrail[i]);
                trail(c, swapTrail[i], 1f, rx, cy, ink, soft, cover);
                if (valueSw) {
                    d.label(c, swapValue[i], ox - d.width(swapValue[i], Tokens.LABEL_LARGE, d.medium), cy + 5 * sp, Tokens.LABEL_LARGE, d.medium, soft);
                }
            }
            d.fade = a * (trailSw ? inA : 1f);
            if (trail[i] == TRAIL_BUSY) busy = true;
            trail(c, trail[i], thumb ? (trail[i] == TRAIL_ON ? p : 1f - p) : trail[i] == TRAIL_ON ? 1f : 0f, rx, cy, ink, soft, cover);
            vx = rx - trailW(trail[i]);
            if (valueSw && !trailSw && outA > 0.004f) {
                d.fade = a * outA;
                d.label(c, swapValue[i], vx - d.width(swapValue[i], Tokens.LABEL_LARGE, d.medium), cy + 5 * sp, Tokens.LABEL_LARGE, d.medium, soft);
            }
            d.fade = a * (valueSw ? inA : 1f);
            if (!value[i].isEmpty())
                d.label(c, value[i], vx - d.width(value[i], Tokens.LABEL_LARGE, d.medium), cy + 5 * sp, Tokens.LABEL_LARGE, d.medium, soft);
        }
        d.fade = e;
        if (longer) {
            // (each edge as strong as there is list beyond it, up to EDGE dp: none at the list's own ends)
            float max = maxScroll(), fl = l + PAD * dp, fr = r - PAD * dp, fh = EDGE * dp;
            float below = Math.max(0f, Math.min(1f, (max - scroll.value) / fh)), above = Math.max(0f, Math.min(1f, scroll.value / fh));
            if (below > 0.004f) { edge.setAlpha(Math.round(255 * e * below)); d.unit(c, edge, fl, bottom - PAD * dp - fh, fr, bottom - PAD * dp); }
            if (above > 0.004f) { edge.setAlpha(Math.round(255 * e * above)); d.unit(c, edge, fl, top + PAD * dp + fh, fr, top + PAD * dp); }
        }
        c.restoreToCount(save);
        // more rows than fit: a thumb at the container's right
        float max = maxScroll();
        if (max > 0 && thumbIn.value > 0.004f) {
            // (it comes and goes with the rows that make the list longer than its box)
            d.fade = e * Math.min(1f, thumbIn.value);
            float track = bottom - top - 2 * Tokens.CONTAINER * dp, th = Math.max(24 * dp, track * (bottom - top) / content());
            float y0 = top + Tokens.CONTAINER * dp + (track - th) * Math.max(0, Math.min(1, scroll.value / max));
            d.round(c, r - 8 * dp, y0, r - 4 * dp, y0 + th, Tokens.PILL, t.outlineVariant);
            d.fade = e;
        }

        // the foot: what the pad (or the keyboard) does, and the Skip button every page has; the kind of input changed:
        // the one before fades out where it was as the new one fades in (the buttons' boxes are the new one's)
        float k = Math.max(0f, Math.min(1f, footIn.value));
        if (k < 1f) { d.fade = e * (1f - k); drawFoot(c, r, nameA(prevMode), nameB(prevMode), nameY(prevMode), false); }
        d.fade = e * k;
        drawFoot(c, r, nA, nB, nY, true);
        d.fade = 1f;

        if (busy) time += dt / Math.max(0.01f, Spring.durationScale <= 0 ? 1f : Spring.durationScale);
        // TalkBack's focus where the pad's is not (the title, the words, Back, Skip): its own ring
        // (its boxes are the screen's, mirrored already: drawn in the screen's terms)
        int unflip = c.save();
        if (rtl) c.scale(-1f, 1f, getWidth() / 2f, 0f);
        nodes.drawRing(c, a11yRing, 4 * d.dp, Tokens.CORNER_LARGE * d.dp);
        c.restoreToCount(unflip);
        if (moving || busy) postInvalidateOnAnimation(); else lastFrame = 0;
    }

    /** a row's swap: the old words are gone by SWAP_OUT of it, the new come from SWAP_IN (a fade through) */
    static final float SWAP_OUT = 0.45f, SWAP_IN = 0.3f;

    /** what is drawn at a row's end */
    private static int trailOf(FirstRun.Row r) {
        if (r.busy) return TRAIL_BUSY;
        if (r.failed) return TRAIL_FAILED;
        if (r.kind == FirstRun.TOGGLE) return r.checked ? TRAIL_ON : TRAIL_OFF;
        if (r.checked) return TRAIL_TICK;
        if (r.kind == FirstRun.ACTION || r.kind == FirstRun.DANGER) return TRAIL_CHEVRON;
        return TRAIL_NONE;
    }

    /** how much room a row's end takes from its right (px, the gap before the value included) */
    private float trailW(int kind) {
        float dp = d.dp;
        switch (kind) {
            case TRAIL_BUSY: case TRAIL_FAILED: case TRAIL_TICK: return 36 * dp;
            case TRAIL_ON: case TRAIL_OFF: return 52 * dp + 12 * dp;
            case TRAIL_CHEVRON: return 24 * dp;
            default: return 0;
        }
    }

    /** a row's end at rx (its right), centred on cy: the busy indicator, the error mark, a switch (on: 0..1), a tick, a chevron */
    private void trail(Canvas c, int kind, float on, float rx, float cy, int ink, int soft, float cover) {
        Tokens t = d.t;
        float dp = d.dp;
        switch (kind) {
            case TRAIL_BUSY:
                d.loading(c, time, rx - 12 * dp, cy, 12 * dp, Draw.mix(t.primary, t.onPrimaryContainer, cover));
                break;
            case TRAIL_FAILED:
                // an error mark: a disc with "!" (the value beside it says what went wrong; A tries again)
                d.fill.setColor(d.f(t.error));
                c.drawCircle(rx - 12 * dp, cy, 12 * dp, d.fill);
                d.line.setStrokeWidth(2.4f * dp);
                d.line.setColor(d.f(t.surface));
                c.drawLine(rx - 12 * dp, cy - 6 * dp, rx - 12 * dp, cy + 1.5f * dp, d.line);
                c.drawLine(rx - 12 * dp, cy + 5 * dp, rx - 12 * dp, cy + 5.4f * dp, d.line);
                break;
            case TRAIL_ON: case TRAIL_OFF: {
                // a switch: the track filling with primary, its outline going, the thumb sliding across and growing
                float tw = 52 * dp, th = 32 * dp;
                d.round(c, rx - tw, cy - th / 2, rx, cy + th / 2, Tokens.PILL, Draw.mix(t.surfaceContainerHighest, t.primary, on));
                if (on < 1f) {
                    float keep = d.fade;
                    d.fade = keep * (1f - on);
                    d.outline(c, rx - tw, cy - th / 2, rx, cy + th / 2, Tokens.PILL, 2 * dp, t.outline);
                    d.fade = keep;
                }
                float rad = (8 + 4 * on) * dp;
                d.fill.setColor(d.f(Draw.mix(t.outline, t.onPrimary, on)));
                c.drawCircle(rx - tw + th / 2 + (tw - th) * on, cy, rad, d.fill);
                break;
            }
            case TRAIL_TICK:
                // a tick in a disc (the right way round right to left: Draw.straight)
                int k = d.straight(c, rx - 12 * dp);
                d.fill.setColor(d.f(t.primary));
                c.drawCircle(rx - 12 * dp, cy, 12 * dp, d.fill);
                d.line.setStrokeWidth(2.2f * dp);
                d.line.setColor(d.f(t.onPrimary));
                c.drawLine(rx - 17.5f * dp, cy + 0.5f * dp, rx - 13.5f * dp, cy + 4.5f * dp, d.line);
                c.drawLine(rx - 13.5f * dp, cy + 4.5f * dp, rx - 6.5f * dp, cy - 4 * dp, d.line);
                d.unstraight(c, k);
                break;
            case TRAIL_CHEVRON:
                // a chevron: the row goes somewhere
                d.line.setStrokeWidth(2 * dp);
                d.line.setColor(d.f(soft));
                c.drawLine(rx - 9 * dp, cy - 6 * dp, rx - 3 * dp, cy, d.line);
                c.drawLine(rx - 3 * dp, cy, rx - 9 * dp, cy + 6 * dp, d.line);
                break;
            default:
        }
    }

    /** how much of a page is drawn now: the one going and the one coming (the checks ask: never near nothing) */
    float pageShown() { float g = oldWords ? out.value * oldFrom : 0f; return g + in.value * through(g); }
    /** how opaque the page coming and the page going are drawn now (the checks ask) */
    float pageIn() { return in.value * through(oldWords ? out.value * oldFrom : 0f); }
    float pageOut() { return oldWords ? out.value * oldFrom : 0f; }
    /** how opaque page p's words are drawn now, whether coming or going */
    float pageOf(int p) { return p == seenPage ? pageIn() : p == oldPage ? pageOut() : 0f; }

    /** how much of the new page may show while the old one is still at g (none above THROUGH, all of it at 0) */
    private static float through(float g) { return Math.max(0f, 1f - g / THROUGH); }
    static final float THROUGH = 0.6f;

    /** nothing moves (the preview's and the tests' question) */
    public boolean settled() { return !dirty && lastFrame == 0; }
}
