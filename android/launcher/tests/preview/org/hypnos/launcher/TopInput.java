package org.hypnos.launcher;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;

import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * The top screen with every kind of input (docs/gaming-lineage/launcher.md, Input), driven by real key and motion
 * events as Android delivers them (tests only):
 *   - the same action by the pad, a keyboard, a mouse and touch lands in the same state: a system's second game's page
 *     (R1 right X; Ctrl+Tab Tab Shift+F10; a click on the tab, a wheel notch, a right click; a tap on
 *     the tab and a long press on the tile), a game started (right x3 A; Tab x3 Space; three notches and a click;
 *     a tap), the options sheet's second row (Start down; Menu Tab; a right click beside the row and a notch; a long
 *     press beside the row opens it);
 *   - a keyboard: Esc back, Enter, Home and End, Page Up and Down as L2 and R2, a letter typed jumps to a game, Tab in
 *     the sheet goes down, right to left Tab still goes to the next game, Alt+Tab left to the system;
 *   - other pads: an Xbox pad's buttons as the Thor's, its analog triggers as L2 and R2 (half way in), a PlayStation
 *     pad that sends both the R2 key and the axis paging once, the sticks left to Android (not taken);
 *   - the mouse: hover on a tile is a state layer and the hand, not the focus; nothing under it, the arrow;
 *   - the foot: a keyboard's keys while one is used, nothing for a mouse, the pad's glyphs on its next press, through
 *     a fade (no frame with both sets, nothing else moved);
 *   - screen care: the bar and the foot moved by the orbit's step exactly (the hero and the row not), off puts them
 *     back; dimmed, a key, a touch or a wheel only wakes Home;
 *   - 0 bytes allocated in onDraw through the hover's fades, the foot's swap, the care steps and the dim (alloc, -Xint).
 *   checks | alloc | control (alloc with the widths measured again: the count must see them)
 */
