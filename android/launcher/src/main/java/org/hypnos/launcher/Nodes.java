package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.accessibility.AccessibilityNodeProvider;

/**
 * What TalkBack, Switch Access and Select to Speak see of a view drawn in onDraw: its items as virtual nodes (the
 * platform's AccessibilityNodeProvider; no androidx). The view says what its items are (Host): how many there are now,
 * what each one is (its words, its role, its state, where it is drawn, what can be done to it), which one the pad's
 * focus is on, and does what an action asks exactly as the pad or a touch would. Nodes builds the nodes from that,
 * moves the accessibility focus, sends the events (all outside onDraw: an event allocates) and keeps the pad's focus
 * and TalkBack's in step: the pad moving moves TalkBack's focus there, TalkBack moving to an item the pad can focus
 * moves the pad's focus there. The view draws an accessibility-focus ring (drawRing) only when the two differ.
 *
 * Ids: an item's id is 0..nodeCount()-1, in reading order; the view is HOST. A node's parent is the view or another
 * node (a row's tiles in the row, a tab in the strip), so lists, grids and tab strips carry their collection info.
 *
 * The view: return the Nodes from getAccessibilityNodeProvider, pass dispatchHoverEvent to hover() first, call
 * padMoved() when its focus moves, changed() when what it shows changes (throttled), pane() when a page or tab opens.
 */
final class Nodes extends AccessibilityNodeProvider {
    /** the view itself (AccessibilityNodeProvider.HOST_VIEW_ID); NONE: no node */
    static final int HOST = View.NO_ID, NONE = Integer.MIN_VALUE;
    // roles, as class names TalkBack knows
    static final String BUTTON = "android.widget.Button", TEXT = "android.widget.TextView", IMAGE = "android.widget.ImageView",
            CHECKBOX = "android.widget.CheckBox", RADIO = "android.widget.RadioButton", SWITCH = "android.widget.Switch", SEEKBAR = "android.widget.SeekBar",
            PROGRESS = "android.widget.ProgressBar", TAB = "android.app.ActionBar$Tab", TABS = "android.widget.TabWidget",
            LIST = "android.widget.ListView", ROW = "android.widget.HorizontalScrollView", GRID = "android.widget.GridView",
            FIELD = "android.widget.EditText", GROUP = "android.view.ViewGroup";
    // a node's flags
    static final int CLICK = 1, LONG_CLICK = 1 << 1, CHECKABLE = 1 << 2, CHECKED = 1 << 3, SELECTED = 1 << 4, DISABLED = 1 << 5,
            HEADING = 1 << 6, FOCUS = 1 << 7, SCROLL_FORWARD = 1 << 8, SCROLL_BACKWARD = 1 << 9, DISMISS = 1 << 10, RANGE = 1 << 11,
            HIDDEN = 1 << 12, LIVE = 1 << 13;
    /** how often a change of what the view shows is told at most */
    static final long CHANGE_MS = 100;
    /** the custom actions' ids (Node.custom): CUSTOM + 0, + 1, ... (outside the platform's standard ids) */
    static final int CUSTOM = 0x48790000;

    /** One item as the view describes it (filled by Host.node; reset before each). */
    static final class Node {
        CharSequence text, state, hint, longLabel, clickLabel;
        String role = TEXT;
        int parent = HOST, flags;
        /** where it is drawn, in the view's pixels */
        final Rect r = new Rect();
        /** a slider's range (flag RANGE) */
        float min, max = 1, now;
        /** a container (a list, a grid, a tab strip): its rows and columns, 0 not one */
        int rows, cols;
        /** an item of a container: its row and column (-1: not one) */
        int row = -1, col = -1;
        /** up to 4 custom actions (X: details, Y: favourite, ...): their labels; act() gets CUSTOM + index */
        final CharSequence[] custom = new CharSequence[4];

        void reset() {
            text = state = hint = longLabel = clickLabel = null;
            role = TEXT;
            parent = HOST;
            flags = 0;
            r.set(0, 0, 0, 0);
            min = now = 0;
            max = 1;
            rows = cols = 0;
            row = col = -1;
            for (int i = 0; i < custom.length; i++) custom[i] = null;
        }
        boolean has(int f) { return (flags & f) != 0; }
    }

