package org.hypnos.launcher;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * The decisions Apps and Switcher make that need no Android: which tasks the switcher hides, how its rows and the app
 * list are ordered, what startActivityFromRecents' result means, which pins the dock shows. Plain Java so the host
 * tests (tests/java) cover them.
 */
final class TaskRules {
    private TaskRules() {}

    static final String SELF = "org.hypnos.launcher";
    static final String THORMENU = "org.hypnos.thormenu";
    static final String SYSTEMUI = "com.android.systemui";
    /** Settings' boot-time HOME stand-in: hidden by its class, not its package (Settings itself is a normal task) */
    static final String FALLBACK_HOME = "com.android.settings.FallbackHome";

    // WindowConfiguration.ACTIVITY_TYPE_* (frameworks/base core/java/android/app/WindowConfiguration.java)
    static final int TYPE_UNDEFINED = 0, TYPE_STANDARD = 1;

    /** how many apps the dock shows */
    static final int DOCK_MAX = 6;

    /** the pins the dock shows: the installed ones, in their order, at most DOCK_MAX */
    static List<String> dockShown(List<String> pins, Predicate<String> installed) {
        List<String> out = new ArrayList<>();
        for (String p : pins) {
            if (out.size() == DOCK_MAX) break;
            if (installed.test(p) && !out.contains(p)) out.add(p);
        }
        return out;
    }

    /**
     * pkg pinned or unpinned: the new list to keep, or null when the dock is full (a pin past DOCK_MAX would be kept
     * but never shown). The list kept is the shown one: packages not installed (the default dock's apps an image
     * leaves out, an app since uninstalled) are dropped when it is written.
     */
    static List<String> togglePin(List<String> pins, String pkg, Predicate<String> installed) {
        List<String> l = dockShown(pins, installed);
        if (l.remove(pkg)) return l;
        if (l.size() >= DOCK_MAX) return null;
        l.add(pkg);
        return l;
    }

    /**
     * true: the switcher does not show this task. pkg/cls: the task's base component (null when the task has no base
     * intent); homePkg: the package HOME resolves to now (may be null); topType: TaskInfo.topActivityType, or
     * TYPE_UNDEFINED when unknown (home, recents, assistant and dream tasks are hidden).
     */
    static boolean hide(String pkg, String cls, String homePkg, int topType) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(SELF) || pkg.equals(THORMENU) || pkg.equals(SYSTEMUI)) return true;
        if (homePkg != null && pkg.equals(homePkg)) return true;
        if (FALLBACK_HOME.equals(cls)) return true;
        return topType != TYPE_UNDEFINED && topType != TYPE_STANDARD;
    }

    /** newest first; equal times keep their order (List.sort is stable) */
    static int newestFirst(long a, long b) { return Long.compare(b, a); }

    /** ActivityManager.START_*: >= 0 is a start (0 success, 2 task to front, 3 delivered to top), < 0 an error */
    static boolean started(int startResult) { return startResult >= 0; }

    /**
     * The app list's order over {label, package, activity} rows: by label as the current locale sorts it (case is
     * ignored, accents count second), then package, then class, so the order is total and stable.
     */
    static Comparator<String[]> labelOrder() {
        final Collator c = Collator.getInstance();
        c.setStrength(Collator.SECONDARY);
        return (a, b) -> {
            int r = c.compare(a[0] == null ? "" : a[0], b[0] == null ? "" : b[0]);
            if (r != 0) return r;
            r = a[1].compareTo(b[1]);
            return r != 0 ? r : a[2].compareTo(b[2]);
        };
    }

    /**
     * The Running tab's poll (tasks end without telling anyone): POLL_MIN after the list changed or the player touched
     * something, doubling each time it comes back the same (quiet: how many times) up to POLL_MAX; none once POLL_IDLE
     * has passed without input (the screen is left alone: no wakeups at all; the next input, the launcher coming back
     * or the tab opened asks again). -1: no poll.
     */
    static final long POLL_MIN = 3000, POLL_MAX = 30000, POLL_IDLE = 5 * 60000;
    static long pollDelay(int quiet, long sinceInput) {
        if (sinceInput >= POLL_IDLE) return -1;
        return Math.min(POLL_MAX, POLL_MIN << Math.min(Math.max(quiet, 0), 4));
    }

    /**
     * The same, told whether the system tells the launcher its tasks' changes (TaskWatch listening): then no poll at
     * all, idle or not (an idle hour wakes 0 times, not 13); the poll only where the listener couldn't be had.
     */
    static long pollDelay(int quiet, long sinceInput, boolean told) {
        return told ? -1 : pollDelay(quiet, sinceInput);
    }

    /**
     * Whether a call of the system's task listener (TaskWatch.onTransact, on a binder thread) wakes the main thread: only
     * while someone looks at the list (the Running tab shown, the screen resumed). Otherwise it is dropped where it came
     * in: a game in front with the bottom screen on Apps (both screens' activities resumed) costs Home no wakeup, where
     * each call moved the burst's settle (a delayed post, which wakes an idle looper) and the settle woke it again. The
     * list is made as the tab opens anyway (BottomActivity's tabChanged), so nothing is missed.
     */
    static boolean wakes(boolean listening, boolean wanted) { return listening && wanted; }

    /**
     * The main thread's wakeups for a stream of the listener's calls (at times in ms, in order): each call that wakes
     * moves the settle (1), and each burst that settles (SETTLE_MS quiet after its last call) wakes it once more. For the
     * checks: TaskWatch does exactly this.
     */
    /**
     * The drawer's list asked for again after the system would not give it (Apps.failed): 3 s after the first failure,
     * then twice as long each time it fails again, up to a minute; never stops while the screen is up (the bottom
     * screen says "Apps can't be listed... trying again by itself"). tries: the failures in a row so far (1 after the
     * first).
     */
    static final long APPS_RETRY_MIN = 3000, APPS_RETRY_MAX = 60000;
    static long appsRetry(int tries) {
        return Math.min(APPS_RETRY_MAX, APPS_RETRY_MIN << Math.min(Math.max(tries - 1, 0), 5));
    }

    static int wakeups(long[] calls, long settleMs, boolean wanted) {
        if (!wakes(true, wanted)) return 0;
        int n = 0;
        for (int i = 0; i < calls.length; i++) {
            n++;
            if (i == calls.length - 1 || calls[i + 1] - calls[i] >= settleMs) n++;
        }
        return n;
    }
}
