package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * How a shelf (a tab of games) is sorted and filtered, chosen per shelf and kept across reboots (the preference
 * "shelf.<the tab's id>"): by name, the games played last first, the most played first, the newest files first, or
 * by system (the library's order of systems, then by name); favourites only; one system only (on a shelf of several systems). Plain Java (no Android): the host
 * checks it (tests/java ShelfTest), Home applies it when it fills the tabs (HomeActivity.fill).
 */
final class Shelf {
    /** the orders */
    static final int NAME = 0, RECENT = 1, MOST = 2, ADDED = 3, SYSTEM = 4;
    /** each order's word in the preference (never shown) */
    private static final String[] KEYS = { "name", "recent", "most", "added", "system" };	// (not shown: a preference's values)
    /** the preference's key for a shelf */
    static String pref(String shelf) { return "shelf." + shelf; }	// (not shown: a preference's key)

    /** a shelf's choice: its order, favourites only, one system only (null: all) */
    static final class Choice {
        int sort;
        boolean favourites;
        String system;
        Choice(int sort) { this.sort = sort; }
        boolean filtered() { return favourites || system != null; }
    }

    /** the order a shelf has before the player picks one: Jump back in by time, Recently added by date, else A to Z */
    static int defaultSort(String shelf) {
        if (Systems.RECENTS.equals(shelf)) return RECENT;
        if (Systems.ADDED.equals(shelf)) return ADDED;
        // (Favourites: the library's order, each system's together, as before there was a choice)
        if (Systems.FAVOURITES.equals(shelf)) return SYSTEM;
        return NAME;
    }

    /** the shelf's choice from its preference ("most;fav;sys=snes"); anything not understood is the default's */
    static Choice parse(String shelf, String value) {
        Choice c = new Choice(defaultSort(shelf));
        if (value == null) return c;
        for (String part : value.split(";")) {
            if (part.equals("fav")) { c.favourites = true; continue; }	// (not shown: a preference's value)
            if (part.startsWith("sys=") && part.length() > 4) { c.system = part.substring(4); continue; }	// (not shown: a preference's value)
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(part)) c.sort = i;
        }
        return c;
    }

    /** the preference's value for a choice; null: the shelf's default (the preference removed) */
    static String format(String shelf, Choice c) {
        if (c.sort == defaultSort(shelf) && !c.filtered()) return null;
        StringBuilder b = new StringBuilder(KEYS[c.sort]);
        if (c.favourites) b.append(";fav");	// (not shown: a preference's value)
        if (c.system != null) b.append(";sys=").append(c.system);	// (not shown: a preference's value)
        return b.toString();
    }

    /** the orders a shelf offers: by system only where it holds several systems */
    static boolean offers(boolean mixed, int sort) { return sort != SYSTEM || mixed; }

    /** a shelf of several systems' games (Jump back in, Favourites, Recently added, a collection) */
    static boolean mixed(List<Library.Game> games) {
        Library.Sys first = null;
        for (Library.Game g : games) {
            if (first == null) first = g.sys;
            else if (g.sys != first) return true;
        }
        return false;
    }

    /** the systems on a shelf, in the order their games first appear: the filter's choices */
    static List<Library.Sys> systems(List<Library.Game> games) {
        Set<Library.Sys> s = new LinkedHashSet<>();
        for (Library.Game g : games) s.add(g.sys);
        return new ArrayList<>(s);
    }

    private static final Comparator<Library.Game> BY_NAME = (a, b) -> {
        int c = a.title.compareToIgnoreCase(b.title);
        return c != 0 ? c : a.rel.compareTo(b.rel);
    };

    /** the comparator of an order (ties: by name, so the same games always come in the same order) */
    static Comparator<Library.Game> order(int sort) {
        switch (sort) {
            case RECENT: return Comparator.<Library.Game>comparingLong(g -> -g.last).thenComparing(BY_NAME);
            case MOST: return Comparator.<Library.Game>comparingLong(g -> -g.seconds).thenComparingInt(g -> -g.plays).thenComparing(BY_NAME);
            case ADDED: return Comparator.<Library.Game>comparingLong(g -> -g.added).thenComparing(BY_NAME);
            case SYSTEM: return Comparator.<Library.Game>comparingInt(g -> g.sys.order).thenComparing(g -> g.sys.id).thenComparing(BY_NAME);
            default: return BY_NAME;
        }
    }

    /**
     * the shelf's games as the choice shows them: filtered (favourite: whether a game is one), then sorted. A
     * system filter whose system has no game here any more shows them all, and so does favourites only on a shelf with none; an order the shelf doesn't offer is by
     * name. A new list; games itself is not changed.
     */
    static List<Library.Game> arrange(List<Library.Game> games, Choice c, Predicate<Library.Game> favourite) {
        List<Library.Game> out = new ArrayList<>(games.size());
        boolean sysThere = false, anyFav = false;
        // (favourites only, but none of the shelf's is one: all shown, never an empty shelf the sheet can't be found from)
        if (c.favourites) for (Library.Game g : games) if (favourite.test(g)) { anyFav = true; break; }
        if (c.system != null) for (Library.Game g : games) if (c.system.equals(g.sys.id)) { sysThere = true; break; }
        for (Library.Game g : games) {
            if (anyFav && !favourite.test(g)) continue;
            if (sysThere && !c.system.equals(g.sys.id)) continue;
            out.add(g);
        }
        int sort = offers(mixed(games), c.sort) ? c.sort : NAME;
        // (the shelf's own order kept where it is that order already: Jump back in by time, a system A to Z)
        Collections.sort(out, order(sort));
        return out;
    }

    private Shelf() { }
}
