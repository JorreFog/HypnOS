package org.hypnos.thormenu;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.List;

/**
 * The menu (and HypnOS settings) for TalkBack, Switch Access, Select to Speak and the rest: MenuView draws everything
 * itself, so without this the accessibility services saw one empty view. This is the platform's own API only
 * (AccessibilityNodeProvider, no androidx): a virtual node for every item MenuView draws that does or says something,
 * built when a service asks for it (nothing here runs per frame or while no service is on).
 *
 * The tree (ids): the view; the tabs (TAB_STRIP, a TabWidget with a collection of TAB + i); the title (TITLE, a heading:
 * the game, or the page of settings); the statistics chip (CHIP); the pad's drawing (ART: Help's labels as its text);
 * the list (LIST, a ListView with a collection of rows; scrollable) with the visible rows (ROW + i, their group
 * headings SECTION + i before them); the bar's buttons (BAR + i).
 *   - each row says what it is the way the platform's own widgets do: a slider is a SeekBar (range info, set progress,
 *     scroll forward and back step it as the d-pad's right and left do), a switch a Switch (checkable, checked), a
 *     choice a Button whose state is its value (click moves on as A does, scroll forward and back as right and left),
 *     an action a Button, a row that only shows a fact a TextView; dimmed rows are disabled with their reason as hint;
 *     an app's row has the custom action "Close app" (X: it asks once, as the pad's X does);
 *   - bounds are where the items are drawn at rest, with the list's scroll as drawn (rows part-way out of the panel
 *     are cut at its edge; rows out of it have no node until it scrolls);
 *   - the pad's focus and the accessibility focus move together: a row or button given the accessibility focus
 *     gets the pad's (its highlight moves there), and a key that moves the highlight moves the accessibility focus
 *     with it; MenuView draws a ring of its own only round an item the accessibility focus is on that the pad's
 *     cannot be (a tab, the title, the chip, the drawing);
 *   - events: the focus moved (TYPE_VIEW_FOCUSED, TYPE_VIEW_ACCESSIBILITY_FOCUSED), a value changed (its state
 *     description, checked), a tab chosen (TYPE_VIEW_SELECTED), the list scrolled (TYPE_VIEW_SCROLLED), anything else
 *     that changed (TYPE_WINDOW_CONTENT_CHANGED for the subtree, at most one per THROTTLE_MS); a page of settings
 *     changes the window's pane title (MenuView.setTitle).
 * Explore by touch: a finger hovering reports the node under it (TYPE_VIEW_HOVER_ENTER / EXIT).
 */
final class MenuNodes extends AccessibilityNodeProvider {
    static final int HOST = HOST_VIEW_ID;
    /** ids: rows are 0..; the rest above any list's length */
    static final int ROW = 0, BAR = 10_000, TAB = 20_000, SECTION = 30_000, TAB_STRIP = 40_000, TITLE = 40_001, CHIP = 40_002,
        LIST = 40_003, ART = 40_004, TAG = 40_005;
    static final int NONE = Integer.MIN_VALUE;
    /** at most one "the content changed" event this often (ms) */
    static final long THROTTLE_MS = 100;
    /** the custom action that closes an app's row (the pad's X); any id the platform's own actions don't use */
    static final int ACTION_CLOSE_APP = 0x7f0b0001;
    static final int CLOSE_APP = R.string.a11y_close_app, LOADING = R.string.a11y_loading, DRAWING = R.string.a11y_drawing;
    static final String SLIDER = "android.widget.SeekBar", SWITCH = "android.widget.Switch", BUTTON = "android.widget.Button",
        TEXT = "android.widget.TextView", LIST_CLASS = "android.widget.ListView", TABS = "android.widget.TabWidget",
        TAB_CLASS = "android.app.ActionBar$Tab", IMAGE = "android.widget.ImageView";

