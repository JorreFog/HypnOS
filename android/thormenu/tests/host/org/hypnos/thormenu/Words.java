package org.hypnos.thormenu;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * The words' own checks (docs/gaming-lineage/thormenu.md, "Languages"), on the host:
 *   - no word in the Java: every string literal in src that reads as something shown or said (a capital then small
 *     letters, two words, a unit) is a failure unless allowlisted below with its reason (log lines, protocol words,
 *     class and key names are not words). "scan <dir>" prints what it finds in another tree: the round-3 sources
 *     give the count the check started from;
 *   - every string and plurals in res/values has its translator comment just before it, placeholders numbered
 *     (%1$s, never a bare %s twice), plurals with one and other, and every string is used (src or the manifest);
 *   - numbers as the locale writes them (German: a decimal comma, a grouping dot), the plurals' one and other, a
 *     name isolated inside a sentence;
 *   - the pseudo-locales made as aapt2 makes them: en-XA about 40% longer and accented, ar-XB right to left.
 */
public final class Words {
    static { HostStr.init(); }
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    static File root() { return HostStr.resDir().getParentFile(); }

    // ---- no word in the Java ------------------------------------------------------------------------------------------
    /** a literal reads as a word someone sees or hears */
    static final Pattern WORDY = Pattern.compile("[A-Za-z][a-z]+ [A-Za-z]|[A-Za-z]+ [a-z]{2,}|^[A-Z][a-z]{2,}|°|[0-9] ?%|\\bFPS\\b|…");
    /** literals that are not words: identifiers, keys, protocol lines, class names, paths, MIME types */
    static final Pattern NOT_WORDS = Pattern.compile("^[a-z0-9_.:/=\\-]*$|^[A-Z0-9_ =:<>\\-]+$|^[A-Za-z0-9_$]+(\\.[A-Za-z0-9_$]+)+$"
        // (hypnos-hwd's lines: a command in capitals, then its arguments; Java names in CamelCase)
        + "|^[A-Z][A-Z0-9_]+( [A-Za-z0-9_=.\\-]*)*$|^[A-Z][a-z0-9]+([A-Z][a-z0-9]*)+$");
    /** lines whose literals are for the log, an exception or reflection: no one sees them */
    static final Pattern NOT_SEEN = Pattern.compile("@SuppressWarnings|Log\\.[dwiev]\\(|Exception\\(|getMethod\\(|getField\\(|getDeclared|forName\\(|TAG\\b|setTitle\\(\"ThorMenu");

    /**
     * Allowlisted literals: file:literal and why. Kept short; each is a name, not a sentence.
     */
    static final Map<String, String> ALLOW = new TreeMap<>();
    static {
        // MenuNodes' debug dump (Nodes dump: the test's text file of each screen's tree; never shown or spoken)
        for (String s : new String[] { " checked", " selected", " disabled", " focused", " a11yfocus", " busy", " heading", " live" })
            ALLOW.put("MenuNodes.java:" + s, "the tests' tree dump (MenuNodes.dump), not shown or spoken");
        ALLOW.put("Recorder.java:ThorMenu recording", "the virtual display's name (dumpsys), not shown");
        ALLOW.put("Recorder.java:ThorMenu_", "the video's file name stem, as the screenshots' are");
        ALLOW.put("Hud.java:ThorMenuHud", "the window's name (dumpsys), not shown");
        ALLOW.put("Palette.java:Roboto", "a font family name");
        ALLOW.put("DeepSleep.java:Now forced", "the answer of the device idle command, read, not shown");
    }

    static String strip(String java) {
        // comments out (a literal's quotes inside a comment are no literal); literals kept with their line
        final StringBuilder b = new StringBuilder();
        for (int i = 0; i < java.length(); i++) {
            final char c = java.charAt(i);
            if (c == '"' ) {
                if (java.startsWith("\"\"\"", i)) { int j = java.indexOf("\"\"\"", i + 3); b.append(java, i, j + 3); i = j + 2; continue; }
                int j = i + 1;
                while (j < java.length() && java.charAt(j) != '"') { if (java.charAt(j) == '\\') j++; j++; }
                b.append(java, i, j + 1);
                i = j;
            } else if (c == '\'') {
                int j = i + 1;
                while (j < java.length() && java.charAt(j) != '\'') { if (java.charAt(j) == '\\') j++; j++; }
                b.append(java, i, j + 1);
                i = j;
            } else if (java.startsWith("//", i)) {
                while (i < java.length() && java.charAt(i) != '\n') i++;
                b.append('\n');
            } else if (java.startsWith("/*", i)) {
                int j = java.indexOf("*/", i + 2);
                for (int k = i; k < j + 2; k++) if (java.charAt(k) == '\n') b.append('\n');
                i = j + 1;
            } else b.append(c);
        }
        return b.toString();
    }

