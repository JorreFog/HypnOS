package org.hypnos.launcher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * The top screen as TalkBack, Switch Access and Select to Speak see it (tests only): TopView's node tree in each of
 * its states (the row, the dock, the game page, the options, a failed start, no games), checked with NodeCheck; the
 * actions doing what the pad does; the pad's focus and TalkBack's in step; the events; the touch targets; and onDraw
 * still allocating nothing with TalkBack on and its own ring drawn.
 *   checks              the checks (preview.sh runs them)
 *   evidence <dir>      each state's tree as text (a11y-<state>.txt) and a render with each node outlined (a11y-<state>.png)
 */
public final class TopA11y {
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top a11y: " + what);
    }

    static void on(boolean on) { AccessibilityManager.enabled = on; AccessibilityManager.touchExploration = on; }

    static final int R = KeyEvent.KEYCODE_DPAD_RIGHT, L = KeyEvent.KEYCODE_DPAD_LEFT, A = KeyEvent.KEYCODE_BUTTON_A, X = KeyEvent.KEYCODE_BUTTON_X,
            B = KeyEvent.KEYCODE_BUTTON_B, R1 = KeyEvent.KEYCODE_BUTTON_R1, L1 = KeyEvent.KEYCODE_BUTTON_L1, START = 108;

    static void key(TopView v, int code) { v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code)); Preview.drawn(v); v.hostRunDue(); }

    /** the visible node whose words start with s (and of a role), or null */
    static AccessibilityNodeInfo find(View v, String role, String s) {
        for (AccessibilityNodeInfo i : NodeCheck.tree(v))
            if (i.hostVirtualId >= 0 && i.isVisibleToUser() && (role == null || role.equals(NodeCheck.role(i))) && NodeCheck.label(i).startsWith(s)) return i;
        return null;
    }

    static List<AccessibilityNodeInfo> all(View v, String role) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityNodeInfo i : NodeCheck.tree(v)) if (i.hostVirtualId >= 0 && i.isVisibleToUser() && role.equals(NodeCheck.role(i))) out.add(i);
        return out;
    }

    static boolean act(TopView v, AccessibilityNodeInfo i, int action) {
        boolean done = v.nodes().performAction(i.hostVirtualId, action, null);
        Preview.drawn(v);
        v.hostRunDue();
        return done;
    }

    static int count(View v, int type) {
        int k = 0;
        for (AccessibilityEvent e : v.sent) if (e.getEventType() == type) k++;
        return k;
    }

    /** the tree is sound and its touch targets are 48 dp or more */
    static void sound(String state, TopView v) {
        for (String b : NodeCheck.problems("top " + state, v)) check(false, b);
        for (String b : NodeCheck.small("top " + state, v, (int) (48 * Preview.DENSITY))) check(false, b);
    }

    @SuppressWarnings("deprecation")
    static void checks() {
        Paint.realMetrics = false;
        Tokens tk = Preview.tokens(null);
        on(false);
        TopView v = Preview.top(tk, true, true);
        Preview.drawn(v);
        // TalkBack off: nothing sent, whatever the pad does
        key(v, R); key(v, R1); key(v, L1); key(v, L);
        check(v.sent.isEmpty(), "with no accessibility service on, the top screen sends no events (" + v.sent.size() + ")");
        on(true);

        // the row: tabs, status, hero, action, facts, the row's tiles, the foot
        sound("row", v);
        AccessibilityNodeInfo strip = find(v, "TabWidget", "Tabs");
        check(strip != null && strip.getCollectionInfo() != null && strip.getCollectionInfo().getColumnCount() == v.tabCount(), "the strip is a tab list of every tab");
        List<AccessibilityNodeInfo> tabs = all(v, "ActionBar$Tab");
        check(tabs.size() == v.tabCount(), "a node for each tab on the screen (" + tabs.size() + " of " + v.tabCount() + ")");
        int selectedTabs = 0;
        for (AccessibilityNodeInfo t : tabs) if (t.isSelected()) { selectedTabs++; check(NodeCheck.label(t).equals(v.tabTitle(v.tab())), "the selected tab is the one shown"); }
        check(selectedTabs == 1, "one tab selected (" + selectedTabs + ")");
        Tile f = v.focusedTile();
        AccessibilityNodeInfo hero = find(v, "TextView", f.title);
        check(hero != null && hero.isHeading(), "the hero's name is a heading");
        AccessibilityNodeInfo play = find(v, "Button", v.actionLine());
        check(play != null && play.isClickable(), "the action pill is a button saying what A does (" + v.actionLine() + ")");
        AccessibilityNodeInfo focusedTile = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(focusedTile != null && NodeCheck.label(focusedTile).startsWith(f.title) && focusedTile.isFocused() && focusedTile.isSelected(),
                "the pad's focus is the focused tile's node");
        Rect r = new Rect();
        if (focusedTile != null) {
            focusedTile.getBoundsInParent(r);
            check(Math.abs(r.left - v.focusLeft()) <= 1 && Math.abs(r.bottom - r.top - v.drawnFocused) <= 1,
                    "the focused tile's node is where it is drawn (" + r.left + " vs " + v.focusLeft() + ", " + (r.bottom - r.top) + " vs " + v.drawnFocused + ")");
            check(focusedTile.getCollectionItemInfo() != null && focusedTile.getCollectionItemInfo().getColumnIndex() == v.column(), "the tile's place in the row");
            check(NodeCheck.hasAction(focusedTile, Nodes.CUSTOM) && NodeCheck.hasAction(focusedTile, Nodes.CUSTOM + 1), "a game's tile has Details and Favourite");
        }
        AccessibilityNodeInfo row = find(v, "HorizontalScrollView", v.tabTitle(v.tab()));
        check(row != null && row.getCollectionInfo() != null && row.getChildCount() >= 4, "the row is a list of its tiles on the screen");

        // TalkBack moves to another tile: the pad's focus follows it (the hero changes)
        v.sent.clear();
        List<AccessibilityNodeInfo> tiles = all(v, "Button");
        AccessibilityNodeInfo other = null;
        for (AccessibilityNodeInfo t : tiles) if (t.getCollectionItemInfo() != null && t.getCollectionItemInfo().getColumnIndex() == v.column() + 2) other = t;
        int before = v.column();
        check(other != null && act(v, other, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) && v.column() == before + 2,
                "TalkBack's focus on a tile two along moves the pad's there (column " + v.column() + ")");
        check(!v.nodes().ring(r), "no extra ring while TalkBack's focus is on the pad's tile");
        // the pad moves: TalkBack's focus goes with it
        key(v, R);
        AccessibilityNodeInfo a11y = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        check(a11y != null && a11y.getCollectionItemInfo() != null && a11y.getCollectionItemInfo().getColumnIndex() == v.column(),
                "a pad move takes TalkBack's focus to the new tile");
        check(count(v, AccessibilityEvent.TYPE_VIEW_FOCUSED) >= 1, "the pad's move is told (a focused event)");
        // TalkBack on the hero's words (not a place for the pad): the pad stays, a ring of its own shows there
        hero = find(v, "TextView", v.focusedTile().title);
        int col = v.column();
        check(hero != null && act(v, hero, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) && v.column() == col, "TalkBack on the hero leaves the pad's focus");
        check(v.nodes().ring(r) && r.top < 300 * Preview.DENSITY, "the accessibility ring is on the hero");

        // a tile's click: as A on it (the focus goes there, it opens)
        Preview.opened = null;
        tiles = all(v, "Button");
        AccessibilityNodeInfo next = null;
        for (AccessibilityNodeInfo t : tiles) if (t.getCollectionItemInfo() != null && t.getCollectionItemInfo().getColumnIndex() == v.column() - 1) next = t;
        boolean clicked = next != null && v.nodes().performAction(next.hostVirtualId, AccessibilityNodeInfo.ACTION_CLICK, null);
        check(clicked && Preview.opened == v.focusedTile() && v.column() == col - 1, "a tile's click opens it, as A does");
        v.loaded(false);
        Preview.drawn(v);
        // the row's scroll: L2 and R2
        row = find(v, "HorizontalScrollView", v.tabTitle(v.tab()));
        col = v.column();
        check(row != null && act(v, row, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) && v.column() > col, "the row scrolls forward as R2 pages it");
        // the tabs: a tab's click shows it (its pane title said), the strip's scroll is R1
        tabs = all(v, "ActionBar$Tab");
        v.sent.clear();
        AccessibilityNodeInfo t2 = null;
        for (AccessibilityNodeInfo t : tabs) if (NodeCheck.label(t).equals(v.tabTitle(2)) && v.tab() != 2) t2 = t;
        check(t2 != null && act(v, t2, AccessibilityNodeInfo.ACTION_CLICK) && v.tab() == 2, "a tab's click shows it");
        check(v.tabTitle(2).contentEquals(v.getAccessibilityPaneTitle() == null ? "" : v.getAccessibilityPaneTitle()) && count(v, AccessibilityEvent.TYPE_VIEW_SELECTED) == 1,
                "the tab shown is said (the pane's title, a selected event)");
        strip = find(v, "TabWidget", "Tabs");
        check(strip != null && act(v, strip, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) && v.tab() == 3, "the strip's scroll forward is R1");
        sound("a system's row", v);
        // a burst of moves: the content-change events are throttled
        v.sent.clear();
        for (int i = 0; i < 6; i++) { v.onKeyDown(R, new KeyEvent(KeyEvent.ACTION_DOWN, R)); Preview.run(v, 16); v.hostRunDue(); }
        Preview.drawn(v);
        v.hostRunDue();
        check(count(v, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) <= 3, "6 moves in 100 ms: at most 3 content changes (" + count(v, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) + ")");
        // hover (touch exploration): the tile under the finger
        v.sent.clear();
        float cx = v.focusLeft() + 20, cy = 1080 - 56 * Preview.DENSITY - 40;
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_ENTER, cx, cy));
        check(count(v, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) == 1 && v.sent.get(0).getText().toString().contains(v.focusedTile().title),
                "a hover over the focused tile enters its node");
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_EXIT, cx, cy));

        // the game page: Details on a tile opens it; its pills; dismiss closes it
        tiles = all(v, "Button");
        AccessibilityNodeInfo ft = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(ft != null && act(v, ft, Nodes.CUSTOM) && v.pageOpen(), "a tile's Details action opens the game page");
        sound("game page", v);
        check("Details".contentEquals(v.getAccessibilityPaneTitle() == null ? "" : v.getAccessibilityPaneTitle()), "the page's pane title");
        AccessibilityNodeInfo fav = find(v, "CheckBox", "Favourite");
        check(fav != null && fav.isCheckable(), "the page's Favourite is a check box");
        AccessibilityNodeInfo perf = find(v, "Button", "Performance");
        check(perf != null && perf.getStateDescription() != null, "the Performance pill says its value");
        check(find(v, "Button", v.focusedTile().title) == null, "the row's tiles are not in the tree under the page");
        boolean was = fav != null && fav.isChecked();
        check(fav != null && act(v, fav, AccessibilityNodeInfo.ACTION_CLICK) && v.pill() == 1, "the Favourite pill's click");
        fav = find(v, "CheckBox", "Favourite");
        check(fav != null && fav.isChecked() != was, "the Favourite pill's state follows the click");
        AccessibilityNodeInfo pageNode = find(v, "ViewGroup", v.pageTile() == null ? "?" : v.pageTile().title);
        check(pageNode != null && pageNode.isDismissable() && act(v, pageNode, AccessibilityNodeInfo.ACTION_DISMISS) && !v.pageOpen(), "dismiss closes the page, as B");
        Preview.drawn(v);

        // the options sheet: its rows, the backdrops switch, dismiss
        key(v, START);
        sound("options", v);
        AccessibilityNodeInfo sw = find(v, "Switch", "Game backdrops");
        check(sw != null && sw.isCheckable() && sw.isChecked(), "Game backdrops: On is a switch, on");
        AccessibilityNodeInfo opts = find(v, "ListView", "Options");
        check(opts != null && opts.getCollectionInfo() != null && opts.getCollectionInfo().getRowCount() == Preview.OPTIONS.length, "the options are a list");
        check(opts != null && act(v, opts, AccessibilityNodeInfo.ACTION_DISMISS) && !v.sheetOpen(), "dismiss closes the options");

        // the dock: the apps
        while (v.tab() != v.tabCount() - 1) key(v, R1);
        sound("dock", v);
        AccessibilityNodeInfo app = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(app != null && !NodeCheck.hasAction(app, Nodes.CUSTOM), "an app has no Details");

        // a failed start: the error, a live region
        key(v, L1);
        v.failed("No emulator for Disc Station", true);
        Preview.drawn(v);
        AccessibilityNodeInfo err = find(v, "TextView", "No emulator");
        check(err != null && err.getLiveRegion() == View.ACCESSIBILITY_LIVE_REGION_POLITE, "a failed start's error is a live region");
        check(find(v, "Button", "Set up") != null, "the action pill reads Set up");
        sound("error", v);

        // no games: the panel and Rescan
        TopView e = Preview.top(tk, true, false);
        Preview.drawn(e);
        sound("no games", e);
        AccessibilityNodeInfo rescan = find(e, "Button", "Rescan");
        int rescans = Preview.rescans;
        check(rescan != null && rescan.isFocused() && e.nodes().performAction(rescan.hostVirtualId, AccessibilityNodeInfo.ACTION_CLICK, null) && Preview.rescans == rescans + 1,
                "Rescan is a button, the pad's focus, and its click rescans");
        Preview.drawn(e);
        check(find(e, "TextView", "No games yet") != null, "No games yet is said");

        // the touch targets on the screen: a tap at a tab's node's edge (4 dp outside its pill) still lands on it
        TopView w = Preview.top(tk, true, true);
        Preview.drawn(w);
        AccessibilityNodeInfo t3 = null;
        for (AccessibilityNodeInfo t : all(w, "ActionBar$Tab")) if (NodeCheck.label(t).equals(w.tabTitle(3))) t3 = t;
        if (t3 != null) {
            t3.getBoundsInParent(r);
            w.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, r.left + 2, r.top + 2));
            w.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, r.left + 2, r.top + 2));
            check(w.tab() == 3, "a tap at the corner of a tab's 48 dp target shows it");
        } else check(false, "tab 3 on the screen");

        on(false);
        System.out.println("top a11y: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }

    /**
     * onDraw with TalkBack on, its focus away from the pad's (its ring drawn): 0 bytes a frame. Run on its own under
     * -Xint (preview.sh), as Preview's allocation check is: with the JIT, a compiled method that deoptimizes mid-frame
     * makes again on the heap the objects its compiled code had kept in registers (seen once, 360 bytes over 400
     * frames on a loaded machine, while the interpreter counts 0 every time). control: the widths Draw keeps are
     * measured again each frame (Paint.hostFreshFaces), an allocation to be seen: the count is not blind.
     */
    static long alloc(Tokens tk, boolean control) {
        Paint.realMetrics = false;
        Paint.hostFreshFaces = control;
        on(true);
        TopView v = Preview.top(tk, true, true);
        Preview.drawn(v);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas none = new Canvas(null, 0, 0);
        int[] keys = { R, R, L1, R, R1, R, L, X, B, R };
        long total = 0;
        int frames = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int k : keys) {
                v.onKeyDown(k, new KeyEvent(KeyEvent.ACTION_DOWN, k));
                // (TalkBack's focus on the hero: its ring is drawn every frame)
                AccessibilityNodeInfo hero = find(v, "TextView", v.focusedTile() == null ? "?" : v.focusedTile().title);
                if (hero != null) v.nodes().performAction(hero.hostVirtualId, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                for (int f = 0; f < 40; f++) {
                    SystemClock.now += Preview.FRAME;
                    v.hostRunDue();	// (the main thread's queue, outside the frame: events are sent there)
                    long s = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(none);
                    long d = mx.getThreadAllocatedBytes(id) - s;
                    if (pass == 1) { total += Math.max(0, d - 0); frames++; }
                }
            }
        }
        Paint.hostFreshFaces = false;
        on(false);
        if (!control) check(total == 0, "with TalkBack on and its ring drawn, onDraw allocates nothing (" + total + " bytes over " + frames + " frames)");
        return total;
    }

    // ---- evidence: each state's tree as text, and a render with the nodes outlined -------------------------------------
    static void evidence(String dir) throws Exception {
        Tokens tk = Preview.tokens(null);
        on(true);
        new File(dir).mkdirs();
        TopView v = Preview.top(tk, true, true);
        Preview.drawn(v);
        shot(v, dir, "row");
        key(v, R); key(v, R);
        AccessibilityNodeInfo hero = find(v, "TextView", v.focusedTile().title);
        if (hero != null) act(v, hero, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        shot(v, dir, "talkback-ring");
        key(v, R1); key(v, R1);
        shot(v, dir, "system");
        key(v, X);
        Preview.settle(v);
        shot(v, dir, "page");
        key(v, B);
        key(v, START);
        shot(v, dir, "options");
        key(v, B);
        while (v.tab() != v.tabCount() - 1) key(v, R1);
        shot(v, dir, "dock");
        key(v, L1);
        v.failed("No emulator for Disc Station", true);
        Preview.drawn(v);
        shot(v, dir, "error");
        TopView e = Preview.top(tk, true, false);
        Preview.drawn(e);
        shot(e, dir, "empty");
        on(false);
    }

    static void shot(TopView v, String dir, String name) throws Exception {
        Preview.settle(v);
        v.hostRunDue();
        BufferedImage img = new BufferedImage(Preview.TOP_W, Preview.TOP_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(new Canvas(g, Preview.TOP_W, Preview.TOP_H));
        g.dispose();
        NodeCheck.outline(img, v, 0, 0);
        javax.imageio.ImageIO.write(img, "png", new File(dir, "a11y-" + name + ".png"));
        java.nio.file.Files.writeString(new File(dir, "a11y-" + name + ".txt").toPath(), NodeCheck.dump(v));
        System.out.println(new File(dir, "a11y-" + name + ".png"));
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("evidence")) evidence(a[1]);
        else if (mode.equals("alloc")) {
            Tokens tk = Preview.tokens(null);
            alloc(tk, false);
            long seen = alloc(tk, true);
            check(seen > 0, "the control (the widths measured again each frame) is counted: " + seen + " bytes");
            System.out.println("top a11y alloc: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
            if (fails > 0) System.exit(1);
        }
        else checks();
    }
}
