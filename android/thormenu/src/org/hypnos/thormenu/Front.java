package org.hypnos.thormenu;

/**
 * A value the menu needs the moment it opens, kept fresh off the main thread: the game in front (the activity
 * manager's running tasks) and the display the menu goes on (the display manager's displays). Looking either up is
 * a binder call; done at the Thor key's tap, on the main thread, it stood between the key and the first frame.
 *
 * Instead the value is looked up on the worker whenever what it depends on changes (invalidate() from the task stack
 * callbacks, a display added, removed or changed, the screen state), and open() takes it as it is (now()). Only while
 * a change is not yet looked up again (a tap within a moment of a launch) does now() look it up itself, as before,
 * so a stale value is never used. Pure Java: tests/host measures it with a stand-in that costs what a binder call
 * does (HostTests.front).
 */
final class Front<T> {
    interface Look<T> { T look(); }

    private final Look<T> look;
    private T value;
    private boolean stale = true;
    private long version;
    /** opens served from the kept value, and those that had to look it up on the main thread */
    private int hits, misses;

    Front(Look<T> look) { this.look = look; }

    /** (any thread: a callback) what it depends on changed: looked up again before it is used */
    synchronized void invalidate() { stale = true; version++; }

    /** (worker) looked up again now, if it changed since */
    void refresh() {
        final long v;
        synchronized (this) { if (!stale) return; v = version; }
        final T t = look.look();
        synchronized (this) {
            if (version != v) return; // (changed again meanwhile: the next refresh takes it)
            value = t;
            stale = false;
        }
    }

    /** (main) the value now: as kept when it is fresh, else looked up here and kept */
    T now() {
        final long v;
        synchronized (this) {
            if (!stale) { hits++; return value; }
            misses++;
            v = version;
        }
        final T t = look.look();
        synchronized (this) {
            if (version == v) { value = t; stale = false; }
        }
        return t;
    }

    synchronized boolean fresh() { return !stale; }
    synchronized int hits() { return hits; }
    synchronized int misses() { return misses; }
}
