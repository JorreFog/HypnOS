package org.hypnos.launcher;

/**
 * The shared input table (Input) on a PC: a keyboard's keys as the pad's (both directions), the kinds of input as the
 * hint bars read them, analog triggers as L2 and R2 (threshold, hysteresis, never twice from a pad that also sends
 * keys), the wheel's steps.  java ... org.hypnos.launcher.InputTest
 */
public final class InputTest {
    private static int failed, passed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { System.out.println("FAIL " + what); failed++; }
    }

    public static void main(String[] a) {
        // ---- the keyboard as the pad ----
        check(Input.pad(Input.KEYCODE_SPACE, 0, false) == Input.KEYCODE_BUTTON_A, "Space is A");
        check(Input.pad(Input.KEYCODE_ENTER, 0, false) == Input.KEYCODE_ENTER, "Enter stays Enter (the views take it as A)");
        check(Input.pad(Input.KEYCODE_NUMPAD_ENTER, 0, false) == Input.KEYCODE_ENTER, "the keypad's Enter is Enter");
        check(Input.pad(Input.KEYCODE_ESCAPE, 0, false) == Input.KEYCODE_BUTTON_B, "Esc is B");
        check(Input.pad(Input.KEYCODE_TAB, 0, false) == Input.KEYCODE_DPAD_RIGHT, "Tab: the next (right)");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_SHIFT_ON, false) == Input.KEYCODE_DPAD_LEFT, "Shift+Tab: the one before (left)");
        check(Input.pad(Input.KEYCODE_TAB, 0, true) == Input.KEYCODE_DPAD_LEFT, "right to left, Tab's next is on the screen's left");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_SHIFT_ON, true) == Input.KEYCODE_DPAD_RIGHT, "right to left, Shift+Tab: the screen's right");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_CTRL_ON, false) == Input.KEYCODE_BUTTON_R1, "Ctrl+Tab: the next tab (R1)");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_CTRL_ON | Input.META_SHIFT_ON, false) == Input.KEYCODE_BUTTON_L1, "Ctrl+Shift+Tab: L1");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_CTRL_ON, true) == Input.KEYCODE_BUTTON_L1, "right to left, Ctrl+Tab is the screen's L1");
        check(Input.pad(Input.KEYCODE_TAB, Input.META_ALT_ON, false) == Input.KEYCODE_TAB, "Alt+Tab is the system's");
        check(Input.pad(Input.KEYCODE_PAGE_UP, 0, false) == Input.KEYCODE_BUTTON_L2, "Page Up: a screen back (L2)");
        check(Input.pad(Input.KEYCODE_PAGE_DOWN, 0, false) == Input.KEYCODE_BUTTON_R2, "Page Down: a screen on (R2)");
        check(Input.pad(Input.KEYCODE_PAGE_DOWN, 0, true) == Input.KEYCODE_BUTTON_L2, "right to left, Page Down is the screen's L2");
        check(Input.pad(Input.KEYCODE_F10, Input.META_SHIFT_ON, false) == Input.KEYCODE_BUTTON_X, "Shift+F10 (context menu): X");
        check(Input.pad(Input.KEYCODE_F10, 0, false) == Input.KEYCODE_F10, "F10 alone is F10");
        check(Input.pad(Input.KEYCODE_D, Input.META_CTRL_ON, false) == Input.KEYCODE_BUTTON_Y, "Ctrl+D (bookmark): Y");
        check(Input.pad(Input.KEYCODE_D, 0, false) == Input.KEYCODE_D, "D alone is a letter");
        check(Input.pad(Input.KEYCODE_F6, 0, false) == Input.KEYCODE_BUTTON_SELECT, "F6 (the next pane): Select");
        check(Input.pad(Input.KEYCODE_SPACE, Input.META_SHIFT_ON, false) == Input.KEYCODE_SPACE, "Shift+Space is not A");
        for (int k : new int[] { Input.KEYCODE_DPAD_UP, Input.KEYCODE_DPAD_LEFT, Input.KEYCODE_MOVE_HOME, Input.KEYCODE_MOVE_END,
                Input.KEYCODE_MENU, Input.KEYCODE_BUTTON_A, Input.KEYCODE_BUTTON_L2, Input.KEYCODE_BACK })
            check(Input.pad(k, 0, false) == k, "key " + k + " passes as it is");
        // every pad key a hint shows has a keyboard key that does the same (the hint's key, back through pad)
        int[] pads = { Input.KEYCODE_BUTTON_A, Input.KEYCODE_BUTTON_B, Input.KEYCODE_BUTTON_X, Input.KEYCODE_BUTTON_Y,
            Input.KEYCODE_BUTTON_L1, Input.KEYCODE_BUTTON_R1, Input.KEYCODE_BUTTON_L2, Input.KEYCODE_BUTTON_R2, Input.KEYCODE_BUTTON_SELECT,
            Input.KEYCODE_BUTTON_START };
        int[][] keys = { { Input.KEYCODE_ENTER, 0 }, { Input.KEYCODE_ESCAPE, 0 }, { Input.KEYCODE_F10, Input.META_SHIFT_ON },
            { Input.KEYCODE_D, Input.META_CTRL_ON }, { Input.KEYCODE_TAB, Input.META_CTRL_ON | Input.META_SHIFT_ON },
            { Input.KEYCODE_TAB, Input.META_CTRL_ON }, { Input.KEYCODE_PAGE_UP, 0 }, { Input.KEYCODE_PAGE_DOWN, 0 }, { Input.KEYCODE_F6, 0 },
            { Input.KEYCODE_MENU, 0 } };
        for (int i = 0; i < pads.length; i++) {
            check(Input.keyFor(pads[i]) != Input.K_NONE, "pad key " + pads[i] + " has a keyboard name");
            int got = Input.pad(keys[i][0], keys[i][1], false);
            boolean same = got == pads[i] || pads[i] == Input.KEYCODE_BUTTON_A && got == Input.KEYCODE_ENTER
                || pads[i] == Input.KEYCODE_BUTTON_START && got == Input.KEYCODE_MENU;
            check(same, "the keyboard key named for pad key " + pads[i] + " does what it does");
        }
        check(Input.typed('m', 0) == 'M', "a letter typed, upper case");
        check(Input.typed('7', 0) == '7', "a digit typed");
        check(Input.typed('m', Input.META_CTRL_ON) == 0, "Ctrl+M types nothing");
        check(Input.typed(' ', 0) == 0 && Input.typed('-', 0) == 0 && Input.typed(0, 0) == 0, "space, signs, none: nothing");
        check(Input.typed('\u00e9', Input.META_SHIFT_ON) == '\u00c9', "a letter beyond ASCII");

        // ---- held keys: which act once per press (Keys.repeat drops their repeats) ----
        for (int k : new int[] { Input.KEYCODE_BUTTON_A, Input.KEYCODE_BUTTON_START, Input.KEYCODE_DPAD_CENTER, Input.KEYCODE_ENTER,
                Input.KEYCODE_NUMPAD_ENTER, Input.KEYCODE_ESCAPE, Input.KEYCODE_MENU })
            check(Input.once(k), "held, key " + k + " acts once (a held Enter never presses a pill or an option again and again)");
        for (int k : new int[] { Input.KEYCODE_DPAD_LEFT, Input.KEYCODE_DPAD_RIGHT, Input.KEYCODE_TAB, Input.KEYCODE_PAGE_DOWN, Input.KEYCODE_D })
            check(!Input.once(k), "held, key " + k + " repeats (it moves, or types)");

        // ---- the kinds ----
        check(Input.kindOfKey(Input.KEYCODE_BUTTON_A, Input.SOURCE_KEYBOARD, false) == Input.PAD, "a gamepad button is the pad's, whatever its source");
        check(Input.kindOfKey(Input.KEYCODE_DPAD_LEFT, Input.SOURCE_GAMEPAD | Input.SOURCE_DPAD, false) == Input.PAD, "a pad's D-pad");
        check(Input.kindOfKey(Input.KEYCODE_DPAD_LEFT, Input.SOURCE_JOYSTICK, false) == Input.PAD, "a stick's synthetic D-pad key");
        check(Input.kindOfKey(Input.KEYCODE_DPAD_LEFT, Input.SOURCE_KEYBOARD, true) == Input.KEYS, "a keyboard's arrow");
        check(Input.kindOfKey(Input.KEYCODE_ENTER, Input.SOURCE_KEYBOARD, true) == Input.KEYS, "a keyboard's Enter");
        check(Input.kindOfKey(Input.KEYCODE_VOLUME_UP, Input.SOURCE_KEYBOARD, true) == Input.NONE, "volume tells nothing");
        check(Input.kindOfKey(Input.KEYCODE_ENTER, Input.SOURCE_KEYBOARD, false) == Input.NONE, "a key from a keyboard that isn't one (gpio keys)");
        check(Input.kindOfKey(Input.KEYCODE_BACK, Input.SOURCE_KEYBOARD, true) == Input.NONE, "the system's Back tells nothing");
        check(Input.kindOfMotion(Input.SOURCE_MOUSE, Input.TOOL_TYPE_MOUSE, 0) == Input.MOUSE, "a mouse");
        check(Input.kindOfMotion(Input.SOURCE_TOUCHPAD, Input.TOOL_TYPE_FINGER, 0) == Input.MOUSE, "a trackpad is a pointer, not touch");
        check(Input.kindOfMotion(Input.SOURCE_MOUSE_RELATIVE, 0, 0) == Input.MOUSE, "a captured mouse");
        check(Input.kindOfMotion(Input.SOURCE_TOUCHSCREEN, Input.TOOL_TYPE_FINGER, 0) == Input.TOUCH, "a finger");
        check(Input.kindOfMotion(Input.SOURCE_STYLUS, Input.TOOL_TYPE_STYLUS, 0) == Input.TOUCH, "a pen");
        check(Input.kindOfMotion(Input.SOURCE_JOYSTICK, 0, 0.2f) == Input.NONE, "a stick drifting tells nothing");
        check(Input.kindOfMotion(Input.SOURCE_JOYSTICK, 0, -0.8f) == Input.PAD, "a stick pushed is the pad");
        Input.kind = Input.PAD;
        int c0 = Input.changes;
        check(!Input.seen(Input.NONE) && !Input.seen(Input.PAD) && Input.changes == c0, "the same kind, or none, changes nothing");
        check(Input.seen(Input.KEYS) && Input.kind == Input.KEYS && Input.changes == c0 + 1, "a keyboard's key: KEYS");
        check(Input.seen(Input.PAD) && Input.kind == Input.PAD, "the next pad press: PAD again");

        // ---- triggers ----
        Input.Trigger l = new Input.Trigger(Input.KEYCODE_BUTTON_L2);
        int[] seq = { 0, 0, 0, 1, 0, 0, -1, 0 };
        float[] vals = { 0.1f, 0.3f, 0.49f, 0.5f, 0.9f, 0.31f, 0.3f, 0.1f };
        boolean ok = true;
        for (int i = 0; i < vals.length; i++) ok &= l.update(7, vals[i]) == seq[i];
        check(ok, "a trigger: pressed at half way, let go under 0.3, no flicker between");
        Input.Trigger r = new Input.Trigger(Input.KEYCODE_BUTTON_R2);
        r.keyed(9);
        check(r.update(9, 1f) == 0 && r.update(9, 0f) == 0, "a controller that sends R2 as a key: its axis is ignored (never twice)");
        check(r.update(4, 1f) == 1, "another controller's axis still counts");
        check(Input.trigger(0.2f, 0.7f) == 0.7f, "brake or ltrigger, whichever the pad uses");

        // ---- the wheel ----
        Input.Wheel w = new Input.Wheel();
        check(w.steps(-1f) == -1 && w.steps(1f) == 1, "a notch is a step, each way");
        check(w.steps(0.4f) == 0 && w.steps(0.4f) == 0 && w.steps(0.4f) == 1, "a trackpad's fractions add up to a step");
        check(w.steps(-0.5f) == 0 && w.acc == -0.5f, "a turn the other way starts from nothing");
        check(w.steps(20f) == Input.WHEEL_MAX, "a fling is a few steps at most");
        check(Input.along(-1f, 0f) == 1f && Input.along(1f, 0f) == -1f && Input.along(0, 1f) == 1f, "down and right are on");

        System.out.println("InputTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private InputTest() { }
}
