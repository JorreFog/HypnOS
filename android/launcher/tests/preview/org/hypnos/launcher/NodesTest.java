package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * Nodes on its own (tests only), with a made-up view: a strip of three tabs over a row of five tiles and a slider.
 * The tree (roles, parents, collections, bounds), the pad's focus and TalkBack's in step both ways, an action doing
 * what the view does, the events (none with TalkBack off, content changes throttled), the ring only when the two
 * focuses differ, hover. java org.hypnos.launcher.NodesTest
 */
public final class NodesTest {
    static int fails, checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL nodes: " + what); }
    }

    /** the made-up view: ids 0 the strip, 1..3 its tabs, 4 the row, 5..9 its tiles, 10 the slider */
    static final class Fake extends View implements Nodes.Host {
        final Nodes nodes = new Nodes(this, this);
        int tab, col, clicks;
        float level = 0.5f;
        Fake(Context c) { super(c); }
        @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }
        @Override public boolean dispatchHoverEvent(MotionEvent e) { return nodes.hover(e) || super.dispatchHoverEvent(e); }
        @Override public int nodeCount() { return 11; }
        @Override public void bounds(int id, Rect r) {
            if (id == 0) r.set(0, 0, 600, 60);
            else if (id <= 3) r.set(200 * (id - 1), 0, 200 * id, 60);
            else if (id == 4) r.set(0, 100, 1000, 300);
            else if (id <= 9) r.set(200 * (id - 5), 100, 200 * (id - 4), 300);
            else r.set(0, 320, 400, 380);
        }
        @Override public void node(int id, Nodes.Node n) {
            bounds(id, n.r);
            if (id == 0) { n.role = Nodes.TABS; n.text = "Tabs"; n.rows = 1; n.cols = 3; }
            else if (id <= 3) {
                n.role = Nodes.TAB; n.parent = 0; n.text = "Tab " + id; n.col = id - 1; n.row = 0;
                n.flags = Nodes.CLICK | (tab == id - 1 ? Nodes.SELECTED : 0);
            } else if (id == 4) { n.role = Nodes.ROW; n.text = "Games"; n.rows = 1; n.cols = 5; n.flags = Nodes.SCROLL_FORWARD; }
            else if (id <= 9) {
                n.role = Nodes.BUTTON; n.parent = 4; n.text = "Game " + (id - 5); n.col = id - 5; n.row = 0;
                n.flags = Nodes.CLICK | Nodes.FOCUS | Nodes.LONG_CLICK | (col == id - 5 ? Nodes.SELECTED : 0);
                n.custom[0] = "Details";
            } else { n.role = Nodes.SEEKBAR; n.text = "Level"; n.flags = Nodes.RANGE | Nodes.FOCUS; n.now = level; }
        }
        @Override public int nodeAt(float x, float y) {
            Rect r = new Rect();
            for (int i = 10; i >= 0; i--) { bounds(i, r); if (x >= r.left && x < r.right && y >= r.top && y < r.bottom) return i; }
            return Nodes.HOST;
        }
        @Override public int padFocus() { return 5 + col; }
        @Override public boolean act(int id, int action, float value) {
            if (id >= 1 && id <= 3 && action == AccessibilityNodeInfo.ACTION_CLICK) { tab = id - 1; return true; }
            if (id >= 5 && id <= 9 && action == AccessibilityNodeInfo.ACTION_FOCUS) { col = id - 5; return true; }
            if (id >= 5 && id <= 9 && action == AccessibilityNodeInfo.ACTION_CLICK) { col = id - 5; clicks++; return true; }
            if (id == 10 && action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()) { level = value; return true; }
            return false;
        }
        /** the pad moved right */
        void right() { col = Math.min(4, col + 1); nodes.padMoved(); }
    }

    static int count(List<AccessibilityEvent> es, int type) {
        int k = 0;
        for (AccessibilityEvent e : es) if (e.getEventType() == type) k++;
        return k;
    }

    public static void main(String[] a) {
        Context c = new Context();
        Fake v = new Fake(c);
        v.hostLayout(1000, 400);
        AccessibilityManager.enabled = false;
        AccessibilityManager.touchExploration = false;
        // TalkBack off: nothing is sent, a move sends nothing
        v.right();
        v.nodes.changed();
        check(v.sent.isEmpty(), "events sent with no accessibility service on: " + v.sent);
        // the tree
        List<String> bad = NodeCheck.problems("fake", v);
        for (String b : bad) check(false, b);
        List<AccessibilityNodeInfo> all = NodeCheck.tree(v);
        check(all.size() == 12, "the view and its 11 nodes, got " + all.size());
        AccessibilityNodeInfo strip = v.nodes.createAccessibilityNodeInfo(0);
        check(strip.getChildCount() == 3 && strip.getCollectionInfo() != null && strip.getCollectionInfo().getColumnCount() == 3, "the strip lists its 3 tabs as a collection");
        AccessibilityNodeInfo tile = v.nodes.createAccessibilityNodeInfo(6);
        check(tile.isFocused() && tile.isSelected() && tile.getCollectionItemInfo().getColumnIndex() == 1, "the pad's tile is focused, selected, item 1");
        check(NodeCheck.hasAction(tile, Nodes.CUSTOM) && NodeCheck.hasAction(tile, AccessibilityNodeInfo.ACTION_LONG_CLICK), "a tile's custom and long click actions");
        AccessibilityNodeInfo slider = v.nodes.createAccessibilityNodeInfo(10);
        check(slider.getRangeInfo() != null && slider.getRangeInfo().getCurrent() == 0.5f, "the slider's range");
        // TalkBack on: TalkBack's focus to a tile moves the pad's there
        AccessibilityManager.enabled = true;
        AccessibilityManager.touchExploration = true;
        v.sent.clear();
        check(v.nodes.performAction(8, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null), "accessibility focus on tile 3");
        check(v.col == 3, "TalkBack's focus moved the pad's to tile 3 (col " + v.col + ")");
        check(count(v.sent, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) == 1, "one accessibility-focused event");
        // the pad moves: TalkBack's focus goes with it, and a focused event is sent
        v.sent.clear();
        v.right();
        check(v.nodes.focused() == 9, "the pad moved TalkBack's focus to tile 4 (" + v.nodes.focused() + ")");
        check(count(v.sent, AccessibilityEvent.TYPE_VIEW_FOCUSED) == 1 && count(v.sent, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) == 1
                && count(v.sent, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) == 1, "a pad move's events: " + v.sent);
        Rect r = new Rect();
        check(!v.nodes.ring(r), "no extra ring while both focuses are on one tile");
        // TalkBack on a tab (the pad cannot focus it): the pad stays, the ring shows there
        v.nodes.performAction(2, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        check(v.col == 4, "a tab's accessibility focus leaves the pad's focus");
        check(v.nodes.ring(r) && r.left == 200 && r.right == 400, "the ring on the tab TalkBack is on");
        // actions do what the view does
        check(v.nodes.performAction(3, AccessibilityNodeInfo.ACTION_CLICK, null) && v.tab == 2, "a tab's click shows it");
        Bundle b = new Bundle();
        b.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 0.8f);
        check(v.nodes.performAction(10, AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), b) && v.level == 0.8f, "set progress");
        check(v.nodes.performAction(5, AccessibilityNodeInfo.ACTION_CLICK, null) && v.clicks == 1 && v.col == 0, "a tile's click");
        check(!v.nodes.performAction(11, AccessibilityNodeInfo.ACTION_CLICK, null), "no node 11");
        // content changes: one event per CHANGE_MS
        v.sent.clear();
        for (int i = 0; i < 10; i++) v.nodes.changed();
        SystemClock.now += 200_000_000L;
        v.hostRunDue();
        for (int i = 0; i < 10; i++) v.nodes.changed();
        SystemClock.now += 200_000_000L;
        v.hostRunDue();
        check(count(v.sent, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) == 2, "20 changes in two bursts: 2 content events, got " + count(v.sent, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED));
        // hover (touch exploration): enter and exit
        v.sent.clear();
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_ENTER, 250, 200));
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, 450, 200));
        check(count(v.sent, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) == 2 && count(v.sent, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT) == 1
                && v.sent.get(0).hostVirtualId == 6, "hover over tiles 1 then 2: " + v.sent);
        // the pane title
        v.sent.clear();
        v.nodes.pane("Details");
        v.nodes.pane("Details");
        check(count(v.sent, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) == 1 && "Details".contentEquals(v.getAccessibilityPaneTitle()), "the pane title, said once");
        AccessibilityManager.enabled = false;
        AccessibilityManager.touchExploration = false;
        if (fails > 0) { System.out.println(fails + " Nodes check(s) failed"); System.exit(1); }
        System.out.println("Nodes: " + checks + " checks passed");
    }
}
