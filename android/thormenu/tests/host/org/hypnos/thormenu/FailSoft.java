package org.hypnos.thormenu;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Round 9, "fail soft and tell" (docs/gaming-lineage/thormenu.md, "Fail soft"): each start-up path that can meet a
 * missing service, a refused permission, a bad preference file, a full disk or an unexpected answer, with that
 * injected, and what the menu then shows:
 *   - Crash: the record (garbage, a directory in its place, no folder, a full disk), the two-in-a-minute rule, the
 *     report's first line, the uncaught-exception handler's chain;
 *   - Prefs: a key of the wrong type read as its default and reset, the rest kept; no preference read elsewhere;
 *   - KeyHandler (system_server): never throws, whatever the key event does;
 *   - the hidden APIs: every call into one (the stand-ins in tests/stubs, reflection) inside a try that catches
 *     Throwable, in the code that runs it (not a field initializer, not a callback made in a try but run later);
 *   - the notices: safe mode's and a part that didn't start, in English and in each translation; the strip's row
 *     dimmed in safe mode; a recording that can't start says why on its row;
 *   - HypnOS settings: a read that throws still opens the pages, each missing thing saying why.
 * Each fails on the code before round 9. Run by tests/build.sh.
 */
public final class FailSoft {
    static { HostStr.init(); }
    private static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    /** the lines Crash logged (its Out, replaced) */
    static final List<String> logged = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        Crash.out = (error, msg, t) -> logged.add((error ? "E " : "W ") + msg);
        crashRecord();
        crashHandler();
        prefs();
        keyHandler();
        hubIntent();
        hiddenApis(new File(System.getProperty("src.dir")), new File(System.getProperty("stubs.dir")));
        notices();
        recording();
        hub();
        System.out.println("fail soft: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- Crash ---------------------------------------------------------------------------------------------------------
    static void crashRecord() throws Exception {
        final long boot = 1_000_000_000L, now = boot + 3_600_000;
        check(Crash.parse(null).length == 0 && Crash.parse("").length == 0, "no record: no crash");
        check(Arrays.equals(Crash.parse("12\nx\n\u0000\u0001garbage\n-5\n10\n 11 \n"), new long[] { 10, 11, 12 }),
            "a damaged record: the good lines kept, sorted, the rest skipped: " + Arrays.toString(Crash.parse("12\nx\n10\n")));
        String text = "";
        for (int i = 1; i <= 20; i++) text = Crash.add(Crash.parse(text), i);
        check(Crash.parse(text).length == Crash.KEEP && Crash.parse(text)[0] == 20 - Crash.KEEP + 1, "the last " + Crash.KEEP + " kept");
        check(!Crash.safe(new long[0], now, boot), "no crash: a normal start");
        check(!Crash.safe(new long[] { now - 5_000 }, now, boot), "one crash: a normal start");
        check(Crash.safe(new long[] { now - 40_000, now - 2_000 }, now, boot), "two in a minute: safe mode");
        check(!Crash.safe(new long[] { now - 200_000, now - 2_000 }, now, boot), "two, minutes apart: a normal start");
        check(!Crash.safe(new long[] { boot - 30_000, boot - 1_000 }, boot + 20_000, boot), "two before the boot: a normal start (a restart leaves safe mode)");
        check(!Crash.safe(new long[] { now + 10_000, now + 20_000 }, now, boot), "times in the future (a clock set back): ignored");

        // the file: missing, a directory in its place, garbage, no folder (as a full or read-only disk: not written)
        final File dir = Files.createTempDirectory("thormenu-crash").toFile();
        final File f = new File(dir, Crash.FILE);
        check(Crash.read(f).length == 0, "no file: no crash");
        check(Crash.record(f, now - 2_000) && Crash.record(f, now - 1_000), "a crash recorded");
        check(Crash.safe(Crash.read(f), now, boot), "two recorded: the next start is safe");
        Crash.clear(f);
        check(Crash.read(f).length == 0, "cleared");
        try (FileOutputStream o = new FileOutputStream(f)) { for (int i = 0; i < 100_000; i++) o.write(i * 31); }
        check(Crash.read(f).length >= 0, "a garbage file of 100 KB: read without an exception");
        check(Crash.record(f, now) && Crash.read(f).length >= 1 && Crash.read(f)[Crash.read(f).length - 1] == now, "and written over");
        final File asDir = new File(dir, "a-dir");
        check(asDir.mkdir() && Crash.read(asDir).length == 0 && !Crash.record(asDir, now), "a directory where the file should be: no crash, not written, no exception");
        final File noFolder = new File(new File(dir, "gone"), Crash.FILE);
        check(!Crash.record(noFolder, now) && Crash.read(noFolder).length == 0, "no folder (storage full or unmounted): not written, no exception");
        check(!Crash.record(null, now) && Crash.read(null).length == 0, "no record at all (createDeviceProtectedStorageContext failed): nothing, no exception");

        // the report's first line: the thread, the mode, where in ThorMenu, and what happens next
        final Exception e = new IllegalStateException("made up", new NullPointerException("deep"));
        e.getCause().setStackTrace(new StackTraceElement[] {
            new StackTraceElement("java.util.Objects", "requireNonNull", "Objects.java", 1),
            new StackTraceElement("org.hypnos.thormenu.Hud", "apply", "Hud.java", 120) });
        final String r = Crash.report("main", e, false, 2, "ThorMenu 1 on test");
        check(r.contains("thread main") && r.contains("normal start") && r.contains("crash 2 this minute")
            && r.contains("Hud.apply(Hud.java:120)") && r.contains("ThorMenu 1 on test") && r.contains("next start is in safe mode"),
            "the report says the thread, the mode, the count, the build, where in ThorMenu, and that safe mode comes: " + r);
        check(!Crash.report("w", e, true, 3, "b").contains("next start"), "in safe mode it doesn't promise another");
    }

    static void crashHandler() throws Exception {
        final File f = new File(Files.createTempDirectory("thormenu-crash").toFile(), Crash.FILE);
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        final List<Throwable> system = new ArrayList<>();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> system.add(e));
        logged.clear();
        // (the clock: the boot an hour ago)
        Crash.install(f, false, "ThorMenu test", () -> 3_600_000L);
        for (int i = 0; i < 2; i++) {
            final Thread t = new Thread(() -> { throw new IllegalArgumentException("made-up crash " + system.size()); }, "thormenu-worker");
            t.start();
            t.join();
        }
        Thread.setDefaultUncaughtExceptionHandler(before);
        check(system.size() == 2, "Android's own handler still runs after ours (the process ends; the system restarts it)");
        check(Crash.read(f).length == 2, "each crash recorded");
        final long now = System.currentTimeMillis();
        check(Crash.safe(Crash.read(f), now, now - 3_600_000L), "two in a minute: the next start is safe");
        check(logged.size() == 2 && logged.get(0).startsWith("E ThorMenu crashed on thread thormenu-worker (normal start, crash 1")
            && logged.get(1).contains("crash 2 this minute") && logged.get(1).contains("next start is in safe mode"),
            "each logged under ThorMenuCrash with the thread and the count: " + logged);
        logged.clear();
        Crash.caught("a worker job", new RuntimeException("x"));
        check(logged.size() == 1 && logged.get(0).startsWith("E caught in a worker job, kept going"), "a caught one is logged, not counted: " + logged);
    }

