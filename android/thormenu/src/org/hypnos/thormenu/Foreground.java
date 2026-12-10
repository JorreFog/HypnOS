package org.hypnos.thormenu;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.TaskStackListener;
import android.os.Handler;
import android.util.Log;

import java.util.List;

/**
 * What is in front, for agent 9's per-game profiles: "PROFILE FOREGROUND <pkg> [<pkg>...]" to hypnos-hwd, the
 * resumed packages, top screen first (an empty list: nothing resumed), each time it changes. Event-driven, no
 * polling: the window manager's own task stack callbacks (ActivityTaskManager.registerTaskStackListener,
 * MANAGE_ACTIVITY_TASKS; frameworks/base lineage-24.0 core/java/android/app/TaskStackListener.java). After a burst
 * of callbacks (a launch gives several) the visible tasks are looked up once (Tasks.resumed()).
 *
 * The same callbacks keep the menu's game (Tasks.game(), a Front) fresh: marked stale at once, so a tap in the
 * middle of a launch looks it up itself, and looked up again on the worker with the profile's list (look()).
 *
 * The daemon answers "OK active=<pkg|none>" and tells subscribers "EVENT profile ..." (Profiles), so ThorMenu never
 * decides which package is profiled.
 */
final class Foreground {
    private static final String TAG = "ThorMenu";
    private static final long SETTLE_MS = 150;

    private final Tasks tasks;
    private final Handler worker;
    private String sent;
    private final Runnable look = this::look;
    private final Front<Tasks.Entry> game;

    Foreground(Tasks tasks, Handler worker, Front<Tasks.Entry> game) {
        this.tasks = tasks;
        this.worker = worker;
        this.game = game;
    }

    private TaskStackListener listener;

    void start() {
        try {
            listener = new TaskStackListener() {
                @Override public void onTaskStackChanged() { changed(); }
                @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) { changed(); }
                @Override public void onTaskRemoved(int taskId) { changed(); }
                // (a game moved to the other screen is still in front, on another display: the menu's title and the
                // Apps tab's "where" follow it)
                @Override public void onTaskDisplayChanged(int taskId, int displayId) { changed(); }
            };
            ActivityTaskManager.getInstance().registerTaskStackListener(listener);
        } catch (Throwable e) {
            Log.w(TAG, "task stack listener", e);
        }
        changed();
    }

    /** the listener gone (Menu.stop) */
    void stop() {
        worker.removeCallbacks(look);
        if (listener == null) return;
        try { ActivityTaskManager.getInstance().unregisterTaskStackListener(listener); } catch (Throwable e) { Log.w(TAG, "task stack listener", e); }
        listener = null;
    }

    /** hypnos-hwd came back (its event connection opened again): it gets the current list whatever was sent before */
    void resend() {
        worker.post(() -> { sent = null; look(); });
    }

    private void changed() {
        game.invalidate();
        worker.removeCallbacks(look);
        worker.postDelayed(look, SETTLE_MS);
    }

    static String line(List<String> pkgs) {
        StringBuilder b = new StringBuilder("PROFILE FOREGROUND");
        for (String p : pkgs) b.append(' ').append(p);
        return b.toString();
    }

    /** told the resumed packages after each look (worker): Do not disturb's Auto (Menu) */
    private volatile java.util.function.Consumer<List<String>> front;
    void onFront(java.util.function.Consumer<List<String>> c) { front = c; }

    private void look() {
        game.refresh();
        final List<String> pkgs = tasks.resumed();
        final java.util.function.Consumer<List<String>> f = front;
        if (f != null) f.accept(pkgs);
        String l = line(pkgs);
        if (l.equals(sent)) return;
        // (kept only when the daemon took it: a daemon that starts later gets it at resend())
        if (Hwd.ok(l)) sent = l;
    }
}
