package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;

/**
 * What the bottom screen's notifications, quick settings and player decide without Android (docs/gaming-lineage/
 * launcher.md, "Notifications, quick settings and the player"): which notifications the list shows and in what order,
 * the count in the status row, when it stays quiet, Do Not Disturb while a game is in front, the quick settings'
 * layout and the pad's moves through it, a slider's steps, and the player's state. Plain Java: tests/java/ShadeTest.
 * ShadeView draws it, Notices, Media and Quick are its Android side.
 */
final class Shade {
    private Shade() {}

    // ---- notifications ------------------------------------------------------------------------------------------
    /** one notification as the list shows it (Notices makes it from a StatusBarNotification) */
    static final class Notice {
        /** the system's key (dismissing it), the app's package and name, its words, when it was posted */
        final String key, pkg;
        String app, title, text;
        long when;
        /** the app may be told it was dismissed (not an ongoing one, nor one the app keeps: FLAG_NO_CLEAR) */
        boolean clearable;
        /** opening it takes it off the list (FLAG_AUTO_CANCEL) */
        boolean autoCancel;
        /** a group's summary (shown only when none of its group is), and the group */
        boolean summary;
        String group;
        /** the app's icon (a Bitmap on the device; null: its letter) and what A opens (a PendingIntent; null: the app) */
        Object icon, open;
        /** the notification's own colour (0: none) */
        int color;

        Notice(String key, String pkg) { this.key = key; this.pkg = pkg; }

        @Override public String toString() { return key; }
    }

    /**
     * The list shown: newest first; a group's summary left out when one of its group is there (the two said the same
     * thing twice), one with neither a title nor a text left out (nothing to read: a foreground service's empty one).
     */
    static List<Notice> shown(List<Notice> all) {
        List<Notice> out = new ArrayList<>();
        for (Notice n : all) {
            if (empty(n.title) && empty(n.text)) continue;
            if (n.summary && n.group != null && grouped(all, n)) continue;
            out.add(n);
        }
        out.sort(NEWEST);
        return out;
    }

    private static boolean grouped(List<Notice> all, Notice s) {
        for (Notice n : all) if (n != s && !n.summary && s.group.equals(n.group) && s.pkg.equals(n.pkg) && !(empty(n.title) && empty(n.text))) return true;
        return false;
    }

    static final Comparator<Notice> NEWEST = (a, b) -> Long.compare(b.when, a.when);

    private static boolean empty(String s) { return s == null || s.trim().isEmpty(); }

    /** how many "Clear all" takes away (the ones the app lets go) */
    static int clearable(List<Notice> l) {
        int n = 0;
        for (Notice x : l) if (x.clearable) n++;
        return n;
    }

    /**
     * The status row's count as drawn: the number shown, 9+ past 9 (a count for the eye, TalkBack says the number).
     * null: no badge (none).
     */
    static String badge(int count, java.util.function.LongFunction<String> number) {
        if (count <= 0) return null;
        return count > BADGE_MAX ? number.apply(BADGE_MAX) + "+" : number.apply(count);
    }
    static final int BADGE_MAX = 9;

    /**
     * Quiet while playing: with the setting on and a game in front, a notification that comes is not announced on the
     * bottom screen (the bell's pulse, TalkBack's word); the list and its count still follow.
     */
    static boolean quiet(boolean setting, boolean gameInFront) { return setting && gameInFront; }

    // ---- Do Not Disturb while a game is in front (NotificationListenerService.requestInterruptionFilter) ---------------
    /** the platform's interruption filters (NotificationListenerService.INTERRUPTION_FILTER_*) */
    static final int FILTER_UNKNOWN = 0, FILTER_ALL = 1, FILTER_PRIORITY = 2, FILTER_NONE = 3, FILTER_ALARMS = 4;
    /** what to do: nothing, ask for priority only (a game came to the front), or ask for all again (it went) */
    static final int DND_KEEP = 0, DND_ON = 1, DND_OFF = 2;

