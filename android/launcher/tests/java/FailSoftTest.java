package org.hypnos.launcher;

import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The top screen's start, failing soft (docs/gaming-lineage/launcher.md, Fail soft): each fault injected on a PC and
 * the launcher's part checked to go on, with what it shows said by the source.
 *   - Prefs: a preference of the wrong type (a restored or hand-edited file) read as its default, logged and removed,
 *     never a ClassCastException at the start (the HOME app in a crash loop); its removal refused, still no throw.
 *   - Library: no storage picked (its service missing or refusing: scan(null)), a roms folder missing, a file where
 *     the folder should be, a playstats.tsv of random bytes, of a folder, or of 2 MB of lines: no throw, no games.
 *   - Library.record on a full disk (its temporary a link to /dev/full: a real ENOSPC): the old file kept whole.
 *   - the source: no preference read past Prefs in Home and GamePage; the safe-mode gates (backdrops, stick lights,
 *     the first run, Open at startup, the window gestures); the empty panel's reason and the notice set on each fill;
 *     the storage picked with its service missing; "Restart normally" first among the options in safe mode.
 *   java org.hypnos.launcher.FailSoftTest <src/main/java/org/hypnos/launcher> <systems.conf>
 */
public final class FailSoftTest {
    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "ok   " : "FAIL ") + what);
    }

    /** a map as SharedPreferences: each getter casts as the platform's does (a value of another type throws) */
    static final class Fake implements SharedPreferences {
        final Map<String, Object> map = new HashMap<>();
        boolean refuseEdits;
        int removes;
        @Override public String getString(String k, String d) { Object v = map.get(k); return v == null ? d : (String) v; }
        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String k, Set<String> d) { Object v = map.get(k); return v == null ? d : (Set<String>) v; }
        @Override public long getLong(String k, long d) { Object v = map.get(k); return v == null ? d : (Long) v; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = map.get(k); return v == null ? d : (Boolean) v; }
        @Override public int getInt(String k, int d) { Object v = map.get(k); return v == null ? d : (Integer) v; }
        @Override public Editor edit() {
            if (refuseEdits) throw new IllegalStateException("refused");
            return new Editor() {
                final List<String> gone = new ArrayList<>();
                @Override public Editor remove(String k) { gone.add(k); return this; }
                @Override public void apply() { for (String k : gone) { map.remove(k); removes++; } }
            };
        }
    }

    public static void main(String[] a) throws Exception {
        File src = new File(a[0]);
        File systemsConf = new File(a[1]);
        prefs();
        library(systemsConf);
        record();
        source(src);
        System.out.println("FailSoftTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void prefs() {
        List<String> logged = new ArrayList<>();
        Prefs.log = (what, e) -> logged.add(what);
        Fake p = new Fake();
        // the right types: read as they are
        Set<String> fav = new HashSet<>(Set.of("snes/a.sfc"));
        p.map.put("favourites", fav);
        p.map.put("backdrop", false);
        p.map.put("dock", "a\nb");
        p.map.put("addedCount", 7L);
        Set<String> got = Prefs.set(p, "favourites");
        check(got.equals(fav) && got != fav, "a set of the right type: read, as a copy to change");
        got.add("x");
        check(!fav.contains("x"), "the copy changed, the stored set not");
        check(!Prefs.bool(p, "backdrop", true) && "a\nb".equals(Prefs.string(p, "dock", null)) && Prefs.number(p, "addedCount", -1) == 7,
                "a boolean, a string and a number of the right types: read");
        check(logged.isEmpty() && p.removes == 0, "nothing logged or removed for good values");
        // missing: the defaults
        check(Prefs.set(p, "hidden").isEmpty() && Prefs.bool(p, "askedFiles", true) && Prefs.string(p, "emu.x", "d").equals("d")
                && Prefs.number(p, "addedAt", 5) == 5, "missing keys: the defaults");
        check(Prefs.integer(p, "offers", 3) == 3, "integer: a missing key, the default");
        {
            // (an int: Open at startup's boot, the first run's offers, the bottom screen's quick settings)
            Fake ip = new Fake();
            List<String> before = new ArrayList<>(logged);
            ip.map.put("offers", 2);
            ip.map.put("autostart.boot", "7");
            boolean ok = Prefs.integer(ip, "offers", 0) == 2 && Prefs.integer(ip, "autostart.boot", -1) == -1;
            check(ok && ip.removes == 1 && !ip.map.containsKey("autostart.boot"), "integer: read; of another type, the default, removed");
            logged.clear();
            logged.addAll(before);
        }
        // the wrong types (a file restored from another build, or edited): the defaults, logged, removed
        p.map.put("favourites", "snes/a.sfc");
        p.map.put("backdrop", "yes");
        p.map.put("dock", 12L);
        p.map.put("addedCount", 3);	// (an int where a long is kept: getLong throws on the platform too)
        p.map.put("hidden", true);
        boolean threw = false;
        Set<String> f2 = null, h2 = null;
        boolean b2 = false;
        String d2 = "unset";
        long n2 = 0;
        try {
            f2 = Prefs.set(p, "favourites");
            h2 = Prefs.set(p, "hidden");
            b2 = Prefs.bool(p, "backdrop", true);
            d2 = Prefs.string(p, "dock", null);
            n2 = Prefs.number(p, "addedCount", -1);
        } catch (RuntimeException e) { threw = true; }
        check(!threw, "five values of the wrong type: no throw");
        check(f2 != null && f2.isEmpty() && h2 != null && h2.isEmpty() && b2 && d2 == null && n2 == -1, "each read as its default");
        check(logged.size() == 5 && logged.get(0).contains("favourites"), "each logged, by its key (" + logged.size() + ")");
        check(p.removes == 5 && !p.map.containsKey("favourites") && !p.map.containsKey("addedCount"),
                "each removed, the next write puts a good one");
        check(!Prefs.set(p, "favourites").iterator().hasNext() && logged.size() == 5, "read again: the default, nothing more logged");
        // the removal refused too (a prefs file that can't be written: a full disk)
        Fake q = new Fake();
        q.refuseEdits = true;
        q.map.put("backdrop", 1L);
        threw = false;
        boolean b3 = false;
        try { b3 = Prefs.bool(q, "backdrop", true); } catch (RuntimeException e) { threw = true; }
        check(!threw && b3, "a wrong value whose removal is refused: the default, no throw");
        check(logged.size() == 7 && logged.get(6).contains("removed"), "and both logged");
        // a log that throws (Log refused): still no throw out of a read
        Prefs.log = (what, e) -> { throw new IllegalStateException("log"); };
        Fake r = new Fake();
        r.map.put("dock", 1L);
        threw = false;
        try { Prefs.string(r, "dock", "x"); } catch (RuntimeException e) { threw = true; }
        check(!threw, "a log that throws: the read still never throws");
        Prefs.log = (what, e) -> { };
    }

    private static Library systems(File conf) throws Exception {
        Library lib = new Library();
        try (InputStream in = new FileInputStream(conf)) { lib.loadSystems(in, null, new LaunchTable()); }
        return lib;
    }

    private static int games(Library lib) {
        int n = 0;
        for (Library.Sys s : lib.systems) n += s.games.size();
        return n;
    }

    private static void library(File conf) throws Exception {
        Path tmp = Files.createTempDirectory("hypnos-failsoft");
        try {
            Library lib = systems(conf);
            check(lib.systems.size() > 10, "the systems read (" + lib.systems.size() + ")");
            boolean threw = false;
            try { lib.scan(null); } catch (RuntimeException e) { threw = true; }
            check(!threw && games(lib) == 0 && lib.scanned == null, "no storage picked (scan(null)): no throw, no games");
            threw = false;
            try { lib.stamp(); } catch (RuntimeException e) { threw = true; }
            check(!threw, "and its stamp (the next played()) doesn't throw either");
            File missing = tmp.resolve("nothing/roms").toFile();
            threw = false;
            try { lib.scan(missing); } catch (RuntimeException e) { threw = true; }
            check(!threw && games(lib) == 0, "a roms folder that isn't there: no throw, no games");
            File asFile = tmp.resolve("roms").toFile();
            Files.writeString(asFile.toPath(), "not a folder");
            threw = false;
            try { lib.scan(asFile); } catch (RuntimeException e) { threw = true; }
            check(!threw && games(lib) == 0, "a file where the roms folder should be: no throw, no games");
            // a game found once a folder is there (the control: the scan isn't simply blind)
            File roms = tmp.resolve("card/roms").toFile();
            Library.Sys first = null;
            for (Library.Sys s : lib.systems) if (s.exts.length > 0 && !s.folder.startsWith("/")) { first = s; break; }
            String folder = first.folder;
            new File(roms, folder).mkdirs();
            String ext = first.exts[0];
            Files.writeString(new File(new File(roms, folder), "Game." + ext).toPath(), "x");
            lib.scan(roms);
            check(games(lib) == 1, "the control: a game in a real folder is found (" + games(lib) + ")");
            // playstats.tsv: random bytes, a folder, 2 MB of lines
            File stats = tmp.resolve("playstats.tsv").toFile();
            byte[] junk = new byte[64 << 10];
            new Random(9).nextBytes(junk);
            Files.write(stats.toPath(), junk);
            threw = false;
            try { lib.loadStats(stats); } catch (RuntimeException e) { threw = true; }
            check(!threw, "playstats.tsv of random bytes: no throw (" + lib.stats.size() + " lines kept)");
            stats.delete();
            stats.mkdirs();
            threw = false;
            try { lib.loadStats(stats); } catch (RuntimeException e) { threw = true; }
            check(!threw && lib.stats.isEmpty(), "playstats.tsv a folder: no throw, no stats");
            stats.delete();
            StringBuilder big = new StringBuilder();
            while (big.length() < (2 << 20)) big.append("snes/x").append(big.length()).append("\t1\tnot\t3\n");
            Files.writeString(stats.toPath(), big);
            threw = false;
            try { lib.loadStats(stats); } catch (RuntimeException e) { threw = true; }
            check(!threw && lib.stats.isEmpty(), "2 MB of lines with a bad number each: no throw, none kept");
        } finally { delete(tmp.toFile()); }
    }

    private static void record() throws Exception {
        Path tmp = Files.createTempDirectory("hypnos-failsoft");
        try {
            File f = tmp.resolve("playstats.tsv").toFile();
            String before = "snes/a.sfc\t2\t60\t100\tach\n";
            Files.writeString(f.toPath(), before);
            Library.record(f, "snes/a.sfc", 1, 30, 200);
            String after = Files.readString(f.toPath());
            check(after.equals("snes/a.sfc\t3\t90\t200\tach\n"), "the control: a play recorded, its unknown column kept");
            File full = new File("/dev/full");
            if (full.exists()) {
                Files.writeString(f.toPath(), before);
                Files.createSymbolicLink(Path.of(f.getPath() + ".tmp"), full.toPath());
                boolean threw = false;
                try { Library.record(f, "snes/a.sfc", 1, 30, 200); } catch (RuntimeException e) { threw = true; }
                check(!threw, "a full disk (the temporary on /dev/full, ENOSPC): no throw");
                check(Files.readString(f.toPath()).equals(before), "the old file kept whole, never half written");
                check(!Files.exists(Path.of(f.getPath() + ".tmp"), java.nio.file.LinkOption.NOFOLLOW_LINKS), "the temporary taken away");
            } else System.out.println("skip a full disk: no /dev/full here");
            // the file a folder (a card's damaged entry): no throw
            File dir = tmp.resolve("asdir.tsv").toFile();
            dir.mkdirs();
            boolean threw = false;
            try { Library.record(dir, "k", 1, 0, 1); } catch (RuntimeException e) { threw = true; }
            check(!threw && dir.isDirectory(), "playstats.tsv a folder: no throw, left as it is");
        } finally { delete(tmp.toFile()); }
    }

    private static String read(File src, String name) throws Exception {
        return new String(Files.readAllBytes(new File(src, name).toPath()), StandardCharsets.UTF_8);
    }

    /** the method's body (from its signature to the brace that closes it) */
    private static String body(String s, String signature) {
        int i = s.indexOf(signature);
        if (i < 0) return "";
        int b = s.indexOf('{', i), depth = 0;
        for (int j = b; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return s.substring(i, j + 1);
        }
        return "";
    }

    private static void source(File src) throws Exception {
        String home = read(src, "HomeActivity.java"), page = read(src, "GamePage.java"), core = read(src, "Core.java"),
                app = read(src, "App.java"), lib = read(src, "Library.java"), menus = read(src, "HomeMenus.java"), backup = read(src, "Backup.java");
        // (a typed getter's cast is what throws; getAll() hands the values as Objects, read with instanceof: allowed)
        Pattern direct = Pattern.compile("(\\bp|prefs\\([a-z]+\\)|MODE_PRIVATE\\))\\.get(String|StringSet|Boolean|Long|Int|Float)\\(");
        check(direct.matcher("return prefs(c).getString(\"emu.\" + key(g), null);").find()
                && direct.matcher("c.getSharedPreferences(\"hypnos\", MODE_PRIVATE).getBoolean(\"backdrop\", true)").find(),
                "the control: the pattern finds a direct read");
        for (String[] f : new String[][] { { "HomeActivity.java", home }, { "GamePage.java", page }, { "HomeMenus.java", menus }, { "Backup.java", backup } }) {
            Matcher m = direct.matcher(f[1]);
            boolean any = m.find();
            check(!any, f[0] + ": every preference read through Prefs" + (any ? " (not: " + m.group() + ")" : ""));
        }
        check(home.contains("backdropsOn(a) && !\"off\".equals(Core.setting(\"backdrop\")) && !Safe.on"), "safe mode: no backdrops");
        check(body(home, "private void lights()").contains("Safe.on) return"), "safe mode: no stick lights");
        String resume = body(home, "protected void onResume()");
        int gate = resume.indexOf("if (!Safe.on) {");
        check(gate > 0 && resume.indexOf("FirstRunActivity.offer", gate) > gate && resume.indexOf("AutoLaunch.offer", gate) > gate
                && resume.indexOf('}', gate) > resume.indexOf("AutoLaunch.offer", gate), "safe mode: no first run, no Open at startup");
        check(core.contains("if (!Safe.on) part(\"the window gestures\""), "safe mode: no window gestures");
        String fill = body(home, "static void fill(");
        check(fill.contains("v.setEmpty(Core.emptyWhy());") && fill.indexOf("setEmpty") < fill.indexOf("v.setData(")
                && fill.indexOf("notices(a, v);") > fill.indexOf("v.setData("), "each fill: the empty panel's reason before the data, the notice after");
        String notices = body(home, "static void notices(");
        check(notices.indexOf("Safe.on") > 0 && notices.indexOf("Core.storageFull") > notices.indexOf("Safe.on")
                && notices.contains("setNotice(null, null)"), "the notice: safe mode, else the storage full, else none");
        String ids = body(home, "static int[] optionIds(");
        check(ids.contains("safe[0] = OPTION_SAFE") && ids.contains("if (!Safe.on) return ids;"), "safe mode: Restart normally first among the options");
        check(home.contains("if (row == OPTION_SAFE) { restartNormally(a);"), "and it restarts normally");
        check(body(home, "static void restartNormally(").contains("Safe.leave("), "restarting normally forgets the crashes");
        String pick = body(core, "private static void pickStorage()");
        check(pick.contains("if (sm != null)") && pick.contains("catch (RuntimeException e)") && pick.contains("picked = true"),
                "the storage picked with its service missing or refusing: the shared storage");
        check(body(core, "static boolean full(").contains("catch (SecurityException"), "the full check never throws");
        String why = body(core, "static int emptyWhy()");
        check(why.indexOf("readFailed") < why.indexOf("picked && !granted"), "the empty panel: a failed read first, then no access, then none found");
        check(app.indexOf("Prefs.log =") > 0 && app.indexOf("Prefs.log =") < app.indexOf("Core.start(this)"), "Prefs logs before the core starts");
        check(body(lib, "void scan(File roms)").contains("if (roms == null)"), "Library.scan: no storage, no throw");
        // round 10: the player's shelves are extras, off in safe mode; a backup is what safe mode is for, a restore not
        int coll = fill.indexOf("if (!Safe.on) {");
        check(coll > 0 && fill.indexOf("Shelves.parse(", coll) > coll, "safe mode: no collections' tabs");
        String row = body(home, "TopView.Row row(String id");
        check(row.contains("Safe.on ? new Shelf.Choice(Shelf.defaultSort(id))") && row.contains("r.sortable = !Safe.on;"),
                "safe mode: each shelf in its own order, nothing filtered, no L3 sheet");
        check(ids.contains("boolean sort = !Safe.on") && ids.contains("if (!Safe.on) l.add(OPTION_COLLECTIONS);") && !ids.contains("if (!Safe.on) l.add(OPTION_BACKUP"),
                "safe mode: no Sort and filter, no Collections among the options; Backup and restore kept");
        check(body(page, "static TopView.Page facts(").contains("p.collections = !Safe.on;"), "safe mode: no Collections pill on a game's page");
        String bk = body(menus, "void show()");
        int noRestore = bk.indexOf("if (!Safe.on) {");
        check(noRestore > 0 && bk.indexOf("ROW_MERGE", noRestore) > noRestore && bk.indexOf("ROW_BACK_UP") < noRestore, "safe mode: back up, but no restore");
        check(body(backup, "static void backUp(").contains("if (!safe) for (String auth : BRIDGES)")
                && body(backup, "static void restore(").contains("if (!safe) for (String auth : BRIDGES)"), "safe mode: no other app asked");
        check(core.contains("part(\"the backup\", () -> Backup.init(app));"), "the backup's start is a part of its own (a throw never ends the start)");
    }

    private static void delete(File f) {
        File[] l = f.isDirectory() && !Files.isSymbolicLink(f.toPath()) ? f.listFiles() : null;
        if (l != null) for (File c : l) delete(c);
        f.delete();
    }
}
