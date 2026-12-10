// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.view;
public class View {
    public static final int NO_ID = -1, ACCESSIBILITY_LIVE_REGION_NONE = 0, ACCESSIBILITY_LIVE_REGION_POLITE = 1;
    private int w, h;
    public int invalidations, animationFrames;
    private final android.content.Context context;
    public View(android.content.Context c) { context = c; }
    public android.content.Context getContext() { return context; }
    // the words and the direction (Resources.hostLocale switches them; hostConfigurationChanged tells the view, as the
    // framework does for an activity that handles locale|layoutDirection itself)
    public static final int LAYOUT_DIRECTION_LTR = 0, LAYOUT_DIRECTION_RTL = 1;
    public android.content.res.Resources getResources() { return context.getResources(); }
    public int getLayoutDirection() { return getResources().getConfiguration().getLayoutDirection(); }
    protected void onConfigurationChanged(android.content.res.Configuration c) {}
    public void hostConfigurationChanged() { onConfigurationChanged(getResources().getConfiguration()); }
    // (the view taken out of its window: an activity ended, or a view made again in its place)
    protected void onDetachedFromWindow() {}
    public void hostDetach() { onDetachedFromWindow(); }
    // accessibility: the events the view sends are kept in sent (the host's stand-in for the window), the pane title,
    // where the view is on the screen (hostScreenX/Y: the top screen at 0, 0)
    public final java.util.List<android.view.accessibility.AccessibilityEvent> sent = new java.util.ArrayList<>();
    public int hostScreenX, hostScreenY;
    private CharSequence paneTitle, description;
    private final ViewParent parent = (child, event) -> {
        if (!android.view.accessibility.AccessibilityManager.enabled) return false;
        sent.add(event);
        return true;
    };
    public ViewParent getParent() { return parent; }
    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() { return null; }
    public void sendAccessibilityEvent(int type) {
        android.view.accessibility.AccessibilityEvent e = new android.view.accessibility.AccessibilityEvent(type);
        e.setSource(this);
        parent.requestSendAccessibilityEvent(this, e);
    }
    public void setAccessibilityPaneTitle(CharSequence t) {
        if (t == null ? paneTitle == null : t.equals(paneTitle)) return;
        paneTitle = t;
        android.view.accessibility.AccessibilityEvent e = new android.view.accessibility.AccessibilityEvent(
            android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        e.setSource(this);
        e.setContentChangeTypes(android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_TITLE);
        if (t != null) e.getText().add(t);
        parent.requestSendAccessibilityEvent(this, e);
    }
    public CharSequence getAccessibilityPaneTitle() { return paneTitle; }
    public void setContentDescription(CharSequence d) { description = d; }
    public CharSequence getContentDescription() { return description; }
    public void setImportantForAccessibility(int mode) {}
    public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
        android.graphics.Rect r = new android.graphics.Rect();
        r.set(0, 0, w, h);
        info.setBoundsInParent(r);
        r.set(hostScreenX, hostScreenY, hostScreenX + w, hostScreenY + h);
        info.setBoundsInScreen(r);
        info.setClassName(getClass().getName());
        info.setContentDescription(description);
        info.setPaneTitle(paneTitle);
        info.setVisibleToUser(true);
        info.setEnabled(true);
    }
    public boolean performAccessibilityAction(int action, android.os.Bundle args) { return false; }
    public void getLocationOnScreen(int[] out) { out[0] = hostScreenX; out[1] = hostScreenY; }
    public boolean isAttachedToWindow() { return true; }
    public boolean dispatchHoverEvent(MotionEvent e) { return onHoverEvent(e); }
    public boolean onHoverEvent(MotionEvent e) { return false; }
    public void hostLayout(int w, int h) { int ow = this.w, oh = this.h; this.w = w; this.h = h; onSizeChanged(w, h, ow, oh); }
    public final int getWidth() { return w; }
    public final int getHeight() { return h; }
    public void setFocusable(boolean f) {}
    public void setFocusableInTouchMode(boolean f) {}
    public void invalidate() { invalidations++; }
    public void postInvalidateOnAnimation() { animationFrames++; }
    public boolean post(Runnable r) { r.run(); return true; }
    // (delayed runnables: run by hostDraw once the host clock, SystemClock.now, has passed their time; kept in arrays,
    // so posting one allocates nothing, as on a device)
    private final Runnable[] later = new Runnable[64];
    private final long[] laterAt = new long[64];
    private int laterN;
    public boolean postDelayed(Runnable r, long ms) {
        if (laterN == later.length) throw new IllegalStateException("64 runnables waiting");
        later[laterN] = r;
        laterAt[laterN++] = android.os.SystemClock.now + ms * 1_000_000L;
        return true;
    }
    public boolean removeCallbacks(Runnable r) {
        for (int i = laterN - 1; i >= 0; i--) if (later[i] == r) remove(i);
        return true;
    }
    private void remove(int i) {
        System.arraycopy(later, i + 1, later, i, laterN - i - 1);
        System.arraycopy(laterAt, i + 1, laterAt, i, laterN - i - 1);
        later[--laterN] = null;
    }
    /** how many runnables wait (the idle check counts them) */
    public int hostWaiting() { return laterN; }
    /** the delayed runnables due by now (the host's stand-in for the main thread's queue) */
    public void hostRunDue() {
        for (int i = 0; i < laterN; i++) {
            if (laterAt[i] > android.os.SystemClock.now) continue;
            Runnable r = later[i];
            remove(i);
            r.run();
            i = -1;
        }
    }
    public boolean onKeyDown(int code, KeyEvent e) { return false; }
    public boolean onKeyUp(int code, KeyEvent e) { return false; }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    // (a mouse's wheel, a pad's sticks and triggers; the pointer's shape over the view)
    public boolean onGenericMotionEvent(MotionEvent e) { return false; }
    public PointerIcon onResolvePointerIcon(MotionEvent e, int pointerIndex) { return null; }
    protected void onSizeChanged(int w, int h, int ow, int oh) {}
    public void onWindowFocusChanged(boolean hasWindowFocus) {}
    protected void onDraw(android.graphics.Canvas c) {}
    public void hostDraw(android.graphics.Canvas c) { if (laterN > 0) hostRunDue(); onDraw(c); }
}
