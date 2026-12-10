package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The player's own shelves (collections): each a name and its games ("<system>/<file under its folder>", as the
 * favourites), in the order the player put them; shown as tabs after Jump back in, Favourites and Recently added.
 * Kept as JSON in the preference "collections" and in the backup (BackupFormat: merged by name). A collection's id
 * never changes (its tab's focus and sort are kept by it), its name is the player's. Plain Java (no Android): the
 * host checks it (tests/preview ShelfTest). A preference that doesn't parse is no collections, never a throw.
 */
final class Shelves {
    static final class Coll {
        /** what the collection is, whatever it is called: "c1", "c2"... */
        final String id;
        String name;
        /** its games, in the order they were added */
        final List<String> games = new ArrayList<>();
        Coll(String id, String name) { this.id = id; this.name = name; }
        /** its tab's id (TopView.Row.id): never a system's name nor a built-in tab's */
        String tab() { return TAB + id; }
    }

    /** the prefix of a collection's tab id */
    static final String TAB = Systems.COLLECTION_TAB;
    /** the preference */
    static final String PREF = "collections";	// (not shown: a preference's key)
    /** at most this many collections, and games in one (a hand-edited preference never makes thousands of tabs) */
    static final int MAX = 64, MAX_GAMES = 5000;

    final List<Coll> list = new ArrayList<>();

    /** the collections in a preference's JSON (null or broken: none) */
    static Shelves parse(String json) {
        Shelves s = new Shelves();
        if (json == null || json.isEmpty()) return s;
        try { s.read(Json.parse(json), false); }
        catch (Json.Bad e) { s.list.clear(); }
        return s;
    }

    /** the collections as JSON values: [{"id": "c1", "name": "RPGs", "games": ["snes/a.sfc", ...]}, ...] */
    List<Object> toJson() {
        List<Object> out = new ArrayList<>();
        for (Coll c : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id);	// (not shown: JSON keys)
            m.put("name", c.name);	// (not shown: JSON keys)
            m.put("games", new ArrayList<>(c.games));	// (not shown: JSON keys)
            out.add(m);
        }
        return out;
    }

    /** the preference's text */
    String write() { return Json.write(toJson()); }

    /**
     * JSON's collections added (a parsed preference, or a backup's). merge: one of the same name as one here gives it
     * the games it lacks; else a new collection (a new id if its id is taken). Items that aren't collections skipped.
     * Each id the JSON gave and the id its collection has here (another, after a merge): what prefs() moves by.
     */
    Map<String, String> read(Object json, boolean merge) {
        Map<String, String> ids = new LinkedHashMap<>();
        if (!(json instanceof List)) return ids;
        for (Object o : (List<?>) json) {
            Map<String, Object> m = BackupFormat.object(o);
            if (m == null || !(m.get("name") instanceof String)) continue;	// (not shown: a JSON key)
            String name = clean((String) m.get("name"));	// (not shown: a JSON key)
            if (name.isEmpty()) continue;
            Coll c = merge ? named(name) : null;
            if (c == null) {
                if (list.size() >= MAX) continue;
                Object id = m.get("id");	// (not shown: a JSON key)
                String want = id instanceof String && ((String) id).matches("c[0-9]{1,9}") ? (String) id : null;	// (not shown: an id's pattern)
                c = new Coll(want != null && byId(want) == null ? want : nextId(), name);
                list.add(c);
            }
            if (m.get("id") instanceof String) ids.put((String) m.get("id"), c.id);	// (not shown: a JSON key)
            Set<String> have = new LinkedHashSet<>(c.games);
            for (String g : BackupFormat.strings(m.get("games"))) if (have.size() < MAX_GAMES && !g.isEmpty()) have.add(g);	// (not shown: a JSON key)
            c.games.clear();
            c.games.addAll(have);
        }
        return ids;
    }

    /**
     * a backup's preferences with each collection's sort and filter ("shelf.collection:<id>") under the id its
     * collection got here (read's ids): after a merge, a backup's c2 may be c3 here, and its sort must not land on
     * the c2 that is here. One whose collection didn't come in is left out. A new map; prefs isn't changed.
     */
    static Map<String, Object> prefs(Map<String, Object> prefs, Map<String, String> ids) {
        Map<String, Object> out = new LinkedHashMap<>();
        String at = Shelf.pref(TAB);
        for (Map.Entry<String, Object> e : prefs.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith(at)) { out.put(k, e.getValue()); continue; }
            String id = ids.get(k.substring(at.length()));
            if (id != null) out.put(Shelf.pref(TAB + id), e.getValue());
        }
        return out;
    }

    /** a name as kept: one line, no isolates or control characters, 40 characters at most */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        s.codePoints().filter(cp -> !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
                .forEach(b::appendCodePoint);
        String t = b.toString().trim().replaceAll("\\s+", " ");	// (not shown: a pattern)
        return t.codePointCount(0, t.length()) <= 40 ? t : t.substring(0, t.offsetByCodePoints(0, 40)).trim();
    }

    Coll byId(String id) {
        for (Coll c : list) if (c.id.equals(id)) return c;
        return null;
    }

    /** the collection whose tab is this (TopView.Row.id), or null */
    Coll byTab(String tab) {
        return tab != null && tab.startsWith(TAB) ? byId(tab.substring(TAB.length())) : null;
    }

    Coll named(String name) {
        for (Coll c : list) if (c.name.equalsIgnoreCase(name)) return c;
        return null;
    }

    /** an id no collection here has ("c" and one more than the highest; a deleted one's may come again: its sort goes with it) */
    String nextId() {
        long top = 0;
        for (Coll c : list) {
            try { top = Math.max(top, Long.parseLong(c.id.substring(1))); } catch (NumberFormatException | IndexOutOfBoundsException e) { /* (not ours) */ }
        }
        return "c" + (top + 1);	// (not shown: an id)
    }

    /** a new collection named name (made unique: "Name 2" if taken) at the end; null: there are MAX already */
    Coll add(String name) {
        if (list.size() >= MAX) return null;
        String n = clean(name), base = n;
        for (int k = 2; named(n) != null; k++) n = base + " " + k;
        Coll c = new Coll(nextId(), n);
        list.add(c);
        return c;
    }

    /** game in c or out of it; true: it is in now */
    static boolean toggle(Coll c, String game) {
        if (c.games.remove(game)) return false;
        if (c.games.size() < MAX_GAMES) c.games.add(game);
        return true;
    }

    /** c renamed (false: an empty name, or another collection's) */
    boolean rename(Coll c, String name) {
        String n = clean(name);
        Coll other = named(n);
        if (n.isEmpty() || other != null && other != c) return false;
        c.name = n;
        return true;
    }

    /** c one place earlier (dir -1) or later (1) among the collections' tabs; false: it is at that end */
    boolean move(Coll c, int dir) {
        int i = list.indexOf(c), j = i + dir;
        if (i < 0 || j < 0 || j >= list.size()) return false;
        list.set(i, list.get(j));
        list.set(j, c);
        return true;
    }

    void delete(Coll c) { list.remove(c); }

    /** the collections that hold game */
    List<Coll> holding(String game) {
        List<Coll> out = new ArrayList<>();
        for (Coll c : list) if (c.games.contains(game)) out.add(c);
        return out;
    }
}
