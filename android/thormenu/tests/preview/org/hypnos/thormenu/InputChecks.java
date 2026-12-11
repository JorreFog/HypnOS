package org.hypnos.thormenu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Every way a person can drive the menu, on the real MenuView with real key and motion events (the host's stand-ins
 * carry their sources, tool types, buttons, axes and meta keys as Android's do): docs/gaming-lineage/thormenu.md,
 * "Input".
 *   checks  the same action by the pad, a keyboard, a mouse, a finger and another controller's stick lands in the same
 *           state; the keyboard's keys (Tab, Shift+Tab, Ctrl+Tab, Enter, Space, Esc, Page Up and Down, Home, End,
 *           Delete; keys it doesn't use left to the system); the mouse (hover lights without moving the focus, the
 *           wheel scrolls sprung and stops at the ends, right click, the hand pointer, a touchpad's two fingers); a
 *           finger dragging the list; a controller's stick and hat repeating, its triggers' thresholds; the hints
 *           following the last input, crossfading, nothing moving
 *   alloc   onDraw allocates nothing while the hover layers fade, the hints crossfade and the wheel's scroll springs
 *           (control: the same with Java2D's text measuring on, which allocates: the count isn't blind)
 * (run with -Xint for alloc, as Preview's).
 */
final class InputChecks {
    static { HostStr.init(); }
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    /** the host: what the view asked for */
    static final class Cb implements MenuView.Callbacks {
        final List<String> got = new ArrayList<>();
        MenuView v;
        boolean closed;
        @Override public void changed(Row r) { got.add("changed " + r.key + " " + r.valueText); }
        @Override public void action(Row r) { got.add("action " + r.key); }
        @Override public void footer(int i) { got.add("footer " + i); }
        @Override public void tab(int i) { got.add("tab " + i); }
        @Override public void close() { got.add("close"); closed = true; }
        @Override public boolean closeRow(Row r) {
            if (!r.key.equals("task") || !r.closable) return false;
            got.add("closeRow " + r.label);
            r.asking = MenuRows.askRow();
            return true;
        }
    }

    static final int W = Preview.W, H = Preview.H;
    static final float DP = 2;

    static MenuView view(Cb cb, int tab) {
        final List<Row>[] rows = Preview.model();
        final MenuView v = new MenuView(new Context(DP, 1f), cb, Theme17.fallback());
        cb.v = v;
        v.hostLayout(W, H);
        v.setModel(Preview.tabs(), rows);
        v.setTab(tab);
        v.setStats(Preview.stats());
        v.setTitle("Dolphin");
        v.setGame(true);
        rest(v);
        return v;
    }

    /** frames until everything is at rest (2 s, 8 ms apart) */
    static void rest(MenuView v) {
        for (int i = 0; i < 250; i++) { SystemClock.now += 8; v.hostDraw(new Canvas(null)); }
    }

    // ---- events, as each device gives them --------------------------------------------------------------------------
    static final int PAD = KeyEvent.SOURCE_PAD, KEYS = KeyEvent.SOURCE_KEYS;
    static boolean key(MenuView v, int code, int source, int meta) {
        final boolean a = v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, source, 5, meta));
        final boolean b = v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code, 0, source, 5, meta));
        return a && b;
    }
    static void pad(MenuView v, int code, int times) { for (int i = 0; i < times; i++) key(v, code, PAD, 0); }
    static void keys(MenuView v, int code, int times, int meta) { for (int i = 0; i < times; i++) key(v, code, KEYS, meta); }

    static final RectF r = new RectF();
    static float rowX(MenuView v, int i) { v.rowBounds(i, r); return r.centerX(); }
    static float rowY(MenuView v, int i) { v.rowBounds(i, r); return r.centerY(); }

    static void click(MenuView v, float x, float y, int button) {
        v.onTouchEvent(MotionEvent.mouse(MotionEvent.ACTION_DOWN, x, y, button));
        v.onTouchEvent(MotionEvent.mouse(MotionEvent.ACTION_UP, x, y, 0));
    }
    static void tap(MenuView v, float x, float y) {
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
    }
    static void hover(MenuView v, float x, float y) { v.dispatchHoverEvent(MotionEvent.mouse(MotionEvent.ACTION_HOVER_MOVE, x, y, 0)); }
    static void stick(MenuView v, float x, float y) {
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_X, x, MotionEvent.AXIS_Y, y));
    }

    /** what the menu's state is: the tab, the focus, every row's value, and what the host was asked */
    static String state(MenuView v, Cb cb) {
        final StringBuilder b = new StringBuilder("tab " + v.tab() + " sel " + v.sel() + " |");
        for (int i = 0; i < v.rowCount(); i++) b.append(' ').append(v.row(i).valueText);
        return b + " | " + cb.got;
    }

    // ---- the same action, every input --------------------------------------------------------------------------------
    static void sameState() {
        // "the fan's row (the fourth), changed": the pad's d-pad and A, the arrows and Enter, Tab and Space, a mouse's
        // click, a finger's tap, another controller's stick and A
        final List<String> ends = new ArrayList<>();
        final String[] how = { "pad", "arrows+Enter", "Tab+Space", "mouse", "touch", "stick" };
        for (String h : how) {
            final Cb cb = new Cb();
            final MenuView v = view(cb, MenuRows.TAB_MODE);
            switch (h) {
                case "pad": pad(v, KeyEvent.KEYCODE_DPAD_DOWN, 3); pad(v, KeyEvent.KEYCODE_BUTTON_A, 1); break;
                case "arrows+Enter": keys(v, KeyEvent.KEYCODE_DPAD_DOWN, 3, 0); keys(v, KeyEvent.KEYCODE_ENTER, 1, 0); break;
                case "Tab+Space": keys(v, KeyEvent.KEYCODE_TAB, 3, 0); keys(v, KeyEvent.KEYCODE_SPACE, 1, 0); break;
                case "mouse": click(v, rowX(v, 3), rowY(v, 3), MotionEvent.BUTTON_PRIMARY); break;
                case "touch": tap(v, rowX(v, 3), rowY(v, 3)); break;
                case "stick":
                    for (int i = 0; i < 3; i++) { stick(v, 0, 0.9f); stick(v, 0, 0); }
                    pad(v, KeyEvent.KEYCODE_BUTTON_A, 1);
                    break;
                default: break;
            }
            rest(v);
            ends.add(state(v, cb));
        }
        for (int i = 1; i < ends.size(); i++)
            check(ends.get(i).equals(ends.get(0)), "the fan changed by " + how[i] + " as by the pad:\n  " + ends.get(i) + "\n  " + ends.get(0));
        check(ends.get(0).contains("sel 3") && ends.get(0).contains("changed fan"), "the fan's row changed: " + ends.get(0));

        // "the next tab": R1, Ctrl+Tab, Ctrl+Page Down, a click on it, a tap on it
        ends.clear();
        final String[] tabsBy = { "R1", "Ctrl+Tab", "Ctrl+PageDown", "mouse", "touch" };
        for (String h : tabsBy) {
            final Cb cb = new Cb();
            final MenuView v = view(cb, MenuRows.TAB_MODE);
            v.tabBounds(1, r);
            switch (h) {
                case "R1": pad(v, KeyEvent.KEYCODE_BUTTON_R1, 1); break;
                case "Ctrl+Tab": keys(v, KeyEvent.KEYCODE_TAB, 1, KeyEvent.META_CTRL_ON); break;
                case "Ctrl+PageDown": keys(v, KeyEvent.KEYCODE_PAGE_DOWN, 1, KeyEvent.META_CTRL_ON); break;
                case "mouse": click(v, r.centerX(), r.centerY(), MotionEvent.BUTTON_PRIMARY); break;
                case "touch": tap(v, r.centerX(), r.centerY()); break;
                default: break;
            }
            rest(v);
            ends.add(state(v, cb));
        }
        for (int i = 1; i < ends.size(); i++)
            check(ends.get(i).equals(ends.get(0)), "the next tab by " + tabsBy[i] + " as by R1:\n  " + ends.get(i) + "\n  " + ends.get(0));
        check(ends.get(0).startsWith("tab 1"), "the Apps tab: " + ends.get(0));

        // "back to the game": B, Esc, the system's Back
        for (int[] k : new int[][] { { KeyEvent.KEYCODE_BUTTON_B, PAD }, { KeyEvent.KEYCODE_ESCAPE, KEYS }, { KeyEvent.KEYCODE_BACK, 0x101 } }) {
            final Cb cb = new Cb();
            final MenuView v = view(cb, MenuRows.TAB_MODE);
            v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k[0], 0, k[1], k[0] == KeyEvent.KEYCODE_BACK ? -1 : 5, 0));
            check(cb.closed, "key " + k[0] + " closes the menu");
        }
    }

    // ---- a keyboard ----------------------------------------------------------------------------------------------------
    static void keyboard() {
        Cb cb = new Cb();
        MenuView v = view(cb, MenuRows.TAB_MODE);
        final int n = v.rowCount(), all = n + v.footerCount();
        keys(v, KeyEvent.KEYCODE_TAB, all, 0);
        check(v.sel() == 0, "Tab through every row and button comes round to the first (" + v.sel() + ")");
        keys(v, KeyEvent.KEYCODE_TAB, n, 0);
        check(v.sel() == n, "Tab after the last row: the bar's first button");
        keys(v, KeyEvent.KEYCODE_TAB, n, KeyEvent.META_SHIFT_ON);
        check(v.sel() == 0, "Shift+Tab back to the first row");
        keys(v, KeyEvent.KEYCODE_TAB, 1, KeyEvent.META_SHIFT_ON);
        check(v.sel() == all - 1, "Shift+Tab from the first row: the bar's last button");
        check(v.inputKind() == Inputs.KEYS, "the keyboard was the last input");
        // Ctrl+Shift+Tab: the tab before
        keys(v, KeyEvent.KEYCODE_TAB, 1, KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON);
        check(v.tab() == MenuRows.TAB_SETTINGS, "Ctrl+Shift+Tab: the tab before (round to Device)");

        // a long list: Page Down and Up, End and Home
        cb = new Cb();
        v = view(cb, MenuRows.TAB_SETTINGS);
        final int rows = v.rowCount();
        keys(v, KeyEvent.KEYCODE_PAGE_DOWN, 1, 0);
        final int page = v.sel();
        check(page > 1 && page < rows - 1, "Page Down: a page of rows (" + page + ")");
        keys(v, KeyEvent.KEYCODE_MOVE_END, 1, 0);
        check(v.sel() == rows - 1, "End: the last row");
        check(v.scrollTarget() > 0, "the list followed the focus");
        keys(v, KeyEvent.KEYCODE_PAGE_UP, 1, 0);
        check(v.sel() == rows - 1 - page, "Page Up: a page back");
        keys(v, KeyEvent.KEYCODE_MOVE_HOME, 1, 0);
        check(v.sel() == 0, "Home: the first row");
        keys(v, KeyEvent.KEYCODE_PAGE_UP, 1, 0);
        check(v.sel() == 0, "Page Up at the top: stays");
        // a held Page Down repeats (a list's way), a held Enter does not (a switch flipped once)
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, 0, KEYS, 5, 0));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, 1, KEYS, 5, 0));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PAGE_DOWN, 0, KEYS, 5, 0));
        check(v.sel() == Math.min(rows - 1, 2 * page), "a held Page Down repeats (" + v.sel() + ")");

        // Space on a switch flips it once, a held Space doesn't flip it back
        cb = new Cb();
        v = view(cb, MenuRows.TAB_SETTINGS);
        int haptics = -1;
        for (int i = 0; i < v.rowCount(); i++) if (v.row(i).key.equals("haptics")) haptics = i;
        keys(v, KeyEvent.KEYCODE_DPAD_DOWN, haptics, 0);
        final boolean was = v.row(haptics).on;
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, 0, KEYS, 5, 0));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, 1, KEYS, 5, 0));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, 2, KEYS, 5, 0));
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SPACE, 0, KEYS, 5, 0));
        check(v.row(haptics).on != was, "Space flipped the switch once");

        // keys the menu doesn't use are the system's (volume, a letter): not taken, nothing changes
        cb = new Cb();
        v = view(cb, MenuRows.TAB_MODE);
        final String before = state(v, cb);
        check(!key(v, KeyEvent.KEYCODE_VOLUME_UP, 0x101, 0), "the volume key is left to the system");
        check(!key(v, KeyEvent.KEYCODE_A, KEYS, 0), "a letter is left to the system");
        check(state(v, cb).equals(before), "and nothing changed");
        check(v.inputKind() == Inputs.PAD, "a volume key doesn't make the hints a keyboard's");

        // Delete: X on an app's row (asked once), nothing on another row, never Close game
        cb = new Cb();
        v = view(cb, MenuRows.TAB_TASK);
        keys(v, KeyEvent.KEYCODE_DPAD_DOWN, 1, 0); // (the first app that isn't the game)
        keys(v, KeyEvent.KEYCODE_FORWARD_DEL, 1, 0);
        check(cb.got.toString().contains("closeRow"), "Delete on an app's row asks to close it: " + cb.got);
        cb = new Cb();
        v = view(cb, MenuRows.TAB_MODE);
        keys(v, KeyEvent.KEYCODE_FORWARD_DEL, 1, 0);
        check(cb.got.isEmpty(), "Delete elsewhere does nothing (never Close game): " + cb.got);
    }

    // ---- a mouse, a touchpad -------------------------------------------------------------------------------------------
    static void mouse() {
        Cb cb = new Cb();
        MenuView v = view(cb, MenuRows.TAB_MODE);
        hover(v, rowX(v, 2), rowY(v, 2));
        check(v.hover() == 2 && v.sel() == 0, "hovering row 2 lights it, the focus stays on row 0 (" + v.hover() + ", " + v.sel() + ")");
        check(v.inputKind() == Inputs.POINTER, "the mouse was the last input");
        // the layer fades in on effects fast: neither a cut nor nothing
        SystemClock.now += 8;
        hover(v, rowX(v, 4), rowY(v, 4));
        check(v.hover() == 4, "the hover moved to row 4");
        v.dispatchHoverEvent(MotionEvent.mouse(MotionEvent.ACTION_HOVER_EXIT, 0, 0, 0));
        check(v.hover() == MenuView.NO_HOVER, "the mouse left: nothing lit");
        v.tabBounds(2, r);
        hover(v, r.centerX(), r.centerY());
        check(v.hover() == MenuView.TAB_HOVER + 2, "a tab lit");
        v.barBounds(0, r);
        hover(v, r.centerX(), r.centerY());
        check(v.hover() == v.rowCount(), "a bar button lit");
        // the hand over what acts, the arrow elsewhere
        final PointerIcon over = v.onResolvePointerIcon(MotionEvent.mouse(MotionEvent.ACTION_HOVER_MOVE, rowX(v, 1), rowY(v, 1), 0), 0);
        check(over != null && over.type() == PointerIcon.TYPE_HAND, "a hand over a row");
        v.chipBounds(r);
        final PointerIcon chip = v.onResolvePointerIcon(MotionEvent.mouse(MotionEvent.ACTION_HOVER_MOVE, r.centerX(), r.centerY(), 0), 0);
        check(chip == null, "the arrow over the statistics' chip (it does nothing)");
        // a dimmed row: no hand, no hover
        cb = new Cb();
        Preview.dimmed = true;
        v = view(cb, MenuRows.TAB_SETTINGS);
        Preview.dimmed = false;
        int leds = -1;
        for (int i = 0; i < v.rowCount(); i++) if (v.row(i).key.equals("leds")) leds = i;
        rest(v);
        if (v.rowBounds(leds, r)) {
            hover(v, r.centerX(), r.centerY());
            check(v.hover() == MenuView.NO_HOVER, "a dimmed row isn't lit");
            check(v.onResolvePointerIcon(MotionEvent.mouse(MotionEvent.ACTION_HOVER_MOVE, r.centerX(), r.centerY(), 0), 0) == null, "nor a hand");
        } else check(false, "the dimmed row is on screen");

        // the wheel: the list scrolls (sprung: no jump, no overshoot past its ends), the focus stays
        cb = new Cb();
        v = view(cb, MenuRows.TAB_SETTINGS);
        v.onGenericMotionEvent(MotionEvent.wheel(rowX(v, 1), rowY(v, 1), -1));
        final float to = v.scrollTarget();
        check(Math.abs(to - MenuView.WHEEL_DP * DP) < 0.5f, "a notch down scrolls 64 dp (" + to + ")");
        check(v.sel() == 0, "the focus stays");
        float last = 0, max = 0;
        boolean jump = false;
        for (int f = 0; f < 60; f++) {
            SystemClock.now += 8;
            v.hostDraw(new Canvas(null));
            final float s = v.scrollShown();
            if (s - last > to * 0.6f) jump = true;
            max = Math.max(max, s);
            last = s;
        }
        check(!jump && Math.abs(last - to) < 0.5f, "it springs there over frames (" + last + ")");
        for (int i = 0; i < 40; i++) v.onGenericMotionEvent(MotionEvent.wheel(rowX(v, 1), rowY(v, 1), -1));
        final float end = v.scrollTarget();
        v.onGenericMotionEvent(MotionEvent.wheel(rowX(v, 1), rowY(v, 1), -1));
        check(end > to && v.scrollTarget() == end, "the wheel stops at the list's end");
        for (int i = 0; i < 60; i++) v.onGenericMotionEvent(MotionEvent.wheel(rowX(v, 1), rowY(v, 1), 1));
        check(v.scrollTarget() == 0, "and at its top");
        // a touchpad's two fingers: the list follows them, nothing is pressed or focused
        rest(v);
        final float y0 = rowY(v, 2);
        final String before = state(v, cb);
        v.onTouchEvent(MotionEvent.twoFingers(MotionEvent.ACTION_DOWN, rowX(v, 2), y0));
        v.onTouchEvent(MotionEvent.twoFingers(MotionEvent.ACTION_MOVE, rowX(v, 2), y0 - 100));
        v.onTouchEvent(MotionEvent.twoFingers(MotionEvent.ACTION_UP, rowX(v, 2), y0 - 100));
        check(Math.abs(v.scrollTarget() - 100) < 0.5f, "two fingers up 100 px: the list 100 px on (" + v.scrollTarget() + ")");
        check(state(v, cb).equals(before), "nothing pressed or focused by them");

        // right click: X on an app's row (asked once); on another row nothing
        cb = new Cb();
        v = view(cb, MenuRows.TAB_TASK);
        click(v, rowX(v, 1), rowY(v, 1), MotionEvent.BUTTON_SECONDARY);
        check(cb.got.toString().contains("closeRow"), "right click on an app asks to close it: " + cb.got);
        cb = new Cb();
        v = view(cb, MenuRows.TAB_MODE);
        final String q = state(v, cb);
        click(v, rowX(v, 3), rowY(v, 3), MotionEvent.BUTTON_SECONDARY);
        check(cb.got.isEmpty() && state(v, cb).replace("sel 3", "sel 0").equals(q), "right click on a setting changes nothing: " + cb.got);
    }

    // ---- a finger dragging the list ------------------------------------------------------------------------------------
    static void touchDrag() {
        final Cb cb = new Cb();
        final MenuView v = view(cb, MenuRows.TAB_SETTINGS);
        final float x = rowX(v, 2), y = rowY(v, 2);
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, x, y - 10));
        check(v.scrollTarget() == 0, "under the tap's slop: no scroll");
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, x, y - 150));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y - 150));
        check(Math.abs(v.scrollTarget() - 150) < 0.5f, "a finger dragged 150 px up: the list follows it (" + v.scrollTarget() + ")");
        check(!cb.got.toString().contains("changed"), "the row it started on isn't changed: " + cb.got);
        check(v.inputKind() == Inputs.PAD, "a finger leaves the hints as they were");

        // (round 8) a bar button is done as the finger lifts on it, as a row is: one that slides off it is taken back
        final Cb c2 = new Cb();
        final MenuView w = view(c2, MenuRows.TAB_MODE);
        w.barBounds(1, r);
        final float bx = r.centerX(), by = r.centerY();
        w.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, bx, by));
        check(c2.got.isEmpty(), "a finger down on a bar button: pressed, not yet done: " + c2.got);
        w.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, bx, by - 300));
        w.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, bx, by - 300));
        check(c2.got.isEmpty(), "slid off it and lifted: nothing done: " + c2.got);
        tap(w, bx, by);
        check(c2.got.toString().equals("[footer 1]"), "a tap on it: done once: " + c2.got);
    }

    // ---- another controller --------------------------------------------------------------------------------------------
    static void controller() {
        Cb cb = new Cb();
        MenuView v = view(cb, MenuRows.TAB_SETTINGS);
        keys(v, KeyEvent.KEYCODE_TAB, 1, 0); keys(v, KeyEvent.KEYCODE_TAB, 1, KeyEvent.META_SHIFT_ON);
        check(v.inputKind() == Inputs.KEYS, "(a keyboard first)");
        stick(v, 0, 0.8f);
        check(v.sel() == 1 && v.inputKind() == Inputs.PAD, "the stick down: one row, and the hints are the pad's again");
        v.runDelayed(); v.runDelayed(); v.runDelayed();
        check(v.sel() == 4, "held: it repeats (" + v.sel() + ")");
        stick(v, 0, 0.1f);
        v.runDelayed();
        check(v.sel() == 4, "let go: no more");
        // the hat as the d-pad
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_HAT_Y, -1f));
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_HAT_Y, 0f));
        check(v.sel() == 3, "the hat up: one row up");
        // the triggers: R2 past half way a page on, once until let go; L2 a page back; BRAKE as LTRIGGER
        final int s0 = v.sel();
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_RTRIGGER, 0.45f));
        check(v.sel() == s0, "R2 at 0.45: nothing");
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_RTRIGGER, 0.8f));
        final int s1 = v.sel();
        check(s1 > s0 + 1, "R2 past half way: a page on (" + s1 + ")");
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_RTRIGGER, 1f));
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_RTRIGGER, 0.4f));
        check(v.sel() == s1, "held and eased: no second page");
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_RTRIGGER, 0f));
        v.onGenericMotionEvent(MotionEvent.joystick(MotionEvent.AXIS_BRAKE, 0.9f));
        check(v.sel() == s0, "L2 (as BRAKE): a page back (" + v.sel() + ")");
        // a digital trigger's key does the same
        pad(v, KeyEvent.KEYCODE_BUTTON_R2, 1);
        check(v.sel() == s1, "a digital R2: a page on");
        // the stick on a slider: left and right step it, as the d-pad does
        cb = new Cb();
        v = view(cb, MenuRows.TAB_MODE);
        pad(v, KeyEvent.KEYCODE_DPAD_DOWN, 1);
        final float top = v.row(1).value;
        stick(v, 0.9f, 0f); stick(v, 0f, 0f);
        check(v.row(1).value > top, "the stick right: the brightness up");
        // closing lets go of a held stick (no repeat into a closed menu)
        stick(v, 0, 0.9f);
        v.animateOut(() -> { });
        final int at = v.sel();
        v.runDelayed();
        check(v.sel() == at, "a held stick after the menu closed: nothing");
    }

    // ---- the hints follow the last input --------------------------------------------------------------------------------
    static void hints() {
        final Cb cb = new Cb();
        final MenuView v = view(cb, MenuRows.TAB_MODE);
        final Probe p = new Probe(Theme17.FALLBACK[Theme17.PRIMARY], DP);
        final String enter = Str.t(R.string.key_enter), a = Str.t(R.string.btn_a);
        pad(v, KeyEvent.KEYCODE_DPAD_DOWN, 6); // (Screen recording: an action, A starts it)
        rest(v);
        p.watch = a; p.frame(v);
        check(p.watchAlpha > 200, "the pad: A in the foot (" + p.watchAlpha + ")");
        final RectF bar0 = new RectF(), tab0 = new RectF(), bar1 = new RectF(), tab1 = new RectF();
        v.barBounds(0, bar0); v.tabBounds(1, tab0);
        final float glyphs0 = v.padGlyphsNow();
        // a keyboard's Enter key: Enter's key comes in, A goes out, over frames (no frame where both are gone or
        // both whole); nothing moves
        keys(v, KeyEvent.KEYCODE_TAB, 1, KeyEvent.META_SHIFT_ON); keys(v, KeyEvent.KEYCODE_TAB, 1, 0);
        boolean mid = false, cut = false, footMid = false;
        float lastG = glyphs0;
        for (int f = 0; f < 60; f++) {
            SystemClock.now += 8;
            p.watch = a; p.frame(v);
            final int aA = p.watchAlpha;
            p.watch = enter; p.frame(v);
            final int eA = p.watchAlpha;
            final float g = v.padGlyphsNow();
            if (g > 0.05f && g < 0.95f) mid = true;
            if (lastG - g > 0.6f) cut = true;
            lastG = g;
            if ((aA > 10 && aA < 245) || (eA > 10 && eA < 245)) footMid = true;
        }
        check(glyphs0 == 1 && mid && !cut, "the pad's badges fade out over frames, not cut (" + glyphs0 + " to " + lastG + ")");
        check(footMid, "the foot's A and Enter crossfade (a frame between)");
        p.watch = enter; p.frame(v);
        check(p.watchAlpha > 200, "a keyboard: Enter's key in the foot (" + p.watchAlpha + ")");
        p.watch = a; p.frame(v);
        check(p.watchAlpha < 0, "and no A (" + p.watchAlpha + ")");
        check(v.padGlyphsNow() == 0, "the bar's and the tabs' pad badges faded out");
        v.barBounds(0, bar1); v.tabBounds(1, tab1);
        check(same(bar0, bar1) && same(tab0, tab1), "nothing moved: the bar and the tabs where they were");
        // the mouse: neither
        hover(v, rowX(v, 1), rowY(v, 1));
        rest(v);
        p.watch = enter; p.frame(v);
        final int e2 = p.watchAlpha;
        p.watch = a; p.frame(v);
        check(e2 < 0 && p.watchAlpha < 0, "a mouse: no key and no button in the foot");
        // the pad again: A back, the badges back
        pad(v, KeyEvent.KEYCODE_DPAD_DOWN, 1); pad(v, KeyEvent.KEYCODE_DPAD_UP, 1);
        rest(v);
        p.watch = a; p.frame(v);
        check(p.watchAlpha > 200 && v.padGlyphsNow() == 1, "the next pad press: the pad's hints again");
        // the back gesture (no device) changes nothing
        v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, 0, 0x101, -1, 0));
        check(v.inputKind() == Inputs.PAD, "a key no device pressed leaves the hints");
    }

    static boolean same(RectF a, RectF b) { return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom; }

    // ---- 0 bytes a frame -------------------------------------------------------------------------------------------------
    static void alloc(boolean control) {
        // (Java2D's own text measuring allocates: Preview's alloc runs without it, and its control with it, as here)
        Paint.realMetrics = control;
        final com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        final long id = Thread.currentThread().getId();
        final long b0 = mx.getThreadAllocatedBytes(id), probe = mx.getThreadAllocatedBytes(id) - b0;
        final Canvas c = new Canvas(null);
        long total = 0;
        int frames = 0, moving = 0;
        for (int run = 0; run < 2; run++) { // (the first run warms up: classes, the fit table)
            final Cb cb = new Cb();
            final MenuView v = view(cb, MenuRows.TAB_SETTINGS);
            final Runnable[] steps = {
                () -> keys(v, KeyEvent.KEYCODE_TAB, 1, 0),                                  // the hints: a keyboard's
                () -> hover(v, rowX(v, 2), rowY(v, 2)),                                      // a hover layer, the mouse's hints
                () -> hover(v, rowX(v, 3), rowY(v, 3)),                                      // one fades out, one in
                () -> v.onGenericMotionEvent(MotionEvent.wheel(rowX(v, 3), rowY(v, 3), -2)), // the wheel's sprung scroll
                () -> { v.tabBounds(0, r); hover(v, r.centerX(), r.centerY()); },            // a tab lit
                () -> stick(v, 0, 0.9f),                                                     // the pad again: the badges back
                () -> { stick(v, 0, 0); keys(v, KeyEvent.KEYCODE_TAB, 1, 0); },               // keys: Enter, the arrows' key
                () -> keys(v, KeyEvent.KEYCODE_DPAD_DOWN, 2, 0),
            };
            for (Runnable s : steps) {
                s.run();
                for (int f = 0; f < 40; f++) {
                    SystemClock.now += 8;
                    final int before = v.animationFrames;
                    final long t0 = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(c);
                    final long d = Math.max(0, mx.getThreadAllocatedBytes(id) - t0 - probe);
                    if (run == 1) { total += d; frames++; if (v.animationFrames > before) moving++; }
                    if (run == 1 && d > 0 && Boolean.getBoolean("alloc.where")) System.out.println("step " + java.util.Arrays.asList(steps).indexOf(s) + " frame " + f + ": " + d);
                }
            }
        }
        System.out.println("input alloc: " + frames + " frames (" + moving + " moving: hover layers, the hints' crossfade, the wheel's scroll), "
            + total + " bytes allocated in onDraw");
        if (control) {
            if (total == 0) { System.out.println("FAIL: the control saw no allocation: the check is blind"); System.exit(1); }
            System.out.println("(control: allocations are seen when there are some)");
            return;
        }
        if (total != 0 || moving < frames / 3) { System.out.println("FAIL: input allocation check"); System.exit(1); }
    }

    public static void main(String[] a) {
        if (a.length > 0 && a[0].equals("alloc")) { alloc(false); return; }
        if (a.length > 0 && a[0].equals("control")) { alloc(true); return; }
        sameState();
        keyboard();
        mouse();
        touchDrag();
        controller();
        hints();
        System.out.println("inputs: " + checks + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