    /** the view's side */
    interface Host {
        /** how many items there are now (ids 0..n-1, in reading order) */
        int nodeCount();
        /** what item id is (n is reset); may allocate (never called from onDraw) */
        void node(int id, Node n);
        /** where item id is drawn (r: the view's pixels); called from onDraw for the ring: allocates nothing */
        void bounds(int id, Rect r);
        /** the item at x, y (the smallest, deepest one), or HOST */
        int nodeAt(float x, float y);
        /** the item the pad's focus is on, or HOST */
        int padFocus();
        /**
         * Do what action asks of item id, exactly as the pad or a touch would: AccessibilityNodeInfo.ACTION_CLICK,
         * ACTION_LONG_CLICK, ACTION_FOCUS (the pad's focus to it), ACTION_SCROLL_FORWARD/BACKWARD, ACTION_DISMISS,
         * the set-progress action (value: the new value), CUSTOM + i. true: done.
         */
        boolean act(int id, int action, float value);
    }

    private final View view;
    private final Host h;
    private final AccessibilityManager am;
    private final Node n = new Node();
    private final Rect tmp = new Rect();
    private final RectF ringF = new RectF();
    private final int[] where = new int[2];
    private int a11y = NONE, hovered = NONE, lastPad = NONE;
    private CharSequence pane;
    private boolean pending;
    private final Runnable flush = () -> { pending = false; content(); };
    private static final int SET_PROGRESS = AccessibilityAction.ACTION_SET_PROGRESS.getId();

    Nodes(View view, Host host) {
        this.view = view;
        this.h = host;
        Context c = view.getContext();
        am = c == null ? null : c.getSystemService(AccessibilityManager.class);
    }

    /** an accessibility service is on (nothing is sent otherwise) */
    boolean on() { return am != null && am.isEnabled(); }

    /** the item TalkBack's focus is on, or NONE */
    int focused() { return a11y; }

    // ---- the provider

