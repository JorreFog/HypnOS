package org.hypnos.launcher;

import android.app.Activity;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/**
 * Back on Android 16 and later. An app built for API 36 or newer (the platform build's HypnosLauncher is built for the
 * current one) has predictive back on by default: the system no longer sends KEYCODE_BACK through the views and no
 * longer calls onBackPressed, it calls the window's OnBackInvokedCallbacks, and with none registered it finishes or
 * moves back the activity's task. So a Back (the system's gesture or button, a keyboard's Back, B left unhandled)
 * skipped what the screens do with it: the bottom screen's search and sheets stayed open, and the first run's task
 * went behind Home half done (its onBackPressed, which kept it, was never called).
 *
 * register() gives the activity one callback that replays a Back press (down, up) through the activity's own
 * dispatchKeyEvent, so the screens see it exactly as on Android 15: one path for B, Back and Esc. Below API 33 there
 * is no dispatcher and Back comes as a key, as before.
 */
final class BackKey {
    private BackKey() { }

    /** the activity's Back replayed as a key (a handle for unregister, or null below API 33) */
    static Object register(Activity a) {
        if (Build.VERSION.SDK_INT < 33) return null;
        OnBackInvokedCallback cb = () -> replay(a);
        a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
        return cb;
    }

    static void unregister(Activity a, Object cb) {
        if (cb == null || Build.VERSION.SDK_INT < 33) return;
        a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) cb);
    }

    /** a Back press, down then up, through the activity (its dispatchKeyEvent, the view's keys, onBackPressed) */
    static void replay(Activity a) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0));
    }
}
