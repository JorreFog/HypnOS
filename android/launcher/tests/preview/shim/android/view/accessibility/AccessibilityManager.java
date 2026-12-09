// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
// The services' switches are the host's to set (a check turns TalkBack "on" with enabled and touchExploration).
package android.view.accessibility;
public final class AccessibilityManager {
    public static boolean enabled, touchExploration;
    /** (host only: what a View's Context hands out) */
    public static final AccessibilityManager HOST = new AccessibilityManager();
    public boolean isEnabled() { return enabled; }
    public boolean isTouchExplorationEnabled() { return enabled && touchExploration; }
}
