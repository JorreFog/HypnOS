// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java). The constants are the platform's.
package android.view.accessibility;
public class AccessibilityEvent {
    public static final int TYPE_VIEW_CLICKED = 1, TYPE_VIEW_SELECTED = 4, TYPE_VIEW_FOCUSED = 8,
        TYPE_WINDOW_STATE_CHANGED = 32, TYPE_VIEW_HOVER_ENTER = 128, TYPE_VIEW_HOVER_EXIT = 256,
        TYPE_WINDOW_CONTENT_CHANGED = 2048, TYPE_VIEW_SCROLLED = 4096, TYPE_VIEW_ACCESSIBILITY_FOCUSED = 32768,
        TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED = 65536;
    public static final int CONTENT_CHANGE_TYPE_SUBTREE = 1, CONTENT_CHANGE_TYPE_TEXT = 2,
        CONTENT_CHANGE_TYPE_PANE_TITLE = 8, CONTENT_CHANGE_TYPE_STATE_DESCRIPTION = 64,
        CONTENT_CHANGE_TYPE_CHECKED = 8192;
    private int type, changes, source = Integer.MIN_VALUE;
    private CharSequence className, packageName, contentDescription;
    private boolean enabled = true, checked;
    private final java.util.List<CharSequence> text = new java.util.ArrayList<>();
    public AccessibilityEvent() { }
    public AccessibilityEvent(int type) { this.type = type; }
    public int getEventType() { return type; }
    public void setEventType(int t) { type = t; }
    public void setSource(android.view.View v) { source = -1; }
    public void setSource(android.view.View v, int id) { source = id; }
    /** (host) the virtual node it is about; -1 the view itself */
    public int hostSource() { return source; }
    public void setContentChangeTypes(int c) { changes = c; }
    public int getContentChangeTypes() { return changes; }
    public void setClassName(CharSequence c) { className = c; }
    public CharSequence getClassName() { return className; }
    public void setPackageName(CharSequence p) { packageName = p; }
    public CharSequence getPackageName() { return packageName; }
    public void setContentDescription(CharSequence d) { contentDescription = d; }
    public CharSequence getContentDescription() { return contentDescription; }
    public void setEnabled(boolean e) { enabled = e; }
    public boolean isEnabled() { return enabled; }
    public void setChecked(boolean c) { checked = c; }
    public boolean isChecked() { return checked; }
    public java.util.List<CharSequence> getText() { return text; }
    @Override public String toString() { return "event " + type + " on " + source + " " + text + " changes " + changes; }
}