    private final MenuView v;
    private AccessibilityManager am;
    /** the node with the accessibility focus (NONE: none), the one a hovering finger is over */
    private int focus = NONE, hovered = NONE;
    private boolean pending;
    /** throttle ticks left to wait for the pad's row to scroll into view, the accessibility focus to follow it there */
    private int follow;
    static final int FOLLOW_TICKS = 10;
    private final Runnable changedNow = this::changedNow;
    private final RectF rf = new RectF();
    private final Rect r = new Rect();
    private final int[] loc = new int[2];

    MenuNodes(MenuView v) { this.v = v; }

    private AccessibilityManager am() {
        if (am == null) am = v.getContext().getSystemService(AccessibilityManager.class);
        return am;
    }

    /** a service is on (nothing is sent otherwise) */
    boolean on() { return am() != null && am.isEnabled(); }
    /** a screen reader that moves its own focus (TalkBack): the pad's focus is mirrored into it */
    private boolean reader() { return on() && am.isTouchExplorationEnabled(); }

    int focus() { return focus; }

    // ---- ids --------------------------------------------------------------------------------------------------------
    /** the node of the pad's item (a row, or rows + i for bar button i) */
    int itemNode(int item) { final int n = v.rowCount(); return item < n ? ROW + item : BAR + item - n; }
    /** the pad's item a node is (-1: none: a tab, the title, ...) */
    int nodeItem(int id) {
        final int n = v.rowCount();
        if (id >= ROW && id < ROW + n) return id - ROW;
        if (id >= BAR && id < BAR + v.footerCount()) return n + id - BAR;
        return -1;
    }

    /** the node is there now (its item exists and, for a row, is on screen) */
    boolean exists(int id) {
        final int n = v.rowCount();
        if (id == HOST) return true;
        if (id >= ROW && id < ROW + n) return v.rowBounds(id - ROW, rf);
        if (id >= BAR && id < BAR + v.footerCount()) return true;
        if (id >= TAB && id < TAB + v.tabs().length) return true;
        if (id >= SECTION && id < SECTION + n) return !v.row(id - SECTION).section.isEmpty() && v.sectionBounds(id - SECTION, rf);
        switch (id) {
            case TAB_STRIP: return v.tabs().length > 0;
            case TITLE: return !v.title().isEmpty();
            case CHIP: return !v.stats().isEmpty();
            case TAG: return !v.tag().isEmpty();
            case ART: return v.artMode() != MenuView.ART_NONE;
            case LIST: return !(v.artMode() == MenuView.ART_FULL && n == 0);
            default: return false;
        }
    }

    /** id's bounds in the view, into out (no allocation: MenuView's ring uses it while drawing); false: not shown */
    boolean bounds(int id, RectF out) {
        final int n = v.rowCount();
        if (id >= ROW && id < ROW + n) return v.rowBounds(id - ROW, out);
        if (id >= BAR && id < BAR + v.footerCount()) { v.barBounds(id - BAR, out); return true; }
        if (id >= TAB && id < TAB + v.tabs().length) { v.tabBounds(id - TAB, out); return true; }
        if (id >= SECTION && id < SECTION + n) return v.sectionBounds(id - SECTION, out);
        switch (id) {
            case TAB_STRIP: { // (the first tab and the last: either may be the leftmost, mirrored)
                if (v.tabs().length == 0) return false;
                v.tabBounds(0, out);
                final float l = out.left, r = out.right;
                v.tabBounds(v.tabs().length - 1, out);
                out.left = Math.min(l, out.left); out.right = Math.max(r, out.right);
                return true;
            }
            case TITLE: return v.titleBounds(out);
            case CHIP: return v.chipBounds(out);
            case TAG: return v.tagBounds(out);
            case ART: return v.artBounds(out);
            case LIST: v.listBounds(out); return true;
            default: return false;
        }
    }

