// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView, drawn with
// Java2D, so MenuView.onDraw runs unchanged on the host (the preview renders and the allocation check), and for the
// input checks (tests/preview Inputs.java): a key from a controller, a keyboard (Shift, Ctrl) or no device at all.
package android.view;
public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    public static final int KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22,
        KEYCODE_DPAD_CENTER = 23, KEYCODE_ENTER = 66, KEYCODE_BACK = 4, KEYCODE_ESCAPE = 111,
        KEYCODE_BUTTON_A = 96, KEYCODE_BUTTON_B = 97, KEYCODE_BUTTON_X = 99, KEYCODE_BUTTON_Y = 100,
        KEYCODE_BUTTON_L1 = 102, KEYCODE_BUTTON_R1 = 103, KEYCODE_BUTTON_L2 = 104, KEYCODE_BUTTON_R2 = 105,
        KEYCODE_BUTTON_MODE = 110, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_NUMPAD_ENTER = 160,
        KEYCODE_PAGE_UP = 92, KEYCODE_PAGE_DOWN = 93, KEYCODE_MOVE_HOME = 122, KEYCODE_MOVE_END = 123,
        KEYCODE_FORWARD_DEL = 112, KEYCODE_VOLUME_UP = 24, KEYCODE_A = 29;
    public static final int META_SHIFT_ON = 0x1, META_CTRL_ON = 0x1000;
    /** (host) the sources a key comes with: the Thor's pad (keyboard | gamepad bits), a USB keyboard with arrows */
    public static final int SOURCE_PAD = 0x501, SOURCE_KEYS = 0x301;
    private final int action, code, repeat, source, device, meta;
    public KeyEvent(int action, int code) { this(action, code, 0); }
    /** a held key's repeats: repeat > 0 (from the Thor's pad) */
    public KeyEvent(int action, int code, int repeat) { this(action, code, repeat, SOURCE_PAD, 1, 0); }
    /** (host) a key from a device with this source (InputDevice's), a device id (-1: none), meta (Shift, Ctrl) */
    public KeyEvent(int action, int code, int repeat, int source, int device, int meta) {
        this.action = action; this.code = code; this.repeat = repeat; this.source = source; this.device = device; this.meta = meta;
    }
    public int getAction() { return action; }
    public int getRepeatCount() { return repeat; }
    public int getKeyCode() { return code; }
    public int getSource() { return source; }
    public int getDeviceId() { return device; }
    public boolean isShiftPressed() { return (meta & META_SHIFT_ON) != 0; }
    public boolean isCtrlPressed() { return (meta & META_CTRL_ON) != 0; }
}
