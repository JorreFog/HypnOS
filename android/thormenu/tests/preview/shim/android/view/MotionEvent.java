// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView, drawn with
// Java2D, so MenuView.onDraw runs unchanged on the host (the preview renders and the allocation check), and for the
// input checks (tests/preview Inputs.java): a finger, a mouse (its buttons, its wheel, hovering), a touchpad's two
// fingers, a controller's axes.
package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_HOVER_MOVE = 7,
        ACTION_SCROLL = 8, ACTION_HOVER_ENTER = 9, ACTION_HOVER_EXIT = 10;
    public static final int AXIS_X = 0, AXIS_Y = 1, AXIS_VSCROLL = 9, AXIS_HSCROLL = 10, AXIS_HAT_X = 15, AXIS_HAT_Y = 16,
        AXIS_LTRIGGER = 17, AXIS_RTRIGGER = 18, AXIS_GAS = 22, AXIS_BRAKE = 23;
    public static final int BUTTON_PRIMARY = 1, BUTTON_SECONDARY = 2;
    public static final int TOOL_TYPE_FINGER = 1, TOOL_TYPE_STYLUS = 2, TOOL_TYPE_MOUSE = 3;
    public static final int CLASSIFICATION_NONE = 0, CLASSIFICATION_TWO_FINGER_SWIPE = 3;
    /** (host) InputDevice's sources: a touch screen, a mouse, a touchpad (as a pointer), a joystick */
    public static final int SOURCE_TOUCHSCREEN = 0x1002, SOURCE_MOUSE = 0x2002, SOURCE_JOYSTICK = 0x1000010;
    private final int action;
    private final float x, y;
    private int source = SOURCE_TOUCHSCREEN, tool = TOOL_TYPE_FINGER, buttons, classification;
    private final float[] axes = new float[64];
    public MotionEvent() { this(ACTION_DOWN, 0, 0); }
    /** a touch at (x, y) px (the films' taps and drags) */
    public MotionEvent(int action, float x, float y) { this.action = action; this.x = x; this.y = y; axes[AXIS_X] = x; axes[AXIS_Y] = y; }
    /** (host) a mouse's event at (x, y): its buttons (BUTTON_*) held */
    public static MotionEvent mouse(int action, float x, float y, int buttons) {
        final MotionEvent e = new MotionEvent(action, x, y);
        e.source = SOURCE_MOUSE; e.tool = TOOL_TYPE_MOUSE; e.buttons = buttons;
        return e;
    }
    /** (host) a mouse's wheel turned v notches (up positive) with the pointer at (x, y) */
    public static MotionEvent wheel(float x, float y, float v) {
        final MotionEvent e = mouse(ACTION_SCROLL, x, y, 0);
        e.axes[AXIS_VSCROLL] = v;
        return e;
    }
    /** (host) a touchpad's two-finger scroll, as Android 14 gives it: one moving pointer, classified */
    public static MotionEvent twoFingers(int action, float x, float y) {
        final MotionEvent e = mouse(action, x, y, 0);
        e.tool = TOOL_TYPE_FINGER; e.classification = CLASSIFICATION_TWO_FINGER_SWIPE;
        return e;
    }
    /** (host) a controller's axes now: pairs of { axis, value } */
    public static MotionEvent joystick(float... pairs) {
        final MotionEvent e = new MotionEvent(ACTION_MOVE, 0, 0);
        e.source = SOURCE_JOYSTICK; e.tool = 0;
        e.axes[AXIS_X] = 0; e.axes[AXIS_Y] = 0;
        for (int i = 0; i + 1 < pairs.length; i += 2) e.axes[(int) pairs[i]] = pairs[i + 1];
        return e;
    }
    public float getX() { return x; }
    public float getY() { return y; }
    public float getX(int pointer) { return x; }
    public float getY(int pointer) { return y; }
    public int getActionMasked() { return action; }
    public int getAction() { return action; }
    public int getSource() { return source; }
    public int getToolType(int pointer) { return tool; }
    public int getButtonState() { return buttons; }
    public int getClassification() { return classification; }
    public float getAxisValue(int axis) { return axes[axis]; }
}
