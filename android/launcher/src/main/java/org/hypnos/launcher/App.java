package org.hypnos.launcher;

import android.app.Application;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.io.File;

/**
 * The launcher's process: the crash guard first (Safe: every thread's crash logged under one tag and counted; two
 * within a minute start the next process in safe mode), then the core, before any activity (both screens' activities
 * attach to it).
 */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        File dir = crashDir(this);
        long boot = boot(this);
        Thread.setDefaultUncaughtExceptionHandler(Safe.guard(dir, boot, SystemClock::elapsedRealtime, Core::state,
                l -> Log.e(Safe.TAG, l), Thread.getDefaultUncaughtExceptionHandler()));
        if (Safe.decide(dir, boot, SystemClock.elapsedRealtime()))
            Log.w(Safe.TAG, "safe mode: " + Safe.recent + " crashes within " + Safe.WINDOW_MS / 1000 + " s; the window gestures, Open at "
                    + "startup, the first run, the backdrops and the stick lights stay off (the last report: " + new File(dir, Safe.REPORT) + ")");
        Prefs.log = (what, e) -> Log.w(Core.TAG, what, e);
        Core.start(this);
    }

    /** where the crashes are kept: the app's own files/ (never the card: it may be what fails) */
    static File crashDir(android.content.Context c) {
        try { return c.getFilesDir(); }
        catch (RuntimeException e) { return new File(c.getApplicationInfo().dataDir, "files"); }	// (not shown: a folder's name)
    }

    /** this boot's number (Settings.Global.BOOT_COUNT); 0 when unreadable (the crashes then count across boots) */
    static long boot(android.content.Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0); }
        catch (RuntimeException e) { return 0; }
    }
}
