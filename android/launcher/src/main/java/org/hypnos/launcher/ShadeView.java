package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen's quick settings and notifications (docs/gaming-lineage/launcher.md, "Notifications, quick settings
 * and the player"): a sheet that rises from the foot over a scrim, laid over BottomView by BottomActivity while it is
 * open, in the options sheet's look.
 *   Quick settings  Restart normally (safe mode), the switches as tiles (Wi-Fi, Bluetooth, Airplane mode, Auto-rotate
 *                   where the screen turns), Brightness and Volume as sliders, Quiet while playing and Notifications.
 *   Notifications   the ones the system has now, newest first: the app's icon, its name and the time, the title and
 *                   the text; A opens one on the top screen, X dismisses it, Y (or Clear all, the list's first row)
 *                   clears what can be cleared; B goes back to the quick settings, or closes.
 * The pad moves a plate between the tiles and rows (springs, critically damped: nothing passes the sheet's edges),
 * left and right move a slider; touch, a mouse (hover, the wheel), a keyboard and TalkBack (Nodes) do the same. What it
 * shows comes from Shade (the layout, the list, the steps) and BottomActivity (the system's values, Quick, Notices);
 * what is done goes to the Listener. Drawn in onDraw without allocating; nothing drawn while settled.
 */
public class ShadeView extends View {
    public interface Listener {
        /** a switch's tile pressed (q: Shade.Q_*): flipped, or its Android page opened when it can't be (Shade.NONE) */
        void toggle(int q);
        /** a slider moved (Shade.Q_BRIGHT, Q_VOLUME) to value */
        void level(int q, int value);
        /** safe mode's Restart normally */
        void restart();
        void open(Shade.Notice n);
        void dismiss(Shade.Notice n);
        void clearAll();
        /** the notifications page when the listener has no access: Android's page that grants it */
        default void allow() { }
        /** the sheet closed (B, a tap outside it): the screen under it has the keys again */
        void closed();
    }

    public static final int QUICK = 0, NOTICES = 1;
    private final Draw d;
    private final Nodes nodes;
    private Listener listener;
    private boolean rtl, open;
    private int page = QUICK;
    /** the notifications page came from the quick settings (B goes back there), or was opened on its own (B closes) */
    private boolean fromQuick;

    // ---- what it shows --------------------------------------------------------------------------------------------
    private final int[] state = new int[Shade.Q_COUNT];
    private int bright, brightMax = 255, vol, volMax = 15;
    private boolean safe, rotation, noticesOn = true, allowed = true;
    private int[][] layout = Shade.layout(false, false, true, false);
    // the switches two to a row (Shade.layout's narrow: their words don't fit four, or three, across)
    private boolean narrow;
    private final List<Shade.Notice> notices = new ArrayList<>();
    private int clearable;
    /** the notices' words cut to the row as last laid out (made in layout(), never in onDraw) */
    private String[] nApp = new String[8], nTitle = new String[8], nText = new String[8], nWhen = new String[8], nLetter = new String[8];
    private int noticeCount;
    private String countWords;

    // ---- the rows (layout(): the page's rows and cells, px, from the content's top) -------------------------------------
    private static final int CELLS = 128;
    private int rows;
    private final float[] rowTop = new float[CELLS], rowH = new float[CELLS];
    private final int[] rowFirst = new int[CELLS], rowCells = new int[CELLS];
    /** each cell: its kind (Shade.Q_* on the quick page; CLEAR, or a notice's index on the other), its left and right */
    private final int[] cellKind = new int[CELLS];
    private final float[] cellL = new float[CELLS], cellR = new float[CELLS];
    private int cells;
    private float contentH;
    static final int CLEAR = -1;
    private int row, col;

    // ---- motion -----------------------------------------------------------------------------------------------------
    /** the plate's place and size: critically damped (never past the sheet's edges) */
    static final float[] PLATE = { 1f, Tokens.SPATIAL_FAST[1] };
    private final Spring in = new Spring(0, Tokens.EFFECTS_DEFAULT), up = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.0005f),
            height = new Spring(0, PLATE).precision(0.5f), scroll = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.5f),
            pageIn = new Spring(1, Tokens.EFFECTS_DEFAULT),
            plateX = new Spring(0, PLATE).precision(0.5f), plateY = new Spring(0, PLATE).precision(0.5f),
            plateW = new Spring(0, PLATE).precision(0.5f), plateH = new Spring(0, PLATE).precision(0.5f),
            plateA = new Spring(0, Tokens.EFFECTS_FAST), brightAt = new Spring(0, PLATE).precision(0.002f),
            volAt = new Spring(0, PLATE).precision(0.002f), hoverIn = new Spring(0, Tokens.EFFECTS_FAST),
            hoverOut = new Spring(0, Tokens.EFFECTS_FAST);
    /** each switch's colour, off to on (effects: no overshoot in a colour) */
    private final Spring[] lit = new Spring[Shade.Q_COUNT];
    private boolean placed, touchHid;
    private long lastFrame;
    /** the sheet as last drawn (px; the checks ask) */
    float drawnTop, drawnBottom, plateDrawnT, plateDrawnB;

    // ---- the words ----------------------------------------------------------------------------------------------------
    private final String[] qName = new String[Shade.Q_COUNT];
    private String wQuick, wNotices, wOn, wOff, wSettings, wClear, wNone, wNoneMore, wOff2, wOff2More, wAdjust, wDismiss,
            wOpen, wSelect, wBack, wClose, wQuietMore, wSafeMore, wAllow, bA, bB, bX, bY;
    private final String[] keyName = new String[12];
    private String nA, nB, nX, nY;
    private String[] noneCut = new String[2], offCut = new String[2], quietCut = new String[2];
    private final String[] hintB = new String[5], hintW = new String[5];
    private int hintCount, kindSeen = -1;
    private boolean hintSlider;
    private float footH;
    private final Paint a11yRing;
    private final RectF arc = new RectF();
    // (the colour under a glyph: the crescent cut from its disc)
    private int glyphBg;

    public ShadeView(Context c, Tokens t, float density, float fontScale) {
        super(c);
        d = new Draw(t, density, Math.max(0.5f, fontScale));
        for (int i = 0; i < lit.length; i++) lit[i] = new Spring(0, Tokens.EFFECTS_DEFAULT);
        nodes = new Nodes(this, nodeHost);
        a11yRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        a11yRing.setStyle(Paint.Style.STROKE);
        a11yRing.setStrokeWidth(Tokens.FOCUS_OUTLINE * density);
        a11yRing.setColor(t.onSurface);
        words();
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void setListener(Listener l) { listener = l; }

    // ---- what it is told ----------------------------------------------------------------------------------------------
    /** safe mode (Restart normally first), a screen that turns (Auto-rotate), the notifications' listener on */
    public void setPlaces(boolean safe, boolean rotation, boolean notices) {
        if (safe == this.safe && rotation == this.rotation && notices == noticesOn) return;
        this.safe = safe; this.rotation = rotation; noticesOn = notices;
        relayout();
        changed();
    }

    /** the quick settings' rows made again, the focus kept on the setting it was on */
    private void relayout() {
        int was = page == QUICK && row < layout.length && col < layout[row].length ? layout[row][col] : -1;
        layout = Shade.layout(safe, rotation, noticesOn, narrow);
        if (was >= 0) { int[] at = Shade.find(layout, was); if (at != null) { row = at[0]; col = at[1]; } }
    }

    /** whether the switches' names and states fit their tiles with all of them across (w: the rows' width, px) */
    private boolean switchesFit(float w, float gap) {
        if (wOn == null) return true;
        int n = rotation ? 4 : 3;
        float room = (w - gap * (n - 1)) / n - 28 * d.dp;
        float state = Math.max(d.width(wOn, Tokens.BODY_MEDIUM, d.regular), Math.max(d.width(wOff, Tokens.BODY_MEDIUM, d.regular), d.width(wSettings, Tokens.BODY_MEDIUM, d.regular)));
        if (state > room) return false;
        for (int q : new int[] { Shade.Q_WIFI, Shade.Q_BT, Shade.Q_AIRPLANE, Shade.Q_ROTATE })
            if ((q != Shade.Q_ROTATE || rotation) && d.width(qName[q], Tokens.LABEL_LARGE, d.medium) > room) return false;
        return true;
    }

    /** a switch's state (Shade.ON, OFF, NONE) */
    public void setState(int q, int s) {
        if (state[q] == s) return;
        state[q] = s;
        lit[q].to(s == Shade.ON ? 1f : 0f);
        if (!open) lit[q].snap(lit[q].target);
        nodes.changed();
        invalidate();
    }

    int state(int q) { return state[q]; }

    /** the sliders' values and ranges (from the system: the brightness 0..255, the media volume's steps) */
    public void setLevels(int bright, int brightMax, int vol, int volMax) {
        this.bright = bright; this.brightMax = Math.max(1, brightMax); this.vol = vol; this.volMax = Math.max(1, volMax);
        brightAt.to(bright / (float) this.brightMax);
        volAt.to(vol / (float) this.volMax);
        if (!open) { brightAt.snap(brightAt.target); volAt.snap(volAt.target); }
        brightPct(); volPct();
        nodes.changed();
        invalidate();
    }

    int level(int q) { return q == Shade.Q_BRIGHT ? bright : vol; }

    /** the notifications (Shade.shown's list), and whether the listener has access (no: the page says how to allow it) */
    public void setNotices(List<Shade.Notice> l, boolean allowed) {
        Shade.Notice was = focusedNotice();
        notices.clear();
        notices.addAll(l);
        this.allowed = allowed;
        clearable = Shade.clearable(notices);
        // (the focus stays on the notification it was on; one gone: the one that took its place)
        if (page == NOTICES && was != null) {
            int k = -1;
            for (int i = 0; i < notices.size() && k < 0; i++) if (was.key != null && was.key.equals(notices.get(i).key)) k = i;
            if (k >= 0) row = k + (clearable > 0 ? 1 : 0);
        }
        changed();
    }

    /** the time words for each notice, made by the activity in the person's clock (Lang.time, Lang.date) */
    private String[] whens = new String[0];
    public void setWhens(String[] w) { whens = w; changed(); }

    private Shade.Notice focusedNotice() {
        if (page != NOTICES || row >= rows || cells == 0) return null;
        int k = cellKind[rowFirst[row]];
        return k >= 0 && k < notices.size() ? notices.get(k) : null;
    }

    // ---- open and close -------------------------------------------------------------------------------------------
    public boolean isOpen() { return open; }
    public int page() { return page; }

    /** opens on page p (QUICK, NOTICES); asked again with another page, it turns to it */
    public void open(int p) {
        boolean wasOpen = open;
        fromQuick = wasOpen && page == QUICK && p == NOTICES;
        page = p;
        row = col = 0;
        // (the quick settings open on the switches, past Restart normally: it is there, not where a stray A lands)
        if (p == QUICK && safe && layout.length > 1) row = 1;
        open = true;
        scroll.snap(0);
        if (!wasOpen) {
            in.to(1); up.to(1);
            for (int i = 0; i < lit.length; i++) lit[i].snap(state[i] == Shade.ON ? 1f : 0f);
            brightAt.snap(bright / (float) brightMax); volAt.snap(vol / (float) volMax);
            placed = false;
        } else { pageIn.snap(0); pageIn.to(1); }
        touchHid = false;
        changed();
    }

    // ---- kept through a process death or a remade view (BottomActivity.onSaveInstanceState, makeView) ---------------
    private static final String S_PAGE = "shade.page", S_FROM = "shade.fromQuick", S_ROW = "shade.row", S_COL = "shade.col",	// (not shown: a Bundle's keys)
            S_KEY = "shade.key";	// (not shown: a Bundle's key)

    /** whether it was open, its page, where the focus was (a notification by its key), and the page it came from */
    public void save(android.os.Bundle b) {
        b.putInt(S_PAGE, open ? page : -1);
        b.putBoolean(S_FROM, fromQuick);
        b.putInt(S_ROW, row);
        b.putInt(S_COL, col);
        Shade.Notice n = focusedNotice();
        b.putString(S_KEY, n == null ? null : n.key);
    }

    /** a Bundle saved while it was open (makeView: the switches read first, then restore) */
    static boolean wasOpen(android.os.Bundle b) { return b != null && b.containsKey(S_PAGE) && b.getInt(S_PAGE) >= 0; }

    /** open again as saved, at once (it was open: nothing rises), the focus where it was; told what there is first */
    public void restore(android.os.Bundle b) {
        if (!wasOpen(b)) return;
        open(b.getInt(S_PAGE) == NOTICES ? NOTICES : QUICK);
        fromQuick = page == NOTICES && b.getBoolean(S_FROM);
        row = Math.max(0, b.getInt(S_ROW));
        col = Math.max(0, b.getInt(S_COL));
        // (a notification by its key: the list may have changed while the process was gone)
        String key = b.getString(S_KEY);
        if (page == NOTICES && key != null)
            for (int i = 0; i < notices.size(); i++) if (key.equals(notices.get(i).key)) { row = i + (clearable > 0 ? 1 : 0); col = 0; }
        in.snap(1); up.snap(1);
        placed = false;
        changed();
        scroll.snap(scroll.target);
    }

    /** closes (B, a tap outside, the activity): the listener told */
    public void close() {
        if (!open) return;
        open = false;
        in.to(0); up.to(0);
        hints();
        a11y();
        invalidate();
        if (listener != null) listener.closed();
    }

    /** whether the sheet is drawn at all (open, or still going) */
    public boolean shown() { return open || in.value > 0.004f || up.value > 0.0005f; }

    // ---- layout (outside onDraw) --------------------------------------------------------------------------------------
    private void changed() {
        layout();
        clamp();
        focus(true);
        hints();
        a11y();
        invalidate();
    }

    private float sw() { return Math.min(getWidth() - 48 * d.dp, 560 * d.dp); }
    private float left() { return (getWidth() - sw()) / 2; }
    private float head() { return 24 * d.dp + 1.25f * d.px(Tokens.TITLE_LARGE) + 12 * d.dp; }
    private float tileH() { return 16 * d.dp + 24 * d.dp + 8 * d.dp + 1.3f * d.px(Tokens.LABEL_LARGE) + 1.35f * d.px(Tokens.BODY_MEDIUM) + 12 * d.dp; }
    private float sliderH() { return Math.max(64 * d.dp, 12 * d.dp + 1.3f * d.px(Tokens.TITLE_SMALL) + 36 * d.dp); }
    private float noticeH() { return 24 * d.dp + 1.35f * (d.px(Tokens.LABEL_MEDIUM) + d.px(Tokens.TITLE_SMALL) + d.px(Tokens.BODY_MEDIUM)); }
    private float clearRowH() { return Math.max(48 * d.dp, 16 * d.dp + 1.3f * d.px(Tokens.LABEL_LARGE)); }

    /** the page's rows and cells, the words cut to them, the sheet's height (px) */
    private void layout() {
        if (getWidth() == 0) return;
        float dp = d.dp, w = sw() - 32 * dp, gap = 8 * dp;
        rows = cells = 0;
        float y = 0;
        // (the words measured once per layout, never per frame: two to a row where all across would cut them)
        boolean thin = !switchesFit(w, gap);
        if (thin != narrow) { narrow = thin; relayout(); }
        if (page == QUICK) {
            for (int[] r : layout) {
                float h = r[0] == Shade.Q_BRIGHT || r[0] == Shade.Q_VOLUME ? sliderH() : tileH();
                if (r[0] == Shade.Q_SAFE) h = Math.max(56 * dp, 24 * dp + 1.3f * d.px(Tokens.LABEL_LARGE) + 1.35f * d.px(Tokens.BODY_MEDIUM) * (wSafeMore == null ? 0 : 1));
                rowTop[rows] = y; rowH[rows] = h; rowFirst[rows] = cells; rowCells[rows] = r.length;
                float cw = (w - gap * (r.length - 1)) / r.length;
                for (int k = 0; k < r.length; k++) {
                    cellKind[cells] = r[k];
                    cellL[cells] = 16 * dp + k * (cw + gap);
                    cellR[cells] = cellL[cells] + cw;
                    cells++;
                }
                rows++;
                y += h + gap;
            }
            // (the tiles' words cut to a tile, once: a long language's name ends in an ellipsis, never over the next)
            d.text.setTypeface(d.regular);
            d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
            float tw = cells > 0 ? cellR[rowFirst[rows > 1 && safe ? 1 : 0]] - cellL[rowFirst[rows > 1 && safe ? 1 : 0]] - 28 * dp : w;
            d.split(wQuietMore, tw, quietCut);
        } else {
            if (clearable > 0) addRow(CLEAR, clearRowH(), y);
            if (clearable > 0) y += clearRowH() + gap;
            int n = Math.min(notices.size(), CELLS - 2);
            noticeCount = n;
            if (nApp.length < n) { nApp = new String[n]; nTitle = new String[n]; nText = new String[n]; nWhen = new String[n]; nLetter = new String[n]; }
            float tw = w - (16 + 40 + 16 + 16) * dp;
            for (int i = 0; i < n; i++) {
                Shade.Notice x = notices.get(i);
                addRow(i, noticeH(), y);
                y += noticeH() + gap;
                String when = i < whens.length && whens[i] != null ? whens[i] : "";
                nWhen[i] = when;
                d.text.setTypeface(d.medium);
                d.text.setTextSize(d.px(Tokens.LABEL_MEDIUM));
                nApp[i] = d.cut(x.app == null ? x.pkg : x.app, tw - d.width(when, Tokens.LABEL_MEDIUM, d.medium) - 12 * dp);
                d.text.setTextSize(d.px(Tokens.TITLE_SMALL));
                nTitle[i] = d.cut(x.title == null || x.title.isEmpty() ? x.text : x.title, tw);
                d.text.setTypeface(d.regular);
                d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
                nText[i] = x.title == null || x.title.isEmpty() ? "" : d.cut(x.text == null ? "" : x.text.replace('\n', ' '), tw);
                String a = x.app == null || x.app.isEmpty() ? x.pkg : x.app;
                nLetter[i] = a == null || a.isEmpty() ? "" : a.substring(0, Character.charCount(a.codePointAt(0))).toUpperCase(Lang.locale(getContext()));
            }
            d.text.setTypeface(d.regular);
            d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
            d.split(wNoneMore, w, noneCut);
            d.split(wOff2More, w, offCut);
            if (n == 0) y = emptyH() + gap;
        }
        contentH = Math.max(0, y - gap);
        float want = head() + contentH + 16 * dp;
        height.to(Math.min(want, maxH()));
        if (!open || height.value == 0) height.snap(height.target);
    }

    private float emptyH() { return 24 * d.dp + 1.35f * d.px(Tokens.TITLE_MEDIUM) + 2 * 1.45f * d.px(Tokens.BODY_MEDIUM) + (allowed ? 0 : clearRowH() + 8 * d.dp); }

    private void addRow(int kind, float h, float y) {
        float dp = d.dp;
        rowTop[rows] = y; rowH[rows] = h; rowFirst[rows] = cells; rowCells[rows] = 1;
        cellKind[cells] = kind;
        if (kind == CLEAR) {
            float bw = d.width(wClear, Tokens.LABEL_LARGE, d.medium) + 48 * dp;
            cellR[cells] = sw() - 16 * dp; cellL[cells] = cellR[cells] - bw;
        } else { cellL[cells] = 16 * dp; cellR[cells] = sw() - 16 * dp; }
        cells++;
        rows++;
    }

    /** the foot's height (px): one line of hints, two when they don't fit one */
    private float foot() { return footH; }
    private float maxH() { return getHeight() - foot() - 8 * d.dp - 16 * d.dp; }
    private float view() { return height.value - head() - 16 * d.dp; }
    private float sheetTop() {
        float rest = getHeight() - foot() - 8 * d.dp - height.value;
        return rest + (1f - up.value) * (getHeight() - rest);
    }

    private void clamp() {
        if (page == NOTICES && !allowed) { row = col = 0; return; }
        if (rows == 0) { row = col = 0; return; }
        row = Math.max(0, Math.min(row, rows - 1));
        col = Math.max(0, Math.min(col, rowCells[row] - 1));
    }

    /** the focused cell, or -1 */
    private int cell() { return rows == 0 ? (page == NOTICES && !allowed ? -2 : -1) : rowFirst[row] + col; }
    /** the focused cell's kind (Shade.Q_*; CLEAR or a notice's index), or Integer.MIN_VALUE: none */
    int focusKind() { int c = cell(); return c >= 0 ? cellKind[c] : c == -2 ? ALLOW : Integer.MIN_VALUE; }
    static final int ALLOW = -2;

    /** the plate to the focused cell (and the list scrolled to show it) */
    private void focus(boolean animate) {
        if (getWidth() == 0) return;
        int c = cell();
        float l, t, r, b;
        if (c == -2) {
            // (no access: the one button, under the words)
            float bw = d.width(wAllow, Tokens.LABEL_LARGE, d.medium) + 48 * d.dp, y = emptyH() - clearRowH();
            l = 16 * d.dp; r = l + bw; t = y; b = y + clearRowH();
        } else if (c < 0) { plateA.to(0); return; }
        else { l = cellL[c]; r = cellR[c]; t = rowTop[row]; b = t + rowH[row]; }
        float v = Math.max(0, height.target - head() - 16 * d.dp), want = scroll.target;
        if (t - want < 0) want = t;
        if (b - want > v) want = b - v;
        scroll.to(Math.max(0, Math.min(Math.max(0, contentH - v), want)));
        if (!placed || !animate) {
            plateX.snap(l); plateY.snap(t); plateW.snap(r - l); plateH.snap(b - t);
            placed = true;
        } else { plateX.to(l); plateY.to(t); plateW.to(r - l); plateH.to(b - t); }
        plateA.to(1);
    }

    // ---- the words ------------------------------------------------------------------------------------------------
    private void words() {
        android.content.res.Resources r = getResources();
        rtl = Lang.rtl(getContext());
        d.highContrast = Lang.highTextContrast(getContext());
        wQuick = r.getString(R.string.bottom_quick);
        wNotices = r.getString(R.string.bottom_notices);
        wOn = r.getString(R.string.bottom_on);
        wOff = r.getString(R.string.bottom_off);
        wSettings = r.getString(R.string.bottom_in_settings);
        wClear = r.getString(R.string.bottom_close_all_notices);
        wNone = r.getString(R.string.bottom_notices_none);
        wNoneMore = r.getString(R.string.bottom_notices_none_more);
        wOff2 = r.getString(R.string.bottom_notices_off);
        wOff2More = r.getString(R.string.bottom_notices_off_more);
        wAllow = r.getString(R.string.bottom_notices_allow);
        wAdjust = r.getString(R.string.bottom_adjust);
        wDismiss = r.getString(R.string.bottom_dismiss);
        wOpen = r.getString(R.string.action_open);
        wSelect = r.getString(R.string.action_select);
        wBack = r.getString(R.string.action_back);
        wClose = r.getString(R.string.action_close);
        wQuietMore = r.getString(R.string.bottom_quiet_more);
        wSafeMore = r.getString(R.string.safe_mode_body);
        qName[Shade.Q_SAFE] = r.getString(R.string.safe_mode_restart);
        qName[Shade.Q_WIFI] = r.getString(R.string.firstrun_wifi);
        qName[Shade.Q_BT] = r.getString(R.string.bottom_bluetooth);
        qName[Shade.Q_AIRPLANE] = r.getString(R.string.bottom_airplane);
        qName[Shade.Q_ROTATE] = r.getString(R.string.bottom_rotate);
        qName[Shade.Q_BRIGHT] = r.getString(R.string.bottom_brightness);
        qName[Shade.Q_VOLUME] = r.getString(R.string.bottom_volume);
        qName[Shade.Q_QUIET] = r.getString(R.string.bottom_quiet);
        qName[Shade.Q_NOTICES] = wNotices;
        bA = r.getString(R.string.button_a); bB = r.getString(R.string.button_b); bX = r.getString(R.string.button_x); bY = r.getString(R.string.button_y);
        keyName[Input.K_ENTER] = r.getString(R.string.key_enter); keyName[Input.K_ESC] = r.getString(R.string.key_esc);
        keyName[Input.K_SHIFT_F10] = r.getString(R.string.key_shift_f10); keyName[Input.K_CTRL_D] = r.getString(R.string.key_ctrl_d);
        kindSeen = -1;
        names();
        countWords = null;
    }

    /** the keys' names for the kind of input in use: the pad's, a keyboard's, none for a mouse */
    private void names() {
        kindSeen = Input.changes;
        if (Input.kind == Input.KEYS) {
            nA = keyName[Input.K_ENTER]; nB = keyName[Input.K_ESC]; nX = keyName[Input.K_SHIFT_F10]; nY = keyName[Input.K_CTRL_D];
        } else if (Input.kind == Input.MOUSE) nA = nB = nX = nY = null;
        else { nA = bA; nB = bB; nX = bX; nY = bY; }
    }

    @Override protected void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        words();
        changed();
    }

    /** the kind of input may have changed: the foot's names follow (from the input handlers, never in onDraw) */
    void kindCheck() {
        if (kindSeen == Input.changes) return;
        names();
        hints();
        invalidate();
    }

    /** what the buttons do where the focus is (the foot), and its height */
    private void hints() {
        hintCount = 0;
        hintSlider = false;
        int k = focusKind();
        if (page == QUICK) {
            if (Shade.slider(k)) hintSlider = true;
            else if (k != Integer.MIN_VALUE) hint(nA, wSelect);
            hint(nB, wClose);
        } else {
            if (k == CLEAR) hint(nA, wClear);
            else if (k == ALLOW) hint(nA, wAllow);
            else if (k >= 0) {
                hint(nA, wOpen);
                if (k < notices.size() && notices.get(k).clearable) hint(nX, wDismiss);
                if (clearable > 0) hint(nY, wClear);
            }
            hint(nB, fromQuick ? wBack : wClose);
        }
        float before = footH;
        footH = Math.max(56 * d.dp, 24 * d.glyph + 32 * d.dp) * footLines();
        if (before != footH && getWidth() > 0) { layout(); focus(false); }
    }

    private void hint(String b, String w) { if (b != null) { hintB[hintCount] = b; hintW[hintCount++] = w; } }

    /** the lines the hints take (1, or 2 when they don't fit one: a long language, a large font) */
    private int footLines() {
        if (getWidth() == 0) return 1;
        float x = 24 * d.dp, room = getWidth() - 24 * d.dp;
        if (hintSlider) x += lrWidth(wAdjust) + Bottom.GAP * d.dp;
        for (int i = 0; i < hintCount; i++) x += d.hintWidth(hintB[i], hintW[i]) + Bottom.GAP * d.dp;
        return x - Bottom.GAP * d.dp > room ? 2 : 1;
    }

    private float lrWidth(String what) { return 24 * d.glyph + 8 * d.dp + d.width(what, Tokens.LABEL_LARGE, d.medium); }

    /** the foot's words as said (the checks ask) */
    String hintLine() {
        StringBuilder b = new StringBuilder();
        if (hintSlider) b.append("<> ").append(wAdjust);	// (not shown: the checks')
        for (int i = 0; i < hintCount; i++) b.append(b.length() > 0 ? "  " : "").append(hintB[i]).append(' ').append(hintW[i]);
        return b.toString();
    }

    private static final class Bottom { static final float GAP = 16; }

    // ---- input -------------------------------------------------------------------------------------------------------
    private static final int KEY_DEL = 67, KEY_FORWARD_DEL = 112, KEY_START = 108, KEY_MENU = 82, KEY_THUMBL = 106, KEY_THUMBR = 107;

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (!open) return false;
        kindCheck();
        int meta = e == null ? 0 : e.getMetaState();
        if (e != null) code = Input.pad(code, meta, rtl);
        if (code == KEY_DEL || code == KEY_FORWARD_DEL) code = KeyEvent.KEYCODE_BUTTON_X;
        // (right to left: the screen's left is the layout's right)
        if (rtl && code == KeyEvent.KEYCODE_DPAD_LEFT) code = KeyEvent.KEYCODE_DPAD_RIGHT;
        else if (rtl && code == KeyEvent.KEYCODE_DPAD_RIGHT) code = KeyEvent.KEYCODE_DPAD_LEFT;
        touchHid = false;
        int k = focusKind();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (page == QUICK && Shade.slider(k)) slide(k, dir);
                else if (rows > 0 && col + dir >= 0 && col + dir < rowCells[row]) { col += dir; moved(); }
                return true;
            }
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER:
                press(cell());
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (page == NOTICES && k >= 0 && k < notices.size() && notices.get(k).clearable && listener != null) listener.dismiss(notices.get(k));
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (page == NOTICES && clearable > 0 && listener != null) listener.clearAll();
                return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KEY_START: case KEY_MENU:
                back();
                return true;
            // (the sticks' clicks, as from the screen under it: L3 the notifications, R3 the quick settings; the page
            // already open closes, a press again as on the status row's button)
            case KEY_THUMBL:
                if (page == NOTICES) close(); else if (noticesOn) open(NOTICES);
                return true;
            case KEY_THUMBR:
                if (page == QUICK) close(); else open(QUICK);
                return true;
            default:
                return true;	// (the screen under it takes no key while it is open)
        }
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) { return open; }

    /** B: the notifications back to the quick settings they came from, else closed */
    void back() {
        if (page == NOTICES && fromQuick) {
            page = QUICK;
            fromQuick = false;
            int[] at = Shade.find(layout, Shade.Q_NOTICES);
            row = at != null ? at[0] : 0; col = at != null ? at[1] : 0;
            scroll.snap(0);
            pageIn.snap(0); pageIn.to(1);
            changed();
            return;
        }
        close();
    }

    /** up (dir -1) or down a row; the column under the same place */
    private void move(int dir) {
        if (rows == 0) return;
        int to = row + dir;
        if (to < 0 || to >= rows) return;
        col = page == QUICK && row < layout.length && to < layout.length ? Shade.column(layout, row, col, to) : 0;
        row = to;
        moved();
    }

    private void moved() { clamp(); focus(true); hints(); a11y(); invalidate(); }

    private void slide(int q, int dir) {
        boolean b = q == Shade.Q_BRIGHT;
        int v = Shade.step(b ? bright : vol, b ? brightMax : volMax, dir);
        setLevel(q, v);
    }

    private void setLevel(int q, int v) {
        boolean b = q == Shade.Q_BRIGHT;
        if (v == (b ? bright : vol)) return;
        if (b) { bright = v; brightAt.to(v / (float) brightMax); brightPct(); } else { vol = v; volAt.to(v / (float) volMax); volPct(); }
        if (listener != null) listener.level(q, v);
        nodes.changed();
        invalidate();
    }

    /** A (or a tap, TalkBack's click) on cell c */
    private void press(int c) {
        if (listener == null) return;
        if (c == -2) { listener.allow(); return; }
        if (c < 0 || c >= cells) return;
        int k = cellKind[c];
        if (page == NOTICES) {
            if (k == CLEAR) listener.clearAll();
            else if (k < notices.size()) listener.open(notices.get(k));
            return;
        }
        if (k == Shade.Q_SAFE) listener.restart();
        else if (k == Shade.Q_NOTICES) open(NOTICES);
        else if (Shade.toggle(k)) listener.toggle(k);
    }

    // ---- touch, a mouse ------------------------------------------------------------------------------------------------
    private float downX, downY, dragFrom;
    private boolean dragging, sliding;
    private int downCell = Integer.MIN_VALUE;

    private float ex(MotionEvent e) { return rtl ? getWidth() - e.getX() : e.getX(); }

    /** the cell at x, y (layout px): its index, -2 the allow button, -1 in the sheet on none, -3 outside the sheet */
    int cellAt(float x, float y) {
        float l = left(), top = sheetTop();
        if (y < top || y > top + height.value || x < l || x > l + sw()) return y >= getHeight() - foot() ? -4 : -3;
        float cy = y - top - head() + scroll.value, cx = x - l;
        if (y < top + head() || y > top + height.value - 8 * d.dp) return -1;
        if (page == NOTICES && !allowed) {
            float bw = d.width(wAllow, Tokens.LABEL_LARGE, d.medium) + 48 * d.dp, by = emptyH() - clearRowH();
            return cx >= 16 * d.dp && cx <= 16 * d.dp + bw && cy >= by && cy <= by + clearRowH() ? -2 : -1;
        }
        for (int r = 0; r < rows; r++) {
            if (cy < rowTop[r] || cy > rowTop[r] + rowH[r]) continue;
            for (int k = rowFirst[r]; k < rowFirst[r] + rowCells[r]; k++) if (cx >= cellL[k] && cx <= cellR[k]) return k;
        }
        return -1;
    }

    private int rowOf(int c) { for (int r = 0; r < rows; r++) if (c >= rowFirst[r] && c < rowFirst[r] + rowCells[r]) return r; return 0; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!open) return false;
        int a = e.getActionMasked();
        float x = ex(e), y = e.getY(), dp = d.dp;
        if (a == MotionEvent.ACTION_DOWN) {
            if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f))) kindCheck();
            downX = x; downY = y; dragFrom = scroll.value; dragging = false;
            downCell = cellAt(x, y);
            // (a slider held: its thumb follows the finger from the first touch, as Android's)
            sliding = downCell >= 0 && page == QUICK && Shade.slider(cellKind[downCell]);
            if (sliding) slideTo(downCell, x);
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) { dragging = sliding = false; return true; }
        if (a == MotionEvent.ACTION_MOVE) {
            if (sliding) { slideTo(downCell, x); return true; }
            if (!dragging && Math.abs(y - downY) > 16 * dp) dragging = true;
            if (dragging) {
                float max = Math.max(0, contentH - view());
                scroll.snap(Math.max(0, Math.min(max, dragFrom - (y - downY))));
                invalidate();
            }
            return true;
        }
        if (a != MotionEvent.ACTION_UP) return true;
        touchHid = true;
        if (sliding) { sliding = false; plateA.to(0); invalidate(); return true; }
        if (dragging) { dragging = false; return true; }
        // (a notification swiped sideways: dismissed, as in Android's shade)
        if (page == NOTICES && downCell >= 0 && cellKind[downCell] >= 0 && Math.abs(x - downX) > 96 * dp && Math.abs(y - downY) < 48 * dp) {
            Shade.Notice n = notices.get(cellKind[downCell]);
            if (n.clearable && listener != null) listener.dismiss(n);
            return true;
        }
        if (Math.abs(x - downX) > 16 * dp || Math.abs(y - downY) > 16 * dp) return true;
        tap(cellAt(x, y));
        return true;
    }

    /** a tap (a click) on what cellAt found */
    private void tap(int c) {
        if (c == -3) { close(); return; }
        if (c == -4 || c == -1) return;
        if (c >= 0) { row = rowOf(c); col = c - rowFirst[row]; }
        plateA.to(0);
        focus(true);
        hints();
        a11y();
        press(c);
        invalidate();
    }

    private void slideTo(int c, float x) {
        float l = left() + cellL[c] + 16 * d.dp, r = left() + cellR[c] - 16 * d.dp;
        float f = Math.max(0f, Math.min(1f, (x - l) / Math.max(1f, r - l)));
        int q = cellKind[c];
        setLevel(q, Math.round(f * (q == Shade.Q_BRIGHT ? brightMax : volMax)));
        row = rowOf(c); col = 0;
        focus(true);
    }

    // the pointer's state layer (onSurface at 8%, M3's hover): on the cell under it, fading from the one it left
    private int hov = Integer.MIN_VALUE, pv = Integer.MIN_VALUE;

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        if (!open || !Input.pointer(e.getSource())) return false;
        if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f))) kindCheck();
        int c = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? Integer.MIN_VALUE : cellAt(ex(e), e.getY());
        if (c < 0 && c != -2) c = Integer.MIN_VALUE;
        if (c == hov) return true;
        pv = hov; hoverOut.snap(hoverIn.value); hoverOut.to(0);
        hov = c; hoverIn.snap(0); if (c != Integer.MIN_VALUE) hoverIn.to(1);
        invalidate();
        return true;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        if (!open || !Input.pointer(e.getSource()) || e.getActionMasked() != Input.ACTION_SCROLL) return false;
        float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL), max = Math.max(0, contentH - view());
        scroll.to(Math.max(0, Math.min(max, scroll.target - v * 64 * d.dp)));
        touchHid = true;
        invalidate();
        return true;
    }

    @Override public boolean dispatchHoverEvent(MotionEvent e) { return nodes.hover(e) || super.dispatchHoverEvent(e); }

    // ---- accessibility (Nodes): the sheet (dismissable), its cells (buttons, switches, sliders), the foot -----------
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }
    Nodes nodes() { return nodes; }

    private void a11y() {
        nodes.padMoved();
        nodes.changed();
        nodes.pane(open ? (page == QUICK ? wQuick : wNotices) : null);
    }

    private final Rect nr = new Rect();

    private void cellBounds(int c, Rect r) {
        float l = left(), top = sheetTop() + head() - scroll.value;
        if (c == -2) {
            float bw = d.width(wAllow, Tokens.LABEL_LARGE, d.medium) + 48 * d.dp, by = emptyH() - clearRowH();
            r.set(Math.round(l + 16 * d.dp), Math.round(top + by), Math.round(l + 16 * d.dp + bw), Math.round(top + by + clearRowH()));
            return;
        }
        int rr = rowOf(c);
        float t = top + rowTop[rr], b = t + rowH[rr], ct = sheetTop() + head(), cb = sheetTop() + height.value - 8 * d.dp;
        r.set(Math.round(l + cellL[c]), Math.round(Math.max(t, ct)), Math.round(l + cellR[c]), Math.round(Math.min(b, cb)));
        if (r.bottom - r.top < 24 * d.dp) r.set(0, 0, 0, 0);
    }

    private void flip(Rect r) { if (rtl) { int l = r.left; r.left = getWidth() - r.right; r.right = getWidth() - l; } }

    /** the nodes: 0 the sheet, 1.. its cells (or the allow button), then the foot's words */
    private int count() { return page == NOTICES && !allowed ? 1 : cells; }

    private final Nodes.Host nodeHost = new Nodes.Host() {
        @Override public int nodeCount() { return open && getWidth() > 0 ? count() + 2 : 0; }

        @Override public void bounds(int id, Rect r) {
            if (id == 0) r.set(Math.round(left()), Math.round(sheetTop()), Math.round(left() + sw()), Math.round(sheetTop() + height.value));
            else if (id == count() + 1) r.set(0, Math.round(getHeight() - foot()), getWidth(), getHeight());
            else cellBounds(page == NOTICES && !allowed ? -2 : id - 1, r);
            flip(r);
        }

        @Override public void node(int id, Nodes.Node n) {
            bounds(id, n.r);
            if (id == 0) {
                n.role = Nodes.LIST; n.text = page == QUICK ? wQuick : wNotices; n.flags = Nodes.DISMISS;
                n.rows = rows; n.cols = 1;
                if (page == NOTICES && allowed && notices.isEmpty()) n.text = getResources().getString(R.string.bottom_title_and_more, wNone, wNoneMore);
                return;
            }
            if (id == count() + 1) { n.text = hintLine(); return; }
            n.parent = 0;
            if (page == NOTICES && !allowed) {
                n.role = Nodes.BUTTON; n.text = getResources().getString(R.string.bottom_title_and_more, wOff2, wOff2More); n.clickLabel = wAllow;
                n.flags = Nodes.CLICK | Nodes.FOCUS | Nodes.SELECTED;
                return;
            }
            int c = id - 1, k = cellKind[c];
            n.row = rowOf(c); n.col = c - rowFirst[n.row];
            n.flags = Nodes.FOCUS | (c == cell() ? Nodes.SELECTED : 0);
            if (n.r.right <= n.r.left) n.flags |= Nodes.HIDDEN;
            if (page == NOTICES) {
                n.role = Nodes.BUTTON;
                n.flags |= Nodes.CLICK;
                if (k == CLEAR) { n.text = wClear; return; }
                Shade.Notice x = notices.get(k);
                String body = x.title == null || x.title.isEmpty() ? x.text : x.text == null || x.text.isEmpty() ? x.title
                        : getResources().getString(R.string.bottom_title_and_more, x.title, x.text);
                n.text = getResources().getString(R.string.bottom_three, Lang.isolate(x.app == null ? x.pkg : x.app), body, k < whens.length && whens[k] != null ? whens[k] : "");
                n.clickLabel = wOpen;
                if (x.clearable) { n.flags |= Nodes.DISMISS; n.custom[0] = wDismiss; }
                return;
            }
            n.text = qName[k];
            if (Shade.slider(k)) {
                boolean b = k == Shade.Q_BRIGHT;
                n.role = Nodes.SEEKBAR; n.flags |= Nodes.RANGE;
                n.min = 0; n.max = b ? brightMax : volMax; n.now = b ? bright : vol;
                n.state = Lang.percent(getContext(), Math.round(100f * n.now / n.max));
                if (n.now < n.max) n.flags |= Nodes.SCROLL_FORWARD;
                if (n.now > 0) n.flags |= Nodes.SCROLL_BACKWARD;
            } else if (Shade.toggle(k) && state[k] != Shade.NONE) {
                n.role = Nodes.SWITCH; n.flags |= Nodes.CLICK | Nodes.CHECKABLE | (state[k] == Shade.ON ? Nodes.CHECKED : 0);
                if (k == Shade.Q_QUIET) n.hint = wQuietMore;
            } else {
                n.role = Nodes.BUTTON; n.flags |= Nodes.CLICK;
                if (Shade.toggle(k)) n.state = wSettings;
                if (k == Shade.Q_NOTICES) n.state = Lang.number(getContext(), notices.size());
                if (k == Shade.Q_SAFE) n.hint = wSafeMore;
            }
        }

        @Override public int nodeAt(float x, float y) {
            if (rtl) x = getWidth() - x;
            int c = cellAt(x, y);
            if (c == -2) return 1;
            if (c >= 0) return c + 1;
            return c == -1 ? 0 : Nodes.HOST;
        }

        @Override public int padFocus() {
            if (!open) return Nodes.HOST;
            int c = cell();
            return c == -2 ? 1 : c >= 0 ? c + 1 : Nodes.HOST;
        }

        @Override public boolean act(int id, int action, float value) {
            if (id == 0 && action == AccessibilityNodeInfo.ACTION_DISMISS) { back(); return true; }
            if (id < 1 || id > count()) return false;
            int c = page == NOTICES && !allowed ? -2 : id - 1;
            boolean click = action == AccessibilityNodeInfo.ACTION_CLICK, focusIt = action == AccessibilityNodeInfo.ACTION_FOCUS;
            if (c >= 0) { row = rowOf(c); col = c - rowFirst[row]; }
            int k = c >= 0 ? cellKind[c] : ALLOW;
            if (page == QUICK && Shade.slider(k)) {
                boolean fwd = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, bwd = action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
                if (fwd || bwd) { slide(k, fwd ? 1 : -1); moved(); return true; }
                if (action == Nodes.SET_PROGRESS) { setLevel(k, Math.round(value)); moved(); return true; }
            }
            if (page == NOTICES && k >= 0 && (action == AccessibilityNodeInfo.ACTION_DISMISS || action == Nodes.CUSTOM)) {
                if (listener != null && notices.get(k).clearable) listener.dismiss(notices.get(k));
                return true;
            }
            if (!click && !focusIt) return false;
            moved();
            if (click) press(c);
            return true;
        }
    };

    // ---- drawing ---------------------------------------------------------------------------------------------------
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { hints(); layout(); clamp(); focus(false); }

    @Override
    protected void onDraw(Canvas c) {
        if (!rtl) { paint(c); return; }
        int save = c.save();
        c.scale(-1f, 1f, getWidth() / 2f, 0f);
        d.mirrored = true;
        paint(c);
        d.mirrored = false;
        c.restoreToCount(save);
    }

    private void paint(Canvas c) {
        long now = SystemClock.elapsedRealtimeNanos();
        float dt = lastFrame == 0 ? 0f : (now - lastFrame) / 1e9f;
        lastFrame = now;
        boolean moving = in.step(dt) | up.step(dt) | height.step(dt) | scroll.step(dt) | pageIn.step(dt) | plateX.step(dt)
                | plateY.step(dt) | plateW.step(dt) | plateH.step(dt) | plateA.step(dt) | brightAt.step(dt) | volAt.step(dt)
                | hoverIn.step(dt) | hoverOut.step(dt);
        for (Spring s : lit) moving |= s.step(dt);
        float a = in.value;
        if (a <= 0.004f && up.value <= 0.0005f) { if (moving) postInvalidateOnAnimation(); else lastFrame = 0; return; }
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), H = getHeight(), sw = sw(), l = left(), top = sheetTop(), h = height.value, fh = foot();
        drawnTop = top; drawnBottom = top + h;
        // the scrim over the screen under it
        d.fade = 1f;
        d.fill.setColor(Draw.withAlpha(t.scrim, 0.5f * a));
        c.drawRect(-W, 0, 2 * W, H - fh, d.fill);
        d.fade = a;
        d.lift(c, l, top, l + sw, top + h, Tokens.CONTAINER * dp, 1f);
        d.round(c, l, top, l + sw, top + h, Tokens.CONTAINER * dp, t.surfaceContainer);
        float pa = pageIn.value;
        // the content, under the heading, clipped to the sheet (a long list scrolls in it)
        int save = c.save();
        float ct = top + head(), cb = top + h - 8 * dp;
        // (from under the title: the ring round a first row is whole; a list scrolled under the title is covered after)
        c.clipRect(l, top + 16 * dp, l + sw, cb);
        c.translate(l, ct - scroll.value);
        // (what of the content shows, in its own place: a row scrolled out of it is not drawn)
        visT = top + 16 * dp - ct + scroll.value; visB = cb - ct + scroll.value;
        float plA = plateA.value * a * pa;
        if (plA > 0.004f && (page == QUICK || allowed) && cells + (page == NOTICES && !allowed ? 1 : 0) > 0) {
            // the chosen cell's plate (and the pad's ring on it, not after a touch)
            float px = plateX.value, py = plateY.value, pw = plateW.value, ph = plateH.value, rad = Tokens.CORNER_LARGE * dp;
            plateDrawnT = py + ct - scroll.value; plateDrawnB = plateDrawnT + ph;
            d.fade = a * pa;
            if (page == QUICK) drawQuick(c); else drawNotices(c);
            drawHover(c);
            // (the ring over the cells: each cell's own colour follows the plate as it nears, near())
            d.fade = plA;
            if (!touchHid) d.focusRing(c, px, py, px + pw, py + ph, rad, 1f);
        } else {
            d.fade = a * pa;
            if (page == QUICK) drawQuick(c); else drawNotices(c);
            drawHover(c);
        }
        c.restoreToCount(save);
        // the heading over a list scrolled under it (its words never under a row's), then the title
        d.fade = a;
        if (scroll.value > 0.5f) {
            d.fill.setColor(d.f(t.surfaceContainer));
            c.drawRect(l + 3 * dp, top + 16 * dp, l + sw - 3 * dp, ct, d.fill);
        }
        d.fade = a * pa;
        d.label(c, page == QUICK ? wQuick : wNotices, l + 24 * dp, top + 24 * dp + d.px(Tokens.TITLE_LARGE), Tokens.TITLE_LARGE, d.medium, t.onSurface);
        // the foot: solid (the sheet rises from behind it), its own hints over it
        d.fade = 1f;
        d.fill.setColor(Draw.withAlpha(t.surfaceContainerLowest, a));
        c.drawRect(-W, H - fh, 2 * W, H, d.fill);
        d.fade = a;
        drawFoot(c, H - fh, fh);
        d.fade = 1f;
        // TalkBack's focus, where it is not on the pad's (its boxes are the screen's: drawn unmirrored)
        int unflip = c.save();
        if (rtl) c.scale(-1f, 1f, getWidth() / 2f, 0f);
        nodes.drawRing(c, a11yRing, (Tokens.FOCUS_GAP + Tokens.FOCUS_OUTLINE / 2) * dp, Tokens.CORNER_LARGE * dp);
        c.restoreToCount(unflip);
        if (moving) postInvalidateOnAnimation(); else lastFrame = 0;
    }

    private void drawHover(Canvas c) {
        float base = d.fade;
        for (int k = 0; k < 2; k++) {
            int cc = k == 0 ? hov : pv;
            float al = k == 0 ? hoverIn.value : hoverOut.value;
            if (al <= 0.004f || cc == Integer.MIN_VALUE || cc >= cells || cc < -2 || cc == -1) continue;
            if (cc == -2 && (page != NOTICES || allowed)) continue;
            if (cc >= 0 && page == NOTICES && !allowed) continue;
            float cl, ctp, cr, cbt;
            if (cc == -2) { float bw = d.width(wAllow, Tokens.LABEL_LARGE, d.medium) + 48 * d.dp, by = emptyH() - clearRowH(); cl = 16 * d.dp; cr = cl + bw; ctp = by; cbt = by + clearRowH(); }
            else { int r = rowOf(cc); cl = cellL[cc]; cr = cellR[cc]; ctp = rowTop[r]; cbt = ctp + rowH[r]; }
            d.fade = base * al;
            d.round(c, cl, ctp, cr, cbt, Tokens.CORNER_LARGE * d.dp, Draw.withAlpha(d.t.onSurface, 0.08f));
        }
        d.fade = base;
    }

    // the content's part inside the sheet's clip (content px; paint sets it each frame)
    private float visT, visB;

    private void drawQuick(Canvas c) {
        Tokens t = d.t;
        float dp = d.dp;
        for (int r = 0; r < rows; r++) {
            float y = rowTop[r], h = rowH[r];
            if (y + h < visT || y > visB) continue;
            for (int k = rowFirst[r]; k < rowFirst[r] + rowCells[r]; k++) {
                int q = cellKind[k];
                float l = cellL[k], rt = cellR[k];
                float f = near(k, y, h);
                if (Shade.slider(q)) { drawSlider(c, q, l, y, rt, y + h, f); continue; }
                float on = q == Shade.Q_SAFE || q == Shade.Q_NOTICES ? 0f : lit[q].value;
                int bg = q == Shade.Q_SAFE ? t.tertiaryContainer : Draw.mix(Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, f), t.primaryContainer, on);
                int ink = q == Shade.Q_SAFE ? t.onTertiaryContainer : Draw.mix(Draw.mix(t.onSurface, t.onSecondaryContainer, f), t.onPrimaryContainer, on);
                d.round(c, l, y, rt, y + h, Tokens.CORNER_LARGE * dp, bg);
                glyphBg = bg;
                if (q == Shade.Q_SAFE) {
                    float cy = y + h / 2;
                    glyph(c, q, l + 28 * dp, cy, ink);
                    d.label(c, qName[q], l + 52 * dp, cy + 0.34f * d.px(Tokens.LABEL_LARGE), Tokens.LABEL_LARGE, d.medium, ink);
                    continue;
                }
                glyph(c, q, l + 28 * dp, y + 28 * dp, ink);
                float base = y + 16 * dp + 24 * dp + 8 * dp + d.px(Tokens.LABEL_LARGE), base2 = base + 1.35f * d.px(Tokens.BODY_MEDIUM);
                // (a line wholly outside the clip, scrolled out: not drawn)
                if (base + 0.3f * d.px(Tokens.LABEL_LARGE) >= visT && base - d.px(Tokens.LABEL_LARGE) <= visB)
                    d.label(c, cutName(q, rt - l - 28 * dp), l + 16 * dp, base, Tokens.LABEL_LARGE, d.medium, ink);
                String s = q == Shade.Q_NOTICES ? noticesWords() : state[q] == Shade.NONE ? wSettings : state[q] == Shade.ON ? wOn : wOff;
                if (base2 + 0.3f * d.px(Tokens.BODY_MEDIUM) >= visT && base2 - d.px(Tokens.BODY_MEDIUM) <= visB)
                    d.label(c, cutState(q, s, rt - l - 28 * dp), l + 16 * dp, base2, Tokens.BODY_MEDIUM, d.regular, Draw.mix(ink, bg, 0.2f));
            }
        }
    }

    /**
     * how much of the plate is on cell k (whose row is at top, h tall): 1 on it, 0 a cell away; the cell's colour
     * follows the plate as it glides (no colour cut in a frame), and fades with it after a touch
     */
    private float near(int k, float top, float h) {
        if (cells == 0) return 0f;
        float cw = Math.max(1f, cellR[k] - cellL[k]);
        float dx = Math.abs(plateX.value + plateW.value / 2 - (cellL[k] + cw / 2)) / cw, dy = Math.abs(plateY.value + plateH.value / 2 - (top + h / 2)) / Math.max(1f, h);
        return Math.max(0f, Math.min(1f, 1f - Math.max(dx, dy))) * plateA.value;
    }

    // the tiles' names cut once per width (never in every frame: cutName keeps the last)
    private final String[] nameCut = new String[Shade.Q_COUNT];
    private final float[] nameAt = new float[Shade.Q_COUNT];
    private final String[] nameFor = new String[Shade.Q_COUNT];

    private String cutName(int q, float w) {
        if (nameFor[q] != qName[q] || nameAt[q] != w) {
            d.text.setTypeface(d.medium);
            d.text.setTextSize(d.px(Tokens.LABEL_LARGE));
            nameCut[q] = d.cut(qName[q], w);
            nameFor[q] = qName[q]; nameAt[q] = w;
        }
        return nameCut[q];
    }

    // (and their states, the same way: "In Settings" in a long language ends in an ellipsis inside its tile)
    private final String[] stateCut = new String[Shade.Q_COUNT];
    private final float[] stateAt = new float[Shade.Q_COUNT];
    private final String[] stateFor = new String[Shade.Q_COUNT];

    private String cutState(int q, String s, float w) {
        if (stateFor[q] != s || stateAt[q] != w) {
            d.text.setTypeface(d.regular);
            d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
            stateCut[q] = d.cut(s, w);
            stateFor[q] = s; stateAt[q] = w;
        }
        return stateCut[q];
    }

    private String noticesWords() {
        if (countWords == null) countWords = Lang.number(getContext(), notices.size());
        return countWords;
    }

    private void drawSlider(Canvas c, int q, float l, float tp, float r, float b, float f) {
        Tokens t = d.t;
        float dp = d.dp, v = Math.max(0f, Math.min(1f, (q == Shade.Q_BRIGHT ? brightAt : volAt).value));
        d.round(c, l, tp, r, b, Tokens.CORNER_LARGE * dp, Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, f));
        int ink = Draw.mix(t.onSurface, t.onSecondaryContainer, f);
        float base = tp + 12 * dp + d.px(Tokens.TITLE_SMALL);
        glyph(c, q, l + 28 * dp, base - 0.34f * d.px(Tokens.TITLE_SMALL), ink);
        d.label(c, qName[q], l + 48 * dp, base, Tokens.TITLE_SMALL, d.medium, ink);
        String pct = q == Shade.Q_BRIGHT ? brightPct() : volPct();
        float pw = d.width(pct, Tokens.LABEL_LARGE, d.medium);
        d.label(c, pct, r - 16 * dp - pw, base, Tokens.LABEL_LARGE, d.medium, ink);
        // the track: filled to the value in the primary colour, the rest the container's, a thumb at the value (M3's slider)
        float tl = l + 16 * dp, tr = r - 16 * dp, cy = b - 20 * dp, x = tl + v * (tr - tl);
        d.round(c, tl, cy - 8 * dp, tr, cy + 8 * dp, Tokens.PILL, t.surfaceContainerHighest);
        if (x > tl + 1) d.round(c, tl, cy - 8 * dp, Math.max(x, tl + 16 * dp), cy + 8 * dp, Tokens.PILL, t.primary);
        d.round(c, x - 2 * dp, cy - 14 * dp, x + 2 * dp, cy + 14 * dp, Tokens.PILL, t.primary);
    }

    // the sliders' percentages, made when the value changes (in the key or touch that changes it, never in a frame)
    private int brightPctOf = -1, volPctOf = -1;
    private String brightPctS, volPctS;
    private String brightPct() {
        int p = Math.round(100f * bright / brightMax);
        if (p != brightPctOf) { brightPctOf = p; brightPctS = Lang.percent(getContext(), p); }
        return brightPctS;
    }
    private String volPct() {
        int p = Math.round(100f * vol / volMax);
        if (p != volPctOf) { volPctOf = p; volPctS = Lang.percent(getContext(), p); }
        return volPctS;
    }

    private void drawNotices(Canvas c) {
        Tokens t = d.t;
        float dp = d.dp, w = sw();
        if (!allowed || noticeCount == 0) {
            String s1 = allowed ? wNone : wOff2;
            String[] more = allowed ? noneCut : offCut;
            float y = 12 * dp + d.px(Tokens.TITLE_MEDIUM);
            d.label(c, s1, 16 * dp, y, Tokens.TITLE_MEDIUM, d.medium, t.onSurface);
            for (int j = 0; j < 2 && more[j] != null; j++)
                d.label(c, more[j], 16 * dp, y + (j + 1) * 1.45f * d.px(Tokens.BODY_MEDIUM), Tokens.BODY_MEDIUM, d.regular, t.onSurfaceVariant);
            if (!allowed) {
                float by = emptyH() - clearRowH(), bw = d.width(wAllow, Tokens.LABEL_LARGE, d.medium) + 48 * dp;
                d.round(c, 16 * dp, by, 16 * dp + bw, by + clearRowH(), Tokens.PILL, t.primary);
                d.label(c, wAllow, 16 * dp + 24 * dp, by + clearRowH() / 2 + 0.34f * d.px(Tokens.LABEL_LARGE), Tokens.LABEL_LARGE, d.medium, t.onPrimary);
            }
            return;
        }
        for (int r = 0; r < rows; r++) {
            int k = rowFirst[r], kind = cellKind[k];
            float y = rowTop[r], h = rowH[r];
            if (y - scroll.value > height.value || y + h - scroll.value < 0) continue;	// (out of view: not drawn)
            float f = near(k, y, h);
            if (kind == CLEAR) {
                d.round(c, cellL[k], y, cellR[k], y + h, Tokens.PILL, Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, f));
                d.label(c, wClear, cellL[k] + 24 * dp, y + h / 2 + 0.34f * d.px(Tokens.LABEL_LARGE), Tokens.LABEL_LARGE, d.medium, Draw.mix(t.onSurface, t.onSecondaryContainer, f));
                continue;
            }
            Shade.Notice n = notices.get(kind);
            int bg = Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, f), ink = Draw.mix(t.onSurface, t.onSecondaryContainer, f),
                    ink2 = Draw.mix(t.onSurfaceVariant, t.onSecondaryContainer, f);
            d.round(c, 16 * dp, y, w - 16 * dp, y + h, Tokens.CORNER_LARGE * dp, bg);
            float ix = 16 * dp + 16 * dp + 20 * dp, iy = y + 12 * dp + 20 * dp;
            if (n.icon instanceof Bitmap) {
                d.fill.setColor(d.f(t.surfaceContainerHighest));
                c.drawCircle(ix, iy, 20 * dp, d.fill);
                d.picture(c, (Bitmap) n.icon, ix - 16 * dp, iy - 16 * dp, ix + 16 * dp, iy + 16 * dp, 1f, 0f);
            } else d.avatar(c, ix, iy, 17 * dp, nLetter[kind]);
            float tx = 16 * dp + 16 * dp + 40 * dp + 16 * dp, base = y + 12 * dp + d.px(Tokens.LABEL_MEDIUM);
            d.label(c, nApp[kind], tx, base, Tokens.LABEL_MEDIUM, d.medium, ink2);
            float ww = d.width(nWhen[kind], Tokens.LABEL_MEDIUM, d.medium);
            d.label(c, nWhen[kind], w - 32 * dp - ww, base, Tokens.LABEL_MEDIUM, d.medium, ink2);
            base += 1.35f * d.px(Tokens.TITLE_SMALL);
            d.label(c, nTitle[kind], tx, base, Tokens.TITLE_SMALL, d.medium, ink);
            base += 1.35f * d.px(Tokens.BODY_MEDIUM);
            d.label(c, nText[kind], tx, base, Tokens.BODY_MEDIUM, d.regular, ink2);
        }
    }

    /** the foot: the hints of the place the focus is on (B's last), on a line or two */
    private void drawFoot(Canvas c, float top, float h) {
        float dp = d.dp, x = 24 * dp, room = getWidth() - 24 * dp, line = Math.max(56 * dp, 24 * d.glyph + 32 * dp), cy = top + line / 2;
        if (hintSlider) {
            if (x + lrWidth(wAdjust) > room) { x = 24 * dp; cy += line; }
            x += leftRight(c, wAdjust, x, cy) + Bottom.GAP * dp;
        }
        for (int i = 0; i < hintCount; i++) {
            float w = d.hintWidth(hintB[i], hintW[i]);
            if (x + w > room && x > 24 * dp) { x = 24 * dp; cy += line; }
            x += d.hint(c, hintB[i], hintW[i], x, cy, i == 0 && !hintSlider) + Bottom.GAP * dp;
        }
    }

    /** a disc with a chevron left and one right (the D-pad's sides), and its word; its width */
    private float leftRight(Canvas c, String what, float x, float cy) {
        float h = 24 * d.glyph, mx = x + h / 2, a = 4.5f * d.glyph, gap = 2.5f * d.glyph;
        d.round(c, x, cy - h / 2, x + h, cy + h / 2, Tokens.PILL, d.t.surfaceContainerHighest);
        d.line.setColor(d.f(d.t.onSurface));
        d.line.setStrokeWidth(1.8f * d.dp);
        c.drawLine(mx - gap, cy - a, mx - gap - a, cy, d.line);
        c.drawLine(mx - gap - a, cy, mx - gap, cy + a, d.line);
        c.drawLine(mx + gap, cy - a, mx + gap + a, cy, d.line);
        c.drawLine(mx + gap + a, cy, mx + gap, cy + a, d.line);
        d.label(c, what, x + h + 8 * d.dp, cy + 5 * d.sp, Tokens.LABEL_LARGE, d.medium, d.t.onSurface);
        return lrWidth(what);
    }

    /** a setting's glyph, 24 dp, centred on cx, cy: lines, circles and arcs only (nothing made while drawing) */
    private void glyph(Canvas c, int q, float cx, float cy, int color) {
        float u = d.dp;
        Paint p = d.line;
        p.setColor(d.f(color));
        p.setStrokeWidth(2 * u);
        Paint f = d.fill;
        f.setColor(d.f(color));
        switch (q) {
            case Shade.Q_WIFI: d.wifi(c, cx, cy + 7 * u, 18 * u, state[q] == Shade.ON ? 4 : 0, color); break;
            case Shade.Q_BT:
                c.drawLine(cx - 1 * u, cy - 9 * u, cx - 1 * u, cy + 9 * u, p);
                c.drawLine(cx - 1 * u, cy - 9 * u, cx + 5 * u, cy - 4 * u, p);
                c.drawLine(cx + 5 * u, cy - 4 * u, cx - 6 * u, cy + 5 * u, p);
                c.drawLine(cx - 1 * u, cy + 9 * u, cx + 5 * u, cy + 4 * u, p);
                c.drawLine(cx + 5 * u, cy + 4 * u, cx - 6 * u, cy - 5 * u, p);
                break;
            case Shade.Q_AIRPLANE:
                c.drawLine(cx, cy - 10 * u, cx, cy + 8 * u, p);
                c.drawLine(cx - 9 * u, cy + 2 * u, cx, cy - 3 * u, p);
                c.drawLine(cx + 9 * u, cy + 2 * u, cx, cy - 3 * u, p);
                c.drawLine(cx - 4 * u, cy + 10 * u, cx, cy + 7 * u, p);
                c.drawLine(cx + 4 * u, cy + 10 * u, cx, cy + 7 * u, p);
                break;
            case Shade.Q_ROTATE:
                arc.set(cx - 8 * u, cy - 8 * u, cx + 8 * u, cy + 8 * u);
                c.drawArc(arc, 200, 250, false, p);
                c.drawLine(cx - 8 * u, cy - 3 * u, cx - 9 * u, cy - 8 * u, p);
                c.drawLine(cx - 8 * u, cy - 3 * u, cx - 3 * u, cy - 4 * u, p);
                break;
            case Shade.Q_BRIGHT:
                c.drawCircle(cx, cy, 4 * u, f);
                for (int i = 0; i < 8; i++) {
                    float ang = (float) (i * Math.PI / 4), s = (float) Math.sin(ang), co = (float) Math.cos(ang);
                    c.drawLine(cx + co * 7 * u, cy + s * 7 * u, cx + co * 10 * u, cy + s * 10 * u, p);
                }
                break;
            case Shade.Q_VOLUME:
                c.drawRect(cx - 9 * u, cy - 3 * u, cx - 5 * u, cy + 3 * u, f);
                c.drawLine(cx - 5 * u, cy - 3 * u, cx + 1 * u, cy - 8 * u, p);
                c.drawLine(cx + 1 * u, cy - 8 * u, cx + 1 * u, cy + 8 * u, p);
                c.drawLine(cx + 1 * u, cy + 8 * u, cx - 5 * u, cy + 3 * u, p);
                arc.set(cx - 3 * u, cy - 7 * u, cx + 9 * u, cy + 7 * u);
                c.drawArc(arc, -50, 100, false, p);
                break;
            case Shade.Q_QUIET:
                // (a crescent: a disc, and the tile's colour over its side)
                c.drawCircle(cx, cy, 8 * u, f);
                f.setColor(d.f(glyphBg));
                c.drawCircle(cx + 4.5f * u, cy - 3.5f * u, 7 * u, f);
                break;
            case Shade.Q_NOTICES: d.bell(c, cx, cy, u, color); break;
            default:
                d.alert(c, cx, cy, 10 * u, color);
        }
    }

    // ---- what the checks read -------------------------------------------------------------------------------------
    int rows() { return rows; }
    int focusRow() { return row; }
    int focusCol() { return col; }
    float plateAlpha() { return plateA.value; }
    float scrolled() { return scroll.value; }
    float sheetHeight() { return height.value; }
    float footHeight() { return foot(); }
    /** the middle of cell c (layout px), to tap it */
    float cellX(int c) { return left() + (cellL[c] + cellR[c]) / 2; }
    float cellY(int c) { return sheetTop() + head() - scroll.value + rowTop[rowOf(c)] + rowH[rowOf(c)] / 2; }
    int cellOf(int kind) { for (int i = 0; i < cells; i++) if (cellKind[i] == kind) return i; return -1; }
}
