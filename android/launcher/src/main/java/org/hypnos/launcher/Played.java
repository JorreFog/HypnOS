package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Resources;

import java.util.HashMap;

/**
 * A game's play facts in the person's language: "12 h played", "40 min played", "Played once", "Not played yet" (the
 * hero's chip, the game page, TalkBack). Plain enough for the host checks (tests/preview TopBudget: a library's fill).
 *
 * Words: what a library's fill asks for is said once per value (Memo). Home gives every game of the library a tile
 * with its facts when the library is read (HomeActivity.fill, on the main thread before the first frame): 5000 games
 * were 5000 plural lookups and 5000 NumberFormats made (Lang.number), where most of a library says the same few
 * things ("Not played yet", "1 h played"): now one lookup each.
 */
final class Played {
    /** the words for seconds played over plays starts */
    static String of(Context c, long seconds, int plays) {
        Resources r = c.getResources();
        if (seconds >= 3600) return r.getQuantityString(R.plurals.top_played_hours, (int) (seconds / 3600), Lang.number(c, seconds / 3600));
        if (seconds >= 60) return r.getQuantityString(R.plurals.top_played_minutes, (int) (seconds / 60), Lang.number(c, seconds / 60));
        return plays >= 1 ? r.getQuantityString(R.plurals.top_played_times, plays, Lang.number(c, plays)) : c.getString(R.string.top_not_played);
    }

    /** what the words depend on: the unit (hours, minutes, starts) and its count; the same key, the same words */
    static long key(long seconds, int plays) {
        if (seconds >= 3600) return 3L << 60 | seconds / 3600;
        if (seconds >= 60) return 2L << 60 | seconds / 60;
        return plays >= 1 ? 1L << 60 | plays : 0;
    }

    /** the words for one fill (one language: made for it and dropped after), each value's said once */
    static final class Memo {
        private final Context c;
        private final HashMap<Long, String> said = new HashMap<>();
        /** the values looked up (the checks) */
        int lookups;

        Memo(Context c) { this.c = c; }

        String of(long seconds, int plays) {
            long k = key(seconds, plays);
            String s = said.get(k);
            if (s == null) {
                s = Played.of(c, seconds, plays);
                said.put(k, s);
                lookups++;
            }
            return s;
        }
    }

    private Played() { }
}
