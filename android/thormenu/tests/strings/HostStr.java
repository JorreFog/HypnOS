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
 * The pseudo-locales are made here from the default strings, in the test; nothing of them is committed.
 * The res folder: the system property res.dir, else android/thormenu/res from the working directory or above it.
 */
public final class HostStr implements Str.Source {
    private final Map<Integer, String> text = new HashMap<>();
    private final Map<Integer, String[]> plurals = new HashMap<>(); // { one, other }
    private final String mode;
    private final boolean rtl;

    private HostStr(String mode) {
        this.mode = mode;
        this.rtl = mode.equals("ar-XB") || mode.equals("rtl");
        try { load(); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** Str's words in this mode (en, en-XA, ar-XB, rtl) from now on */
    public static void use(String mode) { Str.use(new HostStr(mode)); used = true; }
    private static boolean used;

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
        Map<String, Integer> sid = ids(R.string.class), pid = ids(R.plurals.class);
        File[] xs = new File(resDir(), "values").listFiles((d, n) -> n.endsWith(".xml"));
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
                String one = null, other = null;
                NodeList items = e.getElementsByTagName("item");
                for (int j = 0; j < items.getLength(); j++) {
                    Element it = (Element) items.item(j);
                    String s = pseudo(unescape(it.getTextContent()), true);
                    if (it.getAttribute("quantity").equals("one")) one = s; else if (it.getAttribute("quantity").equals("other")) other = s;
                }
                plurals.put(id, new String[] { one != null ? one : other, other });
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
        String[] p = plurals.get(id);
        if (p == null) throw new IllegalArgumentException("no plurals 0x" + Integer.toHexString(id));
        return n == 1 ? p[0] : p[1];
    }

    @Override public Locale locale() {
        return mode.equals("en-XA") ? Locale.forLanguageTag("en-XA") : mode.equals("ar-XB") ? Locale.forLanguageTag("ar-XB") : Locale.US;
    }

    @Override public boolean rtl() { return rtl; }

    /** every string's words in this mode (the scans and the sheets) */
    Map<Integer, String> all() { return text; }
}
