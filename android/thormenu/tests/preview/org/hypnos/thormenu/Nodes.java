package org.hypnos.thormenu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The menu's and HypnOS settings' accessibility tree (MenuNodes) on the host, through tests/preview's stand-ins:
 *   checks        every screen's tree: every row on screen, bar button and tab has one node (and nothing has two),
 *                 with a label, the right role and state, bounds inside the view where the item is drawn (its card,
 *                 its words); then the actions do what the pad or a finger does, the pad's focus and the accessibility
 *                 focus move together, the events (throttled, none at all with no service on), the ring, the touch
 *                 targets (48 dp at least)
 *   alloc         onDraw allocates nothing with a screen reader on and its ring drawn (run with -Xint)
 *   dump <dir>    each screen's tree as text (<screen>.txt) and a picture with every node's bounds outlined and
 *                 labelled (<screen>.png)
 */
public final class Nodes {
    static { HostStr.init(); }
    static final int W = Preview.W, H = Preview.H;
    static final float DP = 2f;
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    // ---- the screens ---------------------------------------------------------------------------------------------------
    /** a screen: its view, settled, with a screen reader on (enabled, exploring by touch) */
    static final class Shot {
        final MenuView v;
        final Preview.Host menu;            // (the Thor menu's host, or null)
        final HubPreview.Host hub;          // (HypnOS settings', or null)
        Shot(MenuView v, Preview.Host menu, HubPreview.Host hub) { this.v = v; this.menu = menu; this.hub = hub; }
        void key(int code) {
            if (hub != null) hub.key(code); else Preview.key(v, code, 1);
            settle();
        }
        void settle() {
            SystemClock.now += 1000;
            if (hub != null) hub.tick();
            v.hostDraw(new Canvas(null));
            v.runDelayed(); // (a second gone: what was posted has run)
            v.hostDraw(new Canvas(null));
        }
    }

    static void reader(MenuView v, boolean on) {
        final Context c = v.getContext();
        c.a11y.enabled = on;
        c.a11y.touchExploration = on;
    }

    static Shot menu(int tab, int code, int times) {
        SystemClock.now = 1_000_000;
        Preview.Host host = new Preview.Host();
        Drawable[] icons = null;
        if (tab == 1) {
            final Object[][] t = Preview.tasks();
            icons = new Drawable[t.length + 1];
            for (int i = 0; i < t.length; i++) icons[i] = new Preview.Icon(Preview.TASK_COLORS[i % Preview.TASK_COLORS.length], ((String) t[i][0]).substring(0, 1));
        }
        MenuView v = Preview.view(Preview.model(), tab, icons, host);
        Shot s = new Shot(v, host, null);
        v.hostDraw(new Canvas(null));
        s.settle();
        reader(v, true);
        for (int i = 0; i < times; i++) s.key(code);
        return s;
    }

    /**
     * Sixty apps, the first row given the accessibility focus, then down a row at a time (frames every 16 ms, the
     * throttle's posts run every 100 ms, as on the device); after each move, each (pad row, a11y node) to the check
     */
    static Shot longList(int downs, java.util.function.BiConsumer<Integer, Integer> after) {
        Preview.manyTasks = 60;
        try {
            Shot m = menu(1, 0, 0);
            check(act(m.v, MenuNodes.ROW, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS), "long list: the first row takes the a11y focus");
            for (int i = 0; i < downs; i++) {
                Preview.key(m.v, KeyEvent.KEYCODE_DPAD_DOWN, 1);
                for (int t = 1; t <= 60; t++) {
                    SystemClock.now += 16;
                    m.v.hostDraw(new Canvas(null));
                    if (t % 6 == 0) m.v.runDelayed();
                }
                if (after != null) after.accept(m.v.sel(), m.v.nodes.focus());
            }
            return m;
        } finally {
            Preview.manyTasks = -1;
        }
    }

    static Shot hub(int page) {
        HubPreview.Host h = HubPreview.opened(page);
        reader(h.v, true);
        return new Shot(h.v, null, h);
    }

