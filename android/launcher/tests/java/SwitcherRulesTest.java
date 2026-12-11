package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Host tests (a plain JVM, no Android, no JUnit) for the parts of Apps and Switcher that need no Android: the LRU, which
 * tasks the switcher hides, its order, the start-result reading and the app list's order. sh tests/java/run.sh
 */
public final class SwitcherRulesTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        Locale.setDefault(Locale.US);
        lru();
        lruBytes();
        poll();
        hide();
        order();
        started();
        labels();
        dock();
        play();
        System.out.println(run + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void lru() {
        Lru<String, Integer> l = new Lru<>(3);
        l.put("a", 1); l.put("b", 2); l.put("c", 3);
        check(l.get("a") == 1, "lru get");		// (a is young again: b is the eldest)
        l.put("d", 4);
        check(l.size() == 3, "lru bound");
        check(l.get("b") == null, "lru evicts the least recently used");
        check(l.get("a") == 1 && l.get("c") == 3 && l.get("d") == 4, "lru keeps the rest");
        l.put("a", null);
        check(l.get("a") == null && l.size() == 2, "lru put null removes");
        l.put("1/com.x/A", 1); l.put("1/com.y/B", 2);
        l.removeIf(k -> k.contains("/com.x/"));
        check(l.get("1/com.x/A") == null && l.get("1/com.y/B") == 2, "lru removeIf by package");
        l.clear();
        check(l.size() == 0, "lru clear");
        boolean threw = false;
        try { new Lru<String, String>(0); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "lru max < 1 refused");
    }

    static void lruBytes() {
        Lru<String, byte[]> l = new Lru<>(100, 1000, b -> b.length);
        l.put("a", new byte[400]); l.put("b", new byte[400]);
        check(l.weight() == 800 && l.size() == 2, "lru weighs its values");
        l.put("c", new byte[400]);
        check(l.get("a") == null && l.weight() == 800, "lru drops the eldest past its weight");
        l.put("b", new byte[100]);
        check(l.weight() == 500, "lru a value replaced is weighed again");
        l.put("huge", new byte[5000]);
        check(l.size() == 1 && l.get("huge") != null, "lru keeps one entry heavier than the bound");
        l.remove("huge");
        check(l.weight() == 0, "lru remove unweighs");
    }

    /** the Running tab's poll left alone for an hour: a few wakeups, then none (it was every 3 s: 1200) */
    static void poll() {
        check(TaskRules.pollDelay(0, 0) == 3000, "poll 3 s after a change");
        check(TaskRules.pollDelay(1, 0) == 6000 && TaskRules.pollDelay(3, 0) == 24000, "poll doubles while nothing changes");
        check(TaskRules.pollDelay(9, 0) == 30000 && TaskRules.pollDelay(400, 0) == 30000, "poll 30 s at most");
        // the drawer's list after the system would not give it (Apps.failed): asked again, sooner first, never given up
        check(TaskRules.appsRetry(1) == 3000 && TaskRules.appsRetry(2) == 6000 && TaskRules.appsRetry(3) == 12000, "the apps listed again 3 s after a failure, then twice as long");
        check(TaskRules.appsRetry(7) == 60000 && TaskRules.appsRetry(500) == 60000 && TaskRules.appsRetry(0) == 3000, "the apps asked for again at least once a minute, for ever");
        check(TaskRules.pollDelay(0, TaskRules.POLL_IDLE) == -1, "no poll 5 minutes after the last input");
        long t = 0; int wakes = 0, quiet = 0;
        for (;;) {
            long d = TaskRules.pollDelay(quiet, t);
            if (d < 0 || t + d > 3600_000) break;
            t += d; wakes++; quiet++;
        }
        System.out.println("poll: an idle hour wakes " + wakes + " times, the last at " + t / 1000 + " s (every 3 s: 1200)");
        check(wakes <= 15, "poll an idle hour: at most 15 wakeups (" + wakes + ")");
        check(t <= TaskRules.POLL_IDLE + TaskRules.POLL_MAX, "poll none after the idle time");
        // the system telling the launcher its tasks changed (TaskWatch): no poll at all, even in the first idle minutes
        int told = 0;
        for (long at = 0; at < TaskRules.POLL_IDLE; at += 1000) if (TaskRules.pollDelay(0, at, true) >= 0) told++;
        check(told == 0 && TaskRules.pollDelay(0, 0, false) == 3000, "poll none while the task stack listener tells (" + told + " polls in the first 5 idle minutes; without it 3 s)");
        // an hour's game while the bottom screen shows Apps (both screens resumed): the listener's calls as the system
        // makes them (the game started: a burst of 12 in 400 ms; then a task's picture or label changed once a minute,
        // which is more than a game in front does; Home pressed and back twice: bursts of 8), its wakeups counted
        List<Long> c = new ArrayList<>();
        for (int i = 0; i < 12; i++) c.add(i * 35L);
        for (long m = 1; m < 60; m++) c.add(m * 60_000L);
        for (long at : new long[] { 20 * 60_000L + 500, 40 * 60_000L + 500 }) for (int i = 0; i < 8; i++) c.add(at + i * 40L);
        c.sort(null);
        long[] calls = new long[c.size()];
        for (int i = 0; i < calls.length; i++) calls[i] = c.get(i);
        int apps = TaskRules.wakeups(calls, 300, false), running = TaskRules.wakeups(calls, 300, true);
        System.out.println("task listener: an hour's game, " + calls.length + " calls: " + apps + " wakeups with Apps shown (before round 7: "
                + running + ", as with the Running tab shown now)");
        check(apps == 0, "a game in front, the bottom screen on Apps: the task listener wakes Home 0 times (" + apps + ")");
        check(running == calls.length + 1 + 59 + 2, "the Running tab shown: each call and each settled burst (" + running + ")");
        check(TaskRules.wakes(true, true) && !TaskRules.wakes(true, false) && !TaskRules.wakes(false, true), "wakes: only listening and looked at");
    }

    static void hide() {
        int std = TaskRules.TYPE_STANDARD, none = TaskRules.TYPE_UNDEFINED;
        check(!TaskRules.hide("com.game", "com.game.Main", "org.hypnos.launcher", std), "a game shows");
        check(!TaskRules.hide("com.game", "com.game.Main", null, none), "unknown home, unknown type: shows");
        check(TaskRules.hide(null, null, null, std), "no base intent: hidden");
        check(TaskRules.hide("", null, null, std), "empty package: hidden");
        check(TaskRules.hide("org.hypnos.launcher", "x.Home", "rip.other", std), "the launcher's own tasks: hidden");
        check(TaskRules.hide("org.hypnos.thormenu", "x.Menu", null, std), "ThorMenu: hidden");
        check(TaskRules.hide("com.android.systemui", "x.Y", null, std), "SystemUI: hidden");
        check(TaskRules.hide("com.other.home", "x.Home", "com.other.home", std), "whatever HOME is: hidden");
        check(TaskRules.hide("com.android.settings", "com.android.settings.FallbackHome", null, none), "FallbackHome: hidden");
        check(!TaskRules.hide("com.android.settings", "com.android.settings.Settings", null, std), "Settings itself shows");
        check(TaskRules.hide("com.game", "com.game.Main", null, 2), "activity type home: hidden");
        check(TaskRules.hide("com.game", "com.game.Main", null, 3), "activity type recents: hidden");
        check(TaskRules.hide("com.assist", "a.B", null, 4), "activity type assistant: hidden");
    }

    static void order() {
        List<long[]> l = new ArrayList<>();
        l.add(new long[] { 10, 1 }); l.add(new long[] { 30, 2 }); l.add(new long[] { 20, 3 }); l.add(new long[] { 30, 4 });
        l.sort((x, y) -> TaskRules.newestFirst(x[0], y[0]));
        check(l.get(0)[1] == 2 && l.get(1)[1] == 4 && l.get(2)[1] == 3 && l.get(3)[1] == 1, "newest first, stable on ties");
    }

    static void started() {
        check(TaskRules.started(0), "START_SUCCESS");
        check(TaskRules.started(2), "START_TASK_TO_FRONT");
        check(TaskRules.started(3), "START_DELIVERED_TO_TOP");
        check(!TaskRules.started(-96), "START_CLASS_NOT_FOUND-style errors");
        check(!TaskRules.started(-1), "negative: not started");
    }

    static void play() {
        PlayClock p = new PlayClock();
        check(p.back(1000) == -1 && !p.justStarted(1000), "play: nothing started, nothing to record");
        p.start(10_000);
        check(p.justStarted(12_000) && !p.justStarted(10_000 + PlayClock.EARLY_EXIT_MS + 1), "play: just started for 5 s");
        check(p.back(70_000) == 60 && p.back(80_000) == -1, "play: a stretch recorded once (60 s)");
        check(!p.justStarted(11_000), "play: recorded is not closed-as-it-started");
        p.resumed(100_000);
        check(p.back(130_000) == 30, "play: brought back, a new stretch (30 s)");
        check(!p.justStarted(100_500), "play: a resume is never closed-as-it-started");
        p.start(200_000);
        p.resumed(250_000);	// (brought forward while it played all along: no stretch recorded yet)
        check(p.back(260_000) == 60, "play: a resume before the stretch was recorded keeps its time (60 s)");
        int n = p.starts();
        p.start(300_000);
        check(p.starts() == n + 1, "play: starts counted");
        p.dropped();
        check(p.back(301_000) == -1, "play: a game that closed as it started records nothing");
        p.start(400_000);
        check(p.back(399_000) == 0, "play: a clock gone back counts as none");
    }

    static void dock() {
        List<String> installed = Arrays.asList("set", "files", "store", "ra", "a", "b", "c", "d");
        List<String> defaults = Arrays.asList("set", "files", "camera", "music", "store", "ra");
        check(TaskRules.dockShown(defaults, installed::contains).equals(Arrays.asList("set", "files", "store", "ra")),
                "dock: only the installed defaults are shown");
        List<String> l = TaskRules.togglePin(defaults, "a", installed::contains);
        check(l != null && l.equals(Arrays.asList("set", "files", "store", "ra", "a")),
                "dock: a pin is added after the shown ones, the missing defaults dropped (" + l + ")");
        l = TaskRules.togglePin(l, "b", installed::contains);
        check(l != null && l.size() == TaskRules.DOCK_MAX, "dock: the sixth pin fits");
        check(TaskRules.togglePin(l, "c", installed::contains) == null, "dock: a seventh is refused, not kept unseen");
        List<String> off = TaskRules.togglePin(l, "files", installed::contains);
        check(off != null && !off.contains("files") && off.size() == TaskRules.DOCK_MAX - 1, "dock: unpinned");
        List<String> many = Arrays.asList("a", "b", "c", "d", "set", "files", "store", "ra");
        check(TaskRules.dockShown(many, installed::contains).size() == TaskRules.DOCK_MAX, "dock: at most six shown");
        check(TaskRules.togglePin(many, "ra", installed::contains) == null,
                "dock: one kept past the shown six (an older list) counts as not pinned, and the dock is full");
        check(TaskRules.dockShown(Arrays.asList("a", "a", "b"), installed::contains).equals(Arrays.asList("a", "b")), "dock: a duplicate shown once");
    }

    static void labels() {
        List<String[]> l = new ArrayList<>(Arrays.asList(
                new String[] { "zebra", "z.p", "z.A" },
                new String[] { "Émulateur", "e.p", "e.A" },
                new String[] { "apple", "a.p", "a.A" },
                new String[] { "Banana", "b.p", "b.B" },
                new String[] { "banana", "b.p", "b.A" },
                new String[] { null, "n.p", "n.A" },
                new String[] { "Emulator", "e2.p", "e2.A" }));
        l.sort(TaskRules.labelOrder());
        StringBuilder s = new StringBuilder();
        for (String[] r : l) s.append(r[2]).append(' ');
        // null label first (as ""), case ignored with package/class breaking ties, accents after the plain letter
        check(s.toString().equals("n.A a.A b.A b.B e.A e2.A z.A "), "label order: " + s);
    }
}