    /**
     * The filter to ask for now. On Android 15 and later a listener's request is its own mode (an implicit zen rule
     * of the launcher's: Settings > Modes names it), never the person's Do Not Disturb nor the Thor menu's rule, and
     * asking for "all" again turns off only that mode. So: setting on and a game in front, priority only, but only
     * over "all" (with the person's own or the Thor menu's already on, nothing is added); given back whenever this
     * asked for it (ours), whatever else is in force now (the person's or the Thor menu's stays).
     */
    static int dnd(boolean setting, boolean gameInFront, int now, boolean ours) {
        boolean want = setting && gameInFront;
        if (want && !ours && now == FILTER_ALL) return DND_ON;
        if (!want && ours) return DND_OFF;
        return DND_KEEP;
    }

    /**
     * Quiet while playing's Do Not Disturb as ShadeLink looks at it: what the last look settled (-1 none yet, so a
     * process's first look always settles, and a mode left ours by a launcher that ended mid-game is given back; 0 not
     * wanted, 1 wanted) and whether the mode in force is ours (kept by ShadeLink: "bottom.dndOurs").
     */
    static final class Dnd {
        int looked = -1;
        boolean ours;

        /**
         * Looks again (a game came or went, the setting, the filter changed): asks through request (true: the system
         * took it) once per change of what is wanted. An ask that fails (the listener gone in between) is not
         * settled: the next look asks again. true: ours changed.
         */
        boolean look(boolean setting, boolean gameInFront, int now, java.util.function.IntPredicate request) {
            int w = setting && gameInFront ? 1 : 0;
            if (w == looked) return false;
            int act = dnd(setting, gameInFront, now, ours);
            if (act != DND_KEEP && !request.test(act == DND_ON ? FILTER_PRIORITY : FILTER_ALL)) return false;
            looked = w;
            boolean was = ours;
            if (act == DND_ON) ours = true;
            else if (act == DND_OFF) ours = false;
            return ours != was;
        }
    }

