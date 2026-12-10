package org.hypnos.launcher;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Host tests (a plain JVM, no Android) for Open at startup (parity row apps.auto_launch; AutoRules, AutoLaunch): what is
 * kept, when it opens and when not (none chosen, safe mode, the first run not finished, once per boot, a launcher
 * restarted in the same boot, something started meanwhile), the steps of one start (the first frame and the boot
 * animation's end before the notice, the notice's time, B, Back and Esc keeping Home from the boot animation on, each
 * step once), and that the Android side does what the rules assume (the sources read: safe mode, the boot's number,
 * the frame, the boot animation, B first in both screens' keys). sh tests/java/run.sh
 */
public final class AutoTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws Exception {
        choices();
        decide();
        countdown();
        if (a.length > 0) sources(Path.of(a[0]));
        System.out.println("AutoTest: " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void choices() {
        String app = AutoRules.app("org.example.player", "org.example.player.Main"), game = AutoRules.game("gba/Mango Kart (USA).gba");
        check(AutoRules.isApp(app) && !AutoRules.isGame(app), "an app's choice is an app's");
        check(AutoRules.isGame(game) && !AutoRules.isApp(game), "a game's choice is a game's");
        check("org.example.player/org.example.player.Main".equals(AutoRules.target(app)), "an app's target: package/activity");
        check("gba/Mango Kart (USA).gba".equals(AutoRules.target(game)), "a game's target: its key, slashes and all");
        check("org.example.player".equals(AutoRules.pkg(app)) && AutoRules.pkg(game) == null, "the package of an app's choice only");
        check(AutoRules.target(null) == null && AutoRules.target("") == null && AutoRules.target("app:") == null
                && AutoRules.target("tv:x") == null, "none, empty or not understood: no target");
        // the switch: on makes it the one (only one at a time), on again takes it off
        check(app.equals(AutoRules.toggle(null, app)), "none chosen, the switch on an app: that app");
        check(game.equals(AutoRules.toggle(app, game)), "an app chosen, the switch on a game: the game replaces it");
        check(AutoRules.toggle(game, game) == null, "the switch on the chosen one again: none");
        check(app.equals(AutoRules.toggle(app, null)), "no item: nothing changes");
        // what the preferences hold, whatever it is (a file from another version, edited, half written)
        check(app.equals(AutoRules.choiceOf(app)) && game.equals(AutoRules.choiceOf(game)), "a choice kept as a string: read as it is");
        check(AutoRules.choiceOf(42) == null && AutoRules.choiceOf(java.util.Set.of(app)) == null && AutoRules.choiceOf(null) == null
                && AutoRules.choiceOf("rubbish") == null && AutoRules.choiceOf(Boolean.TRUE) == null, "an int, a set, junk or nothing under the key: none chosen (no ClassCastException)");
        check(AutoRules.bootOf(7) == 7 && AutoRules.bootOf("7") == -1 && AutoRules.bootOf(7L) == -1 && AutoRules.bootOf(null) == -1, "the boot handled: an int, anything else as never");
    }

    static void decide() {
        String app = AutoRules.app("p", "p.A");
        check(AutoRules.decide(app, false, false, 7, 6, 40_000, false) == AutoRules.START, "chosen, a new boot: opens");
        check(AutoRules.decide(null, false, false, 7, 6, 40_000, false) == AutoRules.NO_CHOICE, "none chosen (the default): nothing");
        check(AutoRules.decide("bad", false, false, 7, 6, 40_000, false) == AutoRules.NO_CHOICE, "a choice not understood: nothing");
        check(AutoRules.decide(app, true, false, 7, 6, 40_000, false) == AutoRules.SAFE_MODE, "safe mode: never");
        check(AutoRules.decide(app, false, true, 7, 6, 40_000, false) == AutoRules.FIRST_RUN, "the first run not finished: not yet");
        check(AutoRules.decide(app, false, false, 7, 7, 40_000, false) == AutoRules.DONE_THIS_BOOT, "handled in this boot already (a restarted launcher): not again");
        check(AutoRules.decide(app, false, false, 7, -1, 40_000, false) == AutoRules.START, "never handled before: opens");
        check(AutoRules.decide(app, false, false, 7, 6, 40_000, true) == AutoRules.BUSY, "a game or app started meanwhile: not covered over");
        // (no boot count: only soon after the boot)
        check(AutoRules.decide(app, false, false, -1, -1, 60_000, false) == AutoRules.START, "no boot count, a minute after the boot: opens");
        check(AutoRules.decide(app, false, false, -1, -1, AutoRules.LATE_MS + 1, false) == AutoRules.LATE, "no boot count, long after the boot: a restart, not a boot");
        // safe mode wins over everything
        check(AutoRules.decide(app, true, true, 7, 7, 1, true) == AutoRules.SAFE_MODE, "safe mode is said first");
    }

    static void countdown() {
        AutoRules.Countdown c = new AutoRules.Countdown();
        check(!c.frame(100) && c.state() == AutoRules.Countdown.WAIT, "the first frame alone: still waiting (the boot animation is over it)");
        check(c.due() == -1 && !c.fire(100_000), "waiting: nothing is due, nothing opens");
        check(c.bootGone(400) && c.state() == AutoRules.Countdown.COUNT, "then the boot animation gone: the notice now");
        check(c.due() == 400 + AutoRules.GRACE_MS, "it opens GRACE_MS after the notice");
        check(!c.fire(400 + AutoRules.GRACE_MS - 1), "not a moment before");
        check(!c.key(96) && c.state() == AutoRules.Countdown.COUNT, "A while counting: not B, it goes on");
        check(c.fire(400 + AutoRules.GRACE_MS) && c.state() == AutoRules.Countdown.OPENED, "the time come: it opens");
        check(!c.fire(400 + AutoRules.GRACE_MS + 5) && !c.key(AutoRules.KEYCODE_BUTTON_B), "opened: never again, B too late changes nothing");

        // the other order: the boot animation first (a launcher drawn late)
        c = new AutoRules.Countdown();
        check(!c.bootGone(50) && c.frame(70) && c.due() == 70 + AutoRules.GRACE_MS, "boot animation gone, then the frame: the notice at the frame");
        check(!c.frame(80) && c.due() == 70 + AutoRules.GRACE_MS, "a second frame doesn't start it again");

        // B (Back, Esc) keeps Home, counting or still waiting (held from the boot animation on)
        for (int code : new int[] { AutoRules.KEYCODE_BUTTON_B, AutoRules.KEYCODE_BACK, AutoRules.KEYCODE_ESCAPE }) {
            c = new AutoRules.Countdown();
            c.frame(0); c.bootGone(0);
            check(c.key(code) && c.state() == AutoRules.Countdown.KEPT, "key " + code + " while counting: Home stays");
            check(!c.fire(AutoRules.GRACE_MS * 2), "kept: it never opens (key " + code + ")");
        }
        c = new AutoRules.Countdown();
        check(c.key(AutoRules.KEYCODE_BUTTON_B) && c.state() == AutoRules.Countdown.KEPT, "B during the boot animation (before the frame): Home stays");
        check(!c.frame(10) && !c.bootGone(20) && !c.fire(AutoRules.GRACE_MS * 3), "kept while waiting: no notice, nothing opens later");

        // the window's first frame never comes (the screen that offered made again or hidden before it drew): the start
        // goes on FRAME_WAIT_MS after it was decided, not never (B was the notice's for the whole process's life)
        c = new AutoRules.Countdown(1000);
        check(c.bootGone(1200) == false && !c.late(1000 + AutoRules.FRAME_WAIT_MS - 1), "no frame yet: waiting until FRAME_WAIT_MS");
        check(c.late(1000 + AutoRules.FRAME_WAIT_MS) && c.state() == AutoRules.Countdown.COUNT
                && c.due() == 1000 + AutoRules.FRAME_WAIT_MS + AutoRules.GRACE_MS, "no frame in FRAME_WAIT_MS: the notice then, the start GRACE_MS later");
        check(!c.frame(1000 + AutoRules.FRAME_WAIT_MS + 5), "the frame coming after all doesn't start it again");
        c = new AutoRules.Countdown(0);
        check(!c.late(AutoRules.FRAME_WAIT_MS) && c.state() == AutoRules.Countdown.WAIT, "no frame, the boot animation still up: still waiting for it");
        check(c.bootGone(AutoRules.FRAME_WAIT_MS + 50) && c.due() == AutoRules.FRAME_WAIT_MS + 50 + AutoRules.GRACE_MS, "then the boot animation gone: the notice");
        c = new AutoRules.Countdown(0);
        c.frame(10); c.bootGone(20);
        check(!c.late(AutoRules.FRAME_WAIT_MS) && c.due() == 20 + AutoRules.GRACE_MS, "drawn in time: the late call changes nothing");
    }

    /** the Android side does what the rules assume (it can't run on a PC: read) */
    static void sources(Path src) throws Exception {
        String auto = Files.readString(src.resolve("AutoLaunch.java")), home = Files.readString(src.resolve("HomeActivity.java")),
                bottom = Files.readString(src.resolve("BottomActivity.java")), first = Files.readString(src.resolve("FirstRunActivity.java"));
        check(auto.contains("isSafeMode()"), "AutoLaunch asks for safe mode (PackageManager.isSafeMode)");
        check(auto.contains("Settings.Global.BOOT_COUNT"), "AutoLaunch reads the boot's number (Settings.Global.BOOT_COUNT)");
        check(auto.contains("registerFrameCommitCallback"), "AutoLaunch waits for the window's first frame");
        check(auto.contains("HomeActivity.afterBootAnimation"), "AutoLaunch waits for the boot animation's end");
        check(auto.contains("cd.late(now())") && auto.contains("AutoRules.FRAME_WAIT_MS);"), "AutoLaunch goes on without a first frame that never comes (Countdown.late)");
        check(auto.contains("FirstRunActivity.pending("), "AutoLaunch asks whether the first run is finished");
        check(first.contains("static boolean pending(Context c)"), "FirstRunActivity says whether the first run is pending");
        check(auto.indexOf("putInt(KEY_BOOT, boot)") > 0 && auto.indexOf("putInt(KEY_BOOT, boot)") < auto.indexOf("registerFrameCommitCallback"),
                "the boot is kept as handled before the wait (a launcher dying while it counts doesn't open it twice)");
        check(home.contains("AutoLaunch.offer(this)") && bottom.contains("AutoLaunch.offer(this)"), "both screens offer it (whichever is up first)");
        check(home.contains("if (AutoLaunch.key(e) || Keys.repeat(e) || Keys.key(e)) return true;"), "Home's keys go to AutoLaunch first (B keeps Home; after a keyboard's keys become the pad's)");
        check(bottom.contains("if (AutoLaunch.key(e) || Keys.repeat(e)) return true;"), "the bottom screen's keys go to AutoLaunch first");
        // the cold start's first frame (round 7): no disk or binder call of Open at startup, of the search's games or
        // of the first run's guide on the main thread before it
        int thread = auto.indexOf("new Thread(() -> {", auto.indexOf("static void offer(Activity a)"));
        check(thread > 0 && thread < auto.indexOf("String choice = choice(c);") && thread < auto.indexOf("Settings.Global.getInt(")
                && thread < auto.indexOf("isSafeMode()"), "AutoLaunch reads its choice, the boot count and safe mode on a thread of its own");
        check(bottom.contains("view.post(this::games)"), "the bottom screen lists the library's games for the search after its first frame");
        int load = first.indexOf("private void load()"), oc = first.indexOf("protected void onCreate(");
        check(first.indexOf("resolveActivity(", load) > load && first.substring(oc, first.indexOf("\n    }", oc)).indexOf("resolveActivity(") < 0,
                "the first run asks for the guide's activity on its worker, not in onCreate");
    }
}
