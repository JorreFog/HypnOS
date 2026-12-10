package org.hypnos.launcher;

/**
 * Which display is the launcher's other screen (the Thor's bottom panel), from the display list as DisplayManager
 * gives it: plain Java, so the host checks run it with the list changing (a panel turned off, a display unplugged,
 * an external one plugged in). Core passes Display's own constants.
 */
final class Screens {
    private Screens() { }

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
}