    static Map<String, Supplier<Shot>> screens() {
        Map<String, Supplier<Shot>> m = new LinkedHashMap<>();
        m.put("menu-quick", () -> menu(0, 0, 0));
        m.put("menu-apps", () -> menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1));
        m.put("menu-apps-sixty", () -> longList(14, null));
        m.put("menu-device", () -> menu(2, 0, 0));
        m.put("menu-device-scrolled", () -> menu(2, KeyEvent.KEYCODE_DPAD_DOWN, 12));
        m.put("menu-device-end", () -> menu(2, KeyEvent.KEYCODE_DPAD_DOWN, 18));
        m.put("menu-bar", () -> menu(0, KeyEvent.KEYCODE_DPAD_UP, 1));
        m.put("menu-close-asks", () -> menu(0, KeyEvent.KEYCODE_BUTTON_X, 1));
        m.put("menu-app-asks", () -> { Shot s = menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1); s.key(KeyEvent.KEYCODE_BUTTON_X); return s; });
        m.put("menu-no-game", () -> { Preview.noGame = true; try { return menu(0, KeyEvent.KEYCODE_DPAD_UP, 1); } finally { Preview.noGame = false; } });
        m.put("menu-safe-mode", () -> { Preview.safeMode = true; try { return menu(0, 0, 0); } finally { Preview.safeMode = false; } });
        m.put("menu-safe-mode-hud", () -> { Preview.safeMode = true; try { return menu(0, KeyEvent.KEYCODE_DPAD_DOWN, 8); } finally { Preview.safeMode = false; } });
        m.put("menu-partial", () -> { Preview.failedParts = Preview.SOME_FAILED; try { return menu(0, 0, 0); } finally { Preview.failedParts = null; } });
        m.put("menu-dimmed", () -> { Preview.dimmed = true; try { return menu(2, KeyEvent.KEYCODE_DPAD_DOWN, 3); } finally { Preview.dimmed = false; } });
        m.put("menu-loading", () -> {
            Shot s = menu(0, 0, 0);
            List<Row>[] rows = Preview.model();
            rows[1].clear();
            s.v.setModel(Preview.tabs(), rows);
            s.key(KeyEvent.KEYCODE_BUTTON_R1);
            return s;
        });
        m.put("hub", () -> hub(HubModel.HUB));
        for (int p = 0; p < HubModel.PAGES.length; p++) {
            final int page = p;
            m.put("hub-" + HubModel.KEYS[p], () -> hub(page));
        }
        m.put("hub-help-in-a-game", () -> { Shot s = hub(HubModel.HELP); s.key(KeyEvent.KEYCODE_BUTTON_R1); return s; });
        m.put("hub-remap-asks", () -> {
            Shot s = hub(HubModel.CONTROLLER);
            for (int i = 0; i < 4; i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN);
            s.key(KeyEvent.KEYCODE_BUTTON_A);
            return s;
        });
        return m;
    }

    // ---- the tree ------------------------------------------------------------------------------------------------------
    /** the screen drawn now (every rounded rectangle and text noted) */
    static List<Object[]> drawn(MenuView v, BufferedImage into) {
        Graphics2D g = into.createGraphics();
        Preview.game(g);
        Canvas.record = new ArrayList<>();
        v.hostDraw(new Canvas(g));
        List<Object[]> r = Canvas.record;
        Canvas.record = null;
        g.dispose();
        return r;
    }

    /** every node from the view down, by id; checks each is there once, with its parent */
    static Map<Integer, AccessibilityNodeInfo> tree(String name, MenuNodes nd) {
        Map<Integer, AccessibilityNodeInfo> all = new LinkedHashMap<>();
        walk(name, nd, MenuNodes.HOST, Integer.MIN_VALUE, all);
        return all;
    }

    private static void walk(String name, MenuNodes nd, int id, int parent, Map<Integer, AccessibilityNodeInfo> all) {
        AccessibilityNodeInfo n = nd.createAccessibilityNodeInfo(id);
        check(n != null, name + ": node " + id + " is made");
        if (n == null) return;
        check(!all.containsKey(id), name + ": node " + id + " is in the tree once");
        if (id != MenuNodes.HOST) check(n.hostParent == parent, name + ": node " + id + "'s parent is " + parent + " (" + n.hostParent + ")");
        all.put(id, n);
        int[] kids = nd.kids(id);
        check(kids.length == n.getChildCount(), name + ": node " + id + " lists its children");
        for (int c : kids) walk(name, nd, c, id, all);
    }

    static Rect screen(AccessibilityNodeInfo n) { Rect r = new Rect(); n.getBoundsInScreen(r); return r; }

    static String said(AccessibilityNodeInfo n) {
        return n.getText() != null ? n.getText().toString() : n.getContentDescription() != null ? n.getContentDescription().toString() : "";
    }

    /** a rounded rectangle drawn filled at r (each edge within 1.5 px; top and bottom: cut by the panel's edges) */
    static boolean card(List<Object[]> rec, Rect r, boolean cut) {
        for (Object[] o : rec) {
            if (!o[0].equals("rect") || (Boolean) o[2]) continue;
            Rectangle2D b = (Rectangle2D) o[1];
            if (Math.abs(b.getMinX() - r.left) > 1.5 || Math.abs(b.getMaxX() - r.right) > 1.5) continue;
            if (cut ? b.getMinY() <= r.top + 1.5 && b.getMaxY() >= r.bottom - 1.5
                    : Math.abs(b.getMinY() - r.top) <= 1.5 && Math.abs(b.getMaxY() - r.bottom) <= 1.5) return true;
        }
        return false;
    }

    /** words of the node's text drawn inside its bounds (the start of it: it may be cut with an ellipsis) */
    static boolean words(List<Object[]> rec, Rect r, String text) {
        for (Object[] o : rec) {
            if (!o[0].equals("text")) continue;
            String s = ((String) o[1]).replace("…", "").trim();
            if (s.isEmpty() || !text.startsWith(s)) continue;
            Point2D p = (Point2D) o[2];
            if (p.getX() >= r.left - 2 && p.getX() < r.right && p.getY() > r.top && p.getY() <= r.bottom + 2) return true;
        }
        return false;
    }

    static void screenChecks(String name, Shot s) {
        final MenuView v = s.v;
        final MenuNodes nd = v.nodes;
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        List<Object[]> rec = drawn(v, img);
        Map<Integer, AccessibilityNodeInfo> all = tree(name, nd);
        AccessibilityNodeInfo host = all.get(MenuNodes.HOST);
        check(host.hasAction(AccessibilityNodeInfo.ACTION_DISMISS), name + ": the view can be dismissed (B)");
        check(v.getAccessibilityPaneTitle() != null && v.getAccessibilityPaneTitle().length() > 0, name + ": the window has a pane title");
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (Map.Entry<Integer, AccessibilityNodeInfo> e : all.entrySet()) {
            final int id = e.getKey();
            if (id == MenuNodes.HOST) continue;
            final AccessibilityNodeInfo n = e.getValue();
            final Rect b = screen(n);
            check(!b.isEmpty() && b.left >= 0 && b.top >= 0 && b.right <= W && b.bottom <= H, name + ": node " + id + " is inside the view " + b);
            check(n.isVisibleToUser(), name + ": node " + id + " is visible");
            final String t = said(n);
            if (id != MenuNodes.LIST && id != MenuNodes.TAB_STRIP) check(!t.isEmpty(), name + ": node " + id + " has a label");
            final String key = b + "|" + t;
            check(!seen.containsKey(key), name + ": nodes " + seen.get(key) + " and " + id + " are one item twice");
            seen.put(key, id);
            if (id != MenuNodes.LIST && id != MenuNodes.TAB_STRIP && id != MenuNodes.ART)
                check(words(rec, b, t), name + ": node " + id + " (\"" + t + "\") is where its words are drawn " + b);
        }
        // every row on screen, bar button and tab is a node, as drawn, with its role and state
        final int rows = v.rowCount();
        final RectF rf = new RectF();
        int onScreen = 0;
        for (int i = 0; i < rows; i++) {
            final Row r = v.row(i);
            final boolean shown = v.rowBounds(i, rf);
            final AccessibilityNodeInfo n = all.get(MenuNodes.ROW + i);
            check(shown == (n != null), name + ": row " + i + " (" + r.label + ") has a node exactly while on screen");
            if (n == null) continue;
            onScreen++;
            final Rect b = screen(n);
            check(card(rec, b, true), name + ": row " + i + "'s node is its card as drawn " + b);
            if (b.top > MenuNodesTop(v) && b.bottom < MenuNodesBottom(v)) check(b.height() >= 48 * DP, name + ": row " + i + " is 48 dp tall at least");
            final String cls = String.valueOf(n.getClassName());
            final String want = r.kind == Row.SLIDER ? MenuNodes.SLIDER : r.kind == Row.TOGGLE ? MenuNodes.SWITCH
                : r.kind == Row.ACTION && r.info ? MenuNodes.TEXT : MenuNodes.BUTTON;
            check(cls.equals(want), name + ": row " + i + " is a " + want + " (" + cls + ")");
            check(n.isEnabled() == r.enabled, name + ": row " + i + " enabled as drawn");
            check(n.isFocused() == (v.sel() == i), name + ": row " + i + " focused as the pad's focus");
            check(n.getCollectionItemInfo() != null && n.getCollectionItemInfo().getRowIndex() == i, name + ": row " + i + " is item " + i);
            if (r.kind == Row.TOGGLE) check(n.isCheckable() && n.isChecked() == r.on, name + ": switch " + i + " checked as drawn");
            if (r.kind == Row.SLIDER && r.value >= 0) {
                check(n.getRangeInfo() != null && Math.abs(n.getRangeInfo().getCurrent() - (r.textMin + r.value * (r.textMax - r.textMin))) < 0.01f,
                    name + ": slider " + i + "'s range is its value");
                check(r.valueText.equals(String.valueOf(n.getStateDescription())), name + ": slider " + i + " says its value");
            }
            if (r.kind == Row.CHOICE && r.asking.isEmpty()) check(r.valueText.equals(String.valueOf(n.getStateDescription())), name + ": choice " + i + " says its value");
            if (!r.asking.isEmpty()) check(r.asking.equals(String.valueOf(n.getStateDescription())), name + ": row " + i + " says its question");
            final boolean acts = r.enabled && !r.info && !(r.prompt && !r.asking.isEmpty()) && r.kind != Row.SLIDER;
            check(n.hasAction(AccessibilityNodeInfo.ACTION_CLICK) == acts, name + ": row " + i + " can be clicked exactly when A acts on it");
            if (!r.footLine().isEmpty()) check(r.footLine().equals(String.valueOf(n.getHintText())), name + ": row " + i + "'s foot sentence is its hint");
            check(n.hasAction(MenuNodes.ACTION_CLOSE_APP) == r.closable, name + ": row " + i + " has Close app exactly when X closes it");
        }
        check(rows == 0 || onScreen > 0, name + ": some rows are on screen");
        AccessibilityNodeInfo list = all.get(MenuNodes.LIST);
        if (list != null) check(list.getCollectionInfo() != null && list.getCollectionInfo().getRowCount() == rows, name + ": the list has its rows' count");
        for (int i = 0; i < v.footerCount(); i++) {
            AccessibilityNodeInfo n = all.get(MenuNodes.BAR + i);
            check(n != null, name + ": bar button " + i + " has a node");
            if (n == null) continue;
            check(card(rec, screen(n), false), name + ": bar button " + i + "'s node is its pill as drawn " + screen(n));
            check(MenuNodes.BUTTON.equals(String.valueOf(n.getClassName())), name + ": bar button " + i + " is a Button");
            check(n.isEnabled() == v.footerEnabled(i), name + ": bar button " + i + " enabled as drawn");
            check(n.isFocused() == (v.sel() == rows + i), name + ": bar button " + i + " focused as the pad's focus");
        }
        for (int i = 0; i < v.tabs().length; i++) {
            AccessibilityNodeInfo n = all.get(MenuNodes.TAB + i);
            check(n != null && n.isSelected() == (i == v.tab()), name + ": tab " + i + " has a node, selected as drawn");
            check(n != null && MenuNodes.TAB_CLASS.equals(String.valueOf(n.getClassName())), name + ": tab " + i + " is a tab");
        }
        if (v.tabs().length > 0) {
            AccessibilityNodeInfo strip = all.get(MenuNodes.TAB_STRIP);
            check(strip != null && strip.getCollectionInfo().getColumnCount() == v.tabs().length, name + ": the tabs are a collection");
        }
        // the title is a heading
        AccessibilityNodeInfo title = all.get(MenuNodes.TITLE);
        check(v.title().isEmpty() || title != null && title.isHeading(), name + ": the title is a heading");
    }

    // ---- what a service does ---------------------------------------------------------------------------------------
    static int events(MenuView v, int type, int source) {
        int n = 0;
        for (AccessibilityEvent e : v.events) if (e.getEventType() == type && (source == Integer.MIN_VALUE || e.hostSource() == source)) n++;
        return n;
    }

    static boolean act(MenuView v, int id, int action) { return v.nodes.performAction(id, action, null); }

    /**
     * An idle minute: the menu and a HypnOS settings page open and at rest, a screen reader on and off. Nothing may ask
     * for a frame, invalidate, post or leave anything posted (the device would wake for each).
     */
    /** the accessibility ring (tertiary, drawn 2 dp outside its item) against all it can be over, both palettes: 3:1 */
    static void ringContrast() {
        final int[][] palettes = { Theme17.FALLBACK, Films.BLUE };
        final String[] names = { "violet", "blue" };
        final int[] under = { Theme17.SURFACE_DIM, Theme17.SURFACE_CONTAINER, Theme17.SURFACE_CONTAINER_HIGH, Theme17.SURFACE_CONTAINER_HIGHEST };
        for (int p = 0; p < palettes.length; p++) {
            for (int u : under) {
                final double r = ratio(palettes[p][Theme17.TERTIARY], palettes[p][u]);
                check(r >= 3, "ring contrast, " + names[p] + ": tertiary on colour " + u + " is " + Math.round(r * 100) / 100.0 + ":1 (3:1 at least)");
            }
        }
    }

    static double lum(int c) {
        final double[] v = { (c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0 };
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    static double ratio(int a, int b) {
        final double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    static void idleChecks() {
        for (boolean on : new boolean[] { false, true }) {
            for (int which = 0; which < 3; which++) {
                Shot s = which == 0 ? menu(0, KeyEvent.KEYCODE_DPAD_DOWN, 2) : which == 1 ? menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1) : hub(HubModel.CONTROLLER);
                MenuView v = s.v;
                reader(v, on);
                s.settle();
                s.settle();
                final int frames = v.animationFrames, inval = v.invalidations, posts = v.posts, queued = v.delayed.size();
                for (int t = 0; t < 60; t++) { SystemClock.now += 1000; v.runDelayed(); }
                final String what = (which == 0 ? "the menu" : which == 1 ? "the Apps tab" : "HypnOS settings") + (on ? ", a screen reader on" : "");
                check(v.animationFrames == frames && v.invalidations == inval, "idle minute, " + what + ": no frame asked for ("
                    + (v.animationFrames - frames) + " frames, " + (v.invalidations - inval) + " invalidations)");
                check(v.posts == posts && queued == 0 && v.delayed.isEmpty(), "idle minute, " + what + ": nothing posted ("
                    + (v.posts - posts) + ", " + queued + " left from before)");
            }
        }
    }

    static void actionChecks() {
        // the pad's focus follows the accessibility focus, and back
        Shot s = menu(2, 0, 0);
        MenuView v = s.v;
        MenuNodes nd = v.nodes;
        check(act(v, MenuNodes.ROW + 3, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS), "a11y focus: a row takes it");
        check(v.sel() == 3, "a11y focus on row 3: the pad's focus moves there (" + v.sel() + ")");
        check(events(v, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED, MenuNodes.ROW + 3) == 1, "a11y focus on row 3: said once");
        s.key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(nd.focus() == MenuNodes.ROW + 4, "the pad's down: the accessibility focus follows it (" + nd.focus() + ")");
        check(events(v, AccessibilityEvent.TYPE_VIEW_FOCUSED, MenuNodes.ROW + 4) >= 1, "the pad's down: the new row is said focused");
        // the ring: only round an item the pad's highlight can't be on
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        check(rings(drawn(v, img), v) == 0, "ring: none while the accessibility focus is on the pad's row");
        check(act(v, MenuNodes.TAB + 0, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS), "a11y focus: a tab takes it");
        check(v.sel() == 4, "a11y focus on a tab: the pad's focus stays");
        check(rings(drawn(v, img), v) == 1, "ring: one round the tab with the accessibility focus");
        check(act(v, MenuNodes.TAB + 0, AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS), "a11y focus: cleared");
        check(rings(drawn(v, img), v) == 0, "ring: gone with the accessibility focus");

        // a switch clicked flips (as A), its state said
        int sw = find(v, "haptics");
        s.key(KeyEvent.KEYCODE_DPAD_DOWN); // (onto it: the list scrolls it whole into view)
        check(v.sel() == sw && v.nodes.createAccessibilityNodeInfo(MenuNodes.ROW + sw) != null, "the switch is on screen");
        s.key(KeyEvent.KEYCODE_DPAD_UP);
        boolean on = v.row(sw).on;
        v.events.clear();
        check(act(v, MenuNodes.ROW + sw, AccessibilityNodeInfo.ACTION_CLICK), "click: a switch");
        check(v.row(sw).on != on && v.sel() == sw, "click on a switch: it flips, and has the pad's focus");
        check(events(v, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, MenuNodes.ROW + sw) == 1, "click on a switch: its state is said");
        // a choice clicked moves on, scrolled back steps back (as A, as left)
        int ch = find(v, "triggers");
        int idx = v.row(ch).index;
        check(act(v, MenuNodes.ROW + ch, AccessibilityNodeInfo.ACTION_CLICK) && v.row(ch).index != idx, "click on a choice: it moves on");
        check(act(v, MenuNodes.ROW + ch, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) && v.row(ch).index == idx, "scroll back on a choice: it steps back");
        // a dimmed row: nothing
        s.v.row(find(v, "leds")).enabled = false;
        check(!act(v, MenuNodes.ROW + find(v, "leds"), AccessibilityNodeInfo.ACTION_CLICK), "click on a dimmed row: nothing");

        // a slider: scroll forward steps it, set progress sets it
        s = menu(0, 0, 0);
        v = s.v;
        int sl = find(v, "top");
        float val = v.row(sl).value;
        check(act(v, MenuNodes.ROW + sl, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) && v.row(sl).value > val, "scroll forward on a slider: a step up");
        Bundle b = new Bundle();
        b.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 30f);
        check(v.nodes.performAction(MenuNodes.ROW + sl, AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), b)
            && Math.abs(v.row(sl).value - 0.3f) < 0.001f && v.row(sl).valueText.equals("30%"), "set progress on a slider: 30% (" + v.row(sl).valueText + ")");
        // a tab clicked: the page changes, the tab said selected
        v.events.clear();
        check(act(v, MenuNodes.TAB + 2, AccessibilityNodeInfo.ACTION_CLICK) && v.tab() == 2, "click on a tab: that page");
        check(events(v, AccessibilityEvent.TYPE_VIEW_SELECTED, MenuNodes.TAB + 2) == 1, "click on a tab: said selected");
        // the bar: Screenshot clicked as a tap
        int was = s.menu.footers;
        check(act(v, MenuNodes.BAR + MenuView.SCREENSHOT, AccessibilityNodeInfo.ACTION_CLICK) && s.menu.footers == was + 1, "click on Screenshot: as pressed");
        // the list scrolls a page: the focus moves on, the list follows, said scrolled
        s.settle();
        act(v, MenuNodes.ROW + 1, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        s.settle();
        v.events.clear();
        int from = v.sel();
        check(v.nodes.createAccessibilityNodeInfo(MenuNodes.LIST).hasAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD), "the Device list can scroll on");
        check(act(v, MenuNodes.LIST, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD), "scroll forward on the list");
        check(v.sel() > from + 2 && v.sel() < v.rowCount(), "scroll forward: the focus is a page on (" + from + " -> " + v.sel() + ")");
        check(events(v, AccessibilityEvent.TYPE_VIEW_SCROLLED, MenuNodes.LIST) == 1, "scroll forward: said scrolled");
        s.settle();
        check(v.nodes.createAccessibilityNodeInfo(MenuNodes.ROW + v.sel()) != null, "scroll forward: the focused row is on screen, a node");
        // an app's row: Close app asks, then closes (as X twice)
        s = menu(1, KeyEvent.KEYCODE_DPAD_DOWN, 1);
        v = s.v;
        check(act(v, MenuNodes.ROW + 1, MenuNodes.ACTION_CLOSE_APP) && v.row(1).asking.equals(MenuRows.askRow()), "Close app: the row asks");
        check("Press X again".equals(String.valueOf(v.nodes.createAccessibilityNodeInfo(MenuNodes.ROW + 1).getStateDescription())), "Close app: the question is said");
        check(act(v, MenuNodes.ROW + 1, MenuNodes.ACTION_CLOSE_APP) && s.menu.closedRow == v.row(1), "Close app again: closed");
        // dismiss: B
        check(act(v, MenuNodes.HOST, AccessibilityNodeInfo.ACTION_DISMISS) && v.closing(), "dismiss: the menu closes");

        // hover (explore by touch): the bar button under the finger
        s = menu(0, 0, 0);
        v = s.v;
        RectF r = new RectF();
        v.barBounds(1, r);
        v.events.clear();
        check(v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_ENTER, r.centerX(), r.centerY())), "hover: over a button");
        check(events(v, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER, MenuNodes.BAR + 1) == 1, "hover: Home is entered");
        v.rowBounds(0, r);
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, r.centerX(), r.centerY()));
        check(events(v, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT, MenuNodes.BAR + 1) == 1 && events(v, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER, MenuNodes.ROW) == 1,
            "hover: Home left, the first row entered");

        // down a long list: the pad moving onto a row still scrolling into view, the accessibility focus follows once
        // the row is there (frames every 16 ms, the throttle's posts run every 100 ms, as on the device)
        Shot m = longList(14, (sel, focus) -> check(focus == MenuNodes.ROW + sel, "long list: the a11y focus on the pad's row " + sel + " (" + focus + ")"));
        check(m.v.delayed.isEmpty(), "long list: nothing left posted once it is still");

        // throttled: twenty changes in a moment are one "content changed", once the throttle's time is up
        v.events.clear();
        v.delayed.clear();
        for (int i = 0; i < 20; i++) v.setStats("CPU " + i + "%");
        check(v.delayed.size() == 1, "throttle: twenty changes post one event (" + v.delayed.size() + ")");
        v.runDelayed();
        check(events(v, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, MenuNodes.HOST) == 1, "throttle: one content-changed for the twenty");
        // no service on: nothing sent, nothing posted (no wakeups), however much changes
        reader(v, false);
        v.events.clear();
        int posts = v.posts;
        for (int i = 0; i < 5; i++) { Preview.key(v, KeyEvent.KEYCODE_DPAD_DOWN, 1); v.setStats("CPU " + i + "0%"); }
        Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1, 1);
        check(v.events.isEmpty() && v.posts == posts, "no service on: no event, nothing posted (" + v.events.size() + ", " + (v.posts - posts) + ")");

        // HypnOS settings: a page opened is said by its pane title; the pad's B (dismiss) goes back
        Shot h = hub(HubModel.HUB);
        h.v.events.clear();
        check(act(h.v, MenuNodes.ROW, AccessibilityNodeInfo.ACTION_CLICK), "hub: click on the first page's row");
        h.settle();
        check(Str.t(HubModel.PAGES[HubModel.LIBRARY]).equals(String.valueOf(h.v.getAccessibilityPaneTitle())), "hub: the page's name is the pane title ("
            + h.v.getAccessibilityPaneTitle() + ")");
        check(events(h.v, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, Integer.MIN_VALUE) >= 1, "hub: the new pane is said");
        check(act(h.v, MenuNodes.HOST, AccessibilityNodeInfo.ACTION_DISMISS), "hub: dismiss");
        h.settle();
        check(h.hub.model.page() == HubModel.HUB, "hub: dismiss goes back to the list of pages (as B)");
        // Help: the drawing's labels are its words
        h = hub(HubModel.HELP);
        AccessibilityNodeInfo art = h.v.nodes.createAccessibilityNodeInfo(MenuNodes.ART);
        check(art != null && String.valueOf(art.getContentDescription()).contains("A: Play or open"), "Help: the drawing says its labels");
    }

    /** the panel's top and bottom (a row not cut by them is whole) */
    static float MenuNodesTop(MenuView v) { RectF r = new RectF(); v.listBounds(r); return r.top; }
    static float MenuNodesBottom(MenuView v) { RectF r = new RectF(); v.listBounds(r); return r.bottom; }

    static int find(MenuView v, String key) {
        for (int i = 0; i < v.rowCount(); i++) if (v.row(i).key.equals(key)) return i;
        throw new IllegalStateException(key);
    }

    /** the accessibility rings drawn (a stroke in tertiary) */
    static int rings(List<Object[]> rec, MenuView v) {
        int n = 0;
        for (Object[] o : rec) if (o[0].equals("rect") && (Boolean) o[2] && ((Integer) o[3] & 0xFFFFFF) == (Theme17.FALLBACK[Theme17.TERTIARY] & 0xFFFFFF)) n++;
        return n;
    }

    /** every touch target is 48 dp at least: a touch 23.5 dp off an item's centre, any way, still lands on it */
    static void touchChecks() {
        final float off = 23.5f * DP;
        final float[][] dirs = { { 0, -off }, { 0, off }, { -off, 0 }, { off, 0 } };
        for (int tab = 0; tab < 3; tab++) {
            Shot s0 = menu(tab, 0, 0);
            final RectF r = new RectF();
            final int rows = s0.v.rowCount();
            for (int item = 0; item < rows + s0.v.footerCount() + s0.v.tabs().length; item++) {
                for (float[] d : dirs) {
                    Shot s = menu(tab, 0, 0);
                    MenuView v = s.v;
                    final boolean isTab = item >= rows + v.footerCount();
                    if (item < rows) { if (!v.rowBounds(item, r) || r.top <= MenuNodesTop(v) || r.bottom >= MenuNodesBottom(v)) continue; }
                    else if (!isTab) v.barBounds(item - rows, r);
                    else { if (tab != 0) continue; v.tabBounds(item - rows - v.footerCount(), r); }
                    if (!isTab && item >= rows && item - rows == MenuView.CLOSE_GAME) continue; // (asks: covered by the others)
                    v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, r.centerX() + d[0], r.centerY() + d[1]));
                    final boolean hit = isTab ? v.tab() == item - rows - v.footerCount() : v.sel() == item;
                    check(hit, "touch: menu tab " + tab + " item " + item + " is hit " + d[0] / DP + "," + d[1] / DP + " dp off its centre");
                }
            }
        }
    }

    // ---- allocation with a reader on -----------------------------------------------------------------------------
    static void alloc() {
        Paint.realMetrics = false;
        Canvas counting = new Canvas(null);
        Preview.Meter m = null;
        for (int pass = 0; pass < 2; pass++) {
            SystemClock.now = 1_000_000 + pass * 1_000_000;
            Shot s = menu(2, 0, 0);
            MenuView v = s.v;
            if (pass == 1) m = new Preview.Meter();
            v.nodes.performAction(MenuNodes.TITLE, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null); // (the ring is drawn)
            int[] keys = { KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_DPAD_UP };
            for (int k : keys) {
                Preview.key(v, k, 1);
                v.runDelayed();
                for (int f = 0; f < 40; f++) {
                    SystemClock.now += 8;
                    if (m == null) { v.hostDraw(counting); continue; }
                    long a0 = m.mx.getThreadAllocatedBytes(m.id);
                    v.hostDraw(counting);
                    long d = Math.max(0, m.mx.getThreadAllocatedBytes(m.id) - a0 - m.probe);
                    m.total += d;
                    m.frames++;
                }
            }
        }
        System.out.println("nodes alloc: " + m.frames + " frames with a screen reader on (its ring drawn, events sent between frames): "
            + m.total + " bytes allocated in onDraw");
        if (m.total != 0) { System.out.println("FAIL: onDraw allocates with a screen reader on"); System.exit(1); }
    }

    // ---- the evidence ----------------------------------------------------------------------------------------------
    static void dump(String dir) throws Exception {
        new File(dir).mkdirs();
        for (Map.Entry<String, Supplier<Shot>> e : screens().entrySet()) {
            Shot s = e.getValue().get();
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            drawn(s.v, img);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
            Map<Integer, AccessibilityNodeInfo> all = tree(e.getKey(), s.v.nodes);
            for (Map.Entry<Integer, AccessibilityNodeInfo> n : all.entrySet()) {
                if (n.getKey() == MenuNodes.HOST) continue;
                Rect b = screen(n.getValue());
                String cls = String.valueOf(n.getValue().getClassName());
                cls = cls.substring(cls.lastIndexOf('.') + 1).replace("ActionBar$", "");
                Color c = cls.equals("ListView") || cls.equals("TabWidget") ? new Color(0x80FFFFFF, true)
                    : cls.equals("Button") ? new Color(0x4FC3F7) : cls.equals("Switch") ? new Color(0x81C784)
                    : cls.equals("SeekBar") ? new Color(0xFFB74D) : cls.equals("Tab") ? new Color(0xF06292) : new Color(0xFFF176);
                g.setColor(c);
                g.setStroke(new BasicStroke(2f));
                g.drawRect(b.left + 1, b.top + 1, b.width() - 2, b.height() - 2);
                String label = n.getKey() + " " + cls;
                int tw = g.getFontMetrics().stringWidth(label);
                boolean big = cls.equals("ListView") || cls.equals("TabWidget");
                int ly = big ? b.bottom - 4 : b.top + 16;
                g.setColor(new Color(0xC0000000, true));
                g.fillRect(b.right - tw - 8, ly - 14, tw + 6, 18);
                g.setColor(c);
                g.drawString(label, b.right - tw - 5, ly);
            }
            g.dispose();
            Preview.save(img, dir, "nodes-" + e.getKey());
            Files.writeString(new File(dir, "nodes-" + e.getKey() + ".txt").toPath(), s.v.nodes.dump());
        }
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("dump")) { dump(a[1]); return; }
        if (a.length > 0 && a[0].equals("alloc")) { alloc(); return; }
        for (Map.Entry<String, Supplier<Shot>> e : screens().entrySet()) screenChecks(e.getKey(), e.getValue().get());
        actionChecks();
        idleChecks();
        ringContrast();
        touchChecks();
        System.out.println("nodes: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
