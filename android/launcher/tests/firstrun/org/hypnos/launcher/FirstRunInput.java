package org.hypnos.launcher;

import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;

import java.lang.management.ManagementFactory;

/**
 * The first run with every kind of input (tests only; docs/gaming-lineage/firstrun.md, Input): a keyboard (Tab and
 * Shift+Tab, Home and End, Space and Enter, Esc, PgUp and PgDn, Ctrl+D and Menu to skip), a mouse or a trackpad (the
 * hover state layer that is not the focus, the hand, the wheel on the scroll spring, a click), another controller's
 * analog triggers and touch: the same thing done each way lands in the same state; the foot names the keys of the
 * kind in use and crossfades with nothing moving; nothing is allocated per frame while it does.
 * Real KeyEvents and MotionEvents with their sources; a key passes Input.seen as FirstRunActivity.dispatchKeyEvent does.
 */
public final class FirstRunInput {
    static int run, failed;

    static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL first run input: " + what); }
    }
    static void same(String what, Object got, Object want) { check(String.valueOf(want).equals(String.valueOf(got)), what + ": got \"" + got + "\", want \"" + want + "\""); }

    static final int KEYBOARD = 7, PAD = 9, MOUSE = 11;
    static final int TAB = 61, SPACE = 62, ENTER = 66, ESC = 111, MENU = 82, HOME = 122, END = 123, PG_DN = 93, D = 32;

    static void kb(FirstRunPreview.Scene s, int code, int meta) {
        Input.seen(Input.kindOfKey(code, Input.SOURCE_KEYBOARD, true));
        s.v.kindCheck();
        s.v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, meta, KEYBOARD, Input.SOURCE_KEYBOARD, 0));
    }
    static void kb(FirstRunPreview.Scene s, int code) { kb(s, code, 0); }
    static void pad(FirstRunPreview.Scene s, int code) {
        Input.seen(Input.kindOfKey(code, Input.SOURCE_GAMEPAD, false));
        s.v.kindCheck();
        s.v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code, 0, 0, PAD, Input.SOURCE_GAMEPAD, 0));
    }
    static MotionEvent mouse(int action, float x, float y, int buttons) {
        return new MotionEvent(action, x, y, Input.SOURCE_MOUSE, MotionEvent.TOOL_TYPE_MOUSE, buttons, MOUSE);
    }
    static void hover(FirstRunPreview.Scene s, float x, float y) { s.v.onHoverEvent(mouse(MotionEvent.ACTION_HOVER_MOVE, x, y, 0)); }
    static void click(FirstRunPreview.Scene s, float x, float y) {
        s.v.onTouchEvent(mouse(MotionEvent.ACTION_DOWN, x, y, MotionEvent.BUTTON_PRIMARY));
        s.v.onTouchEvent(mouse(MotionEvent.ACTION_UP, x, y, 0));
    }
    static void trigger(FirstRunPreview.Scene s, int axis, float v) {
        s.v.onGenericMotionEvent(new MotionEvent(MotionEvent.ACTION_MOVE, 0, 0, Input.SOURCE_JOYSTICK, 0, 0, PAD).axis(axis, v));
    }
    static FirstRunPreview.Scene scene() {
        Input.seen(Input.PAD);
        FirstRunPreview.Scene s = new FirstRunPreview.Scene(FirstRunPreview.tokens(null));
        s.settle();
        return s;
    }
    static String state(FirstRunPreview.Scene s) { return "page " + s.m.page() + ", row " + s.m.focus() + ", " + s.host.calls; }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 1 && a[0].equals("evidence")) { evidence(a[1]); return; }
        // (the per-frame count runs on its own under -Xint, as FirstRunPreview alloc does: with the JIT on, a frame
        // that deoptimises mid-way puts its scalar-replaced objects on the heap and the count sees bytes onDraw never asked for)
        if (a.length > 0 && (a[0].equals("alloc") || a[0].equals("control"))) {
            alloc(a[0].equals("control"));
            System.out.println("first run input " + a[0] + ": " + run + " checks, " + failed + " failed");
            if (failed > 0) System.exit(1);
            return;
        }
        same4();
        keyboard();
        foot();
        pointer();
        triggers();
        System.out.println("first run input: " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- the second language chosen four ways --------------------------------------------------------------------
    static void same4() {
        FirstRunPreview.Scene s = scene();
        pad(s, KeyEvent.KEYCODE_DPAD_DOWN); pad(s, KeyEvent.KEYCODE_BUTTON_A);
        String want = state(s);
        check(s.m.page() == 1, "the pad: down and A, the second language, the next page (" + want + ")");
        s = scene(); kb(s, TAB); kb(s, ENTER);
        same("a keyboard: Tab and Enter", state(s), want);
        s = scene(); kb(s, TAB); kb(s, SPACE);
        same("a keyboard: Tab and Space", state(s), want);
        s = scene();
        click(s, s.v.listX(), s.v.rowMid(s.m.focus() + 1));
        same("a mouse: a click on it", state(s), want);
        s = scene();
        s.tap(s.v.listX(), s.v.rowMid(s.m.focus() + 1));
        same("touch: a tap on it", state(s), want);
    }

    // ---- a keyboard ---------------------------------------------------------------------------------------------
    static void keyboard() {
        FirstRunPreview.Scene s = scene();
        int f0 = s.m.focus();
        kb(s, TAB); kb(s, TAB);
        same("Tab twice: two rows on", s.m.focus(), f0 + 2);
        kb(s, TAB, 0x1);
        same("Shift+Tab: back one", s.m.focus(), f0 + 1);
        kb(s, END);
        same("End: the last row", s.m.focus(), s.m.rows() - 1);
        s.settle();
        check(s.v.scrolled() > 0, "... scrolled to it");
        kb(s, HOME);
        same("Home: the first", s.m.focus(), 0);
        kb(s, PG_DN);
        check(s.m.focus() > 3, "PgDn: a screenful on (" + s.m.focus() + ")");
        kb(s, ENTER);
        same("Enter: the language chosen, the next page", s.m.page(), 1);
        kb(s, ESC);
        same("Esc: a page back", s.m.page(), 0);
        kb(s, D, 0x1000);
        same("Ctrl+D (the launcher's Y): skip to the next page", s.m.page(), 1);
        kb(s, MENU);
        same("Menu (the pad's START): skip again", s.m.page(), 2);
        kb(s, TAB, 0x2);
        check(s.m.page() == 2, "Alt+Tab is the system's, not taken as Tab");
    }

    // ---- the foot follows the kind of input ----------------------------------------------------------------------
    static void foot() {
        FirstRunPreview.Scene s = scene();
        same("a pad: its mode", s.v.hintMode(), FirstRunView.MODE_PAD);
        float row = s.v.rowMid(0);
        kb(s, 59);	// (Shift alone: a keyboard's key that moves nothing)
        same("a keyboard: the keys' mode", s.v.hintMode(), FirstRunView.MODE_KEYS);
        check(s.v.footShown() < 0.05f, "... the foot crossfades from the start");
        float last = 0f;
        boolean onward = true;
        for (int i = 0; i < 40; i++) {
            s.frame(FirstRunPreview.NONE);
            float f = s.v.footShown();
            if (f < last - 1e-4f || f > 1.0001f) onward = false;
            last = f;
        }
        check(onward && last > 0.99f, "... on, never back nor past (" + last + ")");
        same("... nothing above the foot moves while it does", s.v.rowMid(0), row);
        hover(s, s.v.listX(), s.v.rowMid(3));
        same("a mouse: no keys named", s.v.hintMode(), FirstRunView.MODE_NONE);
        s.settle();
        float y = s.v.footMid();
        PointerIcon onSkip = s.v.onResolvePointerIcon(mouse(MotionEvent.ACTION_HOVER_MOVE, s.v.skipMid(), y, 0), 0);
        check(onSkip != null && onSkip.type == PointerIcon.TYPE_HAND, "... Skip still a button under a hand");
        pad(s, KeyEvent.KEYCODE_DPAD_DOWN);
        same("the next pad press: the pad's", s.v.hintMode(), FirstRunView.MODE_PAD);
        same("... the pointer's hover gone with it", s.v.hovered(), FirstRunView.HOVER_NONE);
        s.v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 10, 10));
        same("touch: the pad's (the Thor's own buttons)", s.v.hintMode(), FirstRunView.MODE_PAD);
    }

    // ---- a mouse or a trackpad --------------------------------------------------------------------------------------
    static void pointer() {
        FirstRunPreview.Scene s = scene();
        int f = s.m.focus();
        hover(s, s.v.listX(), s.v.rowMid(3));
        same("the pointer on the fourth row: its hover", s.v.hovered(), 3);
        same("... the focus stays", s.m.focus(), f);
        PointerIcon hand = s.v.onResolvePointerIcon(mouse(MotionEvent.ACTION_HOVER_MOVE, s.v.listX(), s.v.rowMid(3), 0), 0);
        check(hand != null && hand.type == PointerIcon.TYPE_HAND, "... a hand over it");
        PointerIcon none = s.v.onResolvePointerIcon(mouse(MotionEvent.ACTION_HOVER_MOVE, 40, 300, 0), 0);
        check(none == null || none.type != PointerIcon.TYPE_HAND, "Android's own pointer over the words");
        hover(s, s.v.skipMid(), s.v.footMid());
        same("on Skip", s.v.hovered(), FirstRunView.HOVER_SKIP);
        s.v.onHoverEvent(mouse(MotionEvent.ACTION_HOVER_EXIT, 0, 0, 0));
        same("gone", s.v.hovered(), FirstRunView.HOVER_NONE);
        s.settle();
        float s0 = s.v.scrolled();
        boolean took = s.v.onGenericMotionEvent(mouse(MotionEvent.ACTION_SCROLL, s.v.listX(), s.v.rowMid(2), 0).axis(MotionEvent.AXIS_VSCROLL, -1));
        s.frame(FirstRunPreview.NONE); s.frame(FirstRunPreview.NONE);
        float mid = s.v.scrolled();
        s.settle();
        float want = s0 + FirstRunView.WHEEL_DP * FirstRunPreview.DP;
        check(took && Math.abs(s.v.scrolled() - want) < 0.5f && mid > s0 && mid < want,
                "the wheel: one notch, 64 dp on, on a spring (" + s0 + " -> " + mid + " -> " + s.v.scrolled() + ")");
        same("... the focus where it was", s.m.focus(), f);
        click(s, s.v.skipMid(), s.v.footMid());
        same("a click on Skip: the next page", s.m.page(), 1);
        s.settle();
        click(s, s.v.backMid(), s.v.footMid());
        same("a click on Back: the page before", s.m.page(), 0);
    }

    // ---- another controller's analog triggers ------------------------------------------------------------------------
    static void triggers() {
        FirstRunPreview.Scene s = scene();
        int f0 = s.m.focus();
        trigger(s, MotionEvent.AXIS_RTRIGGER, 0.4f);
        same("R2 a little: nothing", s.m.focus(), f0);
        trigger(s, MotionEvent.AXIS_RTRIGGER, 0.7f);
        int f1 = s.m.focus();
        check(f1 > f0, "R2 past half way: a screenful on (" + f0 + " -> " + f1 + ")");
        trigger(s, MotionEvent.AXIS_RTRIGGER, 1f);
        same("held: no second", s.m.focus(), f1);
        trigger(s, MotionEvent.AXIS_RTRIGGER, 0f); trigger(s, MotionEvent.AXIS_LTRIGGER, 0.8f);
        same("L2: back", s.m.focus(), f0);
        s = scene();
        pad(s, KeyEvent.KEYCODE_BUTTON_R2);
        int k = s.m.focus();
        trigger(s, MotionEvent.AXIS_RTRIGGER, 1f);
        same("a controller that sends R2 as a key too: its axis no second time", s.m.focus(), k);
    }

    /** evidence <dir>: the second page's foot with a pad, a keyboard (and mid-crossfade) and a mouse on a row */
    static void evidence(String dir) throws Exception {
        FirstRunPreview.Scene s = scene();
        pad(s, KeyEvent.KEYCODE_BUTTON_Y);
        s.settle();
        shot(s, dir, "firstrun-input-pad");
        kb(s, 59);
        for (int i = 0; i < 6; i++) s.frame(FirstRunPreview.NONE);
        shot(s, dir, "firstrun-input-crossfade");
        s.settle();
        shot(s, dir, "firstrun-input-keyboard");
        hover(s, s.v.listX(), s.v.rowMid(s.m.focus() + 1));
        s.settle();
        shot(s, dir, "firstrun-input-mouse");
    }

    /** the frame as it is now (no settling first: a crossfade's middle) */
    static void shot(FirstRunPreview.Scene s, String dir, String name) throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(FirstRunPreview.W, FirstRunPreview.H, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        s.frame(new Canvas(g, FirstRunPreview.W, FirstRunPreview.H));
        g.dispose();
        java.io.File f = new java.io.File(dir, name + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
    }

    // ---- nothing allocated per frame while the foot crossfades and the hover fades -----------------------------------
    static Object sink;
    static void alloc(boolean control) {
        // the control allocates 16 bytes beside each frame: the count must see them (it isn't blind under -Xint)
        FirstRunPreview.Scene s = scene();
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas c = FirstRunPreview.NONE;
        Runnable[] acts = {
            () -> kb(s, TAB), () -> hover(s, s.v.listX(), s.v.rowMid(2)), () -> hover(s, s.v.skipMid(), s.v.footMid()),
            () -> s.v.onGenericMotionEvent(mouse(MotionEvent.ACTION_SCROLL, s.v.listX(), s.v.rowMid(2), 0).axis(MotionEvent.AXIS_VSCROLL, -1)),
            () -> pad(s, KeyEvent.KEYCODE_DPAD_DOWN), () -> kb(s, ESC) };
        for (int pass = 0; pass < 2; pass++) for (Runnable r : acts) { r.run(); for (int i = 0; i < 40; i++) s.frame(c); }
        long b0 = mx.getThreadAllocatedBytes(id), b1 = mx.getThreadAllocatedBytes(id), probe = b1 - b0, total = 0;
        int frames = 0;
        for (Runnable r : acts) {
            r.run();
            for (int i = 0; i < 40; i++) {
                long a0 = mx.getThreadAllocatedBytes(id);
                s.frame(c);
                if (control) sink = new byte[16];
                total += Math.max(0, mx.getThreadAllocatedBytes(id) - a0 - probe);
                frames++;
            }
        }
        if (control) check(total > 0, "the control's allocations are seen (" + total + " bytes): the count isn't blind");
        else check(total == 0, "FirstRunView.onDraw with a keyboard and a mouse: " + frames + " frames, " + total + " bytes allocated");
    }
}