    // ---- the tree ----------------------------------------------------------------------------------------------------
    @Override
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
        if (id == HOST) return host();
        if (!exists(id)) return null;
        final AccessibilityNodeInfo n = new AccessibilityNodeInfo(v, id);
        n.setPackageName(v.getContext().getPackageName());
        n.setVisibleToUser(true);
        n.setEnabled(true);
        n.setParent(v);
        final int rows = v.rowCount();
        if (id >= ROW && id < ROW + rows) row(n, id - ROW);
        else if (id >= BAR && id < BAR + v.footerCount()) bar(n, id - BAR);
        else if (id >= TAB && id < TAB + v.tabs().length) {
            final int i = id - TAB;
            n.setParent(v, TAB_STRIP);
            n.setClassName(TAB_CLASS);
            n.setText(v.tabs()[i]);
            n.setSelected(i == v.tab());
            n.setCollectionItemInfo(new AccessibilityNodeInfo.CollectionItemInfo(0, 1, i, 1, false, i == v.tab()));
            n.setClickable(true);
            n.addAction(AccessibilityAction.ACTION_CLICK);
        } else if (id >= SECTION && id < SECTION + rows) {
            n.setParent(v, LIST);
            n.setClassName(TEXT);
            n.setText(v.row(id - SECTION).section);
            n.setHeading(true);
        } else switch (id) {
            case TAB_STRIP:
                n.setClassName(TABS);
                n.setCollectionInfo(new AccessibilityNodeInfo.CollectionInfo(1, v.tabs().length, false,
                    AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
                for (int c : kids(TAB_STRIP)) n.addChild(v, c);
                break;
            case TITLE:
                n.setClassName(TEXT);
                n.setText(v.title());
                n.setHeading(true);
                break;
            case CHIP:
                n.setClassName(TEXT);
                n.setText(v.stats());
                break;
            case TAG:
                n.setClassName(TEXT);
                n.setText(v.tag());
                break;
            case ART:
                n.setClassName(IMAGE);
                n.setContentDescription(artText());
                break;
            case LIST: list(n); break;
            default: return null;
        }
        place(n, id);
        if (id == focus) {
            n.setAccessibilityFocused(true);
            n.addAction(AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS);
        } else n.addAction(AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
        return n;
    }

    /** id's children, in reading order: the header's, the list's, the bar's; a list's rows on screen, each after its
     *  group's heading */
    int[] kids(int id) {
        final int rows = v.rowCount();
        final int[] k = new int[2 * rows + v.footerCount() + v.tabs().length + 6];
        int n = 0;
        if (id == HOST) {
            if (v.tabs().length > 0) k[n++] = TAB_STRIP;
            if (exists(TITLE)) k[n++] = TITLE;
            if (exists(CHIP)) k[n++] = CHIP;
            if (exists(TAG)) k[n++] = TAG;
            if (exists(ART)) k[n++] = ART;
            if (exists(LIST)) k[n++] = LIST;
            for (int i = 0; i < v.footerCount(); i++) k[n++] = BAR + i;
        } else if (id == TAB_STRIP) {
            for (int i = 0; i < v.tabs().length; i++) k[n++] = TAB + i;
        } else if (id == LIST) {
            for (int i = 0; i < rows; i++) {
                if (exists(SECTION + i)) k[n++] = SECTION + i;
                if (v.rowBounds(i, rf)) k[n++] = ROW + i;
            }
        }
        return java.util.Arrays.copyOf(k, n);
    }

    private AccessibilityNodeInfo host() {
        final AccessibilityNodeInfo n = new AccessibilityNodeInfo(v);
        v.onInitializeAccessibilityNodeInfo(n);
        for (int c : kids(HOST)) n.addChild(v, c);
        n.addAction(AccessibilityAction.ACTION_DISMISS); // (B: back to the game, or out of a page of settings)
        return n;
    }

    private void list(AccessibilityNodeInfo n) {
        final int rows = v.rowCount();
        n.setClassName(LIST_CLASS);
        n.setCollectionInfo(new AccessibilityNodeInfo.CollectionInfo(rows, 1, false,
            AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
        if (rows == 0) n.setStateDescription(Str.t(LOADING)); // (an empty page is one still loading: the indicator's)
        for (int c : kids(LIST)) n.addChild(v, c);
        // (scrolling moves the focus a page of rows, as holding the d-pad would; the list follows it)
        if (v.canScroll(1)) { n.setScrollable(true); n.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD); n.addAction(AccessibilityAction.ACTION_SCROLL_DOWN); }
        if (v.canScroll(-1)) { n.setScrollable(true); n.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD); n.addAction(AccessibilityAction.ACTION_SCROLL_UP); }
    }

    private void row(AccessibilityNodeInfo n, int i) {
        final Row r = v.row(i);
        n.setParent(v, LIST);
        n.setText(r.hint.isEmpty() ? r.label : Str.f(R.string.list_join, r.label, r.hint));
        n.setEnabled(r.enabled);
        n.setFocusable(true);
        n.setFocused(v.sel() == i);
        n.addAction(v.sel() == i ? AccessibilityAction.ACTION_CLEAR_FOCUS : AccessibilityAction.ACTION_FOCUS);
        n.setCollectionItemInfo(new AccessibilityNodeInfo.CollectionItemInfo(i, 1, 0, 1, false, v.sel() == i));
        final String foot = r.footLine();
        if (!foot.isEmpty()) n.setHintText(foot);
        final boolean asks = !r.asking.isEmpty();
        final boolean acts = r.enabled && !r.info && !(r.prompt && asks);
        switch (r.kind) {
            case Row.SLIDER:
                n.setClassName(SLIDER);
                if (r.value >= 0) {
                    n.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                        r.textMin, r.textMax, r.textMin + r.value * (r.textMax - r.textMin)));
                }
                n.setStateDescription(r.valueText);
                if (acts) {
                    n.addAction(AccessibilityAction.ACTION_SET_PROGRESS);
                    if (r.value < 1) n.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
                    if (r.value != 0) n.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
                }
                break;
            case Row.TOGGLE:
                n.setClassName(SWITCH);
                n.setCheckable(true);
                n.setChecked(r.on);
                if (!r.enabled) n.setStateDescription(r.valueText);
                break;
            case Row.CHOICE:
                n.setClassName(BUTTON);
                n.setStateDescription(r.valueText);
                if (acts && r.choices.length > 1) {
                    n.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
                    n.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
                }
                break;
            default:
                n.setClassName(r.info ? TEXT : BUTTON);
                if (!r.valueText.isEmpty()) n.setStateDescription(r.valueText);
                else if (!r.subLine().isEmpty()) n.setStateDescription(r.subLine()); // (a notice's second line)
                break;
        }
        if (asks) n.setStateDescription(r.asking);
        if (acts && r.kind != Row.SLIDER) { n.setClickable(true); n.addAction(AccessibilityAction.ACTION_CLICK); }
        if (r.closable) n.addAction(new AccessibilityAction(ACTION_CLOSE_APP, Str.t(CLOSE_APP)));
    }