    // ---- Prefs ---------------------------------------------------------------------------------------------------------
    /** a preferences file as Android reads it: a map; a get of the wrong type throws ClassCastException, as there */
    static final class FakePrefs implements android.content.SharedPreferences {
        final Map<String, Object> m = new HashMap<>();
        private Object get(String k) { return m.get(k); }
        @Override public Map<String, ?> getAll() { return m; }
        @Override public String getString(String k, String d) { Object v = get(k); return v == null ? d : (String) v; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { Object v = get(k); return v == null ? d : (Integer) v; }
        @Override public long getLong(String k, long d) { Object v = get(k); return v == null ? d : (Long) v; }
        @Override public float getFloat(String k, float d) { Object v = get(k); return v == null ? d : (Float) v; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = get(k); return v == null ? d : (Boolean) v; }
        @Override public boolean contains(String k) { return m.containsKey(k); }
        @Override public Editor edit() {
            return new Editor() {
                @Override public Editor putString(String k, String v) { m.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { m.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { m.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { m.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { m.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { m.put(k, v); return this; }
                @Override public Editor remove(String k) { m.remove(k); return this; }
                @Override public Editor clear() { m.clear(); return this; }
                @Override public boolean commit() { return true; }
                @Override public void apply() { }
            };
        }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    }

    static void prefs() throws Exception {
        final FakePrefs p = new FakePrefs();
        p.m.put("hud_mode", "full");          // (an int written as a string)
        p.m.put("landscape", 1);              // (a boolean as an int)
        p.m.put("auto_lock", Boolean.TRUE);   // (a string as a boolean)
        p.m.put("legacy_peak", "120");        // (a float as a string)
        p.m.put("deep_sleep", Boolean.TRUE);  // (a good one)
        boolean threw = false;
        try { p.getInt("hud_mode", 0); } catch (ClassCastException e) { threw = true; }
        check(threw, "control: the fake throws as Android does on a key of another type");
        logged.clear();
        check(Prefs.getInt(p, "hud_mode", 7) == 7 && !p.contains("hud_mode"), "an int key holding a string: its default, and reset");
        check(!Prefs.getBoolean(p, "landscape", false) && !p.contains("landscape"), "a boolean holding an int: its default, and reset");
        check(Prefs.getString(p, "auto_lock", "free").equals("free") && !p.contains("auto_lock"), "a string holding a boolean: its default, and reset");
        check(Prefs.getFloat(p, "legacy_peak", 0f) == 0f && !p.contains("legacy_peak"), "a float holding a string: its default, and reset");
        check(Prefs.getBoolean(p, "deep_sleep", false) && p.contains("deep_sleep"), "the good key kept and read");
        check(logged.size() == 4 && logged.get(0).startsWith("W preference hud_mode unreadable"), "one calm line each under ThorMenuCrash: " + logged);
        // every preference read in ThorMenu goes through Prefs
        final Pattern direct = Pattern.compile("\\b\\w*(?:prefs|Prefs|preferences|sp)\\s*\\.\\s*get(?:Int|Boolean|String|Float|Long|StringSet|All)\\s*\\(");
        final List<String> found = new ArrayList<>();
        for (File f : sources(new File(System.getProperty("src.dir")))) {
            if (f.getName().equals("Prefs.java")) continue;
            final String[] lines = read(f).split("\n");
            for (int i = 0; i < lines.length; i++) if (direct.matcher(lines[i]).find() && !lines[i].contains("Prefs.get")) found.add(f.getName() + ":" + (i + 1));
        }
        check(found.isEmpty(), "no preference read outside Prefs (a key of another type would throw there): " + found);
        check(direct.matcher("int m = prefs.getInt(KEY, 0);").find(), "control: the scan finds a direct read");
    }

    // ---- the key handler in system_server ------------------------------------------------------------------------------
    static void keyHandler() throws Exception {
        // made without its constructor (no Context on a PC: its fields are null) and given a key event made the same
        // way, whose every getter throws (android.jar's stubs): the worst a key handler can meet. It must hand the
        // event back, never throw: PhoneWindowManager catches Exception only, and an Error would end system_server.
        final java.lang.reflect.Field uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        final Object unsafe = uf.get(null);
        final java.lang.reflect.Method alloc = unsafe.getClass().getMethod("allocateInstance", Class.class);
        final KeyHandler h = (KeyHandler) alloc.invoke(unsafe, KeyHandler.class);
        final android.view.KeyEvent e = (android.view.KeyEvent) alloc.invoke(unsafe, android.view.KeyEvent.class);
        Object got;
        try {
            got = h.handleKeyEvent(e);
        } catch (Throwable t) {
            got = t;
        }
        check(got == e, "a key handler that fails inside hands the key on, never throws (got " + (got == e ? "the key" : got instanceof Throwable ? got.toString() : "another key") + ")");
        try { got = h.handleKeyEvent(e); } catch (Throwable t) { got = t; }
        check(got == e, "and again (logged once)");
        // and its source: the one entry point catches Throwable
        final String src = read(new File(System.getProperty("src.dir"), "KeyHandler.java"));
        final int at = src.indexOf("public KeyEvent handleKeyEvent(KeyEvent event)");
        check(at > 0 && src.indexOf("catch (Throwable", at) > at && src.indexOf("catch (Throwable", at) < src.indexOf("private KeyEvent handle(", at),
            "handleKeyEvent catches Throwable around everything it does");
    }

    // ---- hidden APIs ---------------------------------------------------------------------------------------------------
    static void hiddenApis(File src, File stubs) throws Exception {
        final Set<String> hidden = new HashSet<>();
        for (File f : sources(stubs)) hidden.add(f.getName().replace(".java", ""));
        check(hidden.contains("ActivityTaskManager") && hidden.contains("SystemProperties") && hidden.contains("TaskFpsCallback"),
            "the hidden classes are the stand-ins' (tests/stubs): " + hidden);
        final List<String> bad = new ArrayList<>();
        int sites = 0;
        for (File f : sources(src)) {
            final List<int[]> found = new ArrayList<>();
            bad.addAll(unguarded(f.getName(), read(f), hidden, found));
            sites += found.size();
        }
        check(sites >= 40, "the scan finds ThorMenu's hidden calls (" + sites + ")");
        check(bad.isEmpty(), "every hidden call (a stand-in's class, reflection) runs inside a try that catches Throwable: "
            + "a method gone from this Android is then a row unavailable, not a crash. Not so: " + bad);
        // control: the scan isn't blind
        final String made = "class X {\n"
            + " private final TaskFpsCallback f = new TaskFpsCallback() { };\n"                     // field: unguarded
            + " void a() { try { SystemProperties.get(\"x\"); } catch (RuntimeException e) { } }\n"   // not Throwable
            + " void b() { try { run(() -> { ActivityTaskManager.getInstance(); }); } catch (Throwable e) { } }\n" // later
            + " void c() { try { SystemProperties.get(\"x\"); } catch (Throwable e) { } }\n"          // guarded
            + " void d() { try { if (x) { Object o = C.class.getMethod(\"m\"); } } catch (Throwable e) { } }\n" // guarded
            + " void e(DeviceStateManager m) { m.cancelBaseStateOverride(); }\n"                    // a typed name, unguarded
            + "}\n";
        final List<String> c = unguarded("X.java", made, hidden, new ArrayList<>());
        check(c.size() == 4 && c.get(0).startsWith("X.java:2") && c.get(1).startsWith("X.java:3") && c.get(2).startsWith("X.java:4")
            && c.get(3).startsWith("X.java:7"), "control: the scan finds a field initializer, a catch too narrow, a lambda run later and a typed name: " + c);
    }

    /** the hidden calls in a source not inside a try catching Throwable in the code that runs them: "File:line: what" */
    static List<String> unguarded(String name, String text, Set<String> hidden, List<int[]> sites) {
        final String t = blank(text);
        final int[] match = new int[t.length()];
        final int[] kind = new int[t.length()];
        Arrays.fill(match, -1);
        final List<Integer> stack = new ArrayList<>();
        for (int i = 0; i < t.length(); i++) {
            final char ch = t.charAt(i);
            if (ch == '{') { kind[i] = braceKind(t, i); stack.add(i); }
            else if (ch == '}' && !stack.isEmpty()) { final int o = stack.remove(stack.size() - 1); match[o] = i; match[i] = o; }
        }
        // the names typed with a hidden class (fields, variables, parameters)
        final StringBuilder alt = new StringBuilder();
        for (String h : hidden) alt.append(alt.length() == 0 ? "" : "|").append(Pattern.quote(h));
        final Set<String> vars = new HashSet<>();
        final Matcher decl = Pattern.compile("\\b(?:" + alt + ")(?:\\.\\w+)*\\s+(\\w+)\\s*[=;,):]").matcher(t);
        while (decl.find()) vars.add(decl.group(1));
        final List<Pattern> uses = new ArrayList<>();
        uses.add(Pattern.compile("\\b(?:" + alt + ")\\s*\\.\\s*(?:[a-z]\\w*|class)\\b"));       // a static call, a class literal
        uses.add(Pattern.compile("\\bnew\\s+(?:" + alt + ")\\b"));                              // made
        uses.add(Pattern.compile("\\(\\s*(?:" + alt + ")(?:\\.\\w+)*\\s*\\)\\s*[\\w(]"));          // cast
        uses.add(Pattern.compile("(?:\\.getMethod|\\.getDeclaredMethod|\\.getField|\\.getDeclaredField|\\bClass\\.forName)\\s*\\("));
        if (!vars.isEmpty()) {
            final StringBuilder v = new StringBuilder();
            for (String s : vars) v.append(v.length() == 0 ? "" : "|").append(Pattern.quote(s));
            uses.add(Pattern.compile("(?<![\\w.])(?:" + v + ")\\s*\\.\\s*\\w+\\s*\\("));
        }
        final List<String> out = new ArrayList<>();
        final Set<Integer> lines = new HashSet<>();
        for (Pattern p : uses) {
            final Matcher m = p.matcher(t);
            while (m.find()) {
                final int at = m.start();
                final int line = lineOf(t, at);
                sites.add(new int[] { line });
                if (guarded(t, at, match, kind) || !lines.add(line)) continue;
                out.add(name + ":" + line + ": " + text.split("\n", -1)[line - 1].trim());
            }
        }
        out.sort((x, y) -> Integer.compare(Integer.parseInt(x.split(":")[1]), Integer.parseInt(y.split(":")[1])));
        return out;
    }

    static final int OPEN = 0, TRY = 1, BARRIER = 2;

    /** what a brace opens: a try block, a block run where it is (if, for, else, catch...), or code run elsewhere or
     *  later (a method, a lambda, an anonymous class, a class) */
    static int braceKind(String t, int i) {
        int j = i - 1;
        while (j >= 0 && Character.isWhitespace(t.charAt(j))) j--;
        if (j < 0) return BARRIER;
        final String before = t.substring(Math.max(0, j - 40), j + 1);
        if (before.matches("(?s).*\\btry")) return TRY;
        if (before.endsWith("->")) return BARRIER;
        if (t.charAt(j) == ')') {
            int depth = 0, k = j;
            for (; k >= 0; k--) {
                final char c = t.charAt(k);
                if (c == ')') depth++;
                else if (c == '(' && --depth == 0) break;
            }
            int w = k - 1;
            while (w >= 0 && Character.isWhitespace(t.charAt(w))) w--;
            int ws = w;
            while (ws >= 0 && Character.isJavaIdentifierPart(t.charAt(ws))) ws--;
            final String word = t.substring(ws + 1, w + 1);
            if (word.equals("try")) return TRY;
            if (word.equals("if") || word.equals("for") || word.equals("while") || word.equals("switch")
                || word.equals("synchronized") || word.equals("catch")) return OPEN;
            return BARRIER;
        }
        if (before.matches("(?s).*\\b(?:else|finally|do)") || t.charAt(j) == ']' || t.charAt(j) == '=' || t.charAt(j) == ':'
            || t.charAt(j) == ';' || t.charAt(j) == '{' || t.charAt(j) == '}') return OPEN;
        return BARRIER;
    }

    /** at lies in a try block whose catches take Throwable, with nothing run elsewhere between them */
    static boolean guarded(String t, int at, int[] match, int[] kind) {
        // the braces around at, innermost first
        final List<Integer> open = new ArrayList<>();
        for (int i = 0; i < at; i++) if (t.charAt(i) == '{' && match[i] > at) open.add(i);
        for (int n = open.size() - 1; n >= 0; n--) {
            final int o = open.get(n);
            if (kind[o] == BARRIER) return false;
            if (kind[o] == TRY && catchesThrowable(t, match[o])) return true;
        }
        return false;
    }

    static boolean catchesThrowable(String t, int close) {
        final Matcher m = Pattern.compile("\\G\\s*catch\\s*\\(([^)]*)\\)\\s*\\{").matcher(t);
        int from = close + 1;
        while (m.find(from)) {
            if (m.group(1).matches("(?s).*\\bThrowable\\b.*")) return true;
            // (past this catch's block)
            int depth = 0, k = m.end() - 1;
            for (; k < t.length(); k++) {
                if (t.charAt(k) == '{') depth++;
                else if (t.charAt(k) == '}' && --depth == 0) break;
            }
            from = k + 1;
        }
        return false;
    }

    /** the source with comments, strings and characters blanked (offsets and lines kept), and imports and the
     *  class declarations' supertypes left out */
    static String blank(String s) {
        final char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) {
            if (c[i] == '/' && i + 1 < c.length && c[i + 1] == '/') { while (i < c.length && c[i] != '\n') c[i++] = ' '; }
            else if (c[i] == '/' && i + 1 < c.length && c[i + 1] == '*') {
                c[i] = ' '; c[i + 1] = ' '; i += 2;
                while (i + 1 < c.length && !(c[i] == '*' && c[i + 1] == '/')) { if (c[i] != '\n') c[i] = ' '; i++; }
                if (i + 1 < c.length) { c[i] = ' '; c[i + 1] = ' '; i++; }
            } else if (c[i] == '"' || c[i] == '\'') {
                final char q = c[i++];
                while (i < c.length && c[i] != q) { if (c[i] == '\\') c[i++] = ' '; if (i < c.length) c[i++] = ' '; }
            }
        }
        String out = new String(c);
        out = blankAll(out, "(?m)^\\s*import\\s[^;]*;");
        out = blankAll(out, "\\b(?:implements|extends)\\s+[\\w.<>, ]+(?=\\{)");
        return out;
    }

    private static String blankAll(String s, String regex) {
        final StringBuilder b = new StringBuilder(s);
        final Matcher m = Pattern.compile(regex).matcher(s);
        while (m.find()) for (int i = m.start(); i < m.end(); i++) if (b.charAt(i) != '\n') b.setCharAt(i, ' ');
        return b.toString();
    }

    static int lineOf(String t, int at) {
        int n = 1;
        for (int i = 0; i < at; i++) if (t.charAt(i) == '\n') n++;
        return n;
    }

    // ---- what the menu shows -------------------------------------------------------------------------------------------
    static final String[] LANGS = { "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pl", "pt-rBR", "ru", "tr", "zh-rCN" };

    static void notices() {
        check(MenuRows.notice(false, null) == null && MenuRows.notice(false, new ArrayList<>()) == null, "a clean start: no notice");
        for (String lang : LANGS) {
            HostStr.use(lang);
            final Row s = MenuRows.notice(true, new ArrayList<>());
            check(s != null && s.key.equals(MenuRows.SAFE) && s.info && s.enabled && !s.note.isEmpty() && !s.help.isEmpty()
                && s.subLine().equals(s.note) && s.footLine().equals(s.help), lang + ": safe mode's notice: a fact with a second line and a sentence at the foot");
            final Row p = MenuRows.notice(false, Arrays.asList("hud", "extra-dim", "packages", "displays", "foreground"));
            check(p != null && p.key.equals(MenuRows.PARTIAL) && p.info && !p.note.isEmpty(), lang + ": a part that didn't start: a notice");
            check(p.help.contains(Str.t(R.string.menu_hud)) && p.help.contains(Str.t(R.string.menu_extra_dim))
                && p.help.contains(Str.t(R.string.notice_part_profiles)) && p.help.indexOf(Str.t(R.string.notice_part_other))
                == p.help.lastIndexOf(Str.t(R.string.notice_part_other)), lang + ": the parts named once each, by the names the menu uses: " + p.help);
            final Row hud = Row.choice("hud", Str.t(R.string.menu_hud), new String[] { "a" }, 0);
            MenuRows.offInSafeMode(hud);
            check(!hud.enabled && hud.subLine().equals(Str.t(R.string.short_safe)) && hud.footLine().equals(Str.t(R.string.off_safe)),
                lang + ": the strip's row in safe mode: dimmed, saying why");
            if (!lang.equals("en")) {
                HostStr.use("en");
                final String en = MenuRows.notice(true, new ArrayList<>()).label;
                HostStr.use(lang);
                check(!s.label.equals(en), lang + ": the notice in the language (" + s.label + ")");
            }
        }
        HostStr.use("en");
    }

    static void recording() {
        check(Options.recordBlocked(true, -1, true) == 0, "free space unknown: tried");
        check(Options.recordBlocked(true, Options.RECORD_MIN_FREE, true) == 0, "room enough: starts");
        check(Options.recordBlocked(true, Options.RECORD_MIN_FREE - 1, true) == R.string.rec_full, "the disk nearly full: Storage full, said on the row");
        check(Options.recordBlocked(true, 0, true) == R.string.rec_full, "a full disk: Storage full");
        check(Options.recordBlocked(false, 1L << 40, true) == R.string.rec_locked, "before the first unlock: Unlock first");
        check(Options.recordBlocked(true, 1L << 40, false) == R.string.rec_failed, "no display: Didn't start");
        check(Options.RECORD_MIN_FREE > 300L * 1024 * 1024 && Options.RECORD_MIN_FREE < 1024L * 1024 * 1024, "the minimum is minutes of video, not gigabytes");
        for (String lang : LANGS) {
            HostStr.use(lang);
            for (int id : new int[] { R.string.rec_full, R.string.rec_locked, R.string.rec_failed })
                check(MenuRows.recordBlocked(id).length() <= 28, lang + ": a recording's reason fits its row's value: " + MenuRows.recordBlocked(id));
        }
        HostStr.use("en");
    }

    // ---- another app's intent -----------------------------------------------------------------------------------------
    static void hubIntent() throws Exception {
        // HubActivity is exported: any app can start it, with any extras. An intent whose every getter throws
        // (android.jar's stubs, as a malformed bundle throws on unparcelling): the hub opens on its first page
        final java.lang.reflect.Field uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        final Object unsafe = uf.get(null);
        final android.content.Intent i = (android.content.Intent) unsafe.getClass().getMethod("allocateInstance", Class.class)
            .invoke(unsafe, android.content.Intent.class);
        Object page, moved;
        try { page = Extras.string(i, HubActivity.EXTRA_PAGE); } catch (Throwable t) { page = t; }
        try { moved = Extras.flag(i, "moved"); } catch (Throwable t) { moved = t; }
        check(page == null && Boolean.FALSE.equals(moved), "a malformed intent from another app opens the hub's first page, never crashes ThorMenu (got " + page + ", " + moved + ")");
        // and the source: every read of an extra in an exported component sits in a try
        final java.util.regex.Pattern extra = java.util.regex.Pattern.compile("\\.get\\w*Extras?\\(");
        int reads = 0;
        for (String name : new String[] { "HubActivity.java", "PerfTile.java", "Extras.java" }) {
            final String[] lines = read(new File(System.getProperty("src.dir"), name)).split("\n");
            for (int n = 0; n < lines.length; n++) {
                if (!extra.matcher(lines[n]).find()) continue;
                reads++;
                check(lines[n].contains("try {"), name + ":" + (n + 1) + " reads another app's extras outside a try: " + lines[n].trim());
            }
        }
        check(reads > 0, "control: the scan finds the hub's reads");
    }

    static void hub() {
        // the hub's read throwing (the launcher's bridge refusing, a service gone): the pages open, and say what's missing
        final FakeHub h = new FakeHub();
        h.loadThrows = true;
        final HubTests.Screen screen = new HubTests.Screen();
        final HubModel m = new HubModel(h);
        Throwable got = null;
        logged.clear();
        try { m.attach(screen, HubModel.HUB); } catch (Throwable t) { got = t; }
        check(got == null, "a read that throws doesn't end HypnOS settings (" + got + ")");
        Row lib = null;
        for (Row r : m.rows()) if (r.key.equals("library")) lib = r;
        check(lib != null && !lib.enabled && lib.off.equals(Str.t(HubModel.OFF_LAUNCHER)), "Library dimmed, saying the launcher isn't answering");
        check(!logged.isEmpty() && logged.get(0).contains("HypnOS settings' read"), "logged under ThorMenuCrash: " + logged);
        h.loadThrows = false;
        m.reload();
        lib = null;
        for (Row r : m.rows()) if (r.key.equals("library")) lib = r;
        check(lib != null && lib.enabled, "read again once it answers: Library open");
    }

    // ---- files ---------------------------------------------------------------------------------------------------------
    static List<File> sources(File dir) {
        final List<File> out = new ArrayList<>();
        final File[] fs = dir.listFiles();
        if (fs == null) return out;
        Arrays.sort(fs);
        for (File f : fs) {
            if (f.isDirectory()) out.addAll(sources(f));
            else if (f.getName().endsWith(".java")) out.add(f);
        }
        return out;
    }

    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    private FailSoft() { }
}
