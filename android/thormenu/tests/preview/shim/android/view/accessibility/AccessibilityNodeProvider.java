// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java).
package android.view.accessibility;
public abstract class AccessibilityNodeProvider {
    public static final int HOST_VIEW_ID = -1;
    public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) { return null; }
    public boolean performAction(int id, int action, android.os.Bundle args) { return false; }
    public AccessibilityNodeInfo findFocus(int focus) { return null; }
}
