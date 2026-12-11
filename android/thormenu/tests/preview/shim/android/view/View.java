// Host stand-in (tests/preview only, never packaged): just enough of the Android class for MenuView, drawn with
// Java2D, so MenuView.onDraw runs unchanged on the host (the preview renders and the allocation check), and for
// MenuNodes (its accessibility tree: tests/preview Nodes.java): the events it sends are kept in `events`.
package android.view;
public class View {
    private int w, h;
    public int invalidations, animationFrames;
    private final android.content.Context context;
    /** (host) the events sent to the parent, and the work posted for later (run by runDelayed) */
    public final java.util.List<android.view.accessibility.AccessibilityEvent> events = new java.util.ArrayList<>();
    public final java.util.List<Runnable> delayed = new java.util.ArrayList<>();
    public int posts;
    private CharSequence paneTitle;
    private final ViewParent parent = (child, e) -> { events.add(e); return true; };
    public View(android.content.Context c) { context = c; }
    public void hostLayout(int w, int h) { final int ow = this.w, oh = this.h; this.w = w; this.h = h; if (w != ow || h != oh) onSizeChanged(w, h, ow, oh); }
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {}
    /** (as Android's, for a view no window holds: MenuView.warm) */
    public void layout(int l, int t, int r, int b) { hostLayout(r - l, b - t); }
    public void draw(android.graphics.Canvas c) { onDraw(c); }
    public final int getWidth() { return w; }
    public final int getHeight() { return h; }
    public final android.content.Context getContext() { return context; }
    public final ViewParent getParent() { return parent; }
    public void getLocationOnScreen(int[] out) { out[0] = 0; out[1] = 0; }
    public void setFocusable(boolean f) {}
    public void setFocusableInTouchMode(boolean f) {}
    public void invalidate() { invalidations++; }
    public void requestLayout() { }
    public void postInvalidateOnAnimation() { animationFrames++; }
    public boolean post(Runnable r) { r.run(); return true; }
    /** (the host never runs delayed work by itself: the preview drives frames by hand; runDelayed runs what is due) */
    public boolean postDelayed(Runnable r, long ms) { posts++; delayed.add(r); return true; }
    public boolean removeCallbacks(Runnable r) { delayed.remove(r); return true; }
    /** (host) the work posted for later runs now */
    public void runDelayed() { java.util.List<Runnable> l = new java.util.ArrayList<>(delayed); delayed.clear(); for (Runnable r : l) r.run(); }
    public boolean dispatchKeyEvent(KeyEvent e) { return false; }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    public boolean dispatchHoverEvent(MotionEvent e) { return false; }
    public boolean onGenericMotionEvent(MotionEvent e) { return false; }
    /** (the default: the window's own arrow) */
    public PointerIcon onResolvePointerIcon(MotionEvent e, int pointerIndex) { return null; }
    protected void onDraw(android.graphics.Canvas c) {}
    public void hostDraw(android.graphics.Canvas c) { onDraw(c); }
    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() { return null; }
    public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        info.setClassName(getAccessibilityClassName());
        info.setPackageName("org.hypnos.thormenu");
        info.setBoundsInParent(new android.graphics.Rect(0, 0, w, h));
        info.setBoundsInScreen(new android.graphics.Rect(0, 0, w, h));
        info.setVisibleToUser(true);
        info.setPaneTitle(paneTitle);
    }
    public void onInitializeAccessibilityEvent(android.view.accessibility.AccessibilityEvent e) {
        e.setSource(this);
        e.setClassName(getAccessibilityClassName());
    }
    public CharSequence getAccessibilityClassName() { return "android.view.View"; }
    public boolean performAccessibilityAction(int action, android.os.Bundle args) { return false; }
    public void setAccessibilityPaneTitle(CharSequence t) {
        if (t == null ? paneTitle == null : t.toString().equals(String.valueOf(paneTitle))) return;
        paneTitle = t;
        android.view.accessibility.AccessibilityEvent e = new android.view.accessibility.AccessibilityEvent(
            android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        e.setContentChangeTypes(android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_TITLE);
        e.getText().add(t);
        events.add(e);
    }
    public CharSequence getAccessibilityPaneTitle() { return paneTitle; }
}
