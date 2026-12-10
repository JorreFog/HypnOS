package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.List;

/**
 * What a component has registered (a receiver, a display listener, a content observer, component callbacks) or
 * started (a thread), each with what undoes it, so that one close() on destroy undoes them all, the last first.
 * Every register call in ThorMenu goes through one (tests/host Lifecycle checks the sources: each register has its
 * add here, and close undoes each once). Pure Java: no Android type, so the host tests run it as it is.
 */
final class Subs {
    private final List<String> names = new ArrayList<>();
    private final List<Runnable> undo = new ArrayList<>();
    private int undone;

    /** registered: what (for the log and the checks) and how it is undone; returns nothing to keep */
    synchronized void add(String what, Runnable undoIt) {
        names.add(what);
        undo.add(undoIt);
    }

    /** how many are registered now */
    synchronized int open() { return undo.size(); }

    /** how many close() has undone, in all */
    synchronized int undone() { return undone; }

    /** the names of those registered now */
    synchronized List<String> names() { return new ArrayList<>(names); }

    /**
     * Undoes everything, the last registered first; one that throws (the system already dropped it) doesn't stop
     * the rest. Again: nothing more to do.
     */
    void close() {
        final List<Runnable> u;
        synchronized (this) {
            u = new ArrayList<>(undo);
            undo.clear();
            names.clear();
        }
        for (int i = u.size() - 1; i >= 0; i--) {
            try {
                u.get(i).run();
            } catch (RuntimeException e) {
                // (an unregister the system refuses: it was never registered or is gone with its process)
            }
            synchronized (this) { undone++; }
        }
    }
}
