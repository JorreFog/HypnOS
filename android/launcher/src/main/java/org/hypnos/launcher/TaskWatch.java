package org.hypnos.launcher;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

/**
 * The system telling the launcher its tasks changed, instead of the Running tab asking every few seconds: a listener
 * on ActivityTaskManager's task stack (ITaskStackListener: a task created, removed, moved to the front, its label or
 * picture changed, an activity started or finished in it). Every one of its calls is a one-way notification, so this
 * is a plain Binder that answers any of them by posting changed() on the main thread, once for a burst (a game's start
 * is a dozen calls in a few hundred milliseconds: SETTLE_MS after the last one, one list).
 *
 * Hidden API, reached by reflection (as Switcher's recents): ITaskStackListener.Stub.asInterface wraps this Binder in
 * the interface's own proxy, which IActivityTaskManager.registerTaskStackListener takes; the system calls back into
 * onTransact. It needs MANAGE_ACTIVITY_TASKS (the manifest; a signature permission the platform key grants). When the
 * calls aren't there (another Android, a sideloaded copy without the permission) start() says false and the Running
 * tab keeps its poll (TaskRules.pollDelay).
 */
final class TaskWatch extends Binder {
    private static final String TAG = "HypnosTaskWatch";	// (not shown: a name for the system, a log or a check)
    private static final String DESCRIPTOR = "android.app.ITaskStackListener";	// (not shown: an interface's name)
    /** quiet after the last call before the list is made (ms) */
    static final long SETTLE_MS = 300;

    private final Runnable settled;
    private Object listener, service;
    private volatile boolean on, wanted;

    /** changed: run on the main thread a moment after the system's tasks changed (a burst once) */
    TaskWatch(Runnable changed) {
        this.settled = () -> { if (on) changed.run(); };
    }

    /** listens; false when the system won't tell (the poll goes on then) */
    boolean start() {
        if (on) return true;
        try {
            Class<?> stub = Class.forName("android.app.ITaskStackListener$Stub");
            listener = stub.getMethod("asInterface", IBinder.class).invoke(null, this);
            service = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Class.forName("android.app.IActivityTaskManager")
                    .getMethod("registerTaskStackListener", Class.forName("android.app.ITaskStackListener")).invoke(service, listener);
            on = true;
            Log.i(TAG, "task stack listener on: the Running tab is told, no poll");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "no task stack listener, the Running tab polls: " + e);
            on = false;
        }
        return on;
    }

    /**
     * Whether anyone looks at the list now (BottomActivity: the Running tab shown, the screen resumed): while not, the
     * system's calls wake nothing (TaskRules.wakes); the list is made as the tab opens
     */
    void want(boolean w) { wanted = w; if (!w) Core.ui.removeCallbacks(settled); }

    /** whether the system tells this one of its tasks' changes */
    boolean listening() { return on; }

    void stop() {
        if (!on) return;
        on = false;
        Core.ui.removeCallbacks(settled);
        try {
            Class.forName("android.app.IActivityTaskManager")
                    .getMethod("unregisterTaskStackListener", Class.forName("android.app.ITaskStackListener")).invoke(service, listener);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "unregister: " + e);
        }
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
        if (code == INTERFACE_TRANSACTION) {
            if (reply != null) reply.writeString(DESCRIPTOR);
            return true;
        }
        if (code >= FIRST_CALL_TRANSACTION && code <= LAST_CALL_TRANSACTION) {
            // (any of the listener's calls: the tasks, or one of them, changed; the arguments aren't needed)
            if (TaskRules.wakes(on, wanted)) {
                Core.ui.removeCallbacks(settled);
                Core.ui.postDelayed(settled, SETTLE_MS);
            }
            return true;
        }
        return false;
    }
}
