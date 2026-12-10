// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.view;
public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    public static final int KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22,
        KEYCODE_DPAD_CENTER = 23, KEYCODE_ENTER = 66, KEYCODE_BACK = 4, KEYCODE_ESCAPE = 111, KEYCODE_PAGE_UP = 92,
        KEYCODE_PAGE_DOWN = 93, KEYCODE_BUTTON_A = 96, KEYCODE_BUTTON_B = 97, KEYCODE_BUTTON_X = 99, KEYCODE_BUTTON_Y = 100,
        KEYCODE_BUTTON_L1 = 102, KEYCODE_BUTTON_R1 = 103,
        KEYCODE_BUTTON_L2 = 104, KEYCODE_BUTTON_R2 = 105;
    // (host only: a keyboard's, a mouse's or another pad's key: its source, modifiers, device and the character it types)
    private final int action, code, repeat, meta, device, source, unicode;
    public KeyEvent(int action, int code) { this(action, code, 0); }
    /** (host only: a held key's repeat; from a gamepad) */
    public KeyEvent(int action, int code, int repeat) { this(action, code, repeat, 0, 0, 0x401, 0); }
    /** (host only: a key from a device of a source, with modifiers, and the character it types, 0: none) */
    public KeyEvent(int action, int code, int repeat, int meta, int device, int source, int unicode) {
        this.action = action; this.code = code; this.repeat = repeat; this.meta = meta; this.device = device; this.source = source; this.unicode = unicode;
    }
    /** as Android's (downTime, eventTime, action, code, repeat, metaState, deviceId, scancode, flags, source) */
    public KeyEvent(long downTime, long eventTime, int action, int code, int repeat, int meta, int device, int scan, int flags, int source) {
        this(action, code, repeat, meta, device, source, 0);
    }
    public int getRepeatCount() { return repeat; }
    public int getAction() { return action; }
    public int getKeyCode() { return code; }
    public int getMetaState() { return meta; }
    public int getDeviceId() { return device; }
    public int getSource() { return source; }
    public int getUnicodeChar() { return unicode; }
    public long getDownTime() { return 0; }
    public long getEventTime() { return 0; }
    public int getScanCode() { return 0; }
    public int getFlags() { return 0; }
}