    static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");

    /** the literals in src that read as words, as "File.java:line: literal" (none allowlisted) */
    static List<String> scan(File src) throws Exception {
        final List<String> found = new ArrayList<>();
        final File[] fs = src.listFiles((d, n) -> n.endsWith(".java"));
        java.util.Arrays.sort(fs);
        for (File f : fs) {
            final String[] lines = strip(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)).split("\n", -1);
            for (int ln = 0; ln < lines.length; ln++) {
                if (NOT_SEEN.matcher(lines[ln]).find()) continue;
                final Matcher m = LITERAL.matcher(lines[ln]);
                while (m.find()) {
                    final String s = m.group(1);
                    if (NOT_WORDS.matcher(s).find() || !WORDY.matcher(s).find()) continue;
                    if (ALLOW.containsKey(f.getName() + ":" + s)) continue;
                    found.add(f.getName() + ":" + (ln + 1) + ": \"" + s + "\"");
                }
            }
        }
        return found;
    }

    static void noWordsInJava() throws Exception {
        final List<String> found = scan(new File(root(), "src/org/hypnos/thormenu"));
        for (String s : found) System.out.println("  word in the Java: " + s);
        check(found.isEmpty(), "no drawn or spoken word left in the Java (" + found.size() + " found)");
        // the scan isn't blind: a sentence, a label, a unit are each found
        final File tmp = Files.createTempDirectory("words").toFile();
        Files.write(new File(tmp, "X.java").toPath(), ("class X { String a = \"Close game\", b = \"Resume\", c = \"%d MB freed\","
            + " d = \"40°C\"; String e = \"perf\", f = \"LEDS LEVEL \", g = \"android.widget.TextView\"; }").getBytes(StandardCharsets.UTF_8));
        final List<String> control = scan(tmp);
        check(control.size() == 4, "the scan finds a sentence, a label, a count and a unit, and no key: " + control);
        new File(tmp, "X.java").delete();
        tmp.delete();
    }

    // ---- the resources ------------------------------------------------------------------------------------------------
    static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?[sd]");

    static void resources() throws Exception {
        final File xml = new File(HostStr.resDir(), "values/strings.xml");
        final Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml).getDocumentElement();
        final NodeList kids = root.getChildNodes();
        int strings = 0, plurals = 0, uncommented = 0, untranslatable = 0;
        final Set<String> names = new HashSet<>();
        Node lastComment = null;
        for (int i = 0; i < kids.getLength(); i++) {
            final Node n = kids.item(i);
            if (n.getNodeType() == Node.COMMENT_NODE) { lastComment = n; continue; }
            if (n.getNodeType() != Node.ELEMENT_NODE) continue;
            final Element e = (Element) n;
            final String name = e.getAttribute("name");
            check(names.add(name), "string " + name + " is defined once");
            if (lastComment == null) { uncommented++; System.out.println("  no translator comment: " + name); }
            lastComment = null;
            if ("false".equals(e.getAttribute("translatable"))) untranslatable++;
            if (e.getTagName().equals("string")) {
                strings++;
                placeholders(name, e.getTextContent(), e.getAttribute("formatted"));
            } else if (e.getTagName().equals("plurals")) {
                plurals++;
                boolean one = false, other = false;
                final NodeList items = e.getElementsByTagName("item");
                for (int j = 0; j < items.getLength(); j++) {
                    final Element it = (Element) items.item(j);
                    one |= it.getAttribute("quantity").equals("one");
                    other |= it.getAttribute("quantity").equals("other");
                    placeholders(name, it.getTextContent(), "");
                }
                check(one && other, "plurals " + name + " has one and other");
            }
        }
        check(uncommented == 0, "every string has its translator comment (" + uncommented + " without)");
        // every string is used: in the Java (R.string.x, R.plurals.x) or the manifest (@string/x)
        final StringBuilder all = new StringBuilder();
        for (File f : new File(root(), "src/org/hypnos/thormenu").listFiles()) all.append(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        all.append(new String(Files.readAllBytes(new File(root(), "AndroidManifest.xml").toPath()), StandardCharsets.UTF_8));
        int unused = 0;
        for (String n : names) {
            if (all.indexOf("R.string." + n) < 0 && all.indexOf("R.plurals." + n) < 0 && all.indexOf("@string/" + n) < 0) {
                unused++;
                System.out.println("  unused string: " + n);
            }
        }
        check(unused == 0, "every string is used (" + unused + " not)");
        System.out.println("strings.xml: " + strings + " strings, " + plurals + " plurals (" + untranslatable
            + " not translatable), each with its comment");
    }

    static void placeholders(String name, String text, String formatted) {
        final Matcher m = PLACEHOLDER.matcher(text);
        int count = 0;
        boolean bare = false;
        while (m.find()) { count++; bare |= m.group(1) == null; }
        if ("false".equals(formatted)) return;
        check(!(bare && count > 1), name + ": two or more placeholders are numbered (%1$s, %2$s)");
        // a % that isn't a placeholder is written %% (String.format would throw on it)
        final String rest = PLACEHOLDER.matcher(text).replaceAll("").replace("%%", "");
        check(rest.indexOf('%') < 0, name + ": a percent sign is written %%");
    }

    // ---- the words in use ---------------------------------------------------------------------------------------------
    /** the host's English words under another locale's numbers (what a German Thor shows around its digits) */
    static void use(Locale l) {
        final Str.Source en = HostStr.make("en");
        Str.use(new Str.Source() {
            @Override public String text(int id) { return en.text(id); }
            @Override public String plural(int id, int n) { return en.plural(id, n); }
            @Override public Locale locale() { return l; }
            @Override public boolean rtl() { return false; }
        });
    }

    static void inUse() {
        HostStr.en();
        check(Str.q(R.plurals.games, 1).equals("1 game") && Str.q(R.plurals.games, 3).equals("3 games"), "plurals: one and other: "
            + Str.q(R.plurals.games, 1) + ", " + Str.q(R.plurals.games, 3));
        final String line = MenuRows.statsLine(Map.of("cpu", "23", "cpu_c", "48.5", "mem_used_mb", "5324", "mem_total_mb", "16384",
            "power_mw", "-6800", "battery", "82"));
        check(line.equals("CPU 23% 48.5°C · RAM 5.2/16 GB · -6.8 W · Battery 82%"), "the statistics line in English: " + line);
        check(MenuRows.record(65).equals("1:05 · Stop"), "the recording's time: " + MenuRows.record(65));
        check(MenuRows.freed(1234).equals("1,234 MB freed"), "a count with its grouping: " + MenuRows.freed(1234));
        check(MenuRows.askRowHelp("Zelda").contains("⁨Zelda⁩"), "a game's name isolated in a sentence");
        use(Locale.GERMANY);
        final String de = MenuRows.statsLine(Map.of("cpu_c", "48.5", "mem_used_mb", "5324", "power_mw", "1200"));
        check(de.equals("48,5°C · RAM 5,2 GB · +1,2 W"), "German numbers: a decimal comma: " + de);
        check(MenuRows.freed(1234).equals("1.234 MB freed"), "German grouping: " + MenuRows.freed(1234));
        check(MenuRows.rates(new int[] { 120 })[0].equals("120 Hz"), "a refresh rate");
        use(Locale.forLanguageTag("ar-EG"));
        final String ar = MenuRows.record(65);
        check(ar.charAt(0) == '١' || ar.charAt(0) == '1', "Arabic digits where the locale has them: " + ar);
        HostStr.en();
    }

    static void pseudo() {
        final int[] ids = MenuRows.TABS;
        HostStr.en();
        int en = 0;
        final String[] base = new String[] { Str.t(R.string.menu_perf_help), Str.t(R.string.menu_screens_help), Str.t(R.string.menu_close_game) };
        for (String s : base) en += s.length();
        HostStr.use("en-XA");
        int xa = 0;
        final String[] longer = new String[] { Str.t(R.string.menu_perf_help), Str.t(R.string.menu_screens_help), Str.t(R.string.menu_close_game) };
        for (String s : longer) xa += s.length();
        check(xa >= en * 1.3, "en-XA is about 40% longer: " + en + " -> " + xa + " (" + longer[1] + ")");
        check(!Str.t(R.string.menu_perf).equals("Performance") && Str.t(R.string.btn_a).equals("A"), "en-XA accents the words, not the names");
        check(Str.f(R.string.value_hz, "120").contains("120"), "en-XA keeps the placeholders");
        HostStr.use("ar-XB");
        check(Str.rtl() && Str.t(ids[0]).indexOf('‮') >= 0, "ar-XB is right to left");
        HostStr.en();
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[0].equals("scan")) {
            final List<String> found = scan(new File(a[1]));
            for (String s : found) System.out.println(s);
            System.out.println(found.size() + " drawn or spoken literals in " + a[1]);
            return;
        }
        noWordsInJava();
        resources();
        inUse();
        pseudo();
        System.out.println("Words: " + (checks - failed) + "/" + checks + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
