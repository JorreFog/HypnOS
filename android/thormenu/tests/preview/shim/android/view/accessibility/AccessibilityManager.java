// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView and MenuNodes,
// so the accessibility tree can be checked on the host (tests/preview Nodes.java).
package android.view.accessibility;
public class AccessibilityManager {
    /** (host) a screen reader on: enabled, and exploring by touch */
    public boolean enabled, touchExploration;
    public boolean isEnabled() { return enabled; }
    public boolean isTouchExplorationEnabled() { return touchExploration; }
}
