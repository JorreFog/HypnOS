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
    static final Pattern NOT_SEEN = Pattern.compile("@SuppressWarnings|Log\\.[dwiev]\\(|Exception\\(|getMethod\\(|getField\\(|getDeclared|forName\\(|TAG\\b|setTitle\\(\"ThorMenu"
        // (ThorMenuCrash's lines: Crash's log calls, and its English words held in names ending in ForLog)
        + "|Crash\\.(?:note|caught)\\(|out\\.line\\(|\\w+ForLog\\b"
        // (the backup's JSON reader, Json.java, copied from the launcher: why a file isn't JSON, logged, never shown)
        + "|new Bad\\(");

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
        ALLOW.put("BackupFormat.java:HypnOS-backup.json", "the backup file's name (the shared format's, copied from the launcher)");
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

    // ---- the translations ---------------------------------------------------------------------------------------------
    /** any placeholder (%1$s, %2$d, %s), and %% */
    static final Pattern ANY_PH = Pattern.compile("%(\\d+\\$)?[sdf]|%%");

    /** the placeholders of a text, sorted (%% not one) */
    static List<String> phs(String text) {
        final List<String> l = new ArrayList<>();
        final Matcher m = ANY_PH.matcher(text);
        while (m.find()) if (!m.group().equals("%%")) l.add(m.group());
        java.util.Collections.sort(l);
        return l;
    }

    /** words that stay as they are in every language: product, system and button names, units, file names */
    static final Set<String> NAMES = new HashSet<>(java.util.Arrays.asList(("HypnOS Thor Android Wi-Fi Bluetooth USB ADB adb "
        + "sideload CPU GPU RAM GB MB Hz FPS TV SD W px/s Home Start Select A B X Y L1 R1 L2 R2 L3 R3 zip launch.conf "
        + "settings.conf Movies/ThorMenu hypnos-hwd Enter Esc Del").split(" ")));

    /**
     * Translations the same as the English on purpose: words the platform's own translation in that language keeps
     * (loanwords), by language: name and why.
     */
    static final Map<String, String> SAME = new TreeMap<>();
    static {
        final String[][] keep = {
            { "de", "triggers_analog triggers_digital hub_controller hub_updates hub_standard back_screenshot dpad_normal "
                + "about_edition guide_details menu_screenshot guide_screenshot menu_sec_controller menu_sec_display "
                + "menu_sec_system menu_haptics pad_sec_sticks hub_updater menu_tab_apps lib_games_in_systems",
                "German Android keeps these (Controller, Updates, Screenshot, Display, System, Vibration, Details, Normal, Standard, Edition, Analog, Digital, Sticks, Updater, Apps; \"in\" is German too)" },
            { "fr", "dpad_normal guide_options menu_volume pad_sec_sticks", "French Android: Normal, Options, Volume; Sticks (the players' word)" },
            { "es", "dpad_normal pad_sec_sticks menu_tab_apps", "Spanish: Normal, Apps; Sticks (the players' word)" },
            { "it", "hub_controller hub_standard back_screenshot menu_screenshot guide_screenshot menu_sec_controller "
                + "menu_sec_display menu_volume lib_games_in_systems", "Italian Android keeps Controller, Standard, Screenshot, Display, Volume; \"in\" is Italian too" },
            { "pt-rBR", "dpad_normal menu_volume menu_tab_apps", "Portuguese (Brazil): Normal, Volume, Apps" },
            { "pl", "menu_sec_system", "Polish: System" },
            { "tr", "triggers_analog dpad_normal menu_fan", "Turkish: Analog, Normal, Fan" },
        };
        for (String[] k : keep) for (String n : k[1].split(" ")) SAME.put(k[0] + ":" + n, k[2]);
    }

    /** text says nothing but names, units, numbers and placeholders: the same in every language */
    static boolean onlyNames(String text) {
        final String rest = ANY_PH.matcher(text).replaceAll(" ");
        for (String w : rest.split("[\\s,:;·()+×→←–—]+")) {
            w = w.replaceAll("\\.$", "");
            if (w.isEmpty() || NAMES.contains(w) || w.equals("°C") || !w.matches(".*\\p{L}.*")) continue;
            return false;
        }
        return true;
    }

    static int translated, sameAllowed;

    /** each language in res/values-<lang>: complete, placeholders as the default's, its plurals' categories, no English */
    static void translations() throws Exception {
        final File res = HostStr.resDir();
        final Element def = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(res, "values/strings.xml")).getDocumentElement();
        final Map<String, Element> defs = new java.util.LinkedHashMap<>();
        for (Node n = def.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element) defs.put(((Element) n).getAttribute("name"), (Element) n);
        for (String lang : HostStr.LANGS) {
            final File f = new File(res, "values-" + lang + "/strings.xml");
            check(f.isFile(), lang + ": res/values-" + lang + "/strings.xml");
            if (!f.isFile()) continue;
            final Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getDocumentElement();
            final Map<String, Element> tr = new java.util.LinkedHashMap<>();
            for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element) {
                final Element e = (Element) n;
                check(tr.put(e.getAttribute("name"), e) == null, lang + ": " + e.getAttribute("name") + " once");
            }
            final Set<String> cats = HostStr.categories(lang);
            int missing = 0, bad = 0, same = 0, n = 0;
            for (Map.Entry<String, Element> d : defs.entrySet()) {
                final String name = d.getKey();
                final Element e = d.getValue(), t = tr.get(name);
                if ("false".equals(e.getAttribute("translatable"))) {
                    check(t == null, lang + ": " + name + " is not translatable and not repeated");
                    continue;
                }
                if (t == null) { missing++; System.out.println("  " + lang + ": no translation of " + name); continue; }
                n++;
                if (e.getTagName().equals("string")) {
                    final String en = HostStr.unescape(e.getTextContent()), x = HostStr.unescape(t.getTextContent());
                    check(!x.trim().isEmpty(), lang + ": " + name + " has words");
                    if (!phs(en).equals(phs(x))) { bad++; System.out.println("  " + lang + ": " + name + " placeholders " + phs(x) + ", want " + phs(en)); }
                    check(e.getAttribute("formatted").equals(t.getAttribute("formatted")), lang + ": " + name + " formatted as the default");
                    if (!"false".equals(e.getAttribute("formatted"))) placeholders(lang + ":" + name, t.getTextContent(), "");
                    else check(!x.contains("%%"), lang + ": " + name + " (not formatted) writes a percent sign once");
                    if (x.equals(en) && !onlyNames(en)) {
                        if (SAME.containsKey(lang + ":" + name)) { sameAllowed++; sameUsed.add(lang + ":" + name); }
                        else { same++; System.out.println("  " + lang + ": " + name + " is still English: \"" + x + "\""); }
                    }
                } else {
                    final Map<String, String> q = new TreeMap<>();
                    final NodeList items = t.getElementsByTagName("item");
                    for (int j = 0; j < items.getLength(); j++) q.put(((Element) items.item(j)).getAttribute("quantity"), HostStr.unescape(items.item(j).getTextContent()));
                    check(q.keySet().equals(cats), lang + ": plurals " + name + " has " + q.keySet() + ", the language's categories are " + cats);
                    String other = null;
                    final NodeList di = e.getElementsByTagName("item");
                    for (int j = 0; j < di.getLength(); j++) if (((Element) di.item(j)).getAttribute("quantity").equals("other")) other = HostStr.unescape(di.item(j).getTextContent());
                    for (Map.Entry<String, String> it : q.entrySet()) {
                        if (!phs(it.getValue()).equals(phs(other))) { bad++; System.out.println("  " + lang + ": " + name + "/" + it.getKey() + " placeholders " + phs(it.getValue())); }
                        placeholders(lang + ":" + name + "/" + it.getKey(), it.getValue(), "");
                    }
                }
            }
            for (String name : tr.keySet()) check(defs.containsKey(name), lang + ": " + name + " is a default's name");
            check(missing == 0, lang + ": every string translated (" + missing + " missing)");
            check(bad == 0, lang + ": placeholders the same in number and type as the default's (" + bad + " differ)");
            check(same == 0, lang + ": no translation left in English but names and allowlisted loanwords (" + same + ")");
            translated += n;
            System.out.println("values-" + lang + ": " + n + " translated (" + cats + ")");
        }
        // the allowlist isn't stale: each entry is the same as the English
        for (String k : SAME.keySet()) check(sameUsed.contains(k), "allowlisted " + k + " is the same as the English (else not needed)");
    }
    static final Set<String> sameUsed = new HashSet<>();

    /** the translations in use: each language's plural forms by count, numbers in its digits, right to left in Arabic */
    static void translationsInUse() {
        HostStr.use("ru");
        check(Str.q(R.plurals.games, 1).equals("1 игра") && Str.q(R.plurals.games, 3).equals("3 игры")
            && Str.q(R.plurals.games, 5).equals("5 игр") && Str.q(R.plurals.games, 21).equals("21 игра")
            && Str.q(R.plurals.games, 12).equals("12 игр"), "Russian plurals 1, 3, 5, 21, 12: " + Str.q(R.plurals.games, 1) + ", "
            + Str.q(R.plurals.games, 3) + ", " + Str.q(R.plurals.games, 5) + ", " + Str.q(R.plurals.games, 21) + ", " + Str.q(R.plurals.games, 12));
        HostStr.use("pl");
        check(Str.q(R.plurals.games, 22).equals("22 gry") && Str.q(R.plurals.games, 25).equals("25 gier"), "Polish 22, 25: "
            + Str.q(R.plurals.games, 22) + ", " + Str.q(R.plurals.games, 25));
        HostStr.use("ar");
        check(Str.rtl() && Str.q(R.plurals.games, 3, Str.num(3)).equals("٣ ألعاب") && Str.q(R.plurals.games, 11, Str.num(11)).equals("١١ لعبة"),
            "Arabic: right to left, few and many, its digits: " + Str.q(R.plurals.games, 3, Str.num(3)) + ", " + Str.q(R.plurals.games, 11, Str.num(11)));
        HostStr.use("ja");
        check(Str.q(R.plurals.games, 1).equals(Str.q(R.plurals.games, 2).replace("2", "1")), "Japanese: one form (other)");
        HostStr.use("fr");
        check(Str.q(R.plurals.games, 0).equals("0 jeu") && Str.q(R.plurals.games, 1_000_000, "1 000 000").equals("1 000 000 de jeux"),
            "French: 0 is one, a million is many: " + Str.q(R.plurals.games, 0));
        HostStr.use("de");
        check(MenuRows.freed(1234).equals("1.234 MB frei"), "German words and grouping: " + MenuRows.freed(1234));
        HostStr.en();
        // (the checks aren't blind: a lost placeholder, an English label and a name told apart)
        check(!phs("%1$s of %2$s").equals(phs("%1$s von")) && phs("%2$s, %1$s").equals(phs("%1$s, %2$s")), "control: placeholders compared");
        check(!onlyNames("Close game") && onlyNames("%1$s Hz") && onlyNames("Wi-Fi") && onlyNames("%1$s°C"), "control: English told from names");
        // (the rules: the categories each language has)
        check(HostStr.categories("ar").size() == 6 && HostStr.categories("ru").size() == 4 && HostStr.categories("ja").size() == 1
            && HostStr.categories("de").size() == 2 && HostStr.categories("fr").size() == 3, "CLDR: ar 6, ru 4, fr 3, de 2, ja 1 categories");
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
        translations();
        translationsInUse();
        System.out.println("translations: " + HostStr.LANGS.length + " languages, " + translated + " strings and plurals ("
            + sameAllowed + " the same as the English on purpose, allowlisted)");
        System.out.println("Words: " + (checks - failed) + "/" + checks + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
