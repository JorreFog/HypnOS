// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.view.accessibility;
public abstract class AccessibilityNodeProvider {
    public static final int HOST_VIEW_ID = -1;
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) { return null; }
    public boolean performAction(int virtualViewId, int action, android.os.Bundle arguments) { return false; }
    public AccessibilityNodeInfo findFocus(int focus) { return null; }
}
