// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
// The services' switches are the host's to set (a check turns TalkBack "on" with enabled and touchExploration, and the
// system's "High contrast text" with highTextContrast).
package android.view.accessibility;
public final class AccessibilityManager {
    public static boolean enabled, touchExploration, highTextContrast;
    /** (host only: what a View's Context hands out) */
    public static final AccessibilityManager HOST = new AccessibilityManager();
    public boolean isEnabled() { return enabled; }
    public boolean isTouchExplorationEnabled() { return enabled && touchExploration; }
    /** (hidden on a device: Lang.highTextContrast reaches it by reflection, as it does here) */
    public boolean isHighTextContrastEnabled() { return highTextContrast; }
}
