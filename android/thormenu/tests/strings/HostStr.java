package org.hypnos.thormenu;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Host stand-in (tests only, never packaged): Str's words read from ThorMenu's own res/values/*.xml, by the ids of the
 * host's R (tests/strings/GenR.java), as Resources does on the device, with a locale switch:
 *   en      the words as written
 *   en-XA   accented and about 40% longer, the way aapt2's pseudolocalizer makes them ("[Ŝéţţîñĝš one two]"):
 *           placeholders and names marked translatable="false" left alone
 *   ar-XB   right to left: each word reversed by RLO ... PDF, as aapt2's bidi pseudolocalizer does, and the layout
 *           mirrored (rtl)
 *   rtl     the English words with the layout mirrored: the mirror checks compare it item by item with en
 *   de, es, fr, it, pt-rBR, ru, pl, tr, ja, ko, zh-rCN, ar (LANGS)  the translations: res/values-<lang>/*.xml over the
 *           defaults, as Resources resolves them; plurals by the language's CLDR rules (category); ar right to left
 * The pseudo-locales are made here from the default strings, in the test; nothing of them is committed.
 * The res folder: the system property res.dir, else android/thormenu/res from the working directory or above it.
 */
public final class HostStr implements Str.Source {
    private final Map<Integer, String> text = new HashMap<>();
    /** each plurals' items by quantity (zero, one, two, few, many, other) */
    private final Map<Integer, Map<String, String>> plurals = new HashMap<>();
    private final String mode;
    /** the translation whose words it loads: its mode, or ar for ar-ltr (the Arabic words laid out left to right: the
     *  mirror checks compare ar with it item by item) */
    private final String lang;
    private final boolean rtl;

    /** the translations in res/values-<lang> (Android's qualifiers) */
    public static final String[] LANGS = { "de", "es", "fr", "it", "pt-rBR", "ru", "pl", "tr", "ja", "ko", "zh-rCN", "ar" };

    /** mode is a translation's language */
    static boolean real(String mode) { for (String l : LANGS) if (l.equals(mode)) return true; return false; }

    /** a resource qualifier's locale (pt-rBR: pt-BR) */
    static Locale localeOf(String lang) { return Locale.forLanguageTag(lang.replace("-r", "-")); }

