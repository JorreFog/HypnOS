package org.hypnos.launcher;

/**
 * Which of the Thor's screens can be used now, from the displays as the system lists them: the bottom panel can be
 * turned off in the Thor's settings (its display stays, off) or be missing altogether (disabled, or a build for a
 * one-screen device), and a TV comes and goes with the dock. Plain Java (the display's id, flags and state as ints,
 * android.view.Display's values), so the host checks the decisions with the list changing (tests/java GestureTest):
 * Gestures (where the tray shows, whether a card can be thrown to the other screen), Keys.select and the bottom
 * screen's foot (whether Select offers the other screen).
 */
final class Screens {
    /** android.view.Display's values: its flags and its states (a display that is not there: GONE) */
    static final int FLAG_PRIVATE = 1 << 2, FLAG_PRESENTATION = 1 << 3, STATE_UNKNOWN = 0, STATE_OFF = 1, STATE_ON = 2, GONE = -1;
    static final int DEFAULT_DISPLAY = 0;

    /** the bottom screen among the displays (ids and flags side by side): the first public one that isn't the top; -1: none */
    static int bottom(int[] ids, int[] flags) {
        for (int i = 0; i < ids.length; i++)
            if (ids[i] != DEFAULT_DISPLAY && (flags[i] & FLAG_PRIVATE) == 0 && (flags[i] & FLAG_PRESENTATION) == 0) return ids[i];
        return -1;
    }

    /** a screen that can be used: there and not turned off (one whose state the system has not said yet counts as on) */
    static boolean on(int state) { return state != GONE && state != STATE_OFF; }

    /** the tray on the bottom screen (true) or the top one: the bottom one only while it is there and on */
    static boolean trayOnBottom(int bottomState) { return on(bottomState); }

    /** both screens there and on: a card can be thrown from one to the other */
    static boolean both(int topState, int bottomState) { return on(topState) && on(bottomState); }

    /** Select offers the other screen (and its hint shows): its launcher activity is there and its display is on */
    static boolean selectOffered(boolean otherActivity, int otherState) { return otherActivity && on(otherState); }

    /**
     * the index of the other screen in ids (its flags and states beside it), or -1: none. The other screen is the
     * first display that isn't the default one and has none of the flags excluded (private: a virtual display;
     * presentation: an external one mirrored or shown to, not a launcher's screen); with on, it must not be off
     * (stateOff: Display.STATE_OFF, the bottom panel turned off with the Thor's switch)
     */
    static int other(int[] ids, int[] flags, int[] states, int defaultId, int excluded, int stateOff, boolean on) {
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == defaultId || (flags[i] & excluded) != 0) continue;
            if (on && states[i] == stateOff) continue;
            return i;
        }
        return -1;
    }

    private Screens() { }
}
