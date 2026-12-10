package org.hypnos.launcher;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen's status row buttons (round 10: BottomView's STATUS area; docs/gaming-lineage/launcher.md,
 * "Notifications, quick settings and the player") on a PC through the Java2D stand-ins:
 *   checks          up from the tabs to them, along and back down; A, a tap, a mouse's hover and TalkBack's click on
 *                   each do the same; L3 and R3 from anywhere; the bell's count (9+ past nine, the language's digits);
 *                   the player coming and going on a spring (the focus handed to the bell), right to left with the
 *                   player's buttons in a tape's order; safe mode with only the quick settings; the words at font
 *                   scales to 2 in every language
 *   alloc|control   0 bytes allocated per frame through the moves, the player fading in and out, play turning to
 *                   pause, the bell's pulse (a control proves the count isn't blind)
 *   render <dir>    status[-blue|-ar|-safe].png: the bottom screen with the player and the bell
 * Made-up titles only.
 */
public final class StatusPreview {
    static int run, failed;
    static void check(boolean ok, String what) { run++; if (!ok) { failed++; System.out.println("FAIL " + what); } }

    static final int U = KeyEvent.KEYCODE_DPAD_UP, D = KeyEvent.KEYCODE_DPAD_DOWN, L = KeyEvent.KEYCODE_DPAD_LEFT,
            R = KeyEvent.KEYCODE_DPAD_RIGHT, A = KeyEvent.KEYCODE_BUTTON_A, L3 = 106, R3 = 107;

    static BottomView make(int[] palette, boolean player, int count) {
        BottomView b = Preview.bottom(Preview.tokens(palette), true, true);
        b.setNotices(true, count);
        if (player) b.setPlayer(true, "Lo-fi Beats to Speedrun To", true);
        Preview.settle(b);
        return b;
    }

    static void key(BottomView b, int code) { b.onKeyDown(code, null); Preview.run(b, 330); }

