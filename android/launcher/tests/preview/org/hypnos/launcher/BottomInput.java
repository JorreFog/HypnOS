package org.hypnos.launcher;

import android.content.Context;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;

/**
 * The bottom screen with every kind of input (tests only; docs/gaming-lineage/launcher.md, Input): a keyboard (Tab and
 * Shift+Tab through the reading order, Home and End, Space and Enter, Esc, Menu and Shift+F10, PgUp and PgDn, Ctrl+F,
 * a letter typed opening the search), a mouse or a trackpad (the hover state layer that is not the focus, the hand
 * over what a click acts on, the wheel on its spring, the right button for the options), another controller (analog
 * triggers as L2 and R2 past half way, never twice with their keys) and touch; the same thing done with each lands in
 * the same state, and the hint bar follows the kind of input in use, crossfading with nothing moving.
 * Real KeyEvents and MotionEvents with their sources, as Android delivers them; a key passes Input.seen as
 * BottomActivity.dispatchKeyEvent does before the view has it.
 *   checks              the checks (preview.sh runs them)
 *   evidence <dir>      the foot with a pad, a keyboard and a mouse in use, and the pointer's hover (input-*.png)
 */
public final class BottomInput {
    static int fails, passed;

    static void check(String what, boolean ok) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL bottom input: " + what);
    }
    static void same(String what, Object got, Object want) { check(what + ": got \"" + got + "\", want \"" + want + "\"", String.valueOf(want).equals(String.valueOf(got))); }

    static final int KEYBOARD = 7, PAD = 9, MOUSE_DEV = 11;
    static final int TAB = 61, SPACE = 62, ENTER = 66, ESC = 111, MENU = 82, HOME = 122, END = 123, PG_DN = 93, F10 = 140, F = 34,
            START = 108, R1 = 103, R2 = 105, A = 96, B = 97;
    static final int SHIFT = 0x1, CTRL = 0x1000;

    /** a full keyboard's key down (with what it types), through Input.seen as BottomActivity passes it on */
    static boolean kb(BottomView v, int code, int meta, int unicode) {
        Input.seen(Input.kindOfKey(code, Input.SOURCE_KEYBOARD, true));
        v.kindCheck();
        return v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, meta, KEYBOARD, Input.SOURCE_KEYBOARD, unicode));
    }
    static boolean kb(BottomView v, int code) { return kb(v, code, 0, 0); }

    /** a controller's button down */
    static boolean pad(BottomView v, int code) {
        Input.seen(Input.kindOfKey(code, Input.SOURCE_GAMEPAD, false));
        v.kindCheck();
        return v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, 0, PAD, Input.SOURCE_GAMEPAD, 0));
    }

    static MotionEvent mouse(int action, float x, float y, int buttons) {
        return new MotionEvent(action, x, y, Input.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE, buttons, MOUSE_DEV);
    }
    static void hover(BottomView v, float x, float y) { v.onHoverEvent(mouse(MotionEvent.ACTION_HOVER_MOVE, x, y, 0)); }
    static boolean wheel(BottomView v, float x, float y, float notches) {
        return v.onGenericMotionEvent(mouse(MotionEvent.ACTION_SCROLL, x, y, 0).axis(MotionEvent.AXIS_VSCROLL, notches));
    }
    static void rightClick(BottomView v, float x, float y) {
        v.onTouchEvent(mouse(MotionEvent.ACTION_DOWN, x, y, MotionEvent.BUTTON_SECONDARY));
        v.onGenericMotionEvent(mouse(11, x, y, MotionEvent.BUTTON_SECONDARY));	// (ACTION_BUTTON_PRESS)
        v.onTouchEvent(mouse(MotionEvent.ACTION_UP, x, y, 0));
    }
    static boolean trigger(BottomView v, int axis, float value) {
        return v.onGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_MOVE, 0, 0, Input.SOURCE_JOYSTICK, 0, 0, PAD).axis(axis, value));
    }
    /** an item of the grid's middle (layout px) */
    static float ix(BottomView v, int i) { return v.drawnX(i); }
    static float iy(BottomView v, int i) { return v.cellTop(i) + v.cellHeight() / 2; }

    /** what the bottom screen asked of the activity, in order */
    static final StringBuilder asked = new StringBuilder();

    static BottomView view() {
        Input.seen(Input.PAD);
        BottomView b = Preview.bottom(Preview.tokens(null), false, true);
        b.setListener(new BottomView.Listener() {
            @Override public void openApp(Tile t) { asked.append("open ").append(t.title).append("; "); }
            @Override public void openGame(Tile t) { asked.append("play ").append(t.title).append("; "); }
            @Override public void resume(Tile t) { asked.append("resume ").append(t.title).append("; "); }
            @Override public void close(Tile t) { }
            @Override public void closeAll() { }
            @Override public void search() { asked.append("search; "); }
            @Override public void pin(Tile t) { asked.append("pin ").append(t.title).append("; "); }
            @Override public void tabChanged(int tab) { }
            @Override public void typed(char c) { asked.append("typed ").append(c).append("; "); }
        });
        Preview.settle(b);
        asked.setLength(0);
        return b;
    }

    /** the state the checks compare: the options' sheet and what it is for */
    static String state(BottomView b) {
        return (b.sheetOpen() ? "options of " : "no options; focus on ") + (b.focusedItem() == null ? b.focus() : b.focusedItem().title)
                + (b.sheetOpen() ? " (" + b.sheetLine() + ", row " + b.sheetRow() + ")" : "");
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 1 && a[0].equals("evidence")) { evidence(a[1]); return; }
        same4();
        keyboard();
        hints();
        pointer();
        triggers();
        System.out.println("bottom input: " + passed + " checks passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    // ---- the same thing four ways: the second app's options --------------------------------------------------------
    static void same4() {
        BottomView b = view();
        pad(b, KeyEvent.KEYCODE_DPAD_RIGHT); pad(b, START);
        String want = state(b);
        check("the pad: the second app's options (" + want + ")", b.sheetOpen() && b.focusedItem() == b.shownAt(1));

        b = view();
        kb(b, TAB); kb(b, MENU);
        same("a keyboard, Tab and Menu", state(b), want);
        b = view();
        kb(b, TAB); kb(b, F10, SHIFT, 0);
        same("a keyboard, Tab and Shift+F10: X's pin, as its hint says (Input's table)", asked, "pin " + b.shownAt(1).title + "; ");

        b = view();
        rightClick(b, ix(b, 1), iy(b, 1));
        same("a mouse, its right button on it", state(b), want);

        b = view();
        b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, ix(b, 1), iy(b, 1)));
        Preview.run(b, 450);
        b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, ix(b, 1), iy(b, 1)));
        same("touch, a long press on it", state(b), want);

        // and the second app opened four ways
        String opened = "open " + b.shownAt(1).title + "; ";
        b = view(); pad(b, KeyEvent.KEYCODE_DPAD_RIGHT); pad(b, A);
        same("the pad: A opens it", asked, opened);
        b = view(); kb(b, TAB); kb(b, ENTER);
        same("a keyboard: Enter opens it", asked, opened);
        b = view(); kb(b, TAB); kb(b, SPACE, 0, ' ');
        same("a keyboard: Space opens it (not typed into a search)", asked, opened);
        b = view();
        b.onTouchEvent(mouse(MotionEvent.ACTION_DOWN, ix(b, 1), iy(b, 1), MotionEvent.BUTTON_PRIMARY));
        b.onTouchEvent(mouse(MotionEvent.ACTION_UP, ix(b, 1), iy(b, 1), 0));
        same("a mouse: a click opens it", asked, opened);
    }

    // ---- a keyboard ---------------------------------------------------------------------------------------------
    static void keyboard() {
        BottomView b = view();
        same("the focus starts on the first app", b.focus(), "0");
        kb(b, TAB);
        same("Tab: the next app", b.focus(), "1");
        kb(b, TAB, SHIFT, 0); kb(b, TAB, SHIFT, 0);
        same("Shift+Tab twice: up to the search", b.focus(), "search");
        kb(b, TAB, SHIFT, 0);
        same("... and the tabs", b.focus(), "tabs");
        kb(b, TAB); kb(b, TAB);
        same("Tab back down: the first app", b.focus(), "0");
        int cols = 0;
        for (int i = 1; i < b.shownCount(); i++) if (b.cellTop(i) == b.cellTop(0)) cols = i;
        for (int i = 0; i <= cols; i++) kb(b, TAB);
        same("Tab past a row's end: the next row's first (reading order)", b.focus(), String.valueOf(cols + 1));
        kb(b, END);
        same("End: the last app", b.focus(), String.valueOf(b.shownCount() - 1));
        Preview.settle(b);
        check("... scrolled to it", b.scrolled() > 0);
        kb(b, HOME);
        same("Home: the first", b.focus(), "0");
        Preview.settle(b);
        float s0 = b.scrolled();
        kb(b, PG_DN);
        Preview.settle(b);
        check("PgDn: a page on (" + s0 + " -> " + b.scrolled() + ", focus " + b.focus() + ")", b.scrolled() > s0 && Integer.parseInt(b.focus()) > cols);
        kb(b, 92);	// (PgUp)
        Preview.settle(b);
        same("PgUp: back to the top", b.scrolled(), s0);

        asked.setLength(0);
        kb(b, F, CTRL, 'f');
        same("Ctrl+F: the search", asked, "search; ");
        asked.setLength(0);
        kb(b, 32, CTRL, 'd');
        same("Ctrl+D (the launcher's Y): the search", asked, "search; ");

        asked.setLength(0);
        kb(b, R1, 0, 0);	// (to Running, as the pad's R1)
        pad(b, R1);
        same("R1: Running", b.tab(), BottomView.RUNNING);
        kb(b, 39, 0, 'k');	// (K)
        same("a letter typed on Running: Apps, the search opened with it", asked, "typed k; ");
        same("... on Apps", b.tab(), BottomView.APPS);
        asked.setLength(0);
        kb(b, 8, 0, '1');
        same("a digit too", asked, "typed 1; ");
        asked.setLength(0);
        kb(b, 39, CTRL, 'k'); kb(b, 39, 0x2, 'k');
        same("not with Ctrl or Alt held (the platform's shortcuts)", asked, "");
        b.onKeyDown(96, new KeyEvent(KeyEvent.ACTION_DOWN, 96, 0, 0, PAD, Input.SOURCE_GAMEPAD, 'a'));
        check("a controller's button that carries a letter is its button, not typing", asked.indexOf("typed") < 0);

        b = view();
        kb(b, MENU);
        check("Menu: the options", b.sheetOpen());
        kb(b, KeyEvent.KEYCODE_DPAD_DOWN);
        same("down: the next row", b.sheetRow(), 1);
        kb(b, TAB);
        check("Tab while the options are open: nothing under them moves", b.sheetOpen() && b.focus().equals("0"));
        kb(b, 39, 0, 'k');
        check("typing while the options are open: no search under them", asked.indexOf("typed") < 0 && b.sheetOpen());
        kb(b, ESC);
        check("Esc: the options close", !b.sheetOpen());
        same("... the focus where it was", b.focus(), "0");
    }

    // ---- the hints follow the kind of input in use ----------------------------------------------------------------
    static final String PAD_LINE = "A Open, X Pin to dock, START Options";

    static void hints() {
        BottomView b = view();
        String padLine = b.hintLine();
        check("a pad: its buttons (" + padLine + ")", padLine.startsWith(PAD_LINE) && padLine.endsWith("SELECT Games"));
        float x0 = b.drawnX(0), y0 = b.cellTop(0), foot = b.footTop();
        kb(b, KeyEvent.KEYCODE_DPAD_DOWN);
        same("a keyboard: its keys' mode", b.hintMode(), BottomView.MODE_KEYS);
        String keys = b.hintLine();
        check("... its keys named (" + keys + ")", keys.startsWith("Enter Open, Shift+F10 Pin to dock, Menu Options") && keys.endsWith("F6 Games")
                && !keys.matches(".*\\b(A|X|START|SELECT|L2|R2) .*"));
        check("... the foot crossfades from the start", b.footShown() < 0.05f);
        kb(b, KeyEvent.KEYCODE_DPAD_UP);
        float last = b.footShown();
        boolean onward = true, still = true;
        for (int i = 0; i < 40; i++) {
            Preview.run(b, 16);
            float f = b.footShown();
            if (f < last - 1e-4f || f > 1.0001f) onward = false;
            last = f;
            if (b.drawnX(0) != x0 || b.cellTop(0) != y0 || b.footTop() != foot) still = false;
        }
        check("... and on, never back nor past (an effects spring: " + last + ")", onward && last > 0.99f);
        check("... nothing moves while it does (the grid, the foot)", still);
        Preview.settle(b);
        check("... the pad's glyphs (L1, R1, Y) fade away", b.padGlyphsShown() < 0.01f);

        hover(b, ix(b, 2), iy(b, 2));
        same("a mouse: no keys named (its clicks need none)", b.hintLine(), "");
        same("... its mode", b.hintMode(), BottomView.MODE_NONE);
        pad(b, KeyEvent.KEYCODE_DPAD_RIGHT);
        pad(b, KeyEvent.KEYCODE_DPAD_LEFT);
        same("the next pad press: the pad's buttons again", b.hintLine(), padLine);
        Preview.settle(b);
        check("... its glyphs back", b.padGlyphsShown() > 0.99f && b.footShown() > 0.99f);
        kb(b, KeyEvent.KEYCODE_DPAD_RIGHT);
        b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, ix(b, 0), iy(b, 0)));
        b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_CANCEL, ix(b, 0), iy(b, 0)));
        same("touch: the pad's (the Thor's own buttons are under the finger)", b.hintMode(), BottomView.MODE_PAD);

        b = view();
        kb(b, MENU);
        same("the options with a keyboard", b.hintLine(), "Enter Select, Esc Back, F6 Games");
    }

    // ---- a mouse or a trackpad: hover, the hand, the wheel, the right button --------------------------------------
    static void pointer() {
        BottomView b = view();
        String focus = b.focus();
        hover(b, ix(b, 3), iy(b, 3));
        same("the pointer on the fourth app: its hover", b.hovered(), "items 3");
        same("... the focus stays where the pad left it", b.focus(), focus);
        same("... a hand over it", b.onResolvePointerIcon(mouse(MotionEvent.ACTION_HOVER_MOVE, ix(b, 3), iy(b, 3), 0), 0).type, PointerIcon.TYPE_HAND);
        PointerIcon none = b.onResolvePointerIcon(mouse(MotionEvent.ACTION_HOVER_MOVE, 4, b.footTop() + 20, 0), 0);
        check("... Android's own pointer where a click does nothing", none == null || none.type != PointerIcon.TYPE_HAND);
        hover(b, b.searchLeft() + 40, b.searchTop() + b.searchHeight() / 2);
        same("on the search pill", b.hovered(), "search 0");
        b.onHoverEvent(mouse(MotionEvent.ACTION_HOVER_EXIT, 0, 0, 0));
        same("gone: nothing hovered", b.hovered(), "none");
        Preview.settle(b);

        b = view();
        float dp = Preview.DENSITY;
        check("the wheel is taken", wheel(b, ix(b, 0), iy(b, 0), -1));
        Preview.run(b, 30);
        float mid = b.scrolled();
        Preview.settle(b);
        float want = BottomView.WHEEL_DP * dp;
        check("one notch down: " + BottomView.WHEEL_DP + " dp on, on a spring (" + mid + " on the way to " + b.scrolled() + ")",
                Math.abs(b.scrolled() - want) < 0.5f && mid > 0 && mid < want);
        wheel(b, ix(b, 0), iy(b, 0), -0.25f);
        Preview.settle(b);
        check("a trackpad's quarter: a quarter as far (" + b.scrolled() + ")", Math.abs(b.scrolled() - want * 1.25f) < 0.5f);
        wheel(b, ix(b, 0), iy(b, 0), 5);
        Preview.settle(b);
        same("up past the top: the top, no further", b.scrolled(), 0.0f);

        b = view();
        rightClick(b, ix(b, 2), iy(b, 2));
        check("the right button on the third app: its options", b.sheetOpen() && b.focusedItem() == b.shownAt(2));
        wheel(b, ix(b, 2), iy(b, 2), -1);
        same("the wheel on the options: the next row", b.sheetRow(), 1);
        Preview.settle(b);
        hover(b, b.getWidth() / 2f, b.sheetRowCentre(2));
        same("the pointer on a row: its hover", b.hovered(), "row 2");
        rightClick(b, 10, 10);
        check("the right button outside them: closed", !b.sheetOpen());
        Preview.settle(b);
        b.onTouchEvent(mouse(MotionEvent.ACTION_DOWN, ix(b, 0), iy(b, 0), MotionEvent.BUTTON_PRIMARY));
        b.onTouchEvent(mouse(MotionEvent.ACTION_UP, ix(b, 0), iy(b, 0), 0));
        Preview.settle(b);
        check("then a left click: the app opens (" + asked + ")", asked.indexOf("open " + b.shownAt(0).title) >= 0);
    }

    // ---- another controller's analog triggers ---------------------------------------------------------------------
    static void triggers() {
        BottomView b = view();
        String f0 = b.focus();
        check("a controller's sticks are left to Android (its D-pad keys)", !trigger(b, MotionEvent.AXIS_X, 1f));
        trigger(b, MotionEvent.AXIS_RTRIGGER, 0.4f);
        same("R2 a little: nothing", b.focus(), f0);
        trigger(b, MotionEvent.AXIS_RTRIGGER, 0.6f);
        String f1 = b.focus();
        check("R2 past half way: a page on (" + f0 + " -> " + f1 + ")", !f1.equals(f0));
        trigger(b, MotionEvent.AXIS_RTRIGGER, 0.9f); trigger(b, MotionEvent.AXIS_RTRIGGER, 0.4f);
        same("held further, or eased back a little: no second page", b.focus(), f1);
        trigger(b, MotionEvent.AXIS_RTRIGGER, 0.1f); trigger(b, MotionEvent.AXIS_GAS, 0.7f);
        check("let go and pressed again (as GAS): another page", !b.focus().equals(f1));
        trigger(b, MotionEvent.AXIS_GAS, 0f);
        b = view();
        pad(b, R2);
        String k = b.focus();
        check("a controller that sends R2 as a key too: the key pages", !k.equals("0"));
        trigger(b, MotionEvent.AXIS_RTRIGGER, 1f);
        same("... its axis then pages no second time", b.focus(), k);
    }

    // ---- the pictures ------------------------------------------------------------------------------------------------
    static void evidence(String dir) throws Exception {
        BottomView b = view();
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "input-pad");
        kb(b, KeyEvent.KEYCODE_DPAD_RIGHT);
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "input-keyboard");
        kb(b, KeyEvent.KEYCODE_DPAD_RIGHT);
        Preview.run(b, 60);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "input-crossfade");
        hover(b, ix(b, 3), iy(b, 3));
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "input-mouse-hover");
        rightClick(b, ix(b, 3), iy(b, 3));
        Preview.settle(b);
        hover(b, b.getWidth() / 2f, b.sheetRowCentre(2));
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "input-mouse-options");
    }
}
