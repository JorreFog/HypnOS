package org.hypnos.launcher;

/**
 * Open at startup (docs/gaming-lineage/launcher.md, "Open at startup"; parity row apps.auto_launch): the decisions
 * AutoLaunch makes that need no Android, so the host tests (tests/java/AutoTest) cover them.
 *
 * A person picks one app or game (or none, the default) in its options on the bottom screen. It is kept as one string:
 * "app:" and the activity's package/class, or "game:" and the game's key (GamePage.key: system id/path). At a boot the
 * launcher opens it once, after its first frame is drawn and the boot animation is gone, after a short notice during
 * which holding B (or Back, or Esc on a keyboard) keeps Home; never in safe mode, never before the first run is
 * finished, never twice in one boot (a launcher restarted in the same boot doesn't open it again), and not when
 * something was started meanwhile.
 */
final class AutoRules {
    private AutoRules() {}

    static final String APP = "app:", GAME = "game:";	// (not shown: kept in the launcher's preferences)

    /** an app's choice (its launch activity) */
    static String app(String pkg, String activity) { return APP + pkg + "/" + activity; }
    /** a game's choice (GamePage.key) */
    static String game(String key) { return GAME + key; }
    static boolean isApp(String choice) { return choice != null && choice.startsWith(APP) && choice.length() > APP.length(); }
    static boolean isGame(String choice) { return choice != null && choice.startsWith(GAME) && choice.length() > GAME.length(); }
    /** what follows the kind: the package/class or the game's key; null for none or a choice not understood */
    static String target(String choice) {
        return isApp(choice) ? choice.substring(APP.length()) : isGame(choice) ? choice.substring(GAME.length()) : null;
    }
    /** an app choice's package (null: not an app) */
    static String pkg(String choice) {
        String t = isApp(choice) ? target(choice) : null;
        int s = t == null ? -1 : t.indexOf('/');
        return s <= 0 ? null : t.substring(0, s);
    }

    /**
     * The choice as kept in the preferences, whatever is there: a string this understands, else none (null). A file
     * left by another version, edited, or half written holds an int or a set under the key: SharedPreferences'
     * getString threw ClassCastException for it, on the bottom screen's main thread as its options opened.
     */
    static String choiceOf(Object kept) {
        return kept instanceof String && target((String) kept) != null ? (String) kept : null;
    }

    /** the boot last handled as kept (an int), else -1: never (anything else there is as good as none) */
    static int bootOf(Object kept) { return kept instanceof Integer ? (Integer) kept : -1; }

    /**
     * The option's switch flipped on item: it becomes the one (replacing any other: only one opens at startup), or, if
     * it was the one, none. Returns what to keep (null: none).
     */
    static String toggle(String current, String item) {
        if (item == null) return current;
        return item.equals(current) ? null : item;
    }

    // what decide() says
    static final int START = 0, NO_CHOICE = 1, SAFE_MODE = 2, FIRST_RUN = 3, DONE_THIS_BOOT = 4, LATE = 5, BUSY = 6;
    /** without the boot count (Settings.Global.BOOT_COUNT unreadable): only this soon after the boot */
    static final long LATE_MS = 3 * 60_000L;

    /**
     * Whether to open the choice at this start of the launcher. bootCount: this boot's number (-1: unknown); doneBoot:
     * the boot it was last handled in (opened or cancelled; -1: never); sinceBoot: ms since the boot (elapsedRealtime);
     * busy: a game or app was started meanwhile (by the person, or the system brought one back).
     */
    static int decide(String choice, boolean safeMode, boolean firstRunPending, int bootCount, int doneBoot, long sinceBoot, boolean busy) {
        if (target(choice) == null) return NO_CHOICE;
        if (safeMode) return SAFE_MODE;
        if (firstRunPending) return FIRST_RUN;
        if (bootCount >= 0 ? bootCount == doneBoot : sinceBoot > LATE_MS) return bootCount >= 0 ? DONE_THIS_BOOT : LATE;
        if (busy) return BUSY;
        return START;
    }

    /** how long the notice shows before the choice opens (ms): time to hold B */
    static final long GRACE_MS = 3000;
    /** the most the start waits for the launcher's first frame (ms): Countdown.late */
    static final long FRAME_WAIT_MS = 10_000;

    /**
     * One start's steps: WAIT (for the launcher's first frame and the boot animation's end), COUNT (the notice shown,
     * GRACE_MS to go), then OPENED or KEPT (B held: Home stays). Each step once; nothing after OPENED or KEPT.
     */
    static final class Countdown {
        static final int WAIT = 0, COUNT = 1, OPENED = 2, KEPT = 3;
        private int state = WAIT;
        private boolean framed, bootGone;
        private long countFrom, made = -1;

        Countdown() { }
        /** made at now (uptime ms): late() counts FRAME_WAIT_MS from here */
        Countdown(long now) { made = now; }

        int state() { return state; }

        /** the launcher's first frame is on the screen. true: the notice is to be shown now (COUNT begins) */
        boolean frame(long now) { framed = true; return begin(now); }
        /** the boot animation is gone. true: the notice is to be shown now */
        boolean bootGone(long now) { bootGone = true; return begin(now); }

        /**
         * FRAME_WAIT_MS after it was made, the window's first frame never heard of (the screen that offered was made again
         * or hidden before it drew: its frame-commit callback never comes): taken as drawn, so the notice still shows and
         * B is not held for ever as the notice's. true: the notice is to be shown now
         */
        boolean late(long now) {
            if (made >= 0 && now - made >= FRAME_WAIT_MS) framed = true;
            return begin(now);
        }

        private boolean begin(long now) {
            if (state != WAIT || !framed || !bootGone) return false;
            state = COUNT;
            countFrom = now;
            return true;
        }

        /** when the choice opens (uptime ms), or -1 (not counting) */
        long due() { return state == COUNT ? countFrom + GRACE_MS : -1; }

        /**
         * a key's down (its code: KeyEvent's). B, Back and Esc keep Home, while waiting and counting (a key held from
         * the boot animation on comes as its down once the launcher has the focus). true: taken (it kept Home now or
         * the notice is up: the key is the notice's, not the screen's)
         */
        boolean key(int code) {
            if (state != WAIT && state != COUNT) return false;
            if (code != KEYCODE_BUTTON_B && code != KEYCODE_BACK && code != KEYCODE_ESCAPE) return false;
            state = KEPT;
            return true;
        }

        /** the time has come (now: uptime ms). true: open it now (OPENED); false: not yet, or kept, or opened already */
        boolean fire(long now) {
            if (state != COUNT || now < countFrom + GRACE_MS) return false;
            state = OPENED;
            return true;
        }
    }

    // KeyEvent's codes (plain Java here)
    static final int KEYCODE_BACK = 4, KEYCODE_BUTTON_B = 97, KEYCODE_ESCAPE = 111;
}
