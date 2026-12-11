package org.hypnos.launcher;

/**
 * Every way a person gives the launcher input, brought to the pad's actions: a USB or Bluetooth keyboard, a mouse or a
 * trackpad, other gamepads (Xbox, PlayStation and Switch layouts, through Android's standard KEYCODE_BUTTON_* and
 * axes), and touch. Plain Java (Android's key codes, meta bits, sources and axes as ints: android.view.KeyEvent's,
 * MotionEvent's and InputDevice's values), so the host checks every mapping (tests/java InputTest) and both screens
 * share one table (docs/gaming-lineage/launcher.md, Input).
 *
 * What it gives:
 *  - pad(code, meta, rtl): a keyboard's key as the pad key that does the same (Space and Enter are A, Esc is B, Tab and
 *    Shift+Tab the next and the one before, Ctrl+Tab and Ctrl+Shift+Tab the next and previous tab as R1 and L1, Page Up
 *    and Page Down a screen back and on as L2 and R2, Shift+F10 the focused item's options as X, Ctrl+D a favourite as Y,
 *    F6 the other screen as Select, Ctrl+S a shelf's sort and filter as L3, Ctrl+R the game played last as R3). Call it only where no text field has the focus: a field needs its keys.
 *  - kind: the last kind of input (PAD, KEYS, MOUSE, TOUCH), for the hint bars (keyboard keys or nothing instead of the
 *    pad's glyphs while a keyboard or a mouse is in use, the pad's again on its next press).
 *  - Trigger: an analog trigger (AXIS_LTRIGGER, AXIS_BRAKE...) as L2 or R2 with a threshold and hysteresis, unless the
 *    controller also sends L2 and R2 as keys (a PlayStation pad does both: never twice).
 *  - Wheel: a mouse wheel's notches and a trackpad's two-finger scroll as steps (one notch, one step).
 *  - typed(): the letter a key typed (type to jump to a game).
 *
 * The left stick and the hat are not here: Android turns them into D-pad keys with repeat for a view that doesn't take
 * them (ViewRootImpl's SyntheticJoystickHandler), so the views leave joystick motion other than the triggers alone.
 */
final class Input {
    // ---- the kinds of input ----
    static final int NONE = -1, PAD = 0, KEYS = 1, MOUSE = 2, TOUCH = 3;

    /** the last kind of input seen (main thread); the hint bars follow it */
    static int kind = PAD;
    /** how many times kind changed (a view that drew its hints for another count fades them over) */
    static int changes;

    /** k seen (NONE: nothing that tells): true if the kind changed */
    static boolean seen(int k) {
        if (k == NONE || k == kind) return false;
        kind = k;
        changes++;
        return true;
    }