public final class TopInput {
    static int passed, fails;
    static final int W = Preview.TOP_W, H = Preview.TOP_H;
    static final int RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT, DOWN = KeyEvent.KEYCODE_DPAD_DOWN, A = KeyEvent.KEYCODE_BUTTON_A,
            B = KeyEvent.KEYCODE_BUTTON_B, X = KeyEvent.KEYCODE_BUTTON_X, R1 = KeyEvent.KEYCODE_BUTTON_R1, R2 = KeyEvent.KEYCODE_BUTTON_R2, START = 108;
    static final int KEYBOARD = 0x101, GAMEPAD = 0x401, JOYSTICK = 0x1000010, MOUSE = 0x2002;
    static final int SHIFT = Input.META_SHIFT_ON, CTRL = Input.META_CTRL_ON, ALT = Input.META_ALT_ON;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top input: " + what);
    }

    static Tile opened;

    static TopView top() {
        Input.kind = Input.PAD;
        TopView v = TopLang.top(Preview.tokens(null), 1f, true, null);
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { opened = t; }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return TopLang.facts(); }
        });
        opened = null;
        Preview.settle(v);
        return v;
    }

    /** what the screen is on: tab, game, column, page, sheet row */
    static String state(TopView v) { return TopLife.state(v); }

    /** time passes (what was posted for later runs), then the view settles */
    static void later(TopView v, long ms) {
        Canvas none = new Canvas(null, 0, 0);
        for (long t = 0; t < ms; t += 8) { SystemClock.now += 8_000_000L; v.hostDraw(none); }
        Preview.settle(v);
    }

    // ---- the four kinds of input, as Home hands them to the view ----
    static void pad(TopView v, int code) { pad(v, code, GAMEPAD, 1); }
    static void pad(TopView v, int code, int source, int device) {
        KeyEvent down = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, 0, device, source, 0), false);
        if (!v.wakeBy(down)) v.onKeyDown(down.getKeyCode(), down);
        KeyEvent up = v.keyboard(new KeyEvent(KeyEvent.ACTION_UP, code, 0, 0, device, source, 0), false);
        if (!v.wakeBy(up)) v.onKeyUp(up.getKeyCode(), up);
        later(v, 200);
    }

    /** a key of a USB keyboard, with modifiers and the character it types */
    static void kb(TopView v, int code, int meta, int ch) {
        KeyEvent down = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, meta, 3, KEYBOARD, ch), true);
        if (!v.wakeBy(down)) v.onKeyDown(down.getKeyCode(), down);
        KeyEvent up = v.keyboard(new KeyEvent(KeyEvent.ACTION_UP, code, 0, meta, 3, KEYBOARD, ch), true);
        if (!v.wakeBy(up)) v.onKeyUp(up.getKeyCode(), up);
        later(v, 200);
    }
    static void kb(TopView v, int code) { kb(v, code, 0, 0); }

    static void click(TopView v, float x, float y, int buttons) {
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, x, y, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, buttons, 2));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        later(v, 200);
    }

    static void wheel(TopView v, float notches) {
        MotionEvent e = new MotionEvent(MotionEvent.ACTION_SCROLL, W / 2f, H / 2f, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2).axis(MotionEvent.AXIS_VSCROLL, notches);
        v.onGenericMotionEvent(e);
        later(v, 200);
    }

    static void tap(TopView v, float x, float y) {
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
        later(v, 200);
    }

    static void longPress(TopView v, float x, float y) {
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
        later(v, TopView.LONG_PRESS_MS + 50);
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
        later(v, 200);
    }

    static float cx(Rect r) { return (r.left + r.right) / 2f; }
    static float cy(Rect r) { return (r.top + r.bottom) / 2f; }
    static Rect node(TopView v, int kind, int index) {
        Rect r = v.nodeRect(kind, index);
        if (r == null) throw new IllegalStateException("no node " + kind + ":" + index);
        return r;
    }

    // ---- the checks ----
    static void sameAction() {
        // a system's second game's page
        String[] got = new String[4];
        TopView v = top();
        pad(v, R1); pad(v, RIGHT); pad(v, X);
        got[0] = state(v);
        v = top();
        kb(v, Input.KEYCODE_TAB, CTRL, 0); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_F10, SHIFT, 0);
        got[1] = state(v);
        v = top();
        Rect tab = node(v, TopView.KIND_TAB, 1);
        click(v, cx(tab), cy(tab), MotionEvent.BUTTON_PRIMARY);
        wheel(v, -1);
        Rect tile = node(v, TopView.KIND_TILE, v.column());
        click(v, cx(tile), cy(tile), MotionEvent.BUTTON_SECONDARY);
        got[2] = state(v);
        v = top();
        tab = node(v, TopView.KIND_TAB, 1);
        tap(v, cx(tab), cy(tab));
        tile = node(v, TopView.KIND_TILE, 1);
        longPress(v, cx(tile), cy(tile));
        got[3] = state(v);
        check(got[0].contains("page on pill 0") && got[0].contains("at 1") && got[0].startsWith("tab 1/"), "the pad opens the second game's page (" + got[0] + ")");
        for (int i = 1; i < 4; i++)
            check(got[i].equals(got[0]), new String[] { "", "keyboard", "mouse", "touch" }[i] + ": the same page as the pad's (" + got[i] + " vs " + got[0] + ")");

        // a game started
        Tile[] start = new Tile[4];
        v = top(); pad(v, RIGHT); pad(v, RIGHT); pad(v, RIGHT); pad(v, A); start[0] = opened;
        v = top(); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_SPACE, 0, ' '); start[1] = opened;
        v = top(); wheel(v, -1); wheel(v, -1); wheel(v, -1);
        tile = node(v, TopView.KIND_TILE, v.column());
        check(v.ringShown(), "the wheel moves the pad's focus and its ring shows");
        click(v, cx(tile), cy(tile), MotionEvent.BUTTON_PRIMARY); start[2] = opened;
        v = top(); tile = node(v, TopView.KIND_TILE, 3); tap(v, cx(tile), cy(tile)); start[3] = opened;
        check(start[0] != null, "the pad starts a game");
        for (int i = 1; i < 4; i++)
            check(start[i] != null && start[0] != null && start[i].title.equals(start[0].title),
                new String[] { "", "keyboard (Space)", "mouse (click)", "touch (tap)" }[i] + ": the same game started (" + (start[i] == null ? "none" : start[i].title) + ")");
        v = top(); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_TAB); kb(v, KeyEvent.KEYCODE_ENTER, 0, '\n');
        check(opened != null && start[0] != null && opened.title.equals(start[0].title), "Enter starts it too");

        // the options sheet's second row
        String[] sh = new String[4];
        v = top(); pad(v, START); pad(v, DOWN); sh[0] = state(v);
        v = top(); kb(v, Input.KEYCODE_MENU); kb(v, Input.KEYCODE_TAB); sh[1] = state(v);
        v = top(); click(v, W * 0.75f, H * 0.3f, MotionEvent.BUTTON_SECONDARY); wheel(v, -1); sh[2] = state(v);
        check(sh[0].contains("sheet on row 1"), "the pad: the sheet's second row (" + sh[0] + ")");
        check(sh[1].equals(sh[0]), "keyboard: Menu then Tab, the same (" + sh[1] + ")");
        check(sh[2].equals(sh[0]), "mouse: a right click beside the row, a notch, the same (" + sh[2] + ")");
        v = top(); longPress(v, W * 0.75f, H * 0.3f);
        check(v.sheetOpen(), "touch: a long press beside the row opens the sheet");
        kb(v, Input.KEYCODE_TAB, SHIFT, 0);
        check(v.sheetChosen() == 0, "Shift+Tab goes up the sheet");
        kb(v, Input.KEYCODE_MOVE_END);
        check(v.sheetChosen() == 4, "End: the sheet's last row (" + v.sheetChosen() + ")");
        kb(v, Input.KEYCODE_ESCAPE);
        check(!v.sheetOpen(), "Esc closes the sheet (B)");
    }

    static void keyboard() {
        TopView v = top();
        kb(v, Input.KEYCODE_TAB, CTRL, 0); kb(v, Input.KEYCODE_TAB, CTRL, 0);
        int n = v.focusedTile() == null ? 0 : 1;
        kb(v, Input.KEYCODE_MOVE_END);
        int last = v.column();
        check(n == 1 && last > 3, "End: the row's last game (" + last + ")");
        kb(v, Input.KEYCODE_MOVE_HOME);
        check(v.column() == 0, "Home: the first");
        kb(v, Input.KEYCODE_PAGE_DOWN);
        int paged = v.column();
        TopView p = top();
        pad(p, R1); pad(p, R1); pad(p, R2);
        check(paged > 1 && paged == p.column(), "Page Down pages the row as R2 does (" + paged + " vs " + p.column() + ")");
        kb(v, Input.KEYCODE_PAGE_UP);
        check(v.column() == 0, "Page Up back (" + v.column() + ")");
        // a letter typed: the next game whose name starts with it
        List<Tile> row = new ArrayList<>();
        for (int k = 0; k < 40; k++) { v.onKeyDown(RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, RIGHT)); }
        Preview.settle(v);
        kb(v, Input.KEYCODE_MOVE_HOME);
        Tile f0 = v.focusedTile();
        char want = 0;
        int at = -1;
        for (int k = 1; k < 40; k++) {
            v.onKeyDown(RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, RIGHT));
            Tile t = v.focusedTile();
            if (t != null && !row.contains(t)) row.add(t);
            if (at < 0 && t != null && t != f0 && Character.toUpperCase(t.title.charAt(0)) != Character.toUpperCase(f0.title.charAt(0))) { want = Character.toUpperCase(t.title.charAt(0)); at = v.column(); }
        }
        kb(v, Input.KEYCODE_MOVE_HOME);
        if (want != 0) {
            int code = 29 + (Character.isLetter(want) ? want - 'A' : 0);
            kb(v, code, 0, Character.toLowerCase(want));
            check(Character.toUpperCase(v.focusedTile().title.charAt(0)) == want && v.column() <= at,
                "a letter typed (" + want + "): the first game starting with it (" + v.focusedTile().title + ")");
        } else check(false, "the row has games of two letters to type");
        int before = v.column();
        kb(v, Input.KEYCODE_D, CTRL | ALT, 'd');
        check(v.column() == before, "Ctrl+Alt+D types nothing and moves nothing");
        check(Input.pad(Input.KEYCODE_TAB, ALT, false) == Input.KEYCODE_TAB, "Alt+Tab is left to the system");
        // Esc: the page closes
        v = top(); pad(v, R1); kb(v, Input.KEYCODE_F10, SHIFT, 0);
        check(v.pageOpen(), "Shift+F10 opens the game's page");
        kb(v, Input.KEYCODE_MOVE_END);
        check(v.pill() > 0, "End: the page's last pill (" + v.pill() + ")");
        kb(v, Input.KEYCODE_ESCAPE);
        check(!v.pageOpen(), "Esc closes the page");
        // Ctrl+D: a favourite, as Y
        v = top(); pad(v, R1); pad(v, R1);
        Tile t = v.focusedTile();
        boolean fav = t.favourite;
        final Tile[] faved = new Tile[1];
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile x, int r) { }
            @Override public void focused(Tile x) { }
            @Override public void favourite(Tile x) { faved[0] = x; }
        });
        kb(v, Input.KEYCODE_D, CTRL, 'd');
        check(faved[0] == t && !fav == !t.favourite, "Ctrl+D asks for the focused game's favourite, as Y");
        // right to left: Tab is still the next game (on the screen's left)
        Resources.hostLocale("ar-XB");
        try {
            v = top();
            v.hostConfigurationChanged();
            Preview.settle(v);
            int c0 = v.column();
            kb(v, Input.KEYCODE_TAB);
            check(v.column() == c0 + 1, "right to left: Tab goes to the next game (" + c0 + " -> " + v.column() + ")");
            kb(v, Input.KEYCODE_TAB, SHIFT, 0);
            check(v.column() == c0, "right to left: Shift+Tab back");
        } finally {
            Resources.hostLocale("en");
        }
    }

    static void pads() {
        // an Xbox pad: its buttons are Android's standard ones, the same as the Thor's
        TopView a = top(), b = top();
        pad(a, R1); pad(a, RIGHT); pad(a, X);
        pad(b, R1, GAMEPAD | JOYSTICK, 7); pad(b, RIGHT, GAMEPAD | JOYSTICK, 7); pad(b, X, GAMEPAD | JOYSTICK, 7);
        check(state(a).equals(state(b)), "an Xbox pad's R1, right and X land where the Thor's do (" + state(b) + ")");
        // its analog triggers: R2 half way in pages the row as the key does
        a = top(); b = top();
        pad(a, R1); pad(a, R1); pad(a, R2);
        pad(b, R1); pad(b, R1);
        trigger(b, 7, 0.3f);
        check(b.column() == 0, "a trigger a third in does nothing");
        trigger(b, 7, 0.8f);
        check(b.column() == a.column() && a.column() > 0, "a trigger past half way is R2 (" + b.column() + " vs " + a.column() + ")");
        trigger(b, 7, 0.9f);
        check(b.column() == a.column(), "held, it pages once");
        trigger(b, 7, 0.1f); trigger(b, 7, 0.8f);
        check(b.column() > a.column(), "let go and pressed again, it pages again");
        // a PlayStation pad sends the R2 key and the axis: one page, not two
        a = top();
        pad(a, R1); pad(a, R1);
        KeyEvent k = new KeyEvent(KeyEvent.ACTION_DOWN, R2, 0, 0, 9, GAMEPAD | JOYSTICK, 0);
        a.onKeyDown(a.keyboard(k, false).getKeyCode(), k);
        trigger(a, 9, 1f);
        Preview.settle(a);
        TopView c = top(); pad(c, R1); pad(c, R1); pad(c, R2);
        check(a.column() == c.column(), "a pad that sends both the R2 key and its axis pages once (" + a.column() + " vs " + c.column() + ")");
        // the sticks are Android's to make D-pad keys of (with repeat): not taken
        MotionEvent stick = new MotionEvent(MotionEvent.ACTION_MOVE, 0, 0, JOYSTICK, 0, 0, 7).axis(MotionEvent.AXIS_X, 1f);
        check(!a.onGenericMotionEvent(stick), "the left stick is left to Android (synthetic D-pad keys with repeat)");
        check(Input.kind == Input.PAD, "a stick pushed is the pad's input");
    }

    static void trigger(TopView v, int device, float at) {
        v.onGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_MOVE, 0, 0, JOYSTICK, 0, 0, device).axis(MotionEvent.AXIS_RTRIGGER, at));
        Preview.settle(v);
    }

    static void mouse() {
        TopView v = top();
        pad(v, R1);
        int col = v.column();
        boolean ring = v.ringShown();
        Rect t = node(v, TopView.KIND_TILE, col + 1);
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(t), cy(t), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        Preview.settle(v);
        check(v.hovered().equals(TopView.KIND_TILE + ":" + (col + 1)) && v.hoverAlpha() > 0.99f, "hover on a tile: its state layer (" + v.hovered() + ")");
        check(v.column() == col && v.ringShown() == ring, "hover is not the focus: the pad's stays where it was");
        PointerIcon hand = v.onResolvePointerIcon(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(t), cy(t), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2), 0);
        check(hand != null && hand.type == PointerIcon.TYPE_HAND, "the hand over a tile");
        PointerIcon none = v.onResolvePointerIcon(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, W * 0.75f, H * 0.3f, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2), 0);
        check(none == null, "the arrow (the system's) over nothing that acts");
        Rect tab = node(v, TopView.KIND_TAB, 0);
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(tab), cy(tab), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        Preview.settle(v);
        check(v.hovered().equals(TopView.KIND_TAB + ":0"), "hover on a tab (" + v.hovered() + ")");
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_EXIT, cx(tab), cy(tab), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        Preview.settle(v);
        check(v.hovered().equals("-1:-1") && v.hoverAlpha() < 0.01f, "the pointer gone: no layer");
        // a trackpad's two fingers: fractions add up to a tile
        TopView p = top();
        int c0 = p.column();
        for (int i = 0; i < 5; i++) {
            p.onGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_SCROLL, 0, 0, 0x100008, MotionEvent.TOOL_TYPE_FINGER, 0, 4).axis(MotionEvent.AXIS_VSCROLL, -0.25f));
        }
        Preview.settle(p);
        check(p.column() == c0 + 1, "a trackpad's scroll: a quarter notch at a time makes one tile (" + c0 + " -> " + p.column() + ")");
    }

    /** the words drawn in the foot (the bottom 64 dp) with any opacity */
    static List<String> foot(List<Canvas.Logged> log) {
        List<String> out = new ArrayList<>();
        for (Canvas.Logged l : log) if (l.text != null && l.alpha > 0.01f && l.box.getMinY() > H - 64 * Preview.DENSITY) out.add(l.text);
        return out;
    }

    static void hints() {
        TopView v = top();
        Words w = new Words();
        check(v.footKind() == Input.PAD && v.hintLine().contains(w.a) && !v.hintLine().contains(w.ka), "at first the pad's buttons (" + v.hintLine() + ")");
        // a keyboard's key: the foot fades out with the pad's names, then in with the keys'
        KeyEvent down = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, Input.KEYCODE_TAB, 0, 0, 3, KEYBOARD, 0), true);
        v.onKeyDown(down.getKeyCode(), down);
        boolean both = false, padSeen = false, keysSeen = false, dipped = false;
        float minA = 1;
        for (int f = 0; f < 80; f++) {
            List<String> ws = foot(TopLang.draw(v, null));
            boolean p = ws.contains(w.a), k = ws.contains(w.ka);
            both |= p && k;
            padSeen |= p; keysSeen |= k;
            minA = Math.min(minA, v.footAlpha());
            if (keysSeen && minA < 0.02f) dipped = true;
        }
        Preview.settle(v);
        check(!both, "no frame shows the pad's names and the keyboard's together");
        check(padSeen && keysSeen && dipped, "the foot fades out, then in with the keyboard's keys (min opacity " + minA + ")");
        check(v.footKind() == Input.KEYS && v.hintLine().contains(w.ka) && v.hintLine().contains(w.kr1) && !v.hintLine().contains(w.l1),
            "a keyboard in use: its keys in the foot (" + v.hintLine() + ")");
        // a mouse: nothing in the foot
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, W * 0.75f, H * 0.3f, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        later(v, 300);
        check(v.footKind() == Input.MOUSE && v.footAlpha() < 0.01f && foot(TopLang.draw(v, null)).isEmpty(), "a mouse in use: no hints");
        // the pad's next press: its glyphs again
        float colLeft = v.focusLeft();
        pad(v, START); pad(v, B);
        check(v.footKind() == Input.PAD && v.footAlpha() > 0.99f && foot(TopLang.draw(v, null)).contains(w.a), "the pad's next press: its glyphs again");
        check(Math.abs(v.focusLeft() - colLeft) < 0.5f, "the row did not move for the foot's change");
        // a touch keeps the pad's
        Rect tab = node(v, TopView.KIND_TAB, 0);
        tap(v, cx(tab), cy(tab));
        check(v.footKind() == Input.PAD, "a touch keeps the pad's glyphs");
        // the Thor's volume keys (a gpio keyboard that isn't alphabetic) change nothing
        KeyEvent vol = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, Input.KEYCODE_VOLUME_UP, 0, 0, 5, KEYBOARD, 0), false);
        check(vol.getKeyCode() == Input.KEYCODE_VOLUME_UP && Input.kind != Input.KEYS, "the volume keys are not a keyboard");
    }

    /** the words the foot uses, as the view resolves them */
    static final class Words {
        final String a = TopLang.s(R.string.button_a), l1 = TopLang.s(R.string.button_l1), ka = TopLang.s(R.string.key_enter), kr1 = TopLang.s(R.string.key_ctrl_tab);
    }

    static Canvas.Logged text(List<Canvas.Logged> log, String s) { return text(log, s, -1); }
    /** the first s drawn below minY (px) */
    static Canvas.Logged text(List<Canvas.Logged> log, String s, float minY) {
        for (Canvas.Logged l : log) if (s.equals(l.text) && l.alpha > 0.3f && l.box.getMinY() > minY) return l;
        return null;
    }

    static void care() {
        TopView v = top();
        Preview.settle(v);
        String time = TopLang.s(R.string.top_hint_pair, "", "").isEmpty() ? null : null;
        List<Canvas.Logged> base = TopLang.draw(v, null);
        Tile f = v.focusedTile();
        String clock = null;
        for (Canvas.Logged l : base) if (l.text != null && l.text.matches(".*\\d:\\d\\d.*") && l.box.getMinY() < 80 * Preview.DENSITY) { clock = l.text; break; }
        check(clock != null && time == null, "the clock is in the bar");
        String hint = new Words().a;
        android.graphics.Rect tab0 = v.nodeRect(TopView.KIND_TAB, 1);
        for (int i = 1; i <= 5; i++) v.careStep();
        Preview.settle(v);
        List<Canvas.Logged> moved = TopLang.draw(v, null);
        int dx = Care.x(5), dy = Care.y(5);
        // (what TalkBack's ring and the mouse's hover are drawn on: the tab where it is drawn now, moved with the bar)
        android.graphics.Rect tab1 = v.nodeRect(TopView.KIND_TAB, 1);
        check(tab0 != null && tab1 != null && tab1.left - tab0.left == dx && tab1.top - tab0.top == dy,
            "a tab's node (TalkBack's ring, the hover) moved with the bar (" + (tab0 == null || tab1 == null ? "none" : (tab1.left - tab0.left) + ", " + (tab1.top - tab0.top)) + ")");
        Canvas.Logged c0 = text(base, clock), c1 = text(moved, clock), h0 = text(base, hint, H - 64 * Preview.DENSITY), h1 = text(moved, hint, H - 64 * Preview.DENSITY), t0 = text(base, f.title), t1 = text(moved, f.title);
        check(c0 != null && c1 != null && Math.abs(c1.box.getMinX() - c0.box.getMinX() - dx) < 0.6 && Math.abs(c1.box.getMinY() - c0.box.getMinY() - dy) < 0.6,
            "five idle minutes: the clock moved by the orbit's step (" + dx + ", " + dy + " px)");
        check(h0 != null && h1 != null && Math.abs(h1.box.getMinX() - h0.box.getMinX() - dx) < 0.6 && Math.abs(h1.box.getMinY() - h0.box.getMinY() - dy) < 0.6, "the foot with it (" + (h0 == null ? "none" : Robust.fmt(h0.box)) + " -> " + (h1 == null ? "none" : Robust.fmt(h1.box)) + ")");
        check(t0 != null && t1 != null && Math.abs(t1.box.getMinX() - t0.box.getMinX()) < 0.01 && Math.abs(t1.box.getMinY() - t0.box.getMinY()) < 0.01, "the hero's words did not move");
        check(Math.abs(dx) <= Care.RADIUS && Math.abs(dy) <= Care.RADIUS && (dx != 0 || dy != 0), "a few px, not none");
        // each minute's move is spread over frames (a spring), never a jump of more than a pixel in a frame
        float prev = v.careDx(), worst = 0;
        v.careStep();
        for (int i = 0; i < 120; i++) { TopLang.draw(v, null); worst = Math.max(worst, Math.abs(v.careDx() - prev)); prev = v.careDx(); }
        check(worst <= 1f, "a step glides, at most 1 px a frame (" + worst + ")");
        v.careOff();
        Preview.settle(v);
        check(v.careDx() == 0 && v.careDy() == 0, "screen care off: back in place");
        // the dim
        v.dim();
        Preview.settle(v);
        check(v.dimmed() && Math.abs(v.dimAlpha() - Care.DIM) < 0.01f, "idle: dimmed");
        int col = v.column();
        pad(v, RIGHT);
        check(!v.dimmed() && v.column() == col, "dimmed, a key only wakes Home (" + col + " -> " + v.column() + ")");
        pad(v, RIGHT);
        check(v.column() == col + 1, "then keys act again");
        v.dim(); Preview.settle(v);
        Rect tile = node(v, TopView.KIND_TILE, v.column());
        opened = null;
        tap(v, cx(tile), cy(tile));
        check(!v.dimmed() && opened == null, "dimmed, a touch only wakes Home (nothing started)");
        v.dim(); Preview.settle(v);
        col = v.column();
        wheel(v, -1);
        check(!v.dimmed() && v.column() == col, "dimmed, the wheel only wakes Home");
        v.dim(); Preview.settle(v);
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, 10, 10, MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        Preview.settle(v);
        check(!v.dimmed(), "the mouse moved: awake");
    }

    /** Home's options can be six rows (Screen care, Show hidden games): at font scale 2 they scroll, each one whole in view */
    static void sheetRows() {
        for (float fs : new float[] { 1f, 1.3f, 2f }) {
            TopView v = TopLang.top(Preview.tokens(null), fs, true, null);
            String on = TopLang.s(R.string.state_on);
            String[] opts = { TopLang.s(R.string.top_option_rescan), TopLang.s(R.string.top_option_state, TopLang.s(R.string.top_option_backdrops), on),
                TopLang.s(R.string.top_option_state, TopLang.s(R.string.top_option_screen_care), on),
                v.getResources().getQuantityString(R.plurals.top_option_show_hidden, 2, "2"), TopLang.s(R.string.top_option_hub, TopLang.s(R.string.product_name)), TopLang.s(R.string.top_option_android) };
            v.setOptions(opts, new int[] { -1, 1, 1, -1, -1, -1 }, new String[opts.length]);
            Preview.settle(v);
            pad(v, START);
            boolean whole = true;
            String bad = "";
            for (int i = 0; i < opts.length; i++) {
                if (i > 0) pad(v, DOWN);
                Rect r = v.nodeRect(TopView.KIND_OPTION, i);
                boolean ok = r != null && r.top >= 0 && r.bottom <= H && Math.abs((r.bottom - r.top) - v.sheetRow()) <= 1.5f;
                // (and the words drawn for it are on the screen)
                Canvas.Logged t = text(TopLang.draw(v, null), opts[i]);
                ok &= t != null && t.box.getMaxY() <= H && t.box.getMinY() >= 0;
                if (!ok) { whole = false; bad += " row " + i + (r == null ? " none" : " " + r.top + ".." + r.bottom); }
            }
            check(whole && v.sheetChosen() == opts.length - 1, "six options at font scale " + fs + ": each chosen row whole on the screen" + bad);
            Resources.hostFontScale(1f);
        }
    }

    // ---- 0 bytes per frame ----
    static void alloc() { alloc(false); }

    /** control: the widths measured again each frame (Paint.hostFreshFaces), so allocations are there to be seen */
    static void alloc(boolean control) {
        Paint.realMetrics = control;
        Paint.hostFreshFaces = control;
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas counting = new Canvas(null, 0, 0);
        long total = 0;
        int frames = 0;
        for (int pass = 0; pass < 2; pass++) {
            TopView v = top();
            Rect t = node(v, TopView.KIND_TILE, 1), tab = node(v, TopView.KIND_TAB, 0);
            Runnable[] steps = {
                () -> v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(t), cy(t), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2)),
                () -> v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(tab), cy(tab), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2)),
                () -> { KeyEvent e = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, Input.KEYCODE_TAB, 0, 0, 3, KEYBOARD, 0), true); v.onKeyDown(e.getKeyCode(), e); },
                () -> { KeyEvent e = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, RIGHT, 0, 0, 1, GAMEPAD, 0), false); v.onKeyDown(e.getKeyCode(), e); },
                v::careStep, v::careStep, v::dim, v::wake, v::careOff,
            };
            Preview.settle(v);
            for (Runnable s : steps) {
                s.run();
                for (int f = 0; f < 60; f++) {
                    SystemClock.now += Preview.FRAME;
                    long a = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(counting);
                    long b = mx.getThreadAllocatedBytes(id);
                    if (pass == 1) { total += b - a; frames++; }
                }
            }
        }
        Paint.realMetrics = Paint.hostFreshFaces = false;
        System.out.println("TopInput.onDraw" + (control ? " (control)" : "") + ": " + frames + " frames through hover, the foot's swap, care steps and the dim: " + total + " bytes allocated");
        if (control) check(total > 0, "control: the count sees allocations when there are some");
        else check(total == 0, "0 bytes allocated in onDraw (" + total + ")");
    }

    // ---- renders (render <dir>): input-<state>.png, in both palettes ----
    static void png(TopView v, java.io.File dir, String name) throws java.io.IOException {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        TopLang.draw(v, img);
        javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, name + ".png"));
    }

    static void render(java.io.File dir) throws java.io.IOException {
        dir.mkdirs();
        TopView v = top();
        pad(v, R1); pad(v, RIGHT);
        png(v, dir, "input-pad");
        kb(v, Input.KEYCODE_TAB); kb(v, Input.KEYCODE_TAB, SHIFT, 0);
        png(v, dir, "input-keyboard");
        Rect t = node(v, TopView.KIND_TILE, v.column() + 1);
        v.dispatchHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, cx(t), cy(t), MOUSE, MotionEvent.TOOL_TYPE_MOUSE, 0, 2));
        later(v, 400);
        png(v, dir, "input-mouse-hover");
        // the foot's fade through, frame by frame (every 4th frame at 120 Hz) from the mouse back to a keyboard
        KeyEvent e = v.keyboard(new KeyEvent(KeyEvent.ACTION_DOWN, Input.KEYCODE_TAB, 0, 0, 3, KEYBOARD, 0), true);
        v.onKeyDown(e.getKeyCode(), e);
        for (int f = 0; f < 48; f++) {
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            TopLang.draw(v, img);
            if (f % 4 == 0) javax.imageio.ImageIO.write(img.getSubimage(0, H - 160, W, 160), "png", new java.io.File(dir, String.format("input-fade-%02d.png", f)));
        }
        Preview.settle(v);
        TopView c = top();
        png(c, dir, "care-0");
        for (int i = 0; i < 3; i++) c.careStep();
        Preview.settle(c);
        png(c, dir, "care-3");
        c.dim();
        Preview.settle(c);
        png(c, dir, "care-dim");
        TopView o = top();
        pad(o, START);
        png(o, dir, "care-option");
        Input.kind = Input.PAD;
    }

    public static void main(String[] a) throws Exception {
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("render")) { render(new java.io.File(a[1])); return; }
        if (mode.equals("alloc")) alloc();
        else if (mode.equals("control")) alloc(true);
        else {
            sameAction();
            keyboard();
            pads();
            mouse();
            hints();
            care();
            sheetRows();
        }
        System.out.println("TopInput (" + mode + "): " + passed + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    private TopInput() { }
}
