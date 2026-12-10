package android.os;

public class HandlerThread {
    public static Looper last;
    private final Looper looper = new Looper();
    public HandlerThread(String name) { last = looper; }
    public void start() { }
    public Looper getLooper() { return looper; }
    public boolean quitSafely() { return true; }
}
