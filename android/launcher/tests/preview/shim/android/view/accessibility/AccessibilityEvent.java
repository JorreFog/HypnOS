// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
// (the event's source is kept for the checks: hostView, hostVirtualId)
package android.view.accessibility;
public class AccessibilityEvent {
    public static final int TYPE_VIEW_CLICKED = 1, TYPE_VIEW_LONG_CLICKED = 2, TYPE_VIEW_SELECTED = 4, TYPE_VIEW_FOCUSED = 8,
        TYPE_VIEW_TEXT_CHANGED = 16, TYPE_WINDOW_STATE_CHANGED = 32, TYPE_VIEW_HOVER_ENTER = 128, TYPE_VIEW_HOVER_EXIT = 256,
        TYPE_WINDOW_CONTENT_CHANGED = 2048, TYPE_VIEW_SCROLLED = 4096, TYPE_ANNOUNCEMENT = 16384,
        TYPE_VIEW_ACCESSIBILITY_FOCUSED = 32768, TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED = 65536;
    public static final int CONTENT_CHANGE_TYPE_UNDEFINED = 0, CONTENT_CHANGE_TYPE_SUBTREE = 1, CONTENT_CHANGE_TYPE_TEXT = 2,
        CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION = 4, CONTENT_CHANGE_TYPE_PANE_TITLE = 8, CONTENT_CHANGE_TYPE_PANE_APPEARED = 16,
        CONTENT_CHANGE_TYPE_PANE_DISAPPEARED = 32, CONTENT_CHANGE_TYPE_STATE_DESCRIPTION = 64;
    private int type, changes, itemCount = -1, fromIndex = -1, toIndex = -1;
    private final java.util.List<CharSequence> text = new java.util.ArrayList<>();
    private CharSequence className, packageName, description;
    public android.view.View hostView;
    public int hostVirtualId = -1;
    public AccessibilityEvent() {}
    public AccessibilityEvent(int type) { this.type = type; }
    public int getEventType() { return type; }
    public void setEventType(int t) { type = t; }
    public void setSource(android.view.View v) { setSource(v, -1); }
    public void setSource(android.view.View v, int virtualId) { hostView = v; hostVirtualId = virtualId; }
    public java.util.List<CharSequence> getText() { return text; }
    public void setClassName(CharSequence c) { className = c; }
    public CharSequence getClassName() { return className; }
    public void setPackageName(CharSequence p) { packageName = p; }
    public CharSequence getPackageName() { return packageName; }
    public void setContentDescription(CharSequence d) { description = d; }
    public CharSequence getContentDescription() { return description; }
    public void setContentChangeTypes(int c) { changes = c; }
    public int getContentChangeTypes() { return changes; }
    public void setItemCount(int n) { itemCount = n; }
    public int getItemCount() { return itemCount; }
    public void setFromIndex(int i) { fromIndex = i; }
    public int getFromIndex() { return fromIndex; }
    public void setToIndex(int i) { toIndex = i; }
    public int getToIndex() { return toIndex; }
    @Override public String toString() { return "event " + type + " node " + hostVirtualId + " " + text; }
}
