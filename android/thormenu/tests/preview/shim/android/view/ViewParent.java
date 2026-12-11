// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java).
package android.view;
public interface ViewParent {
    boolean requestSendAccessibilityEvent(View child, android.view.accessibility.AccessibilityEvent e);
}
