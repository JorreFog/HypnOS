package android.view;

public class KeyEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, KEYCODE_BACK = 4;
    private final int action, code;
    public KeyEvent(long down, long when, int action, int code, int repeat) { this.action = action; this.code = code; }
    public final int getAction() { return action; }
    public final int getKeyCode() { return code; }
}