    // ---- Android's values (android.view.KeyEvent, MotionEvent, InputDevice) ----
    static final int KEYCODE_HOME = 3, KEYCODE_BACK = 4, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21,
            KEYCODE_DPAD_RIGHT = 22, KEYCODE_DPAD_CENTER = 23, KEYCODE_VOLUME_UP = 24, KEYCODE_VOLUME_DOWN = 25,
            KEYCODE_POWER = 26, KEYCODE_D = 32, KEYCODE_R = 46, KEYCODE_S = 47, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_ENTER = 66, KEYCODE_MENU = 82,
            KEYCODE_PAGE_UP = 92, KEYCODE_PAGE_DOWN = 93, KEYCODE_BUTTON_A = 96, KEYCODE_BUTTON_B = 97,
            KEYCODE_BUTTON_X = 99, KEYCODE_BUTTON_Y = 100, KEYCODE_BUTTON_L1 = 102, KEYCODE_BUTTON_R1 = 103,
            KEYCODE_BUTTON_L2 = 104, KEYCODE_BUTTON_R2 = 105, KEYCODE_BUTTON_THUMBL = 106, KEYCODE_BUTTON_THUMBR = 107, KEYCODE_BUTTON_START = 108, KEYCODE_BUTTON_SELECT = 109,
            KEYCODE_BUTTON_MODE = 110, KEYCODE_ESCAPE = 111, KEYCODE_MOVE_HOME = 122, KEYCODE_MOVE_END = 123,
            KEYCODE_F6 = 136, KEYCODE_F10 = 140, KEYCODE_NUMPAD_ENTER = 160, KEYCODE_BUTTON_1 = 188, KEYCODE_BUTTON_16 = 203;
    static final int META_SHIFT_ON = 0x1, META_ALT_ON = 0x2, META_CTRL_ON = 0x1000, META_META_ON = 0x10000;
    static final int SOURCE_CLASS_POINTER = 0x2, SOURCE_KEYBOARD = 0x101, SOURCE_DPAD = 0x201, SOURCE_GAMEPAD = 0x401,
            SOURCE_TOUCHSCREEN = 0x1002, SOURCE_MOUSE = 0x2002, SOURCE_STYLUS = 0x4002, SOURCE_TRACKBALL = 0x10004,
            SOURCE_MOUSE_RELATIVE = 0x20004, SOURCE_TOUCHPAD = 0x100008, SOURCE_JOYSTICK = 0x1000010;
    static final int TOOL_TYPE_FINGER = 1, TOOL_TYPE_STYLUS = 2, TOOL_TYPE_MOUSE = 3;
    static final int ACTION_SCROLL = 8, BUTTON_PRIMARY = 1, BUTTON_SECONDARY = 2, BUTTON_TERTIARY = 4;
    static final int AXIS_VSCROLL = 9, AXIS_HSCROLL = 10, AXIS_LTRIGGER = 17, AXIS_RTRIGGER = 18, AXIS_GAS = 22, AXIS_BRAKE = 23;

    private static boolean has(int source, int s) { return (source & s) == s; }

    /** android.view.KeyEvent.isGamepadButton */
    static boolean gamepadButton(int code) {
        return code >= KEYCODE_BUTTON_A && code <= KEYCODE_BUTTON_MODE || code >= KEYCODE_BUTTON_1 && code <= KEYCODE_BUTTON_16;
    }

    /**
     * A key that acts once per press, whose held repeats are dropped (Keys.repeat): the pad's buttons, the D-pad's
     * centre, and a keyboard's that do what they do (Enter and the keypad's, Esc, the menu key). Before, a held Enter
     * pressed a game page's pill or an option over and over, and a held menu key opened and shut the options sheet at
     * the key repeat's rate. The arrows, Tab and Page Up and Down repeat: they move.
     */
    static boolean once(int code) {
        return gamepadButton(code) || code == KEYCODE_DPAD_CENTER || code == KEYCODE_ENTER || code == KEYCODE_NUMPAD_ENTER
                || code == KEYCODE_ESCAPE || code == KEYCODE_MENU;
    }

    /**
     * The kind of a key: a gamepad's button, or any key from a gamepad, a joystick or a D-pad device is the pad's; a key
     * from a full keyboard (alphabetic: InputDevice.KEYBOARD_TYPE_ALPHABETIC) a keyboard's. The rest tells nothing
     * (NONE): the Thor's volume and power keys (a gpio keyboard that isn't alphabetic), Home and Back from the system.
     */
    static int kindOfKey(int code, int source, boolean alphabetic) {
        if (gamepadButton(code) || has(source, SOURCE_GAMEPAD) || has(source, SOURCE_JOYSTICK) || has(source, SOURCE_DPAD)) return PAD;
        if (code == KEYCODE_HOME || code == KEYCODE_BACK || code == KEYCODE_POWER || code == KEYCODE_VOLUME_UP || code == KEYCODE_VOLUME_DOWN)
            return NONE;
        return has(source, SOURCE_KEYBOARD) && alphabetic ? KEYS : NONE;
    }