    static void checks() {
        Resources.hostLocale("en");
        BottomView b = make(null, true, 3);
        check(Draw.MEDIA_PREV == Shade.MEDIA_PREV && Draw.MEDIA_PLAY == Shade.MEDIA_PLAY && Draw.MEDIA_NEXT == Shade.MEDIA_NEXT, "the player's buttons: Draw's numbers are Shade's");
        check(b.statusLine().equals("prev play next bell quick"), "the row: the player's three, the bell, the quick settings (" + b.statusLine() + ")");
        // the pad: up from the grid to the tabs, one more to the bell
        int presses = 0;
        while (!b.focus().equals("tabs") && presses < 6) { key(b, U); presses++; }
        key(b, U); presses++;
        check(b.focus().equals("status 3"), "up from the tabs: the bell first (" + b.focus() + ")");
        System.out.println("presses from the first app to the bell: " + presses + " and A");
        check(b.hintLine().startsWith("A Notifications"), "its foot: A and what it opens (" + b.hintLine() + ")");
        Preview.statusTold = "";
        key(b, A);
        check(Preview.statusTold.equals("notices"), "A on the bell: the notifications");
        key(b, R);
        check(b.focus().equals("status 4"), "right: the quick settings");
        key(b, R);
        check(b.focus().equals("status 4"), "and no further");
        key(b, A);
        check(Preview.statusTold.equals("quick"), "A: the quick settings");
        check(b.hintLine().startsWith("A Quick settings"), "its foot: A Quick settings (" + b.hintLine() + ")");
        key(b, L); key(b, L); key(b, L);
        check(b.focus().equals("status 1"), "left along: play");
        key(b, A);
        check(Preview.statusTold.equals("media " + Shade.MEDIA_PLAY), "A on it: play or pause");
        check(b.hintLine().startsWith("A Pause"), "its foot while it plays: A Pause (" + b.hintLine() + ")");
        b.setPlayer(true, "Lo-fi Beats to Speedrun To", false);
        check(b.hintLine().startsWith("A Play"), "paused: A Play, at once (" + b.hintLine() + ")");
        b.setPlayer(true, "Lo-fi Beats to Speedrun To", true);
        key(b, L); key(b, A);
        check(Preview.statusTold.equals("media " + Shade.MEDIA_PREV), "the one before");
        key(b, R); key(b, R); key(b, A);
        check(Preview.statusTold.equals("media " + Shade.MEDIA_NEXT), "the next");
        key(b, D);
        check(b.focus().equals("tabs"), "down: the tabs");
        key(b, U);
        check(b.focus().equals("status 2"), "up again: back where it was (the next)");
        // the player stops: it fades (never a cut), the focus on it goes to the bell beside it
        b.setPlayer(false, null, false);
        check(b.focus().equals("status 0") && b.statusLine().equals("bell quick"), "the player gone: the focus on the bell (" + b.focus() + ", " + b.statusLine() + ")");
        check(Preview.settles(b), "and it settles");
        // L3 and R3 from anywhere
        key(b, D); key(b, D);
        Preview.statusTold = "";
        b.onKeyDown(L3, null);
        check(Preview.statusTold.equals("notices"), "L3: the notifications from anywhere");
        b.onKeyDown(R3, null);
        check(Preview.statusTold.equals("quick"), "R3: the quick settings");
        // the count
        b.setNotices(true, 12);
        check("9+".equals(b.badgeWords()), "twelve: 9+ (" + b.badgeWords() + ")");
        b.setNotices(true, 0);
        check(b.badgeWords() == null, "none: no count");
        b.pulse();
        check(Preview.settles(b), "the bell's pulse settles");

        // touch and a mouse
        b = make(null, true, 3);
        float y = BottomView.S_CY * Preview.DENSITY;
        for (int i = 0; i < b.statusCount(); i++) {
            Preview.statusTold = "";
            float x = b.statusX(i);
            b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
            b.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
            check(!Preview.statusTold.isEmpty(), "a tap on the row's button " + i + " (" + Preview.statusTold + ")");
        }
        b.onHoverEvent(new MotionEvent(MotionEvent.ACTION_HOVER_MOVE, b.statusX(3), y, 0x2002, MotionEvent.TOOL_TYPE_MOUSE, 0, 1));
        check(b.hovered().equals("status 3"), "a mouse over the bell: its state layer (" + b.hovered() + ")");

        // TalkBack
        b = make(null, true, 3);
        List<AccessibilityNodeInfo> tree = NodeCheck.tree(b);
        String roles = "";
        for (AccessibilityNodeInfo i : tree) roles += NodeCheck.role(i) + ":" + NodeCheck.label(i) + "; ";
        check(roles.contains("Button:Notifications") && roles.contains("Button:Quick settings") && roles.contains("Button:Pause")
                && roles.contains("Button:Previous") && roles.contains("Button:Next"), "nodes: each a button that says what it does (" + roles + ")");
        android.view.accessibility.AccessibilityNodeProvider p = b.getAccessibilityNodeProvider();
        int quick = -1;
        for (AccessibilityNodeInfo i : tree) if (NodeCheck.label(i).equals("Quick settings")) quick = i.hostVirtualId;
        Preview.statusTold = "";
        p.performAction(quick, AccessibilityNodeInfo.ACTION_CLICK, null);
        check(Preview.statusTold.equals("quick"), "TalkBack's click: the quick settings");

        // right to left: the bell and the quick settings mirrored, the player's buttons in a tape's order
        Resources.hostLocale("ar");
        b = make(null, true, 3);
        check(b.statusLine().equals("next play prev bell quick"), "rtl: laid out mirrored, seen as prev, play, next from the left (" + b.statusLine() + ")");
        Resources.hostLocale("en");

        // safe mode: only the quick settings (no listener, no player)
        b = Preview.bottom(Preview.tokens(null), true, true);
        b.setSafe(true);
        b.setNotices(false, 0);
        Preview.settle(b);
        check(b.statusLine().equals("quick"), "safe mode: the quick settings only (" + b.statusLine() + ")");

        // the words: none over another, off the screen or cut
        String[] langs = { "en", "en-XA", "ar-XB", "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };
        for (String lang : langs) {
            Resources.hostLocale(lang);
            for (float fs : new float[] { 1f, 1.3f, 2f }) {
                Resources.hostFontScale(fs);
                BottomView s = make(null, true, 12);
                BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                Robust.words("status " + lang + " " + fs, draw(s, img), Preview.BOTTOM_W, Preview.BOTTOM_H, false);
                s.setSafe(true);
                s.setNotices(false, 0);
                s.setPlayer(false, null, false);
                Preview.settle(s);
                Robust.words("status " + lang + " " + fs + " safe", draw(s, img), Preview.BOTTOM_W, Preview.BOTTOM_H, false);
                Resources.hostFontScale(1f);
            }
        }
        Resources.hostLocale("en");
        System.out.println("StatusPreview checks: " + (run - failed) + " passed, " + failed + " failed; the words: " + Robust.passed + " passed, " + Robust.failed + " failed");
        if (failed > 0 || Robust.failed > 0) System.exit(1);
    }

    static List<Canvas.Logged> draw(BottomView v, BufferedImage img) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    // ---- 0 bytes a frame -----------------------------------------------------------------------------------------------
    static void alloc(boolean control) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Paint.realMetrics = false;
        BottomView b = make(null, true, 3);
        Canvas counting = new Canvas(null, 0, 0);
        Runnable[] acts = {
            () -> b.onKeyDown(U, null), () -> b.onKeyDown(U, null), () -> b.onKeyDown(U, null), () -> b.onKeyDown(L, null),
            () -> b.setPlayer(true, "Lo-fi Beats to Speedrun To", false), () -> b.setPlayer(true, "Lo-fi Beats to Speedrun To", true),
            b::pulse, () -> b.onKeyDown(R, null), () -> b.setPlayer(false, null, false), () -> b.setPlayer(true, "Lo-fi Beats to Speedrun To", true),
            () -> b.onKeyDown(D, null),
        };
        // warm up once (the words cut and kept, class loading)
        for (Runnable r : acts) { r.run(); Preview.run(b, 400); }
        b.onKeyDown(D, null); b.onKeyDown(D, null);
        Preview.settle(b);
        Paint.realMetrics = control;
        Paint.hostFreshFaces = control;
        long b0 = mx.getThreadAllocatedBytes(id), b1 = mx.getThreadAllocatedBytes(id), probe = b1 - b0;
        long total = 0;
        int frames = 0;
        for (Runnable r : acts) {
            r.run();
            for (int f = 0; f < 40; f++) {
                SystemClock.now += Preview.FRAME;
                long s = mx.getThreadAllocatedBytes(id);
                b.hostDraw(counting);
                long e = mx.getThreadAllocatedBytes(id);
                total += Math.max(0, e - s - probe);
                frames++;
            }
        }
        Paint.realMetrics = false;
        Paint.hostFreshFaces = false;
        System.out.println("BottomView's status row: " + frames + " frames, " + total + " bytes allocated");
        if (control) {
            if (total == 0) { System.out.println("FAIL: the control saw no allocation: the check is blind"); System.exit(1); }
            System.out.println("(control: allocations are seen when there are some)");
        } else if (total != 0) { System.out.println("FAIL: the status row's allocation check"); System.exit(1); }
    }

    // ---- renders -----------------------------------------------------------------------------------------------------
    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        Preview.save(make(null, true, 3), Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status");
        Preview.save(make(Preview.BLUE, true, 12), Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status-blue");
        BottomView b = make(null, true, 3);
        for (int i = 0; i < 4; i++) b.onKeyDown(U, null);
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status-focused");
        Resources.hostLocale("ar");
        Preview.save(make(null, true, 3), Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status-ar");
        Resources.hostLocale("en");
        b = Preview.bottom(Preview.tokens(null), true, true);
        b.setSafe(true);
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status-safe");
        // (safe mode's options: Restart normally last)
        b.onKeyDown(108, null);
        Preview.settle(b);
        Preview.save(b, Preview.BOTTOM_W, Preview.BOTTOM_H, dir, "status-safe-options");
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("checks")) checks();
        else if (mode.equals("alloc")) alloc(false);
        else if (mode.equals("control")) alloc(true);
        else if (mode.equals("render")) render(a[1]);
    }
}
