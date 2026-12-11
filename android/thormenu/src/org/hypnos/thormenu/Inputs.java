package org.hypnos.thormenu;

/**
 * Every way a person can drive the menu, as pure rules (docs/gaming-lineage/thormenu.md, "Input"): which kind of input
 * an event came from (the foot's hints follow it), a stick or a hat held in a direction as d-pad presses that repeat,
 * an analog trigger as a button with two thresholds, and the Guide (Home, PS) button of a controller that isn't the
 * Thor's own. No Android calls: the numbers are Android's own (InputDevice, KeyEvent, MotionEvent), copied, so
 * tests/host checks the rules on the JVM; MenuView and KeyHandler feed them the real events.
 */
final class Inputs {
    private Inputs() { }

    /** what the last input came from: the hints at the foot are this kind's (MenuView) */
    static final int PAD = 0, KEYS = 1, POINTER = 2, TOUCH = 3;

    // InputDevice's sources (a source is a class bit and a kind: a test is (s & X) == X)
    static final int SOURCE_KEYBOARD = 0x101, SOURCE_DPAD = 0x201, SOURCE_GAMEPAD = 0x401, SOURCE_TOUCHSCREEN = 0x1002,
        SOURCE_MOUSE = 0x2002, SOURCE_STYLUS = 0x4002, SOURCE_TOUCHPAD = 0x100008, SOURCE_MOUSE_RELATIVE = 0x20004,
        SOURCE_JOYSTICK = 0x1000010, SOURCE_POINTER = 0x2;
    // MotionEvent's tool types
    static final int TOOL_FINGER = 1, TOOL_STYLUS = 2, TOOL_MOUSE = 3;
    /** KeyCharacterMap.VIRTUAL_KEYBOARD: a key no device pressed (the back gesture, an injected key) */
    static final int VIRTUAL = -1;
    static final int KEYCODE_BUTTON_MODE = 110;
    /** the Thor's own controller's input descriptor (AynParts' DisplayUtils.CONTROLLER_DESCRIPTOR, hardware/ayn) */
    static final String THOR_PAD = "90dfbbe0bbbab74642c53cae4ae0aa640d40ec21";

    static boolean has(int source, int s) { return (source & s) == s; }

    /** KeyEvent.isGamepadButton's codes: BUTTON_A..BUTTON_MODE and BUTTON_1..BUTTON_16 */
    static boolean gamepadButton(int code) { return (code >= 96 && code <= 110) || (code >= 188 && code <= 203); }

    /**
     * The kind of input a key came from, or -1 (a key no device pressed: the kind stays as it was). A controller's
     * keys (its d-pad too) carry the gamepad source; a keyboard's arrows carry the d-pad source but not the gamepad's.
     */
    static int ofKey(int code, int source, int deviceId) {
        if (deviceId == VIRTUAL) return -1;
        if (gamepadButton(code) || has(source, SOURCE_GAMEPAD) || has(source, SOURCE_JOYSTICK)) return PAD;
        return KEYS;
    }

    /** the kind of input a pointer event came from: a finger on a touch screen, else a mouse, touchpad or pen */
    static int ofPointer(int source, int toolType) {
        if (toolType == TOOL_FINGER && has(source, SOURCE_TOUCHSCREEN)) return TOUCH;
        if (toolType == TOOL_MOUSE || has(source, SOURCE_MOUSE) || has(source, SOURCE_TOUCHPAD) || has(source, SOURCE_MOUSE_RELATIVE)) return POINTER;
        return toolType == TOOL_STYLUS ? POINTER : TOUCH;
    }

    // ---- a held direction ------------------------------------------------------------------------------------------
    /** the d-pad's key codes (what a direction becomes) */
    static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22;
    /** a stick counts as pushed past this, and let go under RELEASE (no chatter at the edge) */
    static final float PRESS = 0.5f, RELEASE = 0.35f;
    /** Android's key repeat (ViewConfiguration: the timeout, then the delay), as a held d-pad repeats */
    static final long REPEAT_FIRST_MS = 400, REPEAT_MS = 50;

    /** the timer a held direction repeats on (MenuView: the view's postDelayed; the tests: a clock by hand) */
    interface Timer {
        void schedule(Runnable r, long ms);
        void cancel(Runnable r);
    }

    /** a direction pressed (repeat 0) or repeated (1, 2, ...) */
    interface Steps { void step(int code, int repeat); }

    /**
     * A stick or a hat as the d-pad: pushed past PRESS on its stronger axis it is that direction pressed once, and
     * while it stays there it repeats as a held d-pad does; under RELEASE (or turned to another direction) it lets go.
     * Y grows downward (Android's axes).
     */
    static final class Stick {
        private final Timer timer;
        private final Steps out;
        private int held;               // the direction's key code, 0: none
        private int repeats;
        private final Runnable repeat = this::repeat;

        Stick(Timer timer, Steps out) { this.timer = timer; this.out = out; }

        /** the axes now; returns the direction held after it (0: none) */
        int move(float x, float y) {
            final float m = Math.max(Math.abs(x), Math.abs(y));
            int dir = m > (held == 0 ? PRESS : RELEASE) ? direction(x, y) : 0;
            // (held: turning to another direction takes a full push past PRESS; until then the held one stays)
            if (held != 0 && dir != 0 && dir != held && m <= PRESS) dir = held;
            if (dir == held) return held;
            timer.cancel(repeat);
            held = dir;
            repeats = 0;
            if (dir != 0) {
                out.step(dir, 0);
                timer.schedule(repeat, REPEAT_FIRST_MS);
            }
            return held;
        }

        private static int direction(float x, float y) {
            return Math.abs(y) >= Math.abs(x) ? (y < 0 ? UP : DOWN) : (x < 0 ? LEFT : RIGHT);
        }

        /** let go (the menu closed, the focus lost) */
        void reset() { timer.cancel(repeat); held = 0; repeats = 0; }

        int held() { return held; }

        private void repeat() {
            if (held == 0) return;
            out.step(held, ++repeats);
            timer.schedule(repeat, REPEAT_MS);
        }
    }

    /**
     * An analog trigger (L2, R2: 0..1) as a button: pressed past PRESS, let go under RELEASE_TRIGGER. Returns +1 on the
     * press, -1 on the release, 0 otherwise.
     */
    static final class Trigger {
        static final float RELEASE_TRIGGER = 0.3f;
        private boolean down;
        int move(float v) {
            if (!down && v > PRESS) { down = true; return 1; }
            if (down && v < RELEASE_TRIGGER) { down = false; return -1; }
            return 0;
        }
        boolean down() { return down; }
        void reset() { down = false; }
    }

    /**
     * A controller's Guide, PS or Home button (Android's generic and vendor layouts give it as KEYCODE_BUTTON_MODE)
     * opens the menu as the Thor key does, from a controller plugged in or paired (external) that isn't the Thor's own
     * pad (its descriptor: THOR_PAD). KeyHandler sees it in system_server before any window.
     */
    static boolean isGuide(int code, int source, boolean external, String descriptor) {
        return code == KEYCODE_BUTTON_MODE && external && (has(source, SOURCE_GAMEPAD) || has(source, SOURCE_JOYSTICK))
            && !THOR_PAD.equals(descriptor);
    }
}
