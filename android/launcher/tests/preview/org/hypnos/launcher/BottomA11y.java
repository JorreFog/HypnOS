package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen, the tray and the first run as TalkBack, Switch Access and Select to Speak see them (tests only):
 * each view's node tree in its states, checked with NodeCheck (roles, words, parents, bounds in the view, 48 dp
 * targets); the actions doing what the pad does; the pad's focus and TalkBack's in step; the bounds following the
 * scroll; the events.
 *   checks              the checks (preview.sh runs them)
 *   evidence <dir>      each state's tree as text (a11y-<state>.txt) and a render with each node outlined (a11y-<state>.png)
 */
public final class BottomA11y {
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL bottom a11y: " + what);
    }

    static void on(boolean on) { AccessibilityManager.enabled = on; AccessibilityManager.touchExploration = on; }

    static void key(View v, int code) { v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code)); Preview.drawn(v); v.hostRunDue(); }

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

    static boolean act(BottomView v, AccessibilityNodeInfo i, int action) {
        boolean done = i != null && v.nodes().performAction(i.hostVirtualId, action, null);
        Preview.drawn(v);
        v.hostRunDue();
        return done;
    }

    static Rect bounds(AccessibilityNodeInfo i) { Rect r = new Rect(); i.getBoundsInParent(r); return r; }

    static final String[] STATES = { "apps", "search", "nothing", "loading", "huge", "running", "running-long", "running-empty", "apps-failed", "apps-none", "running-off", "safe" };

    static BottomView state(String s) {
        BottomView v = Robust.state(s, 1f, null);
        Preview.drawn(v);
        return v;
    }

    // what the listener was asked last
    static String asked = "";
    static final BottomView.Listener LISTEN = new BottomView.Listener() {
        @Override public void openApp(Tile t) { asked = "open " + t.title; }
        @Override public void resume(Tile t) { asked = "resume " + t.title; }
        @Override public void close(Tile t) { asked = "close " + t.title; }
        @Override public void closeAll() { asked = "close all"; }
        @Override public void search() { asked = "search"; }
        @Override public void pin(Tile t) { asked = "pin " + t.title; }
        @Override public void tabChanged(int tab) { }
        @Override public void openGame(Tile t) { asked = "play " + t.title; }
        @Override public void startAtBoot(Tile t) { asked = "autostart " + t.title; }
    };

    static void checks() {
        on(true);
        float dp = Preview.DENSITY;
        // every state's tree: well formed, 48 dp targets, at each font scale
        for (float fs : new float[] { 1f, 2f })
            for (String s : STATES) {
                BottomView v = Robust.state(s, fs, null);
                Preview.drawn(v);
                String name = "bottom " + s + " @" + fs;
                for (String b : NodeCheck.problems(name, v)) check(false, b);
                for (String b : NodeCheck.small(name, v, (int) (48 * dp))) check(false, b);
            }

        // the Apps tab: the tabs, the field, the grid (all its rows), its items in view; the pad's focus is a node
        BottomView v = state("apps");
        v.setListener(LISTEN);
        AccessibilityNodeInfo grid = all(v, "GridView").isEmpty() ? null : all(v, "GridView").get(0);
        check(grid != null && grid.getCollectionInfo() != null && grid.getCollectionInfo().getRowCount() >= 2, "the grid says its rows and columns");
        check(find(v, "EditText", "Search games and apps") != null, "the search field, its placeholder its words");
        check(find(v, "ActionBar$Tab", "Apps") != null && find(v, "ActionBar$Tab", "Apps").isSelected() && find(v, "ActionBar$Tab", "Running") != null, "the tabs, Apps selected");
        check(find(v, null, "9:41, battery 82%") != null, "the status in words");
        AccessibilityNodeInfo focused = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(focused != null && focused.isFocused(), "the pad's focus is a node (" + (focused == null ? null : NodeCheck.label(focused)) + ")");

        // TalkBack to an app: the pad's focus follows; the pad moves: TalkBack's follows; no ring of its own then
        List<AccessibilityNodeInfo> items = new ArrayList<>();
        for (AccessibilityNodeInfo i : all(v, "Button")) if (i.getCollectionItemInfo() != null) items.add(i);
        // (two full rows of five at least: the rows are as tall as a two-line label needs, so the third shows less than
        // the 48 dp a node needs at font scale 1)
        check(items.size() >= 10, "the grid's items in view are nodes (" + items.size() + ")");
        AccessibilityNodeInfo third = items.size() > 2 ? items.get(2) : null;
        act(v, third, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        AccessibilityNodeInfo pad = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(third != null && pad != null && pad.hostVirtualId == third.hostVirtualId, "TalkBack's focus on an app moves the pad's there");
        check(!v.nodes().ring(new Rect()), "TalkBack's focus on the pad's: no second ring");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        pad = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        AccessibilityNodeInfo a11y = v.nodes().findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        check(pad != null && a11y != null && pad.hostVirtualId == a11y.hostVirtualId, "the pad moves: TalkBack's focus goes with it");
        // TalkBack on the status (the pad cannot go there): its own ring, where the status is drawn
        act(v, find(v, null, "9:41"), AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        Rect ring = new Rect();
        check(v.nodes().ring(ring) && ring.top < 54 * dp, "TalkBack's focus off the pad's: its own ring, on the status");
        // a click opens the app; a long click pins it; the field's click opens the search
        asked = "";
        AccessibilityNodeInfo app = items.get(1);
        check(act(v, app, AccessibilityNodeInfo.ACTION_CLICK) && asked.equals("open " + NodeCheck.label(app)), "a click on an app opens it (" + asked + ")");
        check(act(v, items.get(1), Nodes.CUSTOM) && asked.startsWith("pin "), "its custom action pins it (" + asked + ")");
        check(act(v, items.get(1), AccessibilityNodeInfo.ACTION_LONG_CLICK) && v.sheetOpen(), "a long click opens its options");
        // the options as TalkBack sees them: a list named for the app, its rows, Open at startup a switch, dismissed
        AccessibilityNodeInfo sw = find(v, "Switch", "Open at startup");
        check(sw != null && sw.isCheckable() && !sw.isChecked(), "Open at startup: a switch, off");
        check(find(v, "Button", "App info") != null && find(v, "Button", "Open") != null, "the options' rows are buttons");
        for (String b : NodeCheck.problems("bottom options", v)) check(false, b);
        for (String b : NodeCheck.small("bottom options", v, (int) (48 * dp))) check(false, b);
        check(act(v, sw, AccessibilityNodeInfo.ACTION_CLICK) && asked.startsWith("autostart "), "a click on the switch flips it (" + asked + ")");
        AccessibilityNodeInfo list = all(v, "ListView").isEmpty() ? null : all(v, "ListView").get(0);
        check(list != null && act(v, list, AccessibilityNodeInfo.ACTION_DISMISS) && !v.sheetOpen(), "the options dismissed");
        check(act(v, find(v, "EditText", ""), AccessibilityNodeInfo.ACTION_CLICK) && asked.equals("search"), "a click on the field opens the search");

        // the grid scrolled forward: the items after the ones in view, their bounds where they are drawn
        v = state("huge");
        v.setListener(LISTEN);
        key(v, KeyEvent.KEYCODE_BUTTON_L1);	// (back to the top? the huge state ends at the end: up first)
        for (int k = 0; k < 40; k++) key(v, 104);
        grid = all(v, "GridView").get(0);
        int before = 0;
        for (AccessibilityNodeInfo i : all(v, "Button")) if (i.getCollectionItemInfo() != null) { before = i.getCollectionItemInfo().getRowIndex(); break; }
        check(NodeCheck.hasAction(grid, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) && !NodeCheck.hasAction(grid, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD), "the grid at its top scrolls forward only");
        act(v, grid, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        int after = -1;
        Rect first = null;
        for (AccessibilityNodeInfo i : all(v, "Button")) if (i.getCollectionItemInfo() != null) { after = i.getCollectionItemInfo().getRowIndex(); first = bounds(i); break; }
        check(after > before, "scroll forward: the next rows' items (row " + before + " to " + after + ")");
        check(first != null && first.top >= v.searchTop() + v.searchHeight() && first.bottom <= v.gridBottom() + 1, "their bounds are where the grid draws them (" + first + ")");
        check(NodeCheck.hasAction(all(v, "GridView").get(0), AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD), "scrolled: backward too");

        // the Running tab: the large card, the row of small cards, Close all; resume, close, close all
        v = state("running");
        v.setListener(LISTEN);
        AccessibilityNodeInfo large = find(v, "Button", "Now playing: ");
        check(large != null && NodeCheck.hasAction(large, AccessibilityNodeInfo.ACTION_DISMISS), "the large card: now playing, dismissable");
        AccessibilityNodeInfo row = all(v, "HorizontalScrollView").isEmpty() ? null : all(v, "HorizontalScrollView").get(0);
        check(row != null && NodeCheck.label(row).equals("Also running") && row.getCollectionInfo() != null, "the small cards' row, a collection");
        asked = "";
        check(act(v, large, AccessibilityNodeInfo.ACTION_CLICK) && asked.startsWith("resume "), "a click on the large card resumes it");
        AccessibilityNodeInfo small = row == null || row.hostChildren.isEmpty() ? null : v.nodes().createAccessibilityNodeInfo(row.hostChildren.get(0));
        check(small != null && act(v, small, AccessibilityNodeInfo.ACTION_DISMISS) && asked.equals("close " + NodeCheck.label(small)), "dismiss closes a small card (" + asked + ")");
        check(act(v, find(v, "Button", "Close all"), AccessibilityNodeInfo.ACTION_CLICK) && asked.equals("close all"), "Close all");
        check("Running".contentEquals(String.valueOf(v.getAccessibilityPaneTitle())), "the pane's title is the tab's");

        // the tab's click: the other tab, told
        v = state("apps");
        v.sent.clear();
        check(act(v, find(v, "ActionBar$Tab", "Running"), AccessibilityNodeInfo.ACTION_CLICK) && v.tab() == BottomView.RUNNING, "a click on Running shows it");
        boolean told = false;
        for (AccessibilityEvent e : v.sent) told |= e.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || e.getEventType() == AccessibilityEvent.TYPE_VIEW_FOCUSED;
        check(told, "the tab's change is told");

        tray();

        // off: nothing sent; onDraw with TalkBack on allocates nothing (Preview's alloc check runs with it off)
        on(false);
        v = state("apps");
        v.sent.clear();
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.sent.isEmpty(), "with no accessibility service on, nothing is sent (" + v.sent.size() + ")");
        on(true);
        System.out.println("bottom a11y: " + passed + " checks passed, " + fails + " failed");
    }

    /** the tray of minimized apps: the sheet and its chips, the pad's selection, the actions as the touches */
    static void tray() {
        float dp = Preview.DENSITY;
        for (float fs : new float[] { 1f, 2f }) {
            GestureView g = Robust.tray(fs, null);
            Preview.drawn(g);
            for (String b : NodeCheck.problems("tray @" + fs, g)) check(false, b);
            for (String b : NodeCheck.small("tray @" + fs, g, (int) (48 * dp))) check(false, b);
        }
        GestureView g = Robust.tray(1f, null);
        Preview.drawn(g);
        String[] did = { "" };
        g.setChooser(new GestureView.Chooser() {
            @Override public void restore(int i, boolean other) { did[0] = (other ? "other " : "here ") + i; }
            @Override public void close(int i) { did[0] = "close " + i; }
            @Override public void away() { did[0] = "away"; }
        });
        AccessibilityNodeInfo sheet = find(g, "ListView", "Minimized");
        check(sheet != null && sheet.hostChildren.size() == 7 && sheet.getCollectionInfo() != null, "the tray: a list of its 7 chips");
        AccessibilityNodeInfo pad = g.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(pad != null && pad.hostVirtualId == 1, "the pad's selection is the first chip's node");
        AccessibilityNodeInfo third = g.nodes().createAccessibilityNodeInfo(3);
        g.nodes().performAction(3, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        pad = g.nodes().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        check(pad != null && pad.hostVirtualId == 3, "TalkBack on the third chip: the pad's selection follows");
        g.nodes().performAction(3, AccessibilityNodeInfo.ACTION_CLICK, null);
        check(did[0].equals("here 2"), "a click restores it here (" + did[0] + ")");
        g.nodes().performAction(3, Nodes.CUSTOM, null);
        check(did[0].equals("other 2"), "its action: on the other screen (" + did[0] + ")");
        g.nodes().performAction(3, AccessibilityNodeInfo.ACTION_DISMISS, null);
        check(did[0].equals("close 2"), "dismiss closes it (" + did[0] + ")");
        g.nodes().performAction(sheet == null ? 0 : sheet.hostVirtualId, AccessibilityNodeInfo.ACTION_DISMISS, null);
        check(did[0].equals("away"), "the sheet dismissed: the tray away");
        check(third != null && NodeCheck.label(third).contains(","), "a chip says its name and its screen");
        g.hideTray();
        Preview.drawn(g);
        check(NodeCheck.tree(g).size() == 1, "the tray away: no nodes");
    }

    static void evidence(File dir) throws Exception {
        on(true);
        dir.mkdirs();
        for (String s : STATES) write(dir, s, state(s));
        GestureView g = Robust.tray(1f, null);
        Preview.drawn(g);
        write(dir, "tray", g);
    }

    static void write(File dir, String name, View v) throws Exception {
        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(new Canvas(g, img.getWidth(), img.getHeight()));
        g.dispose();
        NodeCheck.outline(img, v, 0, 0);
        javax.imageio.ImageIO.write(img, "png", new File(dir, "a11y-bottom-" + name + ".png"));
        java.nio.file.Files.writeString(new File(dir, "a11y-bottom-" + name + ".txt").toPath(), NodeCheck.dump(v));
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("evidence")) { evidence(new File(a[1])); return; }
        checks();
        if (fails > 0) System.exit(1);
    }
}