    private void bar(AccessibilityNodeInfo n, int i) {
        n.setClassName(BUTTON);
        n.setText(v.footerText(i));
        final String hint = v.footerHint(i);
        if (!hint.isEmpty()) n.setHintText(hint);
        final boolean on = v.footerEnabled(i);
        n.setEnabled(on);
        n.setFocusable(true);
        final boolean focused = v.sel() == v.rowCount() + i;
        n.setFocused(focused);
        n.addAction(focused ? AccessibilityAction.ACTION_CLEAR_FOCUS : AccessibilityAction.ACTION_FOCUS);
        if (on) { n.setClickable(true); n.addAction(AccessibilityAction.ACTION_CLICK); }
    }

    /** the drawing's words: Help's labels ("A: Play or open"), else what it is */
    private String artText() {
        final Guide.Label[] g = v.guide();
        if (v.artMode() != MenuView.ART_FULL || g == null) return Str.t(DRAWING);
        String b = null;
        for (Guide.Label l : g) {
            final String what = l.sub.isEmpty() ? l.title : Str.f(R.string.list_join, l.title, l.sub);
            final String one = Str.f(R.string.a11y_guide_label, l.key, what);
            b = b == null ? one : Str.f(R.string.a11y_sentences, b, one);
        }
        return b == null ? "" : b;
    }

