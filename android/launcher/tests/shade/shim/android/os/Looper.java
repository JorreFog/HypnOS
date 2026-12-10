package android.os;

import java.util.ArrayList;
import java.util.List;

/** a queue of what was posted to it, run when the test says (drain): one thread, the test's, plays every thread */
public final class Looper {
    private static final Looper MAIN = new Looper();
    final List<Runnable> queue = new ArrayList<>();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return MAIN; }
    /** runs what is queued, and what that queues, until none is left (delays not counted: all are due) */
    public void drain() { while (!queue.isEmpty()) queue.remove(0).run(); }
    public int pending() { return queue.size(); }
}
