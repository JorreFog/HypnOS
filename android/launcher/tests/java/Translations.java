package org.hypnos.launcher;

import android.content.res.HostXml;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The translations of the default files named (docs/gaming-lineage/launcher.md, Languages), as aapt2 reads them
 * (HostXml), in each of the launcher's languages:
 *   - every translatable string and plural of the default file has a translation in values-<lang>/<the same file>,
 *     and the translation has no name the default doesn't;
 *   - the same placeholders, by number and type (%1$s, %2$d); a plural's items: those that cover more than one count
 *     (other, few, many; "one" in ru, fr, pt) the default's "other" ones, the rest (one, zero, two) no others;
 *   - a plural gives exactly the CLDR categories its language needs (ar zero/one/two/few/many/other; ru, pl
 *     one/few/many/other; ja, ko, zh other; fr, es, it, pt one/many/other; de, tr one/other);
 *   - no translation is the English word for word unless it has no letters (placeholders, "·", "/") or is allowed in
 *     the allowlist (lang:name or *:name: names, words the language takes from English such as "Apps").
 *
 *   java org.hypnos.launcher.Translations <res dir> <allowlist> <lang,lang,...|-> <file.xml>...
 */
public final class Translations {
    /** the launcher's languages: values-<these> */
    static final String[] LANGS = { "de", "es", "fr", "it", "pt-rBR", "ru", "pl", "tr", "ja", "ko", "zh-rCN", "ar" };
    static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?([sdf])");
    static int fails, checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL translations: " + what); }
    }

    /** CLDR's plural categories for a language (as ICU and aapt2's lint want them) */
    static Set<String> categories(String lang) {
        String g = lang.replaceAll("-.*", "");
        switch (g) {
            case "ar": return new TreeSet<>(Arrays.asList("zero", "one", "two", "few", "many", "other"));
            case "ru": case "uk": case "pl": return new TreeSet<>(Arrays.asList("one", "few", "many", "other"));
            case "ja": case "ko": case "zh": return new TreeSet<>(Arrays.asList("other"));
            case "fr": case "pt": case "es": case "it": return new TreeSet<>(Arrays.asList("one", "many", "other"));
            default: return new TreeSet<>(Arrays.asList("one", "other"));
        }
    }

    /** a category that one count alone falls in (the item may say it in words: "Played once") */
    static boolean single(String lang, String cat) {
        String g = lang.replaceAll("-.*", "");
        return cat.equals("zero") || cat.equals("two") || cat.equals("one") && !(g.equals("ru") || g.equals("uk") || g.equals("fr") || g.equals("pt"));
    }

    static Set<String> placeholders(String s) {
        Set<String> out = new TreeSet<>();
        Matcher m = PLACEHOLDER.matcher(s);
        int auto = 1;
        while (m.find()) out.add((m.group(1) != null ? m.group(1).replace("$", "") : String.valueOf(auto++)) + m.group(2));
        return out;
    }

    static boolean hasLetters(String s) {
        String t = PLACEHOLDER.matcher(s).replaceAll("");
        for (int i = 0; i < t.length(); i++) if (Character.isLetter(t.charAt(i))) return true;
        return false;
    }

    public static void main(String[] a) throws Exception {
        File res = new File(a[0]);
        Set<String> allowed = new HashSet<>();
        for (String l : Files.readAllLines(new File(a[1]).toPath())) {
            l = l.replaceAll("#.*", "").trim();
            if (!l.isEmpty()) allowed.add(l);
        }
        String[] langs = a[2].equals("-") ? LANGS : a[2].split(",");
        List<String> files = new ArrayList<>(Arrays.asList(a).subList(3, a.length));
        int strings = 0;
        for (String file : files) {
            HostXml.Table def = HostXml.read(new File(res, "values"), file);
            if (def == null) throw new IllegalStateException("no values/" + file);
            for (String lang : langs) {
                HostXml.Table t = HostXml.read(new File(res, "values-" + lang), file);
                check(t != null, lang + ": values-" + lang + "/" + file + " is there");
                if (t == null) continue;
                int n = 0;
                for (Map.Entry<String, String> e : def.strings.entrySet()) {
                    String name = e.getKey(), en = e.getValue(), tr = t.strings.get(name);
                    if (def.fixed.contains(name)) { check(tr == null, lang + ": " + name + " is translatable=\"false\": not in the translation"); continue; }
                    check(tr != null, lang + ": " + file + " " + name + " translated");
                    if (tr == null) continue;
                    n++;
                    check(placeholders(tr).equals(placeholders(en)), lang + ": " + name + " has the placeholders " + placeholders(en) + " (\"" + tr + "\")");
                    check(!tr.equals(en) || !hasLetters(en) || allowed.contains(lang + ":" + name) || allowed.contains("*:" + name),
                            lang + ": " + name + " is the English \"" + en + "\" (translate it, or allow it in the allowlist)");
                    check(!tr.trim().isEmpty(), lang + ": " + name + " isn't empty");
                }
                for (Map.Entry<String, Map<String, String>> e : def.plurals.entrySet()) {
                    String name = e.getKey();
                    Map<String, String> en = e.getValue(), tr = t.plurals.get(name);
                    check(tr != null, lang + ": " + file + " plurals " + name + " translated");
                    if (tr == null) continue;
                    n++;
                    check(new TreeSet<>(tr.keySet()).equals(categories(lang)), lang + ": " + name + " gives the categories " + categories(lang) + " (has " + new TreeSet<>(tr.keySet()) + ")");
                    Set<String> all = new TreeSet<>(), other = placeholders(en.get("other"));
                    for (String v : en.values()) all.addAll(placeholders(v));
                    for (Map.Entry<String, String> q : tr.entrySet()) {
                        Set<String> p = placeholders(q.getValue());
                        if (single(lang, q.getKey())) check(all.containsAll(p), lang + ": " + name + " " + q.getKey() + " has no placeholder the default hasn't (\"" + q.getValue() + "\")");
                        else check(p.equals(other), lang + ": " + name + " " + q.getKey() + " has the placeholders " + other + " (\"" + q.getValue() + "\")");
                        String same = en.get(q.getKey()) != null ? en.get(q.getKey()) : en.get("other");
                        check(!q.getValue().equals(same) || !hasLetters(same) || allowed.contains(lang + ":" + name) || allowed.contains("*:" + name),
                                lang + ": " + name + " " + q.getKey() + " is the English \"" + same + "\"");
                    }
                }
                for (String name : t.strings.keySet()) check(def.strings.containsKey(name), lang + ": " + file + " has " + name + ", which values/" + file + " hasn't");
                for (String name : t.plurals.keySet()) check(def.plurals.containsKey(name), lang + ": " + file + " has plurals " + name + ", which values/" + file + " hasn't");
                strings += n;
            }
        }
        System.out.println("translations: " + String.join(", ", files) + " in " + langs.length + " languages, " + strings + " strings and plurals, "
                + checks + " checks" + (fails > 0 ? ", " + fails + " failed" : ", all passed"));
        if (fails > 0) System.exit(1);
    }
}
