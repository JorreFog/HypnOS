// Host stand-in (tests/hud only, never packaged): just enough of the Android class for HudView's node (what the strip
// says to the accessibility services).
package android.view.accessibility;
public class AccessibilityNodeInfo {
    private CharSequence text, className;
    public void setText(CharSequence t) { text = t; }
    public CharSequence getText() { return text; }
    public void setClassName(CharSequence c) { className = c; }
    public CharSequence getClassName() { return className; }
}
