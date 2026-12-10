package org.hypnos.launcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * No word a person sees or hears is written into the Java (docs/gaming-lineage/launcher.md, Languages): every string
 * literal with a letter in it, in the files named, fails the check unless
 *   - it is in a comment,
 *   - its line is plainly not shown or said: a log, a preference's key, a file or a property's name, a command to
 *     hypnos-hwd, a thread's name, reflection, a comparison with a value read from a file (NOT_SHOWN below),
 *   - the line has a comment starting "(not shown" (anything else that is never drawn nor said, saying so), or
 *   - the literal is in the allowlist file (one per line: what isn't translated, such as a class name TalkBack reads
 *     a role from; # starts a comment).
 * Product names, button names and system names are in res/values too, translatable="false", not here.
 *
 *   java org.hypnos.launcher.Literals <allowlist> <file.java>...
 */
public final class Literals {
    private static final Pattern NOT_SHOWN = Pattern.compile(String.join("|",
            "\\bLog\\.[a-z]\\(", "getSharedPreferences\\(", "\\bprefs\\(", "\\.(get|put)(String|Boolean|Int|Long|StringSet)\\(\"",
            "\\.remove\\(\"", "\\bnew Thread\\(", "\\}, \"hypnos-", "Class\\.forName\\(", "\\.getMethod\\(", "getIdentifier\\(",
            "Uri\\.parse\\(", "new File\\(", "\\.equals\\(\"", "\"\\.equals\\(", "\\.equalsIgnoreCase\\(\"", "startsWith\\(\"", "endsWith\\(\"",
            "contains\\(\"", "\\.split\\(\"", "getOrDefault\\(\"", "\\bHwd\\.", "Core\\.setting\\(", "String\\.format\\(\"%",
            "getAssets\\(\\)\\.open\\(", "@SuppressWarnings\\(", "getBestDateTimePattern\\(", "\\bfault\\(c, ", "Typeface\\.create\\(", "putExtra\\(", "\\.replace\\(\"%",
            "\\bget\\.invoke\\(", "\\.getInt\\(", "\\.getLong\\(", "putLong\\(", "putBoolean\\(", "putStringSet\\(",
            "\\bPrefs\\.(set|bool|string|number)\\("));
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

    public static void main(String[] a) throws Exception {
        Set<String> allowed = new HashSet<>();
        for (String l : Files.readAllLines(Path.of(a[0]))) {
            l = l.replaceAll("#.*", "").trim();
            if (!l.isEmpty()) allowed.add(l);
        }
        List<String> bad = new ArrayList<>();
        int files = 0, literals = 0;
        for (int f = 1; f < a.length; f++) {
            files++;
            List<String> lines = Files.readAllLines(Path.of(a[f]));
            boolean block = false;
            for (int n = 0; n < lines.size(); n++) {
                String raw = lines.get(n);
                StringBuilder code = new StringBuilder();
                // (the code of the line: comments out, literals kept)
                for (int i = 0; i < raw.length(); i++) {
                    char c = raw.charAt(i);
                    if (block) { if (c == '*' && i + 1 < raw.length() && raw.charAt(i + 1) == '/') { block = false; i++; } continue; }
                    if (c == '/' && i + 1 < raw.length() && raw.charAt(i + 1) == '*') { block = true; i++; continue; }
                    if (c == '/' && i + 1 < raw.length() && raw.charAt(i + 1) == '/') break;
                    if (c == '\'' && i + 2 < raw.length()) {	// (a char literal: '"' isn't a string's start)
                        int e = raw.charAt(i + 1) == '\\' ? i + 3 : i + 2;
                        if (e < raw.length() && raw.charAt(e) == '\'') { code.append("' '"); i = e; continue; }
                    }
                    if (c == '"') {
                        int e = i + 1;
                        while (e < raw.length() && raw.charAt(e) != '"') e += raw.charAt(e) == '\\' ? 2 : 1;
                        code.append(raw, i, Math.min(e + 1, raw.length()));
                        i = e;
                        continue;
                    }
                    code.append(c);
                }
                String line = code.toString();
                if (raw.contains("(not shown") || NOT_SHOWN.matcher(line).find()) continue;
                Matcher m = LITERAL.matcher(line);
                while (m.find()) {
                    String s = m.group(1);
                    // (escapes aren't letters: "⁨" is one character, "\n" none)
                    if (!s.replaceAll("\\\\u[0-9a-fA-F]{4}", " ").replaceAll("\\\\.", " ").codePoints().anyMatch(Character::isLetter)) continue;
                    literals++;
                    if (allowed.contains(s)) continue;
                    bad.add(Path.of(a[f]).getFileName() + ":" + (n + 1) + ": \"" + s + "\"");
                }
            }
        }
        if (!bad.isEmpty()) {
            for (String b : bad) System.out.println("FAIL  a word written into the Java (res/values, see strings.xml): " + b);
            System.exit(1);
        }
        System.out.println("Literals: " + files + " files, no word a person sees or hears written into the Java (" + literals + " literals allowed)");
    }
}
