package org.hypnos.thormenu;

import android.app.Application;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;

import java.io.File;

/**
 * ThorMenu's process: persistent (android:persistent, a privileged app on /system_ext), started by the system at
 * boot and restarted by it if it dies, so the Thor key always finds it warm: opening the menu never waits for a
 * process to start. It holds the one Menu.
 *
 * Crashes (Crash): the handler for uncaught exceptions is installed first, so a crash anywhere is logged under
 * ThorMenuCrash and counted. After two in a minute this start is in safe mode (Menu.safe): only the essentials, and
 * the menu says so. A Menu that can't even be made in safe mode leaves the process idle (alive, so the system doesn't
 * start it again and again), with one line in the log; HypnOS settings still open (HubActivity: App.worker).
 */
public final class App extends Application {
    private static Menu menu;
    private static Handler spare, slow;

    /** the menu, or null: another user's copy, or one that couldn't start (logged under Crash.TAG) */
    static Menu menu() { return menu; }

    /** the worker thread: the menu's, or (no menu) one of the hub's own */
    static synchronized Handler worker() {
        if (menu != null) return menu.worker;
        if (spare == null) {
            final HandlerThread t = new HandlerThread("thormenu-spare", Process.THREAD_PRIORITY_DEFAULT);
            t.start();
            spare = new Handler(t.getLooper());
        }
        return spare;
    }

    /** a thread for calls that wait on another app (HypnOS settings' Back up and Restore through the launcher, which
     *  calls back into BackupBridge): never the worker, so the menu's profiles, keys and strip don't wait with them */
    static synchronized Handler slow() {
        if (slow == null) {
            final HandlerThread t = new HandlerThread("thormenu-slow", Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            slow = new Handler(t.getLooper());
        }
        return slow;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        final long now = System.currentTimeMillis();
        final File record = record(this);
        final boolean safe = Crash.safe(Crash.read(record), now, now - SystemClock.elapsedRealtime());
        Crash.install(record, safe, buildForLog(this), SystemClock::elapsedRealtime);
        // (only the system user's instance: a second user's copy of a persistent app would fight over the key)
        if (!Process.myUserHandle().equals(UserHandle.getUserHandleForUid(Process.SYSTEM_UID))) {
            Log.i(Menu.TAG, "not the system user: idle");
            return;
        }
        if (safe) Crash.note("two crashes in a minute: safe mode (only the essentials) until the Thor restarts");
        try {
            final Menu m = new Menu(this, safe);
            menu = m;
            m.start();
        } catch (RuntimeException | LinkageError e) {
            // a normal start that fails is a crash like any other (counted: the second in a minute starts safe);
            // safe mode failing too is not repeated forever: the process stays, idle
            if (!safe) throw e;
            menu = null;
            Crash.caught("the start in safe mode (ThorMenu stays idle until the Thor restarts)", e);
        }
    }

    /** the crash record, in device-protected storage (ThorMenu runs before the first unlock), or null */
    static File record(android.content.Context c) {
        try {
            return new File(c.createDeviceProtectedStorageContext().getFilesDir(), Crash.FILE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** "ThorMenu 1.0 (24.0-20261210-HYPNOS-thor)": the version and the ROM's build, for the crash's report */
    private static String buildForLog(android.content.Context c) {
        String versionForLog = "?";
        try { versionForLog = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { /* (?) */ }
        return "ThorMenu " + versionForLog + " on " + android.os.Build.DISPLAY;
    }
}