    @Override
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
        int count = h.nodeCount();
        if (id == HOST) {
            AccessibilityNodeInfo info = new AccessibilityNodeInfo(view);
            view.onInitializeAccessibilityNodeInfo(info);
            for (int i = 0; i < count; i++) if (parentOf(i) == HOST) info.addChild(view, i);
            return info;
        }
        if (id < 0 || id >= count) return null;
        n.reset();
        h.node(id, n);
        AccessibilityNodeInfo info = new AccessibilityNodeInfo(view, id);
        info.setPackageName(view.getContext().getPackageName());
        info.setClassName(n.role);
        if (n.parent == HOST) info.setParent(view); else info.setParent(view, n.parent);
        if (IMAGE.equals(n.role)) info.setContentDescription(n.text); else info.setText(n.text);
        if (n.state != null) info.setStateDescription(n.state);
        if (n.hint != null) info.setHintText(n.hint);
        // (a live region: TalkBack says its words when they change, an error that came, without moving its focus)
        if (n.has(LIVE)) info.setLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bounds(info, n.r);
        info.setEnabled(!n.has(DISABLED));
        info.setHeading(n.has(HEADING));
        info.setCheckable(n.has(CHECKABLE));
        info.setChecked(n.has(CHECKED));
        info.setSelected(n.has(SELECTED));
        boolean focusable = n.has(FOCUS);
        info.setFocusable(focusable);
        boolean padHere = id == h.padFocus();
        info.setFocused(padHere);
        if (focusable && !padHere) info.addAction(AccessibilityAction.ACTION_FOCUS);
        info.setAccessibilityFocused(a11y == id);
        info.addAction(a11y == id ? AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS : AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
        boolean enabled = !n.has(DISABLED);
        if (n.has(CLICK) && enabled) {
            info.setClickable(true);
            info.addAction(n.clickLabel == null ? AccessibilityAction.ACTION_CLICK
                    : new AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, n.clickLabel));
        }
        if (n.has(LONG_CLICK) && enabled) {
            info.setLongClickable(true);
            info.addAction(n.longLabel == null ? AccessibilityAction.ACTION_LONG_CLICK
                    : new AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, n.longLabel));
        }
        if (n.has(SCROLL_FORWARD | SCROLL_BACKWARD)) info.setScrollable(true);
        if (n.has(SCROLL_FORWARD)) info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (n.has(SCROLL_BACKWARD)) info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (n.has(DISMISS)) {
            info.setDismissable(true);
            info.addAction(AccessibilityAction.ACTION_DISMISS);
        }
        if (n.has(RANGE)) {
            info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, n.min, n.max, n.now));
            if (enabled) info.addAction(AccessibilityAction.ACTION_SET_PROGRESS);
        }
        for (int i = 0; i < n.custom.length; i++)
            if (n.custom[i] != null && enabled) info.addAction(new AccessibilityAction(CUSTOM + i, n.custom[i]));
        if (n.rows > 0 || n.cols > 0)
            info.setCollectionInfo(new AccessibilityNodeInfo.CollectionInfo(Math.max(1, n.rows), Math.max(1, n.cols), false,
                    AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
        if (n.row >= 0 || n.col >= 0)
            info.setCollectionItemInfo(new AccessibilityNodeInfo.CollectionItemInfo(Math.max(0, n.row), 1, Math.max(0, n.col), 1,
                    n.has(HEADING), n.has(SELECTED)));
        // (its children: the items whose parent it is; the parent's own words are read before them)
        for (int i = 0; i < count; i++) if (i != id && parentOf(i) == id) info.addChild(view, i);
        return info;
    }

    /** item i's parent (n is used: call before filling it for another) */
    private int parentOf(int i) {
        n.reset();
        h.node(i, n);
        return n.has(HIDDEN) ? NONE : n.parent;
    }

    /** the bounds in the view (clipped to it) and on the screen; off the view: not visible to the user */
    @SuppressWarnings("deprecation")
    private void bounds(AccessibilityNodeInfo info, Rect r) {
        int w = view.getWidth(), hh = view.getHeight();
        tmp.set(Math.max(0, r.left), Math.max(0, r.top), Math.min(w, r.right), Math.min(hh, r.bottom));
        boolean shown = tmp.right > tmp.left && tmp.bottom > tmp.top && !n.has(HIDDEN);
        if (!shown) tmp.set(0, 0, 0, 0);
        info.setVisibleToUser(shown);
        info.setBoundsInParent(tmp);
        view.getLocationOnScreen(where);
        tmp.set(tmp.left + where[0], tmp.top + where[1], tmp.right + where[0], tmp.bottom + where[1]);
        info.setBoundsInScreen(tmp);
    }

    @Override
    public boolean performAction(int id, int action, Bundle args) {
        if (id == HOST) return view.performAccessibilityAction(action, args);
        if (id < 0 || id >= h.nodeCount()) return false;
        switch (action) {
            case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS: {
                if (a11y == id) return false;
                a11yTo(id);
                // (TalkBack moved to an item the pad can focus: the pad's focus follows)
                n.reset();
                h.node(id, n);
                if (n.has(FOCUS) && h.padFocus() != id) {
                    h.act(id, AccessibilityNodeInfo.ACTION_FOCUS, 0);
                    lastPad = h.padFocus();
                }
                return true;
            }
            case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                if (a11y != id) return false;
                a11y = NONE;
                view.invalidate();
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                return true;
            case AccessibilityNodeInfo.ACTION_FOCUS: {
                boolean done = h.act(id, action, 0);
                padMoved();
                return done;
            }
            default: {
                float value = action == SET_PROGRESS && args != null ? args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE) : 0;
                boolean done = h.act(id, action, value);
                if (done && action == AccessibilityNodeInfo.ACTION_CLICK) send(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                if (done && action == AccessibilityNodeInfo.ACTION_LONG_CLICK) send(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                if (done) padMoved();
                return done;
            }
        }
    }

    @Override
    public AccessibilityNodeInfo findFocus(int focus) {
        int id = focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY ? a11y : h.padFocus();
        return id >= 0 && id < h.nodeCount() ? createAccessibilityNodeInfo(id) : null;
    }

    // ---- the view's side

    /** a hover (touch exploration): the item under it is entered; true: handled */
    boolean hover(MotionEvent e) {
        if (am == null || !am.isEnabled() || !am.isTouchExplorationEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE: {
                int id = h.nodeAt(e.getX(), e.getY());
                hoverTo(id < 0 ? NONE : id);
                return id >= 0;
            }
            case MotionEvent.ACTION_HOVER_EXIT:
                if (hovered == NONE) return false;
                hoverTo(NONE);
                return true;
            default:
                return false;
        }
    }

    private void hoverTo(int id) {
        if (id == hovered) return;
        int was = hovered;
        hovered = id;
        if (id != NONE) send(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
        if (was != NONE) send(was, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
    }

    /** the pad's focus moved (or may have): told, and TalkBack's focus goes with it. Not from onDraw */
    void padMoved() {
        int p = h.padFocus();
        if (p == lastPad) return;
        lastPad = p;
        if (!on() || p < 0) return;
        send(p, AccessibilityEvent.TYPE_VIEW_FOCUSED);
        if (a11y != NONE && a11y != p) a11yTo(p);
    }

    /** TalkBack's focus to item id (the one before cleared) */
    private void a11yTo(int id) {
        int was = a11y;
        a11y = id;
        view.invalidate();
        if (was != NONE && was < h.nodeCount()) send(was, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
        send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
    }

    /** what the view shows changed: told at most once per CHANGE_MS (the whole subtree). Not from onDraw */
    void changed() {
        if (a11y != NONE && a11y >= h.nodeCount()) { a11y = NONE; view.invalidate(); }
        if (hovered != NONE && hovered >= h.nodeCount()) hovered = NONE;
        if (!on() || pending) return;
        pending = true;
        view.postDelayed(flush, CHANGE_MS);
    }

    private void content() {
        if (!on()) return;
        AccessibilityEvent e = new AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        e.setSource(view);
        e.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
        e.setPackageName(view.getContext().getPackageName());
        ViewParent p = view.getParent();
        if (p != null) p.requestSendAccessibilityEvent(view, e);
    }

    /** the screen's pane title (a page or a sheet opened, a tab shown): TalkBack says it when it changes */
    void pane(CharSequence title) {
        if (title == null ? pane == null : title.equals(pane)) return;
        pane = title;
        view.setAccessibilityPaneTitle(title);
    }

    /** item id was selected (a tab, a choice): TalkBack says it */
    void selected(int id) { send(id, AccessibilityEvent.TYPE_VIEW_SELECTED); }

    /** an event about item id, with its words and role */
    private void send(int id, int type) {
        if (!on() || id < 0 || id >= h.nodeCount()) return;
        n.reset();
        h.node(id, n);
        AccessibilityEvent e = new AccessibilityEvent(type);
        e.setSource(view, id);
        e.setPackageName(view.getContext().getPackageName());
        e.setClassName(n.role);
        if (n.text != null) {
            e.getText().add(n.text);
            e.setContentDescription(n.text);
        }
        if (n.col >= 0) e.setFromIndex(n.col);
        ViewParent p = view.getParent();
        if (p != null) p.requestSendAccessibilityEvent(view, e);
    }

    // ---- the ring

    /**
     * Where to draw the accessibility-focus ring (r: the item's bounds), or false: none (TalkBack is off, or its focus
     * is on the item the pad's focus is on, which is already ringed). Allocates nothing.
     */
    boolean ring(Rect r) {
        if (a11y == NONE || a11y == h.padFocus() || a11y >= h.nodeCount()) return false;
        h.bounds(a11y, r);
        return r.right > r.left && r.bottom > r.top;
    }

    /** the accessibility-focus ring, where ring() says (stroke: the ring's paint; out and radius in px). onDraw-safe */
    void drawRing(Canvas c, Paint stroke, float out, float radius) {
        if (!ring(tmp)) return;
        ringF.set(tmp.left - out, tmp.top - out, tmp.right + out, tmp.bottom + out);
        c.drawRoundRect(ringF, radius, radius, stroke);
    }

    /** r grown around its centre to at least min px each way (a touch target of 48 dp) */
    static void atLeast(Rect r, int min) {
        int w = r.right - r.left, hh = r.bottom - r.top;
        if (w < min) { int g = (min - w + 1) / 2; r.left -= g; r.right = r.left + min; }
        if (hh < min) { int g = (min - hh + 1) / 2; r.top -= g; r.bottom = r.top + min; }
    }
}
