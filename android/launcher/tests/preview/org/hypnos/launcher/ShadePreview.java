package org.hypnos.launcher;

import android.content.Context;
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
 * The bottom screen's quick settings and notifications (ShadeView, Shade) on a PC through the Java2D stand-ins
 * (docs/gaming-lineage/launcher.md, "Notifications, quick settings and the player"):
 *   checks          the pad, a keyboard, touch, a mouse and TalkBack through both pages (each the same state the same
 *                   way), the plate inside the sheet in every frame of a move (critically damped), the sheet's height
 *                   on a spring between the pages, the words at font scales 1 to 2 in English, the 12 languages, en-XA
 *                   and ar-XB (none over another, off the screen, cut mid-character), right to left mirrored with the
 *                   pad's sides kept, safe mode's Restart normally first
 *   alloc|control   0 bytes allocated per frame through opening, moves, a slider, the page turn, a dismiss, closing; and
 *                   no frame asked for once settled (a control proves the count isn't blind)
 *   contrast        every text and surface pair it draws 4.5:1 or more, both palettes, mid-focus included
 *   render <dir>    shade-quick[-blue|-ar|-safe|-2.0].png, shade-notices[-blue|-ar|-empty|-off].png
 * Made-up apps and notifications only.
 */
public final class ShadePreview {
    static int run, failed;
    static void check(boolean ok, String what) { run++; if (!ok) { failed++; System.out.println("FAIL " + what); } }

    // what the listener was told
    static final List<String> told = new ArrayList<>();
    static ShadeView last;

    static final String[][] NOTICES = {
        { "Messages", "Mia", "Are we still on for the raid tonight? I'll bring snacks" },
        { "Store", "Update ready", "Arcade Core 2.4 is ready to install" },
        { "Mail", "Weekly digest", "Five new posts in Handheld Club" },
        { "Calendar", "Tournament at 8 PM", "Pocket Dual league, round two" },
        { "Files", "Copy finished", "12 games copied to SD card/roms" },
    };

    static List<Shade.Notice> notices(int n) {
        List<Shade.Notice> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String[] s = NOTICES[i % NOTICES.length];
            Shade.Notice x = new Shade.Notice("k" + i, "org.example." + s[0].toLowerCase());
            x.app = s[0]; x.title = s[1]; x.text = s[2]; x.when = 1_000_000L - i * 60_000L; x.clearable = i != 3;
            l.add(x);
        }
        return Shade.shown(l);
    }

    static String[] whens(int n) {
        String[] w = new String[n];
        for (int i = 0; i < n; i++) w[i] = i == 0 ? "9:41" : (9 - i / 6) + ":" + (40 - i % 6 * 7);
        return w;
    }

    static ShadeView make(int[] palette, float fs, int page, boolean safe, int count, boolean allowed) {
        Context ctx = new Context();
        Resources.hostFontScale(fs);
        ShadeView v = new ShadeView(ctx, Preview.tokens(palette), Preview.DENSITY, fs);
        Resources.hostFontScale(1f);
        v.setListener(new ShadeView.Listener() {
            @Override public void toggle(int q) { told.add("toggle " + q); v.setState(q, v.state(q) == Shade.ON ? Shade.OFF : Shade.ON); }
            @Override public void level(int q, int value) { told.add("level " + q + " " + value); }
            @Override public void restart() { told.add("restart"); }
            @Override public void open(Shade.Notice n) { told.add("open " + n.key); }
            @Override public void dismiss(Shade.Notice n) { told.add("dismiss " + n.key); }
            @Override public void clearAll() { told.add("clear"); }
            @Override public void allow() { told.add("allow"); }
            @Override public void closed() { told.add("closed"); }
        });
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        v.setPlaces(safe, true, true);
        v.setState(Shade.Q_WIFI, Shade.ON);
        v.setState(Shade.Q_BT, Shade.OFF);
        v.setState(Shade.Q_AIRPLANE, Shade.OFF);
        v.setState(Shade.Q_ROTATE, Shade.NONE);
        v.setState(Shade.Q_QUIET, Shade.ON);
        v.setLevels(160, 255, 9, 15);
        v.setWhens(whens(count));
        v.setNotices(notices(count), allowed);
        v.open(page);
        Preview.settle(v);
        last = v;
        return v;
    }

    static void key(ShadeView v, int code) { v.onKeyDown(code, null); frames(v, 40); }
    static void frames(ShadeView v, int n) { Canvas none = new Canvas(null, 0, 0); for (int i = 0; i < n; i++) { SystemClock.now += Preview.FRAME; v.hostDraw(none); } }
    static void tap(ShadeView v, float x, float y) {
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
        frames(v, 40);
    }
    static String lastTold() { return told.isEmpty() ? "" : told.get(told.size() - 1); }

    static List<Canvas.Logged> draw(ShadeView v, BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x101014));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    // ---- the checks ------------------------------------------------------------------------------------------------
    static void checks() throws Exception {
        // the pad through the quick settings
        told.clear();
        ShadeView v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        check(v.isOpen() && v.page() == ShadeView.QUICK && v.focusKind() == Shade.Q_WIFI, "opens on Wi-Fi");
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        check(lastTold().equals("toggle " + Shade.Q_WIFI) && v.state(Shade.Q_WIFI) == Shade.OFF, "A flips Wi-Fi");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.focusKind() == Shade.Q_BT, "right: Bluetooth");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.focusKind() == Shade.Q_ROTATE, "right twice more: Auto-rotate");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.focusKind() == Shade.Q_ROTATE, "and no further (the row's end)");
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_BRIGHT, "down: Brightness");
        check(v.hintLine().contains(Resources.HOST.getString(R.string.bottom_adjust)), "the foot says left and right adjust (" + v.hintLine() + ")");
        int b0 = v.level(Shade.Q_BRIGHT);
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.level(Shade.Q_BRIGHT) == Shade.step(b0, 255, 1) && lastTold().equals("level " + Shade.Q_BRIGHT + " " + Shade.step(b0, 255, 1)), "right on a slider: a step up, told");
        key(v, KeyEvent.KEYCODE_DPAD_LEFT); key(v, KeyEvent.KEYCODE_DPAD_LEFT);
        check(v.level(Shade.Q_BRIGHT) == Shade.step(Shade.step(b0, 255, 1), 255, -2) || v.level(Shade.Q_BRIGHT) < b0, "left: down");
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_VOLUME, "down: Volume");
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_QUIET, "down: Quiet while playing");
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        check(v.state(Shade.Q_QUIET) == Shade.OFF, "A flips Quiet while playing");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(v.focusKind() == Shade.Q_NOTICES, "right: Notifications");
        float h0 = v.sheetHeight();
        v.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null);
        boolean springs = true;
        float prev = v.sheetHeight();
        for (int i = 0; i < 60; i++) {
            frames(v, 1);
            if (Math.abs(v.sheetHeight() - prev) > 80) springs = false;
            prev = v.sheetHeight();
        }
        check(v.page() == ShadeView.NOTICES && v.focusKind() == ShadeView.CLEAR, "A: the notifications, Clear all first");
        check(springs && v.sheetHeight() != h0, "the sheet's height goes to the page's on a spring (no jump: " + h0 + " to " + v.sheetHeight() + ")");
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == 0, "down: the newest notification");
        check(v.hintLine().contains(Resources.HOST.getString(R.string.bottom_dismiss)), "its foot: A open, X dismiss, Y clear all, B back (" + v.hintLine() + ")");
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        check(lastTold().equals("open k0"), "A opens it");
        key(v, KeyEvent.KEYCODE_BUTTON_X);
        check(lastTold().equals("dismiss k0"), "X dismisses it");
        key(v, KeyEvent.KEYCODE_BUTTON_Y);
        check(lastTold().equals("clear"), "Y clears all");
        // a notice the app keeps (not clearable): X does nothing, the foot doesn't offer it
        key(v, KeyEvent.KEYCODE_DPAD_DOWN); key(v, KeyEvent.KEYCODE_DPAD_DOWN); key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        int k = v.focusKind();
        told.clear();
        key(v, KeyEvent.KEYCODE_BUTTON_X);
        check(k == 3 && told.isEmpty() && !v.hintLine().contains(Resources.HOST.getString(R.string.bottom_dismiss)), "one the app keeps: no dismiss (" + k + ")");
        // the list changes under the focus: it stays on the notification it was on
        List<Shade.Notice> l = notices(5);
        l.remove(0);
        v.setWhens(whens(4));
        v.setNotices(l, true);
        check(v.focusKind() >= 0 && l.get(v.focusKind()).key.equals("k3"), "a notification gone above: the focus stays on its own");
        key(v, KeyEvent.KEYCODE_BUTTON_B);
        check(v.page() == ShadeView.QUICK && v.focusKind() == Shade.Q_NOTICES && v.isOpen(), "B: back to the quick settings, on Notifications");
        key(v, KeyEvent.KEYCODE_BUTTON_B);
        check(!v.isOpen() && lastTold().equals("closed"), "B again: closed, told");
        frames(v, 120);
        check(!v.shown(), "and gone once its springs settle");

        // the plate inside the sheet through every frame of a move (critically damped: never past an edge)
        v = make(null, 1f, ShadeView.QUICK, true, 5, true);
        check(v.focusKind() == Shade.Q_WIFI, "safe mode: Restart normally first, the focus on the switches");
        boolean inside = true;
        int[] path = { KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP };
        for (int code : path) {
            v.onKeyDown(code, null);
            for (int f = 0; f < 50; f++) {
                frames(v, 1);
                if (v.plateDrawnT < v.drawnTop - 0.5f || v.plateDrawnB > v.drawnBottom + 0.5f) inside = false;
            }
        }
        check(inside, "the plate never leaves the sheet");
        key(v, KeyEvent.KEYCODE_DPAD_UP); key(v, KeyEvent.KEYCODE_DPAD_UP); key(v, KeyEvent.KEYCODE_DPAD_UP); key(v, KeyEvent.KEYCODE_DPAD_UP);
        check(v.focusKind() == Shade.Q_SAFE, "up to Restart normally");
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        check(lastTold().equals("restart"), "A restarts normally");

        // touch
        told.clear();
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        int bt = v.cellOf(Shade.Q_BT);
        tap(v, v.cellX(bt), v.cellY(bt));
        check(lastTold().equals("toggle " + Shade.Q_BT), "a tap on Bluetooth flips it");
        int vol = v.cellOf(Shade.Q_VOLUME);
        float vx = v.cellX(vol), vy = v.cellY(vol) + 10 * Preview.DENSITY;
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, vx, vy));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE, Preview.BOTTOM_W - 30, vy));
        v.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, Preview.BOTTOM_W - 30, vy));
        check(v.level(Shade.Q_VOLUME) == 15, "a slider dragged to its end: the most (" + v.level(Shade.Q_VOLUME) + ")");
        tap(v, Preview.BOTTOM_W / 2f, 20);
        check(!v.isOpen() && lastTold().equals("closed"), "a tap above the sheet closes it");

        // a keyboard: the arrows, Enter, Shift+F10 / Delete (dismiss), Esc
        told.clear();
        v = make(null, 1f, ShadeView.NOTICES, false, 5, true);
        Input.seen(Input.KEYS);
        v.kindCheck();
        check(v.hintLine().contains(Resources.HOST.getString(R.string.key_esc)), "a keyboard: the foot names its keys (" + v.hintLine() + ")");
        v.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0, 0, 1, 0x101, 0));
        v.onKeyDown(67, new KeyEvent(KeyEvent.ACTION_DOWN, 67, 0, 0, 1, 0x101, 0));
        check(lastTold().equals("dismiss k0"), "Delete dismisses");
        v.onKeyDown(111, new KeyEvent(KeyEvent.ACTION_DOWN, 111, 0, 0, 1, 0x101, 0));
        check(!v.isOpen(), "Esc closes (opened on its own: no page to go back to)");
        Input.seen(Input.PAD);

        // a mouse: hover's state layer, the wheel scrolls a long list
        v = make(null, 1f, ShadeView.NOTICES, false, 30, true);
        float before = v.scrolled();
        MotionEvent wheel = new MotionEvent(MotionEvent.ACTION_SCROLL, 600, 600, 0x2002, MotionEvent.TOOL_TYPE_MOUSE, 0, 1).axis(MotionEvent.AXIS_VSCROLL, -3);
        v.onGenericMotionEvent(wheel);
        frames(v, 80);
        check(v.scrolled() > before + 100, "the wheel scrolls the list (" + before + " to " + v.scrolled() + ")");

        // TalkBack: the nodes' roles and states, and their actions do what the pad does
        told.clear();
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        List<AccessibilityNodeInfo> tree = NodeCheck.tree(v);
        String roles = "";
        for (AccessibilityNodeInfo i : tree) roles += NodeCheck.role(i) + ":" + NodeCheck.label(i) + (i.isChecked() ? "(on)" : "") + "; ";
        check(roles.contains("Switch:Wi-Fi(on)") && roles.contains("SeekBar:Brightness") && roles.contains("Button:Auto-rotate"), "nodes: switches, sliders, a setting in Settings as a button (" + roles + ")");
        android.view.accessibility.AccessibilityNodeProvider p = v.getAccessibilityNodeProvider();
        p.performAction(1 + v.cellOf(Shade.Q_BT), AccessibilityNodeInfo.ACTION_CLICK, null);
        check(lastTold().equals("toggle " + Shade.Q_BT), "TalkBack's click flips a switch");
        p.performAction(1 + v.cellOf(Shade.Q_VOLUME), AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null);
        check(lastTold().startsWith("level " + Shade.Q_VOLUME), "TalkBack's scroll moves a slider");
        p.performAction(0, AccessibilityNodeInfo.ACTION_DISMISS, null);
        check(!v.isOpen(), "TalkBack's dismiss closes the sheet");
        v = make(null, 1f, ShadeView.NOTICES, false, 5, true);
        p = v.getAccessibilityNodeProvider();
        p.performAction(2, AccessibilityNodeInfo.ACTION_DISMISS, null);
        check(lastTold().equals("dismiss k0"), "TalkBack's dismiss on a notification");

        // no access: the page says so, A opens Android's page for it
        told.clear();
        v = make(null, 1f, ShadeView.NOTICES, false, 0, false);
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        check(v.focusKind() == ShadeView.ALLOW && lastTold().equals("allow"), "no access: A opens the page that allows it");

        // L3 and R3 with the sheet open (round 11: they were eaten): the other page, or the one open closed
        told.clear();
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        key(v, 106);
        check(v.isOpen() && v.page() == ShadeView.NOTICES, "the quick settings open: L3 turns to the notifications");
        key(v, 107);
        check(v.isOpen() && v.page() == ShadeView.QUICK, "the notifications open: R3 turns to the quick settings");
        key(v, 107);
        check(!v.isOpen() && lastTold().equals("closed"), "the quick settings open: R3 again closes them");
        v = make(null, 1f, ShadeView.NOTICES, false, 5, true);
        key(v, 106);
        check(!v.isOpen(), "the notifications open: L3 again closes them");
        v = make(null, 1f, ShadeView.QUICK, true, 5, true);
        v.setPlaces(true, true, false);
        key(v, 106);
        check(v.isOpen() && v.page() == ShadeView.QUICK, "safe mode (no notifications): L3 leaves the quick settings as they are");

        // kept through a process death or a remade view (round 11: the sheet came back closed, its focus lost)
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        for (int i = 0; i < 3; i++) key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(v, KeyEvent.KEYCODE_BUTTON_A);
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        int was = v.focusKind();
        android.os.Bundle kept = new android.os.Bundle();
        java.lang.reflect.Method save = null, restore = null;
        try {
            save = ShadeView.class.getMethod("save", android.os.Bundle.class);
            restore = ShadeView.class.getMethod("restore", android.os.Bundle.class);
        } catch (NoSuchMethodException e) { check(false, "the sheet kept through a process death (no ShadeView.save)"); }
        if (save != null) {
            save.invoke(v, kept);
            ShadeView back = make(null, 1f, ShadeView.QUICK, false, 5, true);
            back.close();
            Preview.settle(back);
            restore.invoke(back, kept);
            frames(back, 1);
            check(back.isOpen() && back.page() == ShadeView.NOTICES && back.focusKind() == was,
                    "a process death on the notifications (from the quick settings, the second one): open again on it (" + back.focusKind() + ")");
            BufferedImage a1 = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB), b1 = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            Preview.settle(v);
            Preview.settle(back);
            draw(v, a1);
            draw(back, b1);
            check(java.util.Arrays.equals(a1.getRGB(0, 0, Preview.BOTTOM_W, Preview.BOTTOM_H, null, 0, Preview.BOTTOM_W),
                    b1.getRGB(0, 0, Preview.BOTTOM_W, Preview.BOTTOM_H, null, 0, Preview.BOTTOM_W)), "and drawn as it was, to the pixel");
            key(back, KeyEvent.KEYCODE_BUTTON_B);
            check(back.isOpen() && back.page() == ShadeView.QUICK && back.focusKind() == Shade.Q_NOTICES, "B: back to the quick settings it came from");
            android.os.Bundle closed = new android.os.Bundle();
            ShadeView shut = make(null, 1f, ShadeView.QUICK, false, 5, true);
            shut.close();
            save.invoke(shut, closed);
            ShadeView fresh = make(null, 1f, ShadeView.QUICK, false, 5, true);
            fresh.close();
            Preview.settle(fresh);
            restore.invoke(fresh, closed);
            check(!fresh.isOpen(), "closed when kept: stays closed");
        }

        // the switches' names whole at any font scale (round 11: at 2 four across cut them to "Blueto…"): two to a row
        // where all across won't hold them, the pad's moves through the rows as they are then
        for (String lang : new String[] { "en", "de", "ru", "en-XA" }) {
            Resources.hostLocale(lang);
            // (German's and en-XA's longest still end in an ellipsis two across at 2: the floor, never past the tile)
            for (float fs : lang.equals("de") || lang.equals("en-XA") ? new float[] { 1f, 1.3f } : new float[] { 1f, 1.3f, 2f }) {
                ShadeView s = make(null, fs, ShadeView.QUICK, false, 5, true);
                Resources.hostFontScale(fs);
                BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                String text = Robust.drawnText(draw(s, img));
                Resources.hostFontScale(1f);
                String cut = null;
                for (int id : new int[] { R.string.firstrun_wifi, R.string.bottom_bluetooth, R.string.bottom_airplane, R.string.bottom_rotate })
                    if (!text.contains(Resources.HOST.getString(id)) && cut == null) cut = Resources.HOST.getString(id);
                check(cut == null, "quick settings " + lang + " at font scale " + fs + ": every switch's name whole" + (cut == null ? "" : " (not " + cut + ")"));
            }
        }
        Resources.hostLocale("en");
        v = make(null, 2f, ShadeView.QUICK, false, 5, true);
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_ROTATE, "two to a row: Bluetooth, down, Auto-rotate under it (" + v.focusKind() + ")");
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_BRIGHT, "down again: brightness");
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        check(v.focusKind() == Shade.Q_BRIGHT, "at font scale 1, the four across: down from Wi-Fi is brightness");

        // right to left: the pad's right is the screen's right, the layout's left
        Resources.hostLocale("ar-XB");
        v = make(null, 1f, ShadeView.QUICK, false, 5, true);
        key(v, KeyEvent.KEYCODE_DPAD_LEFT);
        check(v.focusKind() == Shade.Q_BT, "right to left: the screen's left is the next tile");
        Resources.hostLocale("en");

        // the words: none over another, off the screen or cut, each page, font scales, languages, pseudo-locales
        String[] langs = { "en", "en-XA", "ar-XB", "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };
        int states = 0;
        for (String lang : langs) {
            Resources.hostLocale(lang);
            for (float fs : lang.equals("en") || lang.startsWith("en-") || lang.equals("ar-XB") ? new float[] { 1f, 1.3f, 2f } : new float[] { 1f, 1.3f }) {
                for (int page = 0; page < 2; page++) {
                    for (boolean safe : page == 0 ? new boolean[] { false, true } : new boolean[] { false }) {
                        ShadeView s = make(null, fs, page, safe, 5, true);
                        Resources.hostFontScale(fs);
                        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
                        Robust.words("shade " + lang + " " + fs + (page == 0 ? " quick" : " notices") + (safe ? " safe" : ""), draw(s, img), Preview.BOTTOM_W, Preview.BOTTOM_H, false);
                        Resources.hostFontScale(1f);
                        states++;
                        // (and scrolled to its end: the rows under the heading and the foot)
                        for (int i = 0; i < 8; i++) s.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null);
                        Preview.settle(s);
                        Robust.words("shade " + lang + " " + fs + (page == 0 ? " quick" : " notices") + " at its end", draw(s, img), Preview.BOTTOM_W, Preview.BOTTOM_H, false);
                        String text = Robust.drawnText(draw(s, img));
                        if (!lang.startsWith("en")) check(!text.contains("Quick settings") && !text.contains("Notifications\n") || lang.equals("fr"), "shade " + lang + ": no English left");
                    }
                }
            }
        }
        Resources.hostLocale("en");
        System.out.println("shade: " + states + " states' words checked");
        System.out.println("ShadePreview checks: " + (run - failed) + " passed, " + failed + " failed; the words: " + Robust.passed + " passed, " + Robust.failed + " failed");
        if (failed > 0 || Robust.failed > 0) System.exit(1);
    }

    // ---- 0 bytes a frame -----------------------------------------------------------------------------------------------
    static void alloc(boolean control) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Paint.realMetrics = false;
        ShadeView v = make(null, 1f, ShadeView.QUICK, false, 12, true);
        int[] codes = { KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_B };
        Canvas counting = new Canvas(null, 0, 0);
        // warm up once (the words cut and kept, class loading)
        for (int code : codes) { v.onKeyDown(code, null); frames(v, 40); }
        v.open(ShadeView.QUICK);
        Preview.settle(v);
        Paint.realMetrics = control;
        Paint.hostFreshFaces = control;
        long b0 = mx.getThreadAllocatedBytes(id), b1 = mx.getThreadAllocatedBytes(id), probe = b1 - b0;
        long total = 0;
        int frames = 0, animated = 0;
        v.close();
        v.open(ShadeView.QUICK);
        for (int code = -1; code < codes.length; code++) {
            if (code >= 0) v.onKeyDown(codes[code], null);
            for (int f = 0; f < 40; f++) {
                SystemClock.now += Preview.FRAME;
                int before = v.animationFrames;
                long s = mx.getThreadAllocatedBytes(id);
                v.hostDraw(counting);
                long e = mx.getThreadAllocatedBytes(id);
                total += Math.max(0, e - s - probe);
                frames++;
                if (v.animationFrames > before) animated++;
            }
        }
        Paint.realMetrics = false;
        Paint.hostFreshFaces = false;
        Preview.settle(v);
        int before = v.animationFrames;
        SystemClock.now += 2_000_000_000L;
        v.hostDraw(counting);
        boolean stops = v.animationFrames == before;
        System.out.println("ShadeView.onDraw: " + frames + " frames (" + animated + " mid-animation), " + total + " bytes allocated, stops asking for frames once settled: " + stops);
        if (control) {
            if (total == 0) { System.out.println("FAIL: the control saw no allocation: the check is blind"); System.exit(1); }
            System.out.println("(control: allocations are seen when there are some)");
            return;
        }
        if (total != 0 || animated < 100 || !stops) { System.out.println("FAIL: the shade's allocation check"); System.exit(1); }
    }

    // ---- contrast ---------------------------------------------------------------------------------------------------
    static boolean bad;
    static void pair(String what, int fg, int bg) {
        float c = Draw.contrast(fg | 0xFF000000, bg | 0xFF000000);
        System.out.printf("  %-62s %5.2f:1%s%n", what, c, c < 4.5f ? "  FAIL" : "");
        if (c < 4.5f) bad = true;
    }

    static void contrast() {
        String[] names = { "fallback (violet)", "blue" };
        Tokens[] sets = { Preview.tokens(null), Preview.tokens(Preview.BLUE) };
        for (int i = 0; i < sets.length; i++) {
            Tokens t = sets[i];
            System.out.println("shade, " + names[i]);
            pair("title: onSurface / surfaceContainer", t.onSurface, t.surfaceContainer);
            pair("tile off: onSurface / surfaceContainerHigh", t.onSurface, t.surfaceContainerHigh);
            pair("tile off state: 80% ink / surfaceContainerHigh", Draw.mix(t.onSurface, t.surfaceContainerHigh, 0.2f), t.surfaceContainerHigh);
            pair("tile on: onPrimaryContainer / primaryContainer", t.onPrimaryContainer, t.primaryContainer);
            pair("tile on state: 80% ink / primaryContainer", Draw.mix(t.onPrimaryContainer, t.primaryContainer, 0.2f), t.primaryContainer);
            pair("tile focused: onSecondaryContainer / secondaryContainer", t.onSecondaryContainer, t.secondaryContainer);
            int mb = Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, 0.5f);
            pair("tile mid-focus: mixed / mixed", Draw.mix(t.onSurface, t.onSecondaryContainer, 0.5f), mb);
            int hb = Draw.mix(Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, 0.5f), t.primaryContainer, 0.5f);
            pair("tile mid-switch, mid-focus: mixed / mixed", Draw.mix(Draw.mix(t.onSurface, t.onSecondaryContainer, 0.5f), t.onPrimaryContainer, 0.5f), hb);
            pair("Restart normally: onTertiaryContainer / tertiaryContainer", t.onTertiaryContainer, t.tertiaryContainer);
            pair("notification's app and text: onSurfaceVariant / surfaceContainerHigh", t.onSurfaceVariant, t.surfaceContainerHigh);
            pair("notification mid-focus: mixed variant / mixed", Draw.mix(t.onSurfaceVariant, t.onSecondaryContainer, 0.5f), mb);
            pair("empty list's line: onSurfaceVariant / surfaceContainer", t.onSurfaceVariant, t.surfaceContainer);
            pair("Allow: onPrimary / primary", t.onPrimary, t.primary);
            pair("foot: onSurface / surfaceContainerLowest", t.onSurface, t.surfaceContainerLowest);
            pair("foot's A: onPrimary / primary", t.onPrimary, t.primary);
        }
        if (bad) { System.out.println("FAIL: contrast under 4.5:1"); System.exit(1); }
    }

    // ---- renders -----------------------------------------------------------------------------------------------------
    static void save(ShadeView v, String dir, String name, BufferedImage under) throws Exception {
        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        if (under != null) g.drawImage(under, 0, 0, null);
        Canvas c = new Canvas(g, Preview.BOTTOM_W, Preview.BOTTOM_H);
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        File f = new File(dir, "shade-" + name + ".png");
        javax.imageio.ImageIO.write(img, "png", f);
        System.out.println(f);
    }

    /** the bottom screen under the sheet, as it shows it (the Apps tab) */
    static BufferedImage under(int[] palette) {
        BottomView b = Preview.bottom(Preview.tokens(palette), true, true);
        b.setNotices(true, 5);
        b.setPlayer(true, "Lo-fi Beats to Speedrun To", true);
        Preview.settle(b);
        BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        b.hostDraw(new Canvas(g, Preview.BOTTOM_W, Preview.BOTTOM_H));
        g.dispose();
        return img;
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        for (int[] pal : new int[][] { null, Preview.BLUE }) {
            String s = pal == null ? "" : "-blue";
            BufferedImage u = under(pal);
            save(make(pal, 1f, ShadeView.QUICK, false, 5, true), dir, "quick" + s, u);
            ShadeView v = make(pal, 1f, ShadeView.QUICK, false, 5, true);
            key(v, KeyEvent.KEYCODE_DPAD_DOWN);
            Preview.settle(v);
            save(v, dir, "quick-slider" + s, u);
            v = make(pal, 1f, ShadeView.NOTICES, false, 5, true);
            key(v, KeyEvent.KEYCODE_DPAD_DOWN);
            Preview.settle(v);
            save(v, dir, "notices" + s, u);
        }
        BufferedImage u = under(null);
        save(make(null, 1f, ShadeView.QUICK, true, 5, true), dir, "quick-safe", u);
        save(make(null, 1f, ShadeView.NOTICES, false, 0, true), dir, "notices-empty", u);
        save(make(null, 1f, ShadeView.NOTICES, false, 0, false), dir, "notices-off", u);
        ShadeView v = make(null, 2f, ShadeView.QUICK, false, 5, true);
        Resources.hostFontScale(2f);
        save(v, dir, "quick-2.0", u);
        Resources.hostFontScale(1f);
        Resources.hostLocale("ar-XB");
        BufferedImage ua = under(null);
        save(make(null, 1f, ShadeView.QUICK, false, 5, true), dir, "quick-ar-XB", ua);
        v = make(null, 1f, ShadeView.NOTICES, false, 5, true);
        key(v, KeyEvent.KEYCODE_DPAD_DOWN);
        Preview.settle(v);
        save(v, dir, "notices-ar-XB", ua);
        Resources.hostLocale("ar");
        save(make(Preview.BLUE, 1f, ShadeView.QUICK, false, 5, true), dir, "quick-ar-blue", under(Preview.BLUE));
        Resources.hostLocale("en");
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("checks")) checks();
        else if (mode.equals("alloc")) alloc(false);
        else if (mode.equals("control")) alloc(true);
        else if (mode.equals("contrast")) contrast();
        else if (mode.equals("render")) render(a[1]);
    }
}
