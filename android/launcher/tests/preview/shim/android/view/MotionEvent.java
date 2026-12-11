// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders, the allocation check, and the focus
// check's taps).
package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_HOVER_MOVE = 7, ACTION_SCROLL = 8,
        ACTION_HOVER_ENTER = 9, ACTION_HOVER_EXIT = 10;
    public static final int AXIS_X = 0, AXIS_Y = 1, AXIS_VSCROLL = 9, AXIS_HSCROLL = 10, AXIS_HAT_X = 15, AXIS_HAT_Y = 16,
        AXIS_LTRIGGER = 17, AXIS_RTRIGGER = 18, AXIS_GAS = 22, AXIS_BRAKE = 23;
    public static final int BUTTON_PRIMARY = 1, BUTTON_SECONDARY = 2, TOOL_TYPE_FINGER = 1, TOOL_TYPE_MOUSE = 3;
    private final int action, source, tool, buttons, device;
    private final float x, y;
    private final float[] axes = new float[48];
    public MotionEvent() { this(ACTION_DOWN, 0, 0); }
    /** (host only: a finger on the touch screen at x, y) */
    public MotionEvent(int action, float x, float y) { this(action, x, y, 0x1002, TOOL_TYPE_FINGER, 0, 1); }
    /** (host only: a pointer of a source and tool, the buttons it holds; device: its device's id) */
    public MotionEvent(int action, float x, float y, int source, int tool, int buttons, int device) {
        this.action = action; this.x = x; this.y = y; this.source = source; this.tool = tool; this.buttons = buttons; this.device = device;
    }
    /** (host only: an axis's value, as a wheel, a stick or a trigger sets it) */
    public MotionEvent axis(int a, float v) { axes[a] = v; return this; }
    public float getX() { return x; }
    public float getY() { return y; }
    public int getActionMasked() { return action; }
    public int getSource() { return source; }
    public int getToolType(int pointer) { return tool; }
    public int getButtonState() { return buttons; }
    public int getDeviceId() { return device; }
    public float getAxisValue(int a) { return axes[a]; }
}