    /**
     * The kind of a motion: a mouse's or a trackpad's pointer (by its tool or its source) MOUSE, a finger or a pen on a
     * screen TOUCH, a joystick's motion PAD when it moved past half way (a stick at rest drifts: no hint swap for that).
     */
    static int kindOfMotion(int source, int toolType, float travel) {
        if (has(source, SOURCE_JOYSTICK)) return Math.abs(travel) >= 0.5f ? PAD : NONE;
        if (toolType == TOOL_TYPE_MOUSE || has(source, SOURCE_MOUSE) || has(source, SOURCE_MOUSE_RELATIVE) || has(source, SOURCE_TOUCHPAD)
                || has(source, SOURCE_TRACKBALL)) return MOUSE;
        if (toolType == TOOL_TYPE_FINGER || toolType == TOOL_TYPE_STYLUS || has(source, SOURCE_TOUCHSCREEN) || has(source, SOURCE_STYLUS))
            return TOUCH;
        return NONE;
    }

    /** a joystick's events (the sticks, the hat, the triggers) */
    static boolean joystick(int source) { return has(source, SOURCE_JOYSTICK); }

    /** a pointer's events (mouse, trackpad, touch) */
    static boolean pointer(int source) { return (source & SOURCE_CLASS_POINTER) != 0; }

    // ---- the keyboard's keys as the pad's ----
    private static final int MODS = META_SHIFT_ON | META_ALT_ON | META_CTRL_ON | META_META_ON;

    /**
     * A keyboard's key as the pad's key that does the same, or the key itself. rtl: the screen is mirrored, so the next
     * thing (Tab, Ctrl+Tab, Page Down) is on the screen's left: the views read a key's side as the screen's, as
     * Android's focus search does, and mirror it themselves. Keys with Alt or Meta are the system's and stay as they are.
     */
    static int pad(int code, int meta, boolean rtl) {
        int mods = meta & MODS;
        boolean shift = (mods & META_SHIFT_ON) != 0, ctrl = (mods & META_CTRL_ON) != 0;
        if ((mods & (META_ALT_ON | META_META_ON)) != 0) return code;
        switch (code) {
            case KEYCODE_SPACE: case KEYCODE_NUMPAD_ENTER: return mods == 0 ? (code == KEYCODE_SPACE ? KEYCODE_BUTTON_A : KEYCODE_ENTER) : code;
            case KEYCODE_ESCAPE: return mods == 0 ? KEYCODE_BUTTON_B : code;
            case KEYCODE_TAB:
                if (ctrl) return shift == rtl ? KEYCODE_BUTTON_R1 : KEYCODE_BUTTON_L1;
                return shift == rtl ? KEYCODE_DPAD_RIGHT : KEYCODE_DPAD_LEFT;
            case KEYCODE_PAGE_UP: return mods == 0 ? (rtl ? KEYCODE_BUTTON_R2 : KEYCODE_BUTTON_L2) : code;
            case KEYCODE_PAGE_DOWN: return mods == 0 ? (rtl ? KEYCODE_BUTTON_L2 : KEYCODE_BUTTON_R2) : code;
            case KEYCODE_F10: return mods == META_SHIFT_ON ? KEYCODE_BUTTON_X : code;
            case KEYCODE_D: return mods == META_CTRL_ON ? KEYCODE_BUTTON_Y : code;
            // (Ctrl+S: a shelf's sort and filter as L3; Ctrl+R: the game played last as R3)
            case KEYCODE_S: return mods == META_CTRL_ON ? KEYCODE_BUTTON_THUMBL : code;
            case KEYCODE_R: return mods == META_CTRL_ON ? KEYCODE_BUTTON_THUMBR : code;
            case KEYCODE_F6: return mods == 0 ? KEYCODE_BUTTON_SELECT : code;
            default: return code;
        }
    }

