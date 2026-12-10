package org.hypnos.launcher;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;

import hypnos.fake.Fake;

import java.util.List;

/**
 * The bottom screen's system calls when the system doesn't give them (ROUND 9, "Platform integration"; docs/gaming-
 * lineage/launcher.md, "When the system says no"): Switcher, Moves, TaskWatch and Apps, the real sources, compiled
 * against stand-ins of the Android classes they call (tests/hidden/shim) and run in three builds of the platform's
 * hidden task calls (each in a JVM of its own):
 *   absent   no ActivityTaskManager, no TaskSnapshotManager (another Android, a stripped build): ClassNotFoundException
 *   refused  the calls are there and the server says no (a permission not granted): SecurityException from each
 *   broken   the classes are there but can't start in this process: ExceptionInInitializerError, an Error, which
 *            `catch (Exception e)` let through to the caller's thread, the HOME app's process
 * and in each, the public calls refused or failing: getRecentTasks and getRunningTasks throwing, REAL_GET_TASKS not
 * granted (the system then answers with the launcher's own tasks only), the package manager failing, LauncherApps
 * throwing. Every call must return (never throw), fall back where it has one (moveTaskToFront, the app's launch
 * intent), and say what it couldn't do where the screen shows it (Switcher.available: the Running tab's words;
 * Apps.failed: the Apps grid's words and its retry).
 *
 *   java org.hypnos.launcher.HiddenApiTest absent|refused|broken
 */
