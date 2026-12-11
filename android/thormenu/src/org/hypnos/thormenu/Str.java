package org.hypnos.thormenu;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every word ThorMenu shows or says, from Android's string resources (res/values/strings.xml and the translations
 * beside it): looked up by R id through a Source (the device's: Lang, over the configuration's Resources; the host's:
 * tests/strings HostStr, over the same XML with a locale switch and the pseudo-locales). Pure Java.
 *
 * Words are resolved when what shows them is made (a page's rows, a value that changed), never while drawing, and
 * kept here until the configuration changes (use() with the new Source: the cache goes, generation() moves on, and
 * whoever made words from it makes them again). Counts go through plurals (q), numbers through the locale's
 * NumberFormat (num), placeholders through String.format with the locale (what Resources.getString(id, args) does).
 * Names from the outside world (a game, an app, a folder) put into a sentence are isolated (iso) so a Latin name
 * reads right inside an Arabic sentence and the other way round.
 */
public final class Str {
    private Str() { }

    /** where the words come from */
    public interface Source {
        /** Resources.getString(id) */
        String text(int id);
        /** Resources.getQuantityString(id, n): the pattern for n, not yet formatted */
        String plural(int id, int n);
        /** the configuration's first locale */
        Locale locale();
        /** the configuration's layout direction is right to left */
        boolean rtl();
    }

    private static volatile Source src;
    private static volatile int generation;
    private static final ConcurrentHashMap<Integer, String> cache = new ConcurrentHashMap<>();

    /** the words of a new configuration (the app's start, a locale change) */
    public static synchronized void use(Source s) {
        src = s;
        cache.clear();
        generation++;
    }

    /**
     * The configuration changed (Lang.apply: any change, a font size or a wallpaper's colors as often as a language):
     * s's words used only when they are another language's or run the other way (another locale, or direction), so
     * generation() moves on only then and nothing made from the words is made again for nothing. True: they changed.
     */
    public static synchronized boolean change(Source s) {
        final Source was = src;
        if (was != null && was.locale().equals(s.locale()) && was.rtl() == s.rtl()) return false;
        use(s);
        return true;
    }

    /** moves on each time the words change: what was made from them is made again */
    public static int generation() { return generation; }

    private static Source src() {
        final Source s = src;
        if (s == null) throw new IllegalStateException("Str.use() was not called");
        return s;
    }

    /** the words of string id */
    public static String t(int id) {
        final String c = cache.get(id);
        if (c != null) return c;
        final String s = src().text(id);
        cache.put(id, s);
        return s;
    }

    /** string id with its placeholders filled (%1$s, %1$d...), for the locale */
    public static String f(int id, Object... args) { return String.format(locale(), t(id), args); }

    /** plurals id for the count n, its placeholders filled with args (none given: the count itself) */
    public static String q(int id, int n, Object... args) {
        return String.format(locale(), src().plural(id, n), args.length == 0 ? new Object[] { n } : args);
    }

    /** the words of each id */
    public static String[] all(int[] ids) {
        final String[] s = new String[ids.length];
        for (int i = 0; i < ids.length; i++) s[i] = t(ids[i]);
        return s;
    }

    public static Locale locale() { return src().locale(); }

    /** the layout runs right to left (Arabic, Hebrew, Persian, ar-XB) */
    public static boolean rtl() { final Source s = src; return s != null && s.rtl(); }

    /** a whole number as the locale writes it (its digits, its grouping) */
    public static String num(long n) { return NumberFormat.getIntegerInstance(locale()).format(n); }

    /** a whole number with two digits at least (the seconds of "1:05"), in the locale's digits */
    public static String num2(long n) {
        final NumberFormat f = NumberFormat.getIntegerInstance(locale());
        f.setMinimumIntegerDigits(2);
        f.setGroupingUsed(false);
        return f.format(n);
    }

    /** a number with at most `decimals` decimals, at least `min`, as the locale writes it */
    public static String num(double v, int min, int decimals) {
        final NumberFormat f = NumberFormat.getNumberInstance(locale());
        f.setMinimumFractionDigits(min);
        f.setMaximumFractionDigits(decimals);
        return f.format(v);
    }

    /** FIRST STRONG ISOLATE ... POP DIRECTIONAL ISOLATE: what BidiFormatter.unicodeWrap does for a name in a sentence */
    public static String iso(String s) { return s == null || s.isEmpty() ? "" : "⁨" + s + "⁩"; }

    /** s without the isolates iso() put round names (a comparison with the name itself) */
    public static String plain(String s) { return s.replace("⁨", "").replace("⁩", ""); }
}
