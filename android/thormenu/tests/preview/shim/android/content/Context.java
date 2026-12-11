// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView, drawn with
// Java2D, so MenuView.onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.content;
public class Context {
    private final android.content.res.Resources res;
    /** (host) the accessibility services: off unless a check turns them on */
    public final android.view.accessibility.AccessibilityManager a11y = new android.view.accessibility.AccessibilityManager();
    public Context(float density) { res = new android.content.res.Resources(density); }
    /** (host) a font scale (Settings > Display > Font size): 0.85 to 2 */
    public Context(float density, float fontScale) { this(density); res.getConfiguration().fontScale = fontScale; }
    public android.content.res.Resources getResources() { return res; }
    public String getPackageName() { return "org.hypnos.thormenu"; }
    @SuppressWarnings("unchecked")
    public final <T> T getSystemService(Class<T> c) {
        return c == android.view.accessibility.AccessibilityManager.class ? (T) a11y : null;
    }
}
