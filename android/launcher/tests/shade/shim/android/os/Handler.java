package android.os;

public class Handler {
    private final Looper l;
    public Handler(Looper l) { this.l = l; }
    public final boolean post(Runnable r) { l.queue.add(r); return true; }
    public final boolean postDelayed(Runnable r, long d) { l.queue.add(r); return true; }
    public final void removeCallbacks(Runnable r) { l.queue.removeIf(x -> x == r); }
    public final void removeCallbacksAndMessages(Object token) { l.queue.clear(); }
}