    /** n's bounds: in the view (parent) and on the screen */
    private void place(AccessibilityNodeInfo n, int id) {
        if (!bounds(id, rf)) rf.setEmpty();
        // (never past the view's own edges)
        r.set(Math.max(0, Math.round(rf.left)), Math.max(0, Math.round(rf.top)),
            Math.min(v.getWidth(), Math.round(rf.right)), Math.min(v.getHeight(), Math.round(rf.bottom)));
        n.setBoundsInParent(r);
        v.getLocationOnScreen(loc);
        r.offset(loc[0], loc[1]);
        n.setBoundsInScreen(r);
    }

    // ---- actions ---------------------------------------------------------------------------------------------------
    @Override
    public boolean performAction(int id, int action, Bundle args) {
        if (id == HOST) {
            if (action == AccessibilityNodeInfo.ACTION_DISMISS) { v.a11yClose(); return true; }
            return v.performAccessibilityAction(action, args);
        }
        if (!exists(id)) return false;
        if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) return focusOn(id);
        if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
            if (focus != id) return false;
            focus = NONE;
            v.invalidate();
            send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED, 0);
            return true;
        }
        final int rows = v.rowCount(), item = nodeItem(id);
        if (id >= TAB && id < TAB + v.tabs().length) {
            if (action != AccessibilityNodeInfo.ACTION_CLICK) return false;
            v.a11yTab(id - TAB);
            return true;
        }
        if (id == LIST) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityAction.ACTION_SCROLL_DOWN.getId()) return v.a11yScroll(1);
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD || action == AccessibilityAction.ACTION_SCROLL_UP.getId()) return v.a11yScroll(-1);
            return false;
        }
        if (item < 0) return false;
        switch (action) {
            case AccessibilityNodeInfo.ACTION_FOCUS: v.a11yFocusItem(item); return true;
            case AccessibilityNodeInfo.ACTION_CLEAR_FOCUS: return false; // (the pad's focus is always somewhere)
            case AccessibilityNodeInfo.ACTION_CLICK: return v.a11yClick(item);
            case AccessibilityNodeInfo.ACTION_SCROLL_FORWARD: return item < rows && v.a11yStep(item, 1);
            case AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD: return item < rows && v.a11yStep(item, -1);
            case ACTION_CLOSE_APP: return item < rows && v.a11yCloseRow(item);
            default:
                if (action == AccessibilityAction.ACTION_SET_PROGRESS.getId() && item < rows && args != null) {
                    final Row r = v.row(item);
                    final float want = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN);
                    if (Float.isNaN(want) || r.kind != Row.SLIDER) return false;
                    return v.a11yProgress(item, (want - r.textMin) / Math.max(1f, r.textMax - r.textMin));
                }
                return false;
        }
    }

    /** the accessibility focus to id (a row or a bar button: the pad's focus goes there too) */
    private boolean focusOn(int id) {
        if (focus == id) return false;
        final int was = focus;
        focus = id;
        if (was != NONE) send(was, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED, 0);
        send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED, 0);
        final int item = nodeItem(id);
        if (item >= 0 && item != v.sel()) v.a11yFocusItem(item);
        v.invalidate();
        return true;
    }

    // ---- what MenuView tells (all outside onDraw; each does nothing while no service is on) --------------------------
    /** the pad's focus moved (a key, a touch, a list that changed): the accessibility focus follows it */
    void padMoved() {
        follow = FOLLOW_TICKS;
        follow();
    }

    private void follow() {
        if (!on()) { follow = 0; return; }
        final int id = itemNode(v.sel());
        if (!exists(id)) {
            // (its row isn't on screen yet: the list's scroll brings it; looked at again each throttle tick, a second
            // at most, so the accessibility focus doesn't stay behind on a row the pad has left)
            if (reader() && --follow > 0) changed(); else follow = 0;
            return;
        }
        follow = 0;
        send(id, AccessibilityEvent.TYPE_VIEW_FOCUSED, 0);
        if (reader() && focus != id && (focus == NONE || nodeItem(focus) >= 0 || focus == LIST)) focusOn(id);
    }

    /** the focused row's value changed (a step, a press, a drag): its state is said */
    void valueChanged(int item) {
        if (!on() || item >= v.rowCount()) return;
        final boolean toggle = v.row(item).kind == Row.TOGGLE;
        send(ROW + item, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION | (toggle ? AccessibilityEvent.CONTENT_CHANGE_TYPE_CHECKED : 0));
    }

    /** another tab: it is said selected, the page under it changed */
    void tabChanged() {
        if (!on()) return;
        send(TAB + v.tab(), AccessibilityEvent.TYPE_VIEW_SELECTED, 0);
        changed();
        padMoved();
    }

    /** the list scrolls: the rows on screen change */
    void scrolled() {
        if (!on()) return;
        send(LIST, AccessibilityEvent.TYPE_VIEW_SCROLLED, 0);
        changed();
    }

    /** anything else that changed (a page, a list read again, a title, the chip): one event per THROTTLE_MS at most */
    void changed() {
        if (!on() || pending) return;
        pending = true;
        v.postDelayed(changedNow, THROTTLE_MS);
    }

    private void changedNow() {
        pending = false;
        // (the accessibility focus on a row or button that went: back onto the pad's item)
        if (focus != NONE && !exists(focus)) { focus = NONE; padMoved(); }
        else if (follow > 0) follow();
        send(HOST, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
    }

    /** the view went (its window closed): nothing more is sent */
    void detach() { follow = 0; if (pending) { v.removeCallbacks(changedNow); pending = false; } }

    /** a finger hovering (explore by touch): the node under it is entered, the last one left */
    boolean hover(MotionEvent e) {
        if (!reader()) return false;
        final int at;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE: at = nodeAt(e.getX(), e.getY()); break;
            case MotionEvent.ACTION_HOVER_EXIT: at = NONE; break;
            default: return false;
        }
        if (at != hovered) {
            final int was = hovered;
            hovered = at;
            if (at != NONE) send(at, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER, 0);
            if (was != NONE) send(was, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT, 0);
        }
        return at != NONE;
    }

    /** the node drawn at (x, y): the most specific one (NONE: nothing there) */
    int nodeAt(float x, float y) {
        for (int i = 0; i < v.footerCount(); i++) if (bounds(BAR + i, rf) && rf.contains(x, y)) return BAR + i;
        for (int i = 0; i < v.tabs().length; i++) if (bounds(TAB + i, rf) && rf.contains(x, y)) return TAB + i;
        final int rows = v.rowCount();
        for (int i = 0; i < rows; i++) {
            if (v.rowBounds(i, rf) && rf.contains(x, y)) return ROW + i;
            if (exists(SECTION + i) && v.sectionBounds(i, rf) && rf.contains(x, y)) return SECTION + i;
        }
        if (exists(TITLE) && bounds(TITLE, rf) && rf.contains(x, y)) return TITLE;
        if (exists(CHIP) && bounds(CHIP, rf) && rf.contains(x, y)) return CHIP;
        if (exists(TAG) && bounds(TAG, rf) && rf.contains(x, y)) return TAG;
        if (exists(ART) && bounds(ART, rf) && rf.contains(x, y)) return ART;
        if (exists(LIST) && bounds(LIST, rf) && rf.contains(x, y)) return LIST;
        return NONE;
    }

    /** the ring MenuView draws: round the node with the accessibility focus when the pad's highlight isn't there */
    boolean ring(RectF out) {
        if (focus == NONE || focus == itemNode(v.sel()) || focus == LIST) return false;
        return exists(focus) && bounds(focus, out);
    }

    private void send(int id, int type, int changes) {
        if (!on()) return;
        final ViewParent p = v.getParent();
        if (p == null) return;
        final AccessibilityEvent e = new AccessibilityEvent(type);
        if (id == HOST) v.onInitializeAccessibilityEvent(e);
        else {
            final AccessibilityNodeInfo n = createAccessibilityNodeInfo(id);
            if (n == null) return;
            e.setSource(v, id);
            e.setPackageName(v.getContext().getPackageName());
            e.setClassName(n.getClassName());
            e.setEnabled(n.isEnabled());
            e.setChecked(n.isChecked());
            if (n.getText() != null) e.getText().add(n.getText());
            if (n.getContentDescription() != null) e.setContentDescription(n.getContentDescription());
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) e.setContentChangeTypes(changes);
        p.requestSendAccessibilityEvent(v, e);
    }

    /** (tests) the tree as text, one node a line */
    String dump() {
        final StringBuilder b = new StringBuilder();
        dump(b, HOST, 0);
        return b.toString();
    }

    private void dump(StringBuilder b, int id, int depth) {
        final AccessibilityNodeInfo n = createAccessibilityNodeInfo(id);
        if (n == null) return;
        for (int i = 0; i < depth; i++) b.append("  ");
        n.getBoundsInScreen(r);
        b.append(id == HOST ? "view" : String.valueOf(id)).append(' ').append(n.getClassName());
        if (n.getText() != null) b.append(" \"").append(n.getText()).append('"');
        if (n.getContentDescription() != null) b.append(" desc=\"").append(n.getContentDescription()).append('"');
        if (n.getStateDescription() != null) b.append(" state=\"").append(n.getStateDescription()).append('"');
        if (n.getHintText() != null) b.append(" hint=\"").append(n.getHintText()).append('"');
        b.append(' ').append(r.left).append(',').append(r.top).append('-').append(r.right).append(',').append(r.bottom);
        if (!n.isEnabled()) b.append(" disabled");
        if (n.isCheckable()) b.append(n.isChecked() ? " checked" : " unchecked");
        if (n.isSelected()) b.append(" selected");
        if (n.isFocused()) b.append(" focused");
        if (n.isHeading()) b.append(" heading");
        if (n.getRangeInfo() != null) b.append(" range=").append(n.getRangeInfo().getMin()).append("..")
            .append(n.getRangeInfo().getMax()).append('@').append(n.getRangeInfo().getCurrent());
        if (n.getCollectionInfo() != null) b.append(" collection=").append(n.getCollectionInfo().getRowCount()).append('x')
            .append(n.getCollectionInfo().getColumnCount());
        if (n.getCollectionItemInfo() != null) b.append(" item=").append(n.getCollectionItemInfo().getRowIndex()).append(',')
            .append(n.getCollectionItemInfo().getColumnIndex());
        b.append(" actions=");
        final List<AccessibilityAction> as = n.getActionList();
        for (int i = 0; i < as.size(); i++) b.append(i > 0 ? "|" : "").append(actionName(as.get(i)));
        b.append('\n');
        for (int c : kids(id)) dump(b, c, depth + 1);
    }

    private static String actionName(AccessibilityAction a) {
        switch (a.getId()) {
            case AccessibilityNodeInfo.ACTION_CLICK: return "click";
            case AccessibilityNodeInfo.ACTION_FOCUS: return "focus";
            case AccessibilityNodeInfo.ACTION_CLEAR_FOCUS: return "clearFocus";
            case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS: return "a11yFocus";
            case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS: return "clearA11yFocus";
            case AccessibilityNodeInfo.ACTION_SCROLL_FORWARD: return "scrollForward";
            case AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD: return "scrollBackward";
            case AccessibilityNodeInfo.ACTION_DISMISS: return "dismiss";
            case ACTION_CLOSE_APP: return "closeApp";
            default:
                if (a.getId() == AccessibilityAction.ACTION_SET_PROGRESS.getId()) return "setProgress";
                if (a.getId() == AccessibilityAction.ACTION_SCROLL_DOWN.getId()) return "scrollDown";
                if (a.getId() == AccessibilityAction.ACTION_SCROLL_UP.getId()) return "scrollUp";
                return String.valueOf(a.getId());
        }
    }
}
