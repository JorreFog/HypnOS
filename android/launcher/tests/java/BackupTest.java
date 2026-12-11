package org.hypnos.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The backup's shared format on a PC (BackupFormat, Json; docs/gaming-lineage/backup.md): JSON read and written back
 * the same (escapes, numbers, nesting), what isn't JSON refused as Json.Bad and never another exception (random bytes,
 * cut short, nested too deep); the document's version (a newer one refused, NEWER), a file that is not a backup
 * (NOT_BACKUP), damaged (DAMAGED); preferences with their types (int, long, float, sets) kept through the file;
 * merge (sets joined, the file's values over what is there, the rest kept) and replace (what the file doesn't name
 * removed); the file written whole or not at all, and a file too large refused before it is read. With the launcher's
 * sources (src): its use of it, read in the source (activities and a provider, no host stand-ins): Home's and the
 * bottom screen's areas never both keep one preference; HypnOS settings' calls (HubBridge) wait their turn behind
 * one on its way instead of failing; a restore, from either, shows what it changed through one HomeActivity.restored.
 *   java org.hypnos.launcher.BackupTest [src]
 */
public final class BackupTest {
    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "ok   " : "FAIL ") + what);
    }

    /** a map as the preferences, written through the Sink */
    static final class Prefs implements BackupFormat.Sink {
        final Map<String, Object> map = new HashMap<>();
        @Override public void put(String k, Object v) { map.put(k, v); }
        @Override public void remove(String k) { map.remove(k); }
    }

    public static void main(String[] a) throws Exception {
        json();
        document();
        prefs();
        files();
        if (a.length > 0) launcher(new File(a[0]));
        System.out.println("BackupTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static String read(File src, String name) throws Exception {
        return new String(Files.readAllBytes(new File(src, name).toPath()), StandardCharsets.UTF_8);
    }

    /** a constant's string value in a source ("static final String KEY = \"x\"") */
    private static String constant(String text, String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static void launcher(File src) throws Exception {
        // ---- Home's area and the bottom screen's ("bottom"): no preference in both (a restore would write it twice,
        // a replace of one area remove the other's) ----
        String backup = read(src, "Backup.java"), shade = read(src, "Shade.java"), care = read(src, "Care.java");
        int at = backup.indexOf("HOME_KEYS =");
        String home = backup.substring(at, backup.indexOf(';', at)).replace("Care.PREF", "\"" + constant(care, "PREF") + "\"");
        Set<String> keys = new TreeSet<>(), prefixes = new TreeSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(equals|startsWith)\\(\"([^\"]+)\"\\)").matcher(home);
        while (m.find()) (m.group(1).equals("equals") ? keys : prefixes).add(m.group(2));
        int b = shade.indexOf("static boolean backedUp");
        String bottomRule = shade.substring(b, shade.indexOf('}', b));
        Set<String> bottom = new TreeSet<>();
        for (String k : new String[] { "KEY_QUIET", "KEY_AUTOSTART", "KEY_DND_OURS" }) if (bottomRule.contains(k)) bottom.add(String.valueOf(constant(shade, k)));
        check(keys.size() >= 5 && prefixes.size() >= 2 && bottom.size() == 2 && !bottom.contains("null"),
                "the areas' keys read from the source (home " + keys + " " + prefixes + ", bottom " + bottom + ")");
        boolean apart = true;
        for (String k : bottom) {
            if (keys.contains(k)) apart = false;
            for (String p : prefixes) if (k.startsWith(p)) apart = false;
        }
        check(apart, "no preference kept by both Home's area and the bottom screen's (" + bottom + " against Home's)");

        // ---- HypnOS settings' Back up and Restore (HubBridge, round 11) ----
        String hub = read(src, "HubBridge.java"), menus = read(src, "HomeMenus.java"), activity = read(src, "HomeActivity.java");
        check(!hub.matches("(?s).*if \\(Backup\\.busy[^)]*\\) \\{ done\\.countDown\\(\\); return; \\}.*"),
                "HubBridge: a call while a backup or restore is on its way isn't answered at once that it didn't work");
        check(hub.contains("!Backup.busy && Core.picked") && hub.contains("postDelayed(this"),
                "HubBridge: it waits its turn (none on its way, the storage picked), looking again until its wait is over");
        check(hub.contains("TURN_WAIT_MS = 20_000") && hub.contains("BACKUP_WAIT_S = 30") && backup.contains("BRIDGE_MS = 4000"),
                "HubBridge: the turn's wait (20 s) leaves the job 10 s of the 30, more than the Thor menu's bridge's 4 s");
        check(hub.contains("HomeActivity.restored();") && menus.contains("HomeActivity.restored();"),
                "a restore from HypnOS settings and from Home's options shows what it changed the same way (HomeActivity.restored)");
        int r = activity.indexOf("static void restored()");
        String restored = r < 0 ? "" : activity.substring(r, activity.indexOf("\n    }\n", r));
        check(restored.contains("Core.reload()") && restored.contains("fill()") && restored.contains("careOff()") && restored.contains("careStart()")
                && restored.contains("BottomActivity.current.games()"), "HomeActivity.restored: the library, the tabs and sheet, screen care, the bottom screen");
        check(activity.contains("if (menus != null) menus.show();") && !activity.contains("menus.menu() != HomeMenus.MAIN) menus.show()"),
                "Home's fill shows the sheet's menu again whichever it is, the options too (their rows after a restore or HypnOS settings' backdrop switch)");
    }

    private static void json() throws Exception {
        String s = "{\"a\": [1, -2, 3.5, true, false, null, \"x\\\"y\\\\z\\n\\u00e9\\t/\"], \"b\": {}, \"c\": [], \"d\": 12345678901234}";
        Object v = Json.parse(s);
        Object again = Json.parse(Json.write(v));
        check(v.equals(again), "JSON: written and read back the same");
        Map<String, Object> m = BackupFormat.object(v);
        List<?> l = (List<?>) m.get("a");
        check(l.get(0).equals(1L) && l.get(1).equals(-2L) && l.get(2).equals(3.5) && l.get(3) == Boolean.TRUE && l.get(5) == null,
                "JSON: whole numbers as Long, others Double, true, null");
        check("x\"y\\z\n\u00e9\t/".equals(l.get(6)), "JSON: escapes read");
        check(m.get("d").equals(12345678901234L), "JSON: a number past an int kept");
        check(Json.write("a\u2028b").contains("\\u2028") && Json.write("a\u0001").contains("\\u0001"), "JSON: control characters escaped");
        check(Json.parse("\uFEFF{\"k\":1}") instanceof Map, "JSON: a byte order mark at the start read past");
        String[] bad = { "", "{", "{\"a\":}", "[1,]", "{\"a\" 1}", "\"open", "tru", "01x", "{} x", "[\"\u0001\"]", "\"\\q\"", "\"\\u12\"", "-", "1e999" };
        int refused = 0;
        for (String b : bad) {
            try { Json.parse(b); } catch (Json.Bad e) { refused++; } catch (RuntimeException e) { System.out.println("     threw " + e + " for " + b); }
        }
        check(refused == bad.length, "JSON: " + refused + " of " + bad.length + " broken texts refused as Json.Bad");
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 100000; i++) deep.append('[');
        boolean deepRefused = false;
        try { Json.parse(deep.toString()); } catch (Json.Bad e) { deepRefused = true; } catch (StackOverflowError e) { deepRefused = false; }
        check(deepRefused, "JSON: 100000 levels deep refused (no stack overflow)");
        java.util.Random rnd = new java.util.Random(7);
        int other = 0;
        for (int i = 0; i < 2000; i++) {
            byte[] b = new byte[rnd.nextInt(64)];
            rnd.nextBytes(b);
            try { Json.parse(new String(b, StandardCharsets.ISO_8859_1)); } catch (Json.Bad e) { /* fine */ } catch (RuntimeException e) { other++; }
        }
        check(other == 0, "JSON: 2000 random texts never throw anything but Json.Bad (" + other + ")");
    }

    private static void document() {
        Map<String, Map<String, Object>> areas = new LinkedHashMap<>();
        Map<String, Object> home = new LinkedHashMap<>();
        home.put("version", 1L);
        home.put("x", "y");
        areas.put("home", home);
        areas.put("bottom", new LinkedHashMap<>());
        String text = BackupFormat.write(areas, "2026-12-10T18:00:00Z");
        BackupFormat.Read r = BackupFormat.read(text);
        check(r.problem == BackupFormat.OK && r.version == BackupFormat.VERSION && "2026-12-10T18:00:00Z".equals(r.made), "file: read back, version " + r.version);
        check(r.areas.keySet().equals(new TreeSet<>(Arrays.asList("home", "bottom"))) && "y".equals(r.areas.get("home").get("x")), "file: each area's object back by its name");
        check(text.indexOf("\"format\"") < text.indexOf("\"version\"") && text.indexOf("\"version\"") < text.indexOf("\"areas\""), "file: format and version first, for a person reading it");
        String newer = text.replace("\"version\": 1,", "\"version\": 2,");
        check(newer.contains("\"version\": 2") && BackupFormat.read(newer).problem == BackupFormat.NEWER && BackupFormat.read(newer).version == 2, "file: a newer version refused (NEWER, its number kept to say)");
        check(BackupFormat.read("{\"format\":\"other\",\"version\":1,\"areas\":{}}").problem == BackupFormat.NOT_BACKUP, "file: another kind of JSON: NOT_BACKUP");
        check(BackupFormat.read("[1,2]").problem == BackupFormat.NOT_BACKUP, "file: a JSON array: NOT_BACKUP");
        check(BackupFormat.read(text.substring(0, text.length() / 2)).problem == BackupFormat.DAMAGED, "file: cut in half: DAMAGED");
        check(BackupFormat.read("{\"format\":\"hypnos-backup\",\"version\":\"1\",\"areas\":{}}").problem == BackupFormat.DAMAGED, "file: a version that isn't a number: DAMAGED");
        check(BackupFormat.read("{\"format\":\"hypnos-backup\",\"version\":1}").problem == BackupFormat.DAMAGED, "file: no areas: DAMAGED");
        BackupFormat.Read odd = BackupFormat.read("{\"format\":\"hypnos-backup\",\"version\":1,\"areas\":{\"home\":{},\"junk\":3}}");
        check(odd.problem == BackupFormat.OK && odd.areas.size() == 1, "file: an area that isn't an object skipped, the others read");
        // the registry: one per name
        BackupFormat.register(area("one", "a"));
        BackupFormat.register(area("one", "b"));
        BackupFormat.register(area("two", "c"));
        check(BackupFormat.areas().size() == 2 && "b".equals(BackupFormat.areas().get(0).save().get("v")), "areas: a second of the same name replaces the first, order kept");
    }

    private static BackupFormat.Area area(String name, String v) {
        return new BackupFormat.Area() {
            @Override public String name() { return name; }
            @Override public Map<String, Object> save() { Map<String, Object> m = new LinkedHashMap<>(); m.put("v", v); return m; }
            @Override public void restore(Map<String, Object> d, boolean replace) { }
        };
    }

    private static void prefs() throws Exception {
        Map<String, Object> all = new HashMap<>();
        all.put("favourites", new TreeSet<>(Arrays.asList("nes/b.nes", "snes/a.sfc")));
        all.put("backdrop", false);
        all.put("dock", "a\nb");
        all.put("count", 7);
        all.put("at", 1234567890123L);
        all.put("scale", 1.25f);
        all.put("topState.tab", "sx");
        Map<String, Object> saved = BackupFormat.prefs(all, k -> !k.startsWith("topState."));
        check(!saved.containsKey("topState.tab"), "prefs: the keys left out stay out of the file");
        // through the file's text and back
        Map<String, Object> read = BackupFormat.object(Json.parse(Json.write(saved)));
        Prefs p = new Prefs();
        int n = BackupFormat.restorePrefs(read, p.map, true, k -> true, p);
        check(n == 6, "prefs: six values restored (" + n + ")");
        check(p.map.get("count") instanceof Integer && (Integer) p.map.get("count") == 7, "prefs: an int comes back an int");
        check(p.map.get("at") instanceof Long && (Long) p.map.get("at") == 1234567890123L, "prefs: a long comes back a long");
        check(p.map.get("scale") instanceof Float && (Float) p.map.get("scale") == 1.25f, "prefs: a float comes back a float");
        check(Boolean.FALSE.equals(p.map.get("backdrop")) && "a\nb".equals(p.map.get("dock")), "prefs: a boolean and a string with a newline back as they were");
        check(new TreeSet<>(Arrays.asList("nes/b.nes", "snes/a.sfc")).equals(p.map.get("favourites")), "prefs: a string set back as a set");
        // merge: sets joined, the file's values over, the rest kept
        Prefs m = new Prefs();
        m.map.put("favourites", new TreeSet<>(Arrays.asList("gba/c.gba")));
        m.map.put("backdrop", true);
        m.map.put("care", true);
        BackupFormat.restorePrefs(read, new HashMap<>(m.map), false, k -> true, m);
        check(((Set<?>) m.map.get("favourites")).size() == 3, "merge: the favourites joined (3)");
        check(Boolean.FALSE.equals(m.map.get("backdrop")) && Boolean.TRUE.equals(m.map.get("care")), "merge: the file's value over what was there, a key it doesn't name kept");
        // replace: what the file doesn't name removed, but only among the kept keys
        Prefs r = new Prefs();
        r.map.put("care", true);
        r.map.put("topState.tab", "x");
        BackupFormat.restorePrefs(read, new HashMap<>(r.map), true, k -> !k.startsWith("topState."), r);
        check(!r.map.containsKey("care") && "x".equals(r.map.get("topState.tab")), "replace: a key the file doesn't name removed; a key left out untouched");
        // values of a type preferences don't hold: skipped
        Map<String, Object> odd = new LinkedHashMap<>();
        odd.put("n", 3L);
        odd.put("o", BackupFormat.object(Json.parse("{\"int\": 99999999999}")));
        odd.put("q", BackupFormat.object(Json.parse("{\"what\": 1}")));
        odd.put("s", "ok");
        Prefs o = new Prefs();
        check(BackupFormat.restorePrefs(odd, o.map, false, k -> true, o) == 1 && o.map.size() == 1, "prefs: a bare number, an int past an int, an unknown type skipped");
    }

    private static void files() throws Exception {
        File dir = Files.createTempDirectory("hypnos-backup").toFile();
        File f = new File(dir, BackupFormat.FILE);
        BackupFormat.save(f, "{\"x\": \"\u00e9\"}");
        check("{\"x\": \"\u00e9\"}".equals(BackupFormat.load(f)) && !new File(f.getPath() + ".tmp").exists(), "file: written (UTF-8) and read back, no temporary left");
        // a write that fails leaves the old file whole
        File dev = new File("/dev/full");
        if (dev.exists()) {
            File g = new File(dir, "g.json");
            BackupFormat.save(g, "old");
            Files.createSymbolicLink(new File(g.getPath() + ".tmp").toPath(), dev.toPath());
            boolean threw = false;
            try { BackupFormat.save(g, "new text, a lot of it ".repeat(1000)); } catch (java.io.IOException e) { threw = true; }
            check(threw && "old".equals(BackupFormat.load(g)), "file: a full disk (/dev/full) throws and keeps the old file whole");
        }
        File big = new File(dir, "big.json");
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(big, "rw")) { raf.setLength(BackupFormat.MAX_BYTES + 1); }
        boolean refused = false;
        try { BackupFormat.load(big); } catch (java.io.IOException e) { refused = true; }
        check(refused, "file: larger than " + (BackupFormat.MAX_BYTES >> 20) + " MB refused before it is read");
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
        check(BackupFormat.strings(Arrays.asList("a", 1L, "b")).equals(Arrays.asList("a", "b")) && BackupFormat.number("x", 5) == 5, "helpers: strings and numbers read safely");
    }
}
