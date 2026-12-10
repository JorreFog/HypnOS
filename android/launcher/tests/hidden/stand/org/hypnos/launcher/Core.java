package org.hypnos.launcher;

import android.os.Handler;
import android.os.Looper;

/** HiddenApiTest's stand-in for the launcher's core: only what Switcher, Moves, TaskWatch and Apps use */
final class Core {
    static final String TAG = "hypnos";
    static final Handler ui = new Handler(Looper.getMainLooper());
    private Core() { }
}
