package org.hypnos.launcher;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Round 10's shelves on a PC (docs/gaming-lineage/launcher.md, Sort and filter, Collections): each shelf's choice
 * kept in one preference and read back whatever it holds (Shelf), each order and filter, favourites only on a shelf
 * with none (all shown, never an empty shelf), the player's collections (Shelves: made, renamed, moved, deleted, a
 * game in and out, read from damaged JSON, a backup's merged or replacing), and a backup's play times put back
 * (Library.restoreStats: merge keeps the larger, replace the backup's, other games and columns kept).
 *   sh android/launcher/tests/run.sh
 */
public class ShelfTest {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }

    private static void same(String what, Object got, Object want) {
        check(what + ": got " + got + ", want " + want, String.valueOf(got).equals(String.valueOf(want)));
    }

    private static Library.Sys sys(String id, int order) {
        Library.Sys s = new Library.Sys();
        s.id = id; s.name = id.toUpperCase(); s.order = order;
        return s;
    }

    private static Library.Game game(Library.Sys s, String title, long last, long seconds, int plays, long added) {
        Library.Game g = new Library.Game();
        g.sys = s; g.title = title; g.rel = title + ".rom"; g.last = last; g.seconds = seconds; g.plays = plays; g.added = added;
        s.games.add(g);
        return g;
    }

    private static String titles(List<Library.Game> l) {
        StringBuilder b = new StringBuilder();
        for (Library.Game g : l) b.append(b.length() > 0 ? "," : "").append(g.title);
        return b.toString();
    }

    public static void main(String[] args) throws Exception {
        // ---- Shelf: the choice in its preference ------------------------------------------------------------------
        same("Jump back in: by time unless chosen", Shelf.parse(Systems.RECENTS, null).sort, Shelf.RECENT);
        same("Recently added: by date", Shelf.parse(Systems.ADDED, null).sort, Shelf.ADDED);
        same("Favourites: by system (the library's order, as before)", Shelf.parse(Systems.FAVOURITES, null).sort, Shelf.SYSTEM);
        same("a system: A to Z", Shelf.parse("SNES", null).sort, Shelf.NAME);
        Shelf.Choice c = Shelf.parse("SNES", "most;fav;sys=snes");
        check("most;fav;sys=snes read", c.sort == Shelf.MOST && c.favourites && "snes".equals(c.system));
        same("... and written the same", Shelf.format("SNES", c), "most;fav;sys=snes");
        same("the default choice: no preference (removed)", Shelf.format("SNES", new Shelf.Choice(Shelf.NAME)), null);
        same("by name on Jump back in is not its default: kept", Shelf.format(Systems.RECENTS, new Shelf.Choice(Shelf.NAME)), "name");
        Shelf.Choice junk = Shelf.parse("SNES", ";;bogus;sys=;fav=1;9;most");
        check("a damaged preference: what is understood, the rest the default's", junk.sort == Shelf.MOST && !junk.favourites && junk.system == null);
        same("a preference's key per shelf", Shelf.pref("SNES"), "shelf.SNES");

        // ---- Shelf: the orders and filters ------------------------------------------------------------------------
        Library.Sys snes = sys("snes", 2), gba = sys("gba", 1);
        Library.Game zelda = game(snes, "Zelda", 300, 50, 2, 10), mario = game(snes, "mario", 100, 500, 9, 30),
                metroid = game(gba, "Metroid", 200, 50, 5, 20), advance = game(gba, "Advance Wars", 0, 0, 0, 40);
        List<Library.Game> mixed = Arrays.asList(zelda, mario, metroid, advance), one = snes.games;
        check("several systems: mixed", Shelf.mixed(mixed));
        check("one system: not", !Shelf.mixed(one));
        check("by system offered only on a mixed shelf", Shelf.offers(true, Shelf.SYSTEM) && !Shelf.offers(false, Shelf.SYSTEM) && Shelf.offers(false, Shelf.MOST));
        same("the systems, in the shelf's order", Shelf.systems(mixed).size() + ":" + Shelf.systems(mixed).get(0).id, "2:snes");
        Set<Library.Game> fav = new java.util.HashSet<>(Arrays.asList(mario, metroid));
        same("by name (case aside)", titles(Shelf.arrange(mixed, new Shelf.Choice(Shelf.NAME), fav::contains)), "Advance Wars,mario,Metroid,Zelda");
        same("recently played", titles(Shelf.arrange(mixed, new Shelf.Choice(Shelf.RECENT), fav::contains)), "Zelda,Metroid,mario,Advance Wars");
        same("most played (time, then plays)", titles(Shelf.arrange(mixed, new Shelf.Choice(Shelf.MOST), fav::contains)), "mario,Metroid,Zelda,Advance Wars");
        same("recently added", titles(Shelf.arrange(mixed, new Shelf.Choice(Shelf.ADDED), fav::contains)), "Advance Wars,mario,Metroid,Zelda");
        same("by system (systems.conf's order), A to Z in each", titles(Shelf.arrange(mixed, new Shelf.Choice(Shelf.SYSTEM), fav::contains)), "Advance Wars,Metroid,mario,Zelda");
        same("by system on one system's shelf: by name", titles(Shelf.arrange(one, new Shelf.Choice(Shelf.SYSTEM), fav::contains)), "mario,Zelda");
        Shelf.Choice f = new Shelf.Choice(Shelf.NAME);
        f.favourites = true;
        same("favourites only", titles(Shelf.arrange(mixed, f, fav::contains)), "mario,Metroid");
        same("favourites only, none here: all shown (never an empty shelf)", titles(Shelf.arrange(Arrays.asList(zelda, advance), f, fav::contains)), "Advance Wars,Zelda");
        Shelf.Choice s = new Shelf.Choice(Shelf.NAME);
        s.system = "gba";
        same("one system", titles(Shelf.arrange(mixed, s, fav::contains)), "Advance Wars,Metroid");
        s.system = "psx";
        same("a system with no game here any more: all", titles(Shelf.arrange(mixed, s, fav::contains)), "Advance Wars,mario,Metroid,Zelda");
        List<Library.Game> before = new ArrayList<>(mixed);
        Shelf.arrange(mixed, new Shelf.Choice(Shelf.MOST), fav::contains);
        check("the shelf's own list is left as it was", before.equals(mixed));

        // ---- Shelves: the player's collections --------------------------------------------------------------------
        Shelves sh = Shelves.parse(null);
        check("no preference: none", sh.list.isEmpty());
        Shelves.Coll rpg = sh.add("  RPGs\n ");
        same("a name cleaned (one line, trimmed)", rpg.name, "RPGs");
        same("ids from c1", rpg.id, "c1");
        Shelves.Coll rpg2 = sh.add("rpgs");
        same("a taken name made unique", rpg2.name, "rpgs 2");
        check("a game in", Shelves.toggle(rpg, "snes/Zelda.rom") && rpg.games.contains("snes/Zelda.rom"));
        check("... and out", !Shelves.toggle(rpg, "snes/Zelda.rom") && rpg.games.isEmpty());
        Shelves.toggle(rpg, "snes/Zelda.rom");
        Shelves.toggle(rpg, "gba/Metroid.rom");
        same("the collections that hold a game", sh.holding("gba/Metroid.rom").size(), 1);
        check("renamed", sh.rename(rpg2, "Party"));
        check("not to another's name", !sh.rename(rpg2, "rpgs"));
        check("not to nothing", !sh.rename(rpg2, " \t "));
        same("a long name cut to 40", sh.add("x".repeat(60)).name.length(), 40);
        check("moved earlier", sh.move(rpg2, -1) && sh.list.get(0) == rpg2);
        check("not before the first", !sh.move(rpg2, -1));
        sh.delete(sh.list.get(2));
        same("deleted", sh.list.size(), 2);
        Shelves back = Shelves.parse(sh.write());
        same("written and read back", back.list.size() + ":" + back.list.get(0).name + ":" + back.list.get(1).games, "2:Party:[snes/Zelda.rom, gba/Metroid.rom]");
        same("an id kept", back.byTab(Shelves.TAB + rpg.id).name, "RPGs");
        same("a new id after the highest there is", back.nextId(), "c3");
        check("damaged JSON: none, never a crash", Shelves.parse("[{\"name\": \"A\", ").list.isEmpty());
        same("items that aren't collections skipped", Shelves.parse("[1, \"x\", {\"name\": 5}, {\"name\": \"Ok\", \"games\": [\"a/b\", 7]}]").list.size(), 1);
        same("... a game that isn't a string skipped", Shelves.parse("[{\"name\": \"Ok\", \"games\": [\"a/b\", 7]}]").list.get(0).games, "[a/b]");
        StringBuilder many = new StringBuilder("[");
        for (int i = 0; i < 100; i++) many.append(i > 0 ? "," : "").append("{\"name\": \"n").append(i).append("\"}");
        same("at most 64 collections", Shelves.parse(many.append("]").toString()).list.size(), Shelves.MAX);
        check("an isolate or control character never in a name", Shelves.clean("A⁨B\u0007C").equals("ABC"));
        // a backup's collections: merge joins one of the same name, replace is the backup's (HomeMenus, Backup)
        Shelves now = Shelves.parse("[{\"id\": \"c1\", \"name\": \"RPGs\", \"games\": [\"a/1\"]}, {\"id\": \"c2\", \"name\": \"Mine\"}]");
        Map<String, String> ids = now.read(Json.parse("[{\"id\": \"c1\", \"name\": \"rpgs\", \"games\": [\"a/2\"]}, {\"id\": \"c2\", \"name\": \"Theirs\"}, {\"id\": \"c9\", \"name\": \"Gone\"}]"), true);
        same("merge: the same name joined, another added with a new id", now.list.size() + ":" + now.list.get(0).games + ":" + now.list.get(2).id, "4:[a/1, a/2]:c3");
        // (round 11) each collection's sort follows it to the id it has here: the backup's "Theirs" (c2) is c3 here,
        // and its sort must not become the sort of this device's c2 ("Mine")
        Map<String, Object> saved0 = new java.util.LinkedHashMap<>();
        saved0.put("shelf.collection:c1", "most");
        saved0.put("shelf.collection:c2", "added");
        saved0.put("shelf.collection:c7", "name");
        saved0.put("shelf.snes", "recent");
        same("a backup's collection sorts under the ids here (one whose collection didn't come in, left out)",
                Shelves.prefs(saved0, ids), "{shelf.collection:c1=most, shelf.collection:c3=added, shelf.snes=recent}");
        same("... its ids", ids, "{c1=c1, c2=c3, c9=c9}");

        // ---- a backup's play times (Library.restoreStats) ---------------------------------------------------------
        File dir = Files.createTempDirectory("hypnos-shelf").toFile();
        File stats = new File(dir, "playstats.tsv");
        Files.write(stats.toPath(), Arrays.asList("snes/a\t5\t100\t1000\tach", "snes/b\t1\t10\t500", "bad line"));
        Map<String, long[]> saved = new HashMap<>();
        saved.put("snes/a", new long[] { 3, 900, 2000 });
        saved.put("gba/c", new long[] { 2, 60, 300 });
        check("merge written", Library.restoreStats(stats, saved, false));
        same("merge: the larger of each count, other columns kept; other games kept; new ones added",
                Files.readAllLines(stats.toPath()), "[snes/a\t5\t900\t2000\tach, snes/b\t1\t10\t500, bad line, gba/c\t2\t60\t300]");
        check("replace written", Library.restoreStats(stats, saved, true));
        same("replace: the backup's counts", Files.readAllLines(stats.toPath()).get(0), "snes/a\t3\t900\t2000\tach");
        check("no temporary left", !new File(dir, "playstats.tsv.tmp").exists());
        File none = new File(dir, "none.tsv");
        check("no file yet: made", Library.restoreStats(none, saved, false) && Files.readAllLines(none.toPath()).size() == 2);
        for (File x : dir.listFiles()) x.delete();
        dir.delete();

        System.out.println("ShelfTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