    /**
     * The keyboard's key for a pad key, for the hint bars: one of the K_* names (the words are the screens' own:
     * strings.xml's key_*), or K_NONE where the keyboard has nothing for it.
     */
    static final int K_NONE = 0, K_ENTER = 1, K_ESC = 2, K_SHIFT_F10 = 3, K_CTRL_D = 4, K_MENU = 5, K_CTRL_TAB = 6,
            K_CTRL_SHIFT_TAB = 7, K_PAGE_UP = 8, K_PAGE_DOWN = 9, K_F6 = 10, K_TAB = 11,
            K_CTRL_S = 12, K_CTRL_R = 13;
    static int keyFor(int padCode) {
        switch (padCode) {
            case KEYCODE_BUTTON_A: return K_ENTER;
            case KEYCODE_BUTTON_B: return K_ESC;
            case KEYCODE_BUTTON_X: return K_SHIFT_F10;
            case KEYCODE_BUTTON_Y: return K_CTRL_D;
            case KEYCODE_BUTTON_START: return K_MENU;
            case KEYCODE_BUTTON_L1: return K_CTRL_SHIFT_TAB;
            case KEYCODE_BUTTON_R1: return K_CTRL_TAB;
            case KEYCODE_BUTTON_L2: return K_PAGE_UP;
            case KEYCODE_BUTTON_R2: return K_PAGE_DOWN;
            case KEYCODE_BUTTON_SELECT: return K_F6;
            case KEYCODE_BUTTON_THUMBL: return K_CTRL_S;
            case KEYCODE_BUTTON_THUMBR: return K_CTRL_R;
            default: return K_NONE;
        }
    }

    /**
     * The letter or digit a key typed with no Ctrl, Alt or Meta held (KeyEvent.getUnicodeChar), upper case; 0: none.
     * (Space is A, not a letter.)
     */
    static char typed(int unicode, int meta) {
        if ((meta & (META_CTRL_ON | META_ALT_ON | META_META_ON)) != 0 || unicode <= ' ') return 0;
        char ch = (char) unicode;
        return Character.isLetterOrDigit(ch) ? Character.toUpperCase(ch) : 0;
    }

    // ---- analog triggers as L2 and R2 ----
    /** a trigger pressed from here (of its travel), let go below RELEASE (hysteresis: no flicker at the edge) */
    static final float PRESS = 0.5f, RELEASE = 0.3f;

    /**
     * One analog trigger as a button: update gives +1 when it passes PRESS, -1 when it falls under RELEASE, else 0.
     * A controller that sent the same button as a key (keyed) is left to its keys: nothing from the axis.
     */
    static final class Trigger {
        final int code;	// (KEYCODE_BUTTON_L2 or R2)
        boolean down;
        private int keyedDevice = Integer.MIN_VALUE;
        Trigger(int code) { this.code = code; }

        /** a key came for this trigger from device: that controller's axis is ignored from now on */
        void keyed(int device) { keyedDevice = device; if (down) down = false; }

        int update(int device, float v) {
            if (device == keyedDevice) return 0;
            if (!down && v >= PRESS) { down = true; return 1; }
            if (down && v <= RELEASE) { down = false; return -1; }
            return 0;
        }
    }

    /** the larger of two axes that are the same trigger (AXIS_LTRIGGER and AXIS_BRAKE, AXIS_RTRIGGER and AXIS_GAS) */
    static float trigger(float a, float b) { return Math.max(a, b); }

    // ---- the wheel ----
    /** at most this many steps for one event (a flung trackpad never empties a row in a frame) */
    static final int WHEEL_MAX = 3;

    /**
     * A wheel's or a trackpad's scroll (AXIS_VSCROLL, AXIS_HSCROLL: one notch is 1, a trackpad's fractions add up) as
     * whole steps; a turn the other way starts from nothing.
     */
    static final class Wheel {
        float acc;
        int steps(float delta) {
            if (delta == 0) return 0;
            if (acc != 0 && Math.signum(acc) != Math.signum(delta)) acc = 0;
            acc += delta;
            int n = (int) acc;
            acc -= n;
            return Math.max(-WHEEL_MAX, Math.min(WHEEL_MAX, n));
        }
    }

    /**
     * A wheel event's steps along a row that runs left to right: AXIS_HSCROLL as it is (right is on), AXIS_VSCROLL turned
     * down (towards the person: on) is on as well. Positive: on (the next tile).
     */
    static float along(float vscroll, float hscroll) { return hscroll - vscroll; }

    private Input() { }
}