public final class HiddenApiTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    interface Step { void run() throws Throwable; }

    /** a step that must not throw anything, Errors included */
    private static void survives(String what, Step s) {
        try { s.run(); check(true, what); }
        catch (Throwable t) { check(false, what + ": threw " + t); }
    }

    private static ActivityManager.RecentTaskInfo task(int id, String pkg) {
        ActivityManager.RecentTaskInfo t = new ActivityManager.RecentTaskInfo();
        t.taskId = id;
        t.baseIntent = new Intent(new ComponentName(pkg, pkg + ".Main"));
        t.baseActivity = t.baseIntent.getComponent();
        t.taskDescription = new ActivityManager.TaskDescription(pkg);
        return t;
    }

    private static ActivityManager.RunningTaskInfo running(int id, String pkg, int display) {
        ActivityManager.RunningTaskInfo t = new ActivityManager.RunningTaskInfo();
        t.taskId = id;
        t.displayId = display;
        t.baseIntent = new Intent(new ComponentName(pkg, pkg + ".Main"));
        t.baseActivity = t.baseIntent.getComponent();
        return t;
    }

    public static void main(String[] a) {
        String variant = a.length > 0 ? a[0] : "absent";
        Context c = new Context();
        Fake.reset();
        survives(variant + ": Apps.init", () -> Apps.init(c));

        // ---- the hidden task calls (each falls back, none throws)
        survives(variant + ": TaskWatch.start says false (the Running tab polls)", () -> {
            TaskWatch w = new TaskWatch(() -> { });
            check(!w.start(), variant + ": TaskWatch.start is false");
            check(!w.listening(), variant + ": TaskWatch not listening");
            w.stop();
        });
        Fake.reset();
        Fake.recent.add(task(7, "org.example.game"));
        survives(variant + ": Switcher.resume without startActivityFromRecents: moveTaskToFront", () ->
                check(Switcher.resume(c, 7, 0), variant + ": a task brought back by moveTaskToFront"));
        Fake.moveToFrontThrows = new SecurityException("REORDER_TASKS");
        survives(variant + ": Switcher.resume with moveTaskToFront refused: the app's launch intent", () -> {
            check(Switcher.resume(c, 7, 0), variant + ": a task brought back by its launch intent");
            check(Fake.started == 1, variant + ": the launch intent started once");
        });
        Fake.startThrows = new SecurityException("start");
        survives(variant + ": Switcher.resume with nothing working: false", () ->
                check(!Switcher.resume(c, 7, 0), variant + ": resume says false"));
        Fake.reset();
        survives(variant + ": Switcher.close without removeTask: false", () -> check(!Switcher.close(7), variant + ": close says false"));
        survives(variant + ": a task's picture without TaskSnapshotManager: none", () ->
                check(new Switcher.Task(7, 0, "x", "x", 0, true).thumbnail(320) == null, variant + ": no picture"));
        survives(variant + ": Moves.focusedDisplay without getFocusedRootTaskInfo: the top screen", () ->
                check(Moves.focusedDisplay() == 0, variant + ": the top screen has the focus"));
        Fake.recent.add(task(9, "org.example.player"));
        survives(variant + ": Moves.move without moveRootTaskToDisplay: Switcher.resume on that display", () ->
                check(Moves.move(c, new Moves.App(9, 0, "org.example.player", "Player"), 1), variant + ": moved by the fallback"));
        survives(variant + ": Moves.minimize", () -> check(Moves.minimize(c, 1), variant + ": the screen's home over the app"));
        Fake.reset();
        Fake.running.add(running(5, "org.example.game", 1));
        survives(variant + ": Moves.front", () -> {
            Moves.App f = Moves.front(c, 1);
            check(f != null && f.taskId == 5, variant + ": the bottom screen's app is found");
        });
        Fake.runningThrows = new SecurityException("REAL_GET_TASKS");
        survives(variant + ": Moves.front with getRunningTasks refused: nothing to pick up", () -> check(Moves.front(c, 1) == null, variant + ": none"));
        survives(variant + ": Moves.alive with getRecentTasks refused", () -> {
            Fake.recentThrows = new SecurityException("REAL_GET_TASKS");
            check(Moves.alive(c, new int[8]) == -1, variant + ": -1: not known, the tray keeps its chips");
        });

        // ---- the Running tab's list: refused, not granted, the package manager failing (never "Nothing running")
        Fake.reset();
        Fake.recent.add(task(3, "org.example.game"));
        survives(variant + ": Switcher.list", () -> {
            List<Switcher.Task> l = Switcher.list(12);
            check(l.size() == 1 && Switcher.available(), variant + ": the task listed, the list available");
        });
        Fake.recentThrows = new SecurityException("REAL_GET_TASKS");
        survives(variant + ": Switcher.list with getRecentTasks refused", () -> {
            check(Switcher.list(12).isEmpty(), variant + ": refused: an empty list");
            check(!Switcher.available(), variant + ": refused: the Running tab says it can't see them");
        });
        Fake.recentThrows = null;
        survives(variant + ": Switcher.list again once allowed", () -> {
            check(Switcher.list(12).size() == 1 && Switcher.available(), variant + ": listed again, available again");
        });
        Fake.realGetTasks = false;
        survives(variant + ": Switcher.list without REAL_GET_TASKS", () -> {
            Switcher.list(12);
            check(!Switcher.available(), variant + ": not granted: the Running tab says it can't see them (not \"Nothing running\")");
        });
        Fake.realGetTasks = true;
        Fake.resolveThrows = new IllegalStateException("package manager died");
        Switcher.packagesChanged();
        survives(variant + ": Switcher.list with the package manager failing", () -> {
            check(Switcher.list(12).isEmpty() && !Switcher.available(), variant + ": the package manager failing: unavailable, no throw");
        });
        Fake.reset();
        Fake.noActivityManager = true;
        survives(variant + ": Switcher.list with no ActivityManager", () -> {
            check(Switcher.list(12).isEmpty() && !Switcher.available(), variant + ": no ActivityManager: unavailable");
        });

        // ---- the drawer's list: LauncherApps throwing (it was thrown on the drawer's thread: the process ended)
        Fake.reset();
        Fake.activities.add(new LauncherActivityInfo("org.example.player", "org.example.player.Main"));
        Fake.activityListThrows = new SecurityException("LauncherApps");
        survives(variant + ": Apps.list with LauncherApps refused", () -> {
            check(Apps.list().isEmpty(), variant + ": refused: an empty list");
            check(Apps.failed(), variant + ": refused: failed() says so (the grid's words, its retry)");
        });
        Fake.activityListThrows = null;
        survives(variant + ": Apps.list asked again only after RETRY_MS", () -> {
            check(Apps.list().isEmpty() && Apps.failed(), variant + ": at once: the same (a UI calling it every frame doesn't hammer the system)");
            Fake.now += Apps.RETRY_MS;
            check(Apps.list().size() == 1 && !Apps.failed(), variant + ": after RETRY_MS: listed, failed() false");
        });

        if (variant.equals("absent")) back();
        if (a.length > 1) sources(java.nio.file.Path.of(a[1]));
        System.out.println("HiddenApiTest " + variant + ": " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /**
     * Back on Android 16+ (BackKey): built for API 36 or newer, the system calls the window's OnBackInvokedCallback and
     * sends no KEYCODE_BACK; the callback must replay one Back press (down, up) through the activity. Below API 33: no
     * callback, Back comes as a key.
     */
    static void back() {
        android.os.Build.VERSION.SDK_INT = 37;
        android.app.Activity act = new android.app.Activity();
        Object h = BackKey.register(act);
        check(h != null && act.backs.size() == 1, "Android 17: one Back callback registered");
        if (!act.backs.isEmpty()) act.backs.get(0).onBackInvoked();
        check(act.keys.equals(List.of("down 4", "up 4")), "Android 17: the system's Back replayed as one Back press, down then up (" + act.keys + ")");
        BackKey.unregister(act, h);
        check(act.backs.isEmpty(), "Android 17: the callback let go with the activity");
        android.os.Build.VERSION.SDK_INT = 31;
        android.app.Activity old = new android.app.Activity();
        check(BackKey.register(old) == null && old.backs.isEmpty(), "Android 12: no dispatcher asked for (Back is a key there)");
        android.os.Build.VERSION.SDK_INT = 37;
    }

    /**
     * What the activity and the gestures do with these answers, read from their sources (they need a device to run):
     * the screens told, the retry let go, the gestures' worker and their absence, the preferences read whatever they hold
     */
    static void sources(java.nio.file.Path src) {
        try {
            String bottom = java.nio.file.Files.readString(src.resolve("BottomActivity.java")),
                    gestures = java.nio.file.Files.readString(src.resolve("Gestures.java")),
                    auto = java.nio.file.Files.readString(src.resolve("AutoLaunch.java"));
            check(bottom.contains("Apps.failed()") && bottom.contains("view.setAppsState(appsState)"), "the bottom screen tells its grid the list failed (its words, not Loading for ever)");
            check(bottom.contains("TaskRules.appsRetry(appsTries)"), "the bottom screen lists the apps again after a failure (TaskRules.appsRetry)");
            int d = bottom.indexOf("protected void onDestroy()");
            check(d > 0 && bottom.indexOf("removeCallbacks(appsAgain)", d) > d, "the retry is let go with the activity");
            check(bottom.contains("Switcher.available()") && bottom.contains("view.setRunState(runState)"), "the Running tab told when the tasks can't be seen");
            check(bottom.split("view.setAppsState\\(appsState\\)").length > 2 && bottom.split("view.setRunState\\(runState\\)").length > 2,
                    "a view made again (a new density) is told the states too");
            int w = gestures.indexOf("ExecutorService work =");
            check(w > 0 && gestures.indexOf("catch (RuntimeException | LinkageError | OutOfMemoryError e)", w) > w
                    && gestures.indexOf("catch (RuntimeException | LinkageError | OutOfMemoryError e)", w) < gestures.indexOf("\"hypnos-windows\"", w),
                    "the gestures' worker catches what a step throws (it ended the process)");
            check(gestures.contains("R.string.bottom_gestures_off") && gestures.contains("off(\"no SYSTEM_ALERT_WINDOW\")"),
                    "window gestures off: said once on screen, and in the log");
            check(!auto.contains("getString(KEY") && !auto.contains("getInt(KEY_BOOT"), "Open at startup reads its preferences whatever they hold (no ClassCastException)");
            String first = java.nio.file.Files.readString(src.resolve("FirstRunActivity.java"));
            for (String[] f : new String[][] { { "BottomActivity", bottom }, { "FirstRunActivity", first } }) {
                check(f[1].contains("back = BackKey.register(this);") && f[1].contains("BackKey.unregister(this, back);"),
                        f[0] + ": Back on Android 16+ registered (BackKey) and let go");
                int ob = f[1].indexOf("public void onBackPressed()");
                check(ob > 0 && f[1].indexOf("super.onBackPressed()", ob) < 0, f[0] + ": onBackPressed never calls super (it would call the dispatcher's callback again: a loop)");
            }
            check(auto.contains("Safe.on ||") && first.contains("if (Safe.on)"), "safe mode: Open at startup and the first run stay off");
            check(bottom.contains("view.setSafe(Safe.on)"), "safe mode: the bottom screen's chip");
            // (round 10: the round-9 leftovers)
            String hub = java.nio.file.Files.readString(src.resolve("HubBridge.java")),
                    apps = java.nio.file.Files.readString(src.resolve("Apps.java"));
            check(auto.contains("Prefs.string(prefs(c), KEY,") && auto.contains("Prefs.integer(prefs(c), KEY_BOOT,") && !auto.contains("getAll()"),
                    "Open at startup reads its preferences through Prefs (another type healed, not only ignored)");
            check(!first.matches("(?s).*\\bp\\.get(Int|Boolean)\\(.*") && !first.contains("prefs(c).getBoolean(") && first.contains("Prefs.integer(p, KEY_OFFERS"),
                    "the first run reads its preferences through Prefs");
            check(!hub.contains(".getBoolean(\"backdrop\"") && hub.contains("Prefs.bool("), "the hub's bridge reads the backdrop switch through Prefs");
            check(apps.contains("Context.RECEIVER_NOT_EXPORTED"), "Apps' receiver says it is not exported (Android 14+ throws without a flag)");
            String bottomView = java.nio.file.Files.readString(src.resolve("BottomView.java"));
            check(bottom.contains("HomeActivity.restartNormally(") && bottomView.contains("R.string.safe_mode_restart") && bottomView.contains("if (safe) sheetRow(O_SAFE"),
                    "safe mode: the bottom screen's options offer Restart normally");
            check(bottom.contains("if (!Safe.on) watch.start()"), "safe mode: the bottom screen's risky starts are gated on Safe.on (the hidden task listener)");
            // round 10: the notifications, the player and the quick settings fail soft and stay off in safe mode
            String notices = java.nio.file.Files.readString(src.resolve("Notices.java")),
                    media = java.nio.file.Files.readString(src.resolve("Media.java")),
                    quick = java.nio.file.Files.readString(src.resolve("Quick.java")),
                    link = java.nio.file.Files.readString(src.resolve("ShadeLink.java"));
            int connected = notices.indexOf("public void onListenerConnected()");
            check(connected > 0 && notices.indexOf("if (Safe.on)", connected) > connected && notices.indexOf("requestUnbind()", connected) > connected,
                    "the notification listener reads nothing in safe mode and unbinds itself");
            int started = link.indexOf("if (!Safe.on) {");
            check(started > 0 && link.indexOf("Notices.listen(", started) > started && link.indexOf("media.start()", started) > started,
                    "the bottom screen's listener and player start only outside safe mode");
            check(link.contains("shade.setPlaces(Safe.on,"), "the quick settings know safe mode (Restart normally first, no notifications)");
            boolean caught = true;
            for (String call : new String[] { "cancelNotification(", "cancelAllNotifications(", "getActiveNotifications(", "requestInterruptionFilter(", "getCurrentInterruptionFilter(" }) {
                int at = notices.indexOf(call);
                // (a try just before the call, its catch just after: the call on its own in a try)
                int t = notices.lastIndexOf("try", at), k = notices.indexOf("catch (", at);
                caught &= at > 0 && t > 0 && at - t < 60 && k > at && k - at < 120;
            }
            check(caught, "every call into the notification service is caught");
            check(media.contains("Log.i(TAG, \"no player: \"") && media.split("catch \\(RuntimeException").length > 6,
                    "the player's calls are caught (no access: no player)");
            check(quick.contains("if (!done) page(c, q);") && quick.contains("Notices.start(c, new Intent(a)"), "a quick setting refused opens Android's page for it");
            check(link.contains("R.string.bottom_setting_failed") && link.contains("R.string.bottom_notice_failed"), "a refusal is said on the bottom screen");
            check(link.contains("dnd.look(") && link.contains("KEY_DND_OURS") && link.contains("Notices.quietRule("), "Do Not Disturb: the launcher's own rule, on and off only when it is ours (Shade.Dnd)");
            check(auto.contains("e.commit()") && auto.contains("R.string.bottom_not_saved") && !auto.matches("(?s).*save\\(c, e\\);.*e\\.apply\\(\\);.*"),
                    "Open at startup's choice is committed, and a write the disk refused is said");
        } catch (java.io.IOException e) { check(false, "the sources: " + e); }
    }

    private HiddenApiTest() { }
}
