// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.view;
public interface ViewParent {
    boolean requestSendAccessibilityEvent(View child, android.view.accessibility.AccessibilityEvent event);
}