    // ---- when -----------------------------------------------------------------------------------------------------
    /** the time is the day's (said as a time), or another day's (said as a date) */
    static boolean today(long when, long now, TimeZone z) {
        Calendar a = Calendar.getInstance(z), b = Calendar.getInstance(z);
        a.setTimeInMillis(when);
        b.setTimeInMillis(now);
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    // ---- quick settings ---------------------------------------------------------------------------------------------
    /** the quick settings: Restart normally (safe mode), the four switches, the two sliders, quiet while playing, the list */
    static final int Q_SAFE = 0, Q_WIFI = 1, Q_BT = 2, Q_AIRPLANE = 3, Q_ROTATE = 4, Q_BRIGHT = 5, Q_VOLUME = 6, Q_QUIET = 7, Q_NOTICES = 8;
    static final int Q_COUNT = 9;

    /** whether a setting is a switch tile (A flips it), a slider (left and right move it) or a button (A acts) */
    static boolean toggle(int q) { return q == Q_WIFI || q == Q_BT || q == Q_AIRPLANE || q == Q_ROTATE || q == Q_QUIET; }
    static boolean slider(int q) { return q == Q_BRIGHT || q == Q_VOLUME; }

    /**
     * The sheet's rows, top to bottom, each a few settings side by side: Restart normally first in safe mode, the
     * switches (rotation lock only where it means something: a screen that turns), brightness, volume, then quiet while
     * playing and the notifications (where the listener is on: not in safe mode). Never empty. narrow: the switches
     * two to a row (their names don't fit a row of all of them: a large font, a long language).
     */
    static int[][] layout(boolean safe, boolean rotation, boolean notices, boolean narrow) {
        List<int[]> rows = new ArrayList<>();
        if (safe) rows.add(new int[] { Q_SAFE });
        if (!narrow) rows.add(rotation ? new int[] { Q_WIFI, Q_BT, Q_AIRPLANE, Q_ROTATE } : new int[] { Q_WIFI, Q_BT, Q_AIRPLANE });
        else {
            rows.add(new int[] { Q_WIFI, Q_BT });
            rows.add(rotation ? new int[] { Q_AIRPLANE, Q_ROTATE } : new int[] { Q_AIRPLANE });
        }
        rows.add(new int[] { Q_BRIGHT });
        rows.add(new int[] { Q_VOLUME });
        if (notices) rows.add(new int[] { Q_QUIET, Q_NOTICES });
        return rows.toArray(new int[0][]);
    }

    /**
     * Up or down from column col of row from to row to: the column under the same place (the middle of the one left,
     * as a share of the row), so a move up and back down lands where it started in rows of the same width; from a
     * row of one (a slider, as wide as the sheet) the row's first, where reading starts.
     */
    static int column(int[][] rows, int from, int col, int to) {
        int a = rows[from].length, b = rows[to].length;
        if (a == b) return Math.min(col, b - 1);
        if (a == 1) return 0;
        float mid = (col + 0.5f) / a;
        return Math.max(0, Math.min(b - 1, (int) (mid * b)));
    }

    /** where setting q is ({row, column}), or null: not in the layout */
    static int[] find(int[][] rows, int q) {
        for (int r = 0; r < rows.length; r++) for (int c = 0; c < rows[r].length; c++) if (rows[r][c] == q) return new int[] { r, c };
        return null;
    }

    /** a slider's steps: SLIDER_STEPS across its range, at least 1 (a volume of 15 steps moves 1) */
    static final int SLIDER_STEPS = 16;

    /** the value a step in dir (-1, 1) takes a slider at value in 0..max to, within it */
    static int step(int value, int max, int dir) {
        if (max <= 0) return 0;
        int by = Math.max(1, Math.round(max / (float) SLIDER_STEPS));
        return Math.max(0, Math.min(max, value + dir * by));
    }

    /** a setting's state: on, off, or not available (the system refused it or the device has none: A opens its page) */
    static final int OFF = 0, ON = 1, NONE = -1;

    // ---- the player (MediaSession) ------------------------------------------------------------------------------------
    /** what the status row's player does: the one before, play or pause, the next */
    static final int MEDIA_PREV = 0, MEDIA_PLAY = 1, MEDIA_NEXT = 2;

    /**
     * Whether the player shows: a session with something to name (a title) that is playing, or paused within
     * MEDIA_KEEP_MS of its last play (a pause to talk keeps it; a session left paused for long goes from the row).
     */
    static boolean playerShown(String title, boolean playing, long pausedAt, long now) {
        if (title == null || title.trim().isEmpty()) return false;
        return playing || pausedAt > 0 && now - pausedAt <= MEDIA_KEEP_MS;
    }
    static final long MEDIA_KEEP_MS = 10 * 60_000L;

    /** ms from now until a player paused at pausedAt leaves the row (playerShown false), 0 if it has */
    static long playerLeaves(long pausedAt, long now) { return Math.max(0, pausedAt + MEDIA_KEEP_MS + 1 - now); }

    // ---- the settings kept (the launcher's preferences, "hypnos") and those in HypnOS's backup ----------------------------
    /** quiet while playing (on by default); whether the Do Not Disturb in force is the one this asked for */
    static final String KEY_QUIET = "bottom.quiet", KEY_DND_OURS = "bottom.dndOurs";	// (not shown: preferences' keys)
    /** Open at startup's choice (AutoLaunch's; its boot number is this boot's only) */
    static final String KEY_AUTOSTART = "autostart";	// (not shown: a preference's key)

    /**
     * The keys in the backup's "bottom" area (docs/gaming-lineage/backup.md): quiet while playing and the app or game
     * opened at startup. Not whether Do Not Disturb is ours (this boot's), nor the boot the choice last opened in.
     */
    static boolean backedUp(String k) { return KEY_QUIET.equals(k) || KEY_AUTOSTART.equals(k); }
}
