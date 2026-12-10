package android.app;

public class Activity extends android.content.Context {
    /** the keys dispatched to this activity, as "down 4", "up 4" (HiddenApiTest: BackKey) */
    public final java.util.List<String> keys = new java.util.ArrayList<>();
    public final java.util.List<android.window.OnBackInvokedCallback> backs = new java.util.ArrayList<>();
    private final android.window.OnBackInvokedDispatcher dispatcher = new android.window.OnBackInvokedDispatcher() {
        @Override public void registerOnBackInvokedCallback(int priority, android.window.OnBackInvokedCallback c) { backs.add(c); }
        @Override public void unregisterOnBackInvokedCallback(android.window.OnBackInvokedCallback c) { backs.remove(c); }
    };
    public android.window.OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return dispatcher; }
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        keys.add((e.getAction() == android.view.KeyEvent.ACTION_DOWN ? "down " : "up ") + e.getKeyCode());
        return true;
    }
}
