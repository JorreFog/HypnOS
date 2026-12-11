// Host stand-in (tests only, never packaged): the launcher's string resources as aapt2 would compile them, read from
// the real XML (src/main/res/values*/strings*.xml), so the views' words come from the same files on the host as on a
// device. Standalone (no other shim needed), so the scripts also run it on its own to write R.java:
//   java -cp <dir> android.content.res.HostXml <res dir> <out dir>
// writes <out dir>/org/hypnos/launcher/R.java (string, plurals, drawable, style: what aapt2 names) and, beside the
// classes, hypnos-res.path (where Resources finds the XML at run time).
//
// The pseudo-locales are made here from the default strings the way aapt2's pseudolocalizer makes them (never
// committed): en-XA accents every letter and pads the text ~40% longer inside [ ], ar-XB wraps every word in
// right-to-left marks and an override, so it reads right to left with Latin letters. Placeholders (%1$s, %d) and
// translatable="false" strings are left as they are.
package android.content.res;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HostXml {
    /** one values folder's words: strings by name, plurals by name then quantity ("one", "other", ...) */
    public static final class Table {
        public final Map<String, String> strings = new LinkedHashMap<>();
        public final Map<String, Map<String, String>> plurals = new LinkedHashMap<>();
        /** the names marked translatable="false" (never pseudo-localized) */
        public final java.util.Set<String> fixed = new java.util.HashSet<>();
    }

    private static final Pattern STRING = Pattern.compile("<string\\s+([^>]*?)(/>|>(.*?)</string>)", Pattern.DOTALL);
    private static final Pattern PLURALS = Pattern.compile("<plurals\\s+([^>]*)>(.*?)</plurals>", Pattern.DOTALL);
    private static final Pattern ITEM = Pattern.compile("<item\\s+quantity=\"(\\w+)\"\\s*>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern NAME = Pattern.compile("name=\"([^\"]+)\"");
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    /** the words of one values folder (values, values-ar, ...): every strings*.xml in it; null if there is none */
    public static Table read(File dir) { return read(dir, null); }

    /** the words of one file of a values folder (strings_top.xml, ...: the translations check); null if it isn't there */
    public static Table read(File dir, String only) {
        File[] files = dir.listFiles((d, n) -> n.startsWith("strings") && n.endsWith(".xml") && (only == null || n.equals(only)));
        if (files == null || files.length == 0) return null;
        java.util.Arrays.sort(files);
        Table t = new Table();
        for (File f : files) {
            String x;
            try { x = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); }
            catch (java.io.IOException e) { throw new RuntimeException(e); }
            x = COMMENT.matcher(x).replaceAll("");
            Matcher m = STRING.matcher(x);
            while (m.find()) {
                String name = name(m.group(1), f);
                if (t.strings.containsKey(name)) throw new IllegalStateException(f + ": string " + name + " twice");
                t.strings.put(name, m.group(3) == null ? "" : value(m.group(3)));
                if (m.group(1).contains("translatable=\"false\"")) t.fixed.add(name);
            }
            m = PLURALS.matcher(x);
            while (m.find()) {
                String name = name(m.group(1), f);
                if (t.plurals.containsKey(name)) throw new IllegalStateException(f + ": plurals " + name + " twice");
                Map<String, String> q = new LinkedHashMap<>();
                Matcher i = ITEM.matcher(m.group(2));
                while (i.find()) q.put(i.group(1), value(i.group(2)));
                if (!q.containsKey("other")) throw new IllegalStateException(f + ": plurals " + name + " has no \"other\"");
                t.plurals.put(name, q);
            }
        }
        return t;
    }

    private static String name(String attrs, File f) {
        Matcher n = NAME.matcher(attrs);
        if (!n.find()) throw new IllegalStateException(f + ": a resource without a name");
        return n.group(1);
    }

    /** an XML value as aapt2 reads it: entities, \' \" \n \t \\ and \\uXXXX unescaped, quotes dropped, spaces folded */
    static String value(String raw) {
        String s = raw.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
        StringBuilder b = new StringBuilder();
        boolean quoted = false, space = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char e = s.charAt(++i);
                if (e == 'n') b.append('\n'); else if (e == 't') b.append('\t');
                else if (e == 'u' && i + 4 < s.length()) { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                else b.append(e);
                space = false;
            } else if (c == '"') quoted = !quoted;
            else if (c == '\'' && !quoted) throw new IllegalStateException("an apostrophe not preceded by \\ (aapt2 refuses it): " + raw);
            else if (!quoted && Character.isWhitespace(c)) { if (!space && b.length() > 0) b.append(' '); space = true; }
            else { b.append(c); space = false; }
        }
        // (unquoted spaces at the end go, as aapt2 drops them; quoted ones stay: ", ")
        if (space && b.length() > 0 && b.charAt(b.length() - 1) == ' ') b.setLength(b.length() - 1);
        return b.toString();
    }

    // ---- the pseudo-locales (aapt2's Pseudolocalizer, as a test does it) ----------------------------------------------
    private static final String PLAIN = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String ACCENT = "åƀçðéƒĝĥîĵķļɱñöþǫŕšţûṽŵẋýžÅƁÇÐÉƑĜĤÎĴĶĻṀÑÖÞǪŔŠŢÛṼŴẊÝŽ";
    private static final String PAD = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen";
    private static final Pattern HOLD = Pattern.compile("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z%]|\\{[^}]*\\}|<[^>]*>|\\n");

    /** en-XA: every letter accented, the text ~40% longer ("[Ĝåɱéš one two]"), placeholders kept */
    public static String accent(String s) {
        StringBuilder b = new StringBuilder("[");
        int letters = 0;
        Matcher m = HOLD.matcher(s);
        int at = 0;
        while (true) {
            int end = m.find(at) ? m.start() : s.length();
            for (int i = at; i < end; i++) {
                char c = s.charAt(i);
                int k = PLAIN.indexOf(c);
                b.append(k >= 0 ? ACCENT.charAt(k) : c);
                if (Character.isLetterOrDigit(c)) letters++;
            }
            if (end == s.length()) break;
            b.append(m.group());
            at = m.end();
        }
        // (~40% more: the padding words, cut at a word's end)
        int want = (int) Math.ceil(s.length() * 0.4);
        if (letters > 0 && want > 0) {
            int cut = Math.min(PAD.length(), want);
            while (cut < PAD.length() && PAD.charAt(cut) != ' ') cut++;
            b.append(' ').append(PAD, 0, cut);
        }
        return b.append(']').toString();
    }

    /** ar-XB: every word between RLM RLO and PDF RLM, placeholders and markup kept outside the overrides */
    public static String bidi(String s) {
        StringBuilder b = new StringBuilder();
        Matcher m = HOLD.matcher(s);
        int at = 0;
        while (true) {
            int end = m.find(at) ? m.start() : s.length();
            words(s, at, end, b);
            if (end == s.length()) break;
            b.append(m.group());
            at = m.end();
        }
        return b.toString();
    }

    private static void words(String s, int from, int to, StringBuilder b) {
        int i = from;
        while (i < to) {
            if (Character.isWhitespace(s.charAt(i))) { b.append(s.charAt(i++)); continue; }
            int j = i;
            while (j < to && !Character.isWhitespace(s.charAt(j))) j++;
            b.append("\u200f\u202e").append(s, i, j).append("\u202c\u200f");
            i = j;
        }
    }

    /** the folder names a locale tag reads, most specific first ("ar-XB": values-ar-rXB, values-ar, values) */
    public static String[] folders(String tag) {
        if (tag == null || tag.isEmpty() || tag.equals("en")) return new String[] { "values" };
        String[] p = tag.split("-");
        return p.length > 1 ? new String[] { "values-" + p[0] + "-r" + p[1], "values-" + p[0], "values" }
                : new String[] { "values-" + p[0], "values" };
    }

    // ---- R.java -------------------------------------------------------------------------------------------------------
    public static void main(String[] a) throws Exception {
        File res = new File(a[0]).getCanonicalFile(), out = new File(a[1]);
        TreeMap<String, Boolean> strings = new TreeMap<>(), plurals = new TreeMap<>(), drawables = new TreeMap<>(), styles = new TreeMap<>();
        File[] dirs = res.listFiles();
        if (dirs == null) throw new IllegalStateException("no " + res);
        for (File d : dirs) {
            if (d.getName().startsWith("values")) {
                Table t = read(d);
                if (t != null) { for (String n : t.strings.keySet()) strings.put(n, true); for (String n : t.plurals.keySet()) plurals.put(n, true); }
                File[] xs = d.listFiles((x, n) -> n.endsWith(".xml"));
                if (xs != null) for (File x : xs) {
                    Matcher m = Pattern.compile("<style\\s+name=\"([^\"]+)\"").matcher(new String(java.nio.file.Files.readAllBytes(x.toPath()), "UTF-8"));
                    while (m.find()) styles.put(m.group(1).replace('.', '_'), true);
                }
            } else if (d.getName().startsWith("drawable")) {
                File[] fs = d.listFiles();
                if (fs != null) for (File f : fs) drawables.put(f.getName().replaceAll("\\..*$", ""), true);
            }
        }
        StringBuilder b = new StringBuilder("// generated by the tests (HostXml) from src/main/res, as aapt2 would make it\n");
        b.append("package org.hypnos.launcher;\npublic final class R {\n");
        type(b, "drawable", 0x7f010000, drawables);
        type(b, "style", 0x7f020000, styles);
        type(b, "string", 0x7f030000, strings);
        type(b, "plurals", 0x7f040000, plurals);
        b.append("}\n");
        File r = new File(out, "org/hypnos/launcher/R.java");
        r.getParentFile().mkdirs();
        java.nio.file.Files.write(r.toPath(), b.toString().getBytes("UTF-8"));
        if (a.length > 2) java.nio.file.Files.write(new File(a[2], "hypnos-res.path").toPath(), res.getPath().getBytes("UTF-8"));
    }

    private static void type(StringBuilder b, String type, int base, TreeMap<String, Boolean> names) {
        b.append("    public static final class ").append(type).append(" {\n");
        int i = 0;
        for (String n : names.keySet()) b.append("        public static final int ").append(n).append(" = 0x").append(Integer.toHexString(base + i++)).append(";\n");
        b.append("    }\n");
    }
}