    private HostStr(String mode) {
        this.mode = mode;
        this.lang = mode.equals("ar-ltr") ? "ar" : mode;
        this.rtl = mode.equals("ar-XB") || mode.equals("rtl") || mode.equals("ar");
        try { load(); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** Str's words in this mode (en, en-XA, ar-XB, rtl) from now on */
    public static void use(String mode) {
        Str.use(new HostStr(mode));
        used = true;
        current = mode;
        if (onUse != null) onUse.accept(mode);
    }
    private static boolean used;
    /** told each mode put in use (the drawing tests pick a host font with the language's script: Fonts) */
    public static java.util.function.Consumer<String> onUse;

    /** a test class's start: English unless words were chosen already (a class loaded after a test picked en-XA keeps it) */
    public static void init() { if (!used) en(); }

    /** a Source in this mode, not yet used (a test wraps it: another locale for the numbers) */
    public static Str.Source make(String mode) { return new HostStr(mode); }

    /** the default: English, left to right (every test's start) */
    public static void en() { use(System.getProperty("str.mode", "en")); }

    static File resDir() {
        String p = System.getProperty("res.dir", System.getenv("THORMENU_RES"));
        if (p != null) return new File(p);
        for (File d = new File("").getAbsoluteFile(); d != null; d = d.getParentFile()) {
            for (String c : new String[] { "android/thormenu/res", "thormenu/res", "res" }) {
                File f = new File(d, c);
                if (new File(f, "values/strings.xml").isFile() && new File(f, "../src/org/hypnos/thormenu").isDirectory()) return f;
            }
        }
        throw new IllegalStateException("res/values not found: set -Dres.dir");
    }

    private void load() throws Exception {
        load(new File(resDir(), "values"));
        if (real(lang)) load(new File(resDir(), "values-" + lang));
    }

    private void load(File dir) throws Exception {
        Map<String, Integer> sid = ids(R.string.class), pid = ids(R.plurals.class);
        File[] xs = dir.listFiles((d, n) -> n.endsWith(".xml"));
        if (xs == null) throw new IllegalStateException("no " + dir);
        for (File x : xs) {
            Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x).getDocumentElement();
            NodeList l = root.getElementsByTagName("string");
            for (int i = 0; i < l.getLength(); i++) {
                Element e = (Element) l.item(i);
                Integer id = sid.get(e.getAttribute("name"));
                if (id == null) continue;
                text.put(id, pseudo(unescape(e.getTextContent()), !"false".equals(e.getAttribute("translatable"))));
            }
            l = root.getElementsByTagName("plurals");
            for (int i = 0; i < l.getLength(); i++) {
                Element e = (Element) l.item(i);
                Integer id = pid.get(e.getAttribute("name"));
                if (id == null) continue;
                // (a translation's plurals replace the default's whole: Resources picks one bag per locale)
                Map<String, String> q = new HashMap<>();
                NodeList items = e.getElementsByTagName("item");
                for (int j = 0; j < items.getLength(); j++) {
                    Element it = (Element) items.item(j);
                    q.put(it.getAttribute("quantity"), pseudo(unescape(it.getTextContent()), true));
                }
                plurals.put(id, q);
            }
        }
    }

    private static Map<String, Integer> ids(Class<?> c) throws Exception {
        Map<String, Integer> m = new HashMap<>();
        for (Field f : c.getFields()) m.put(f.getName(), f.getInt(null));
        return m;
    }

    /** an Android string resource's text as Resources gives it: quotes and backslash escapes undone */
    static String unescape(String s) {
        s = s.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'u': b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; break;
                    default: b.append(n); break;
                }
            } else b.append(c);
        }
        return b.toString();
    }

    // ---- the pseudo-locales (aapt2's Pseudolocalizer, in the test) ----------------------------------------------------
    private static final String PLAIN = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String ACCENTED = "åƀçðéƒĝĥîĵķļɱñöþǫŕšţûṽŵẋýžÅßÇÐÉƑĜĤÎĴĶĻṀÑÖÞǪŔŠŢÛṼŴẊÝŽ";
    private static final String[] WORDS = { "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty" };

    private String pseudo(String s, boolean translatable) {
        if (!translatable || s.isEmpty()) return s;
        if (mode.equals("en-XA")) return accent(s);
        if (mode.equals("ar-XB")) return bidi(s);
        return s;
    }

    /** a placeholder at i (%1$s, %d, %%, %.1f): its length, else 0 */
    static int placeholder(String s, int i) {
        if (s.charAt(i) != '%' || i + 1 >= s.length()) return 0;
        int j = i + 1;
        while (j < s.length() && "0123456789$.+-,#".indexOf(s.charAt(j)) >= 0) j++;
        return j < s.length() && Character.isLetter(s.charAt(j)) || j < s.length() && s.charAt(j) == '%' ? j - i + 1 : 0;
    }

    /** "[Ŝéţţîñĝš one two]": every letter accented, the words padded about 40% longer, inside brackets */
    static String accent(String s) {
        StringBuilder b = new StringBuilder("[");
        int letters = 0;
        for (int i = 0; i < s.length(); i++) {
            int p = placeholder(s, i);
            if (p > 0) { b.append(s, i, i + p); i += p - 1; continue; }
            char c = s.charAt(i);
            int k = PLAIN.indexOf(c);
            b.append(k >= 0 ? ACCENTED.charAt(k) : c);
            if (Character.isLetterOrDigit(c)) letters++;
        }
        // (aapt2 pads with "one two three..." up to the expanded length: about 40% more here, at least one word)
        int want = Math.max(3, Math.round(s.length() * 0.4f)), added = 0;
        for (int w = 0; added < want; w = (w + 1) % WORDS.length) { b.append(' ').append(WORDS[w]); added += WORDS[w].length() + 1; }
        return b.append(']').toString();
    }

    /** each word in RLM RLO word PDF RLM: read right to left, placeholders outside the overrides */
    static String bidi(String s) {
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int p = placeholder(s, i);
            if (p > 0) { b.append(s, i, i + p); i += p; continue; }
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || !Character.isLetterOrDigit(c)) { b.append(c); i++; continue; }
            int j = i;
            while (j < s.length() && Character.isLetterOrDigit(s.charAt(j)) && placeholder(s, j) == 0) j++;
            b.append("‏‮").append(s, i, j).append("‬‏");
            i = j;
        }
        return b.toString();
    }

    @Override public String text(int id) {
        String s = text.get(id);
        if (s == null) throw new IllegalArgumentException("no string 0x" + Integer.toHexString(id));
        return s;
    }

    @Override public String plural(int id, int n) {
        Map<String, String> p = plurals.get(id);
        if (p == null) throw new IllegalArgumentException("no plurals 0x" + Integer.toHexString(id));
        // (as Android: the language's category, else other)
        final String s = p.get(category(real(lang) ? lang : "en", n));
        return s != null ? s : p.get("other");
    }

    /**
     * CLDR's plural category of the whole number n in lang (the rules ICU gives Android's getQuantityString, for whole
     * numbers: i = n, v = 0): en, de, tr one for 1; it, es one for 1, many for a nonzero multiple of a million; fr, pt
     * one for 0 and 1 (and many for millions); ru and pl one, few, many; ar zero, one, two, few, many; ja, ko, zh
     * other only.
     */
    public static String category(String lang, long n) {
        final long a = Math.abs(n), m10 = a % 10, m100 = a % 100;
        final boolean million = a != 0 && a % 1_000_000 == 0;
        switch (lang) {
            case "ja": case "ko": case "zh-rCN": return "other";
            case "fr": case "pt-rBR": return a <= 1 ? "one" : million ? "many" : "other";
            case "es": case "it": return a == 1 ? "one" : million ? "many" : "other";
            case "ru":
                if (m10 == 1 && m100 != 11) return "one";
                if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "few";
                return "many";
            case "pl":
                if (a == 1) return "one";
                if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "few";
                return "many";
            case "ar":
                if (a == 0) return "zero";
                if (a == 1) return "one";
                if (a == 2) return "two";
                if (m100 >= 3 && m100 <= 10) return "few";
                if (m100 >= 11) return "many";
                return "other";
            default: return a == 1 ? "one" : "other";
        }
    }

    /** the plural categories lang uses: those its rules give a whole number, and other (fractions; Android's fallback) */
    public static java.util.Set<String> categories(String lang) {
        final java.util.Set<String> s = new java.util.TreeSet<>();
        for (long n = 0; n <= 300; n++) s.add(category(lang, n));
        s.add(category(lang, 1_000_000));
        s.add("other");
        return s;
    }

    @Override public Locale locale() {
        if (real(lang)) return localeOf(lang);
        return mode.equals("en-XA") ? Locale.forLanguageTag("en-XA") : mode.equals("ar-XB") ? Locale.forLanguageTag("ar-XB") : Locale.US;
    }

    /** the mode: en, en-XA, ar-XB, rtl or a translation's language */
    public String mode() { return mode; }

    /** the mode in use (the last use()) */
    public static String current() { return current; }
    private static String current = "en";

    @Override public boolean rtl() { return rtl; }

    /** every string's words in this mode (the scans and the sheets) */
    Map<Integer, String> all() { return text; }
}
