// Host stand-in (tests only, never packaged): the launcher's words from the real XML (HostXml reads it), in the host's
// locale. A check switches it with hostLocale("ar-XB") (then tells its views, as the framework does with configChanges,
// through View.hostConfigurationChanged): "en" (values), any language with folders of its own (values-ar, ...), and the
// pseudo-locales en-XA (accented, ~40% longer) and ar-XB (right to left), made from the default strings here.
package android.content.res;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class Resources {
    /** what every Context hands out (one, as an app's own Resources) */
    public static final Resources HOST = new Resources();
    private static String tag = "en";
    private static final Configuration config = new Configuration();
    private static HostXml.Table table;
    private static Map<Integer, String> names;
    static { hostLocale("en"); }

    /**
     * the host's locale ("en", "en-XA", "ar-XB", "ar", "de", ...): its words, its layout direction, Locale.getDefault
     * (NumberFormat, DateFormat follow it, as on a device)
     */
    public static void hostLocale(String t) {
        tag = t;
        Locale l = Locale.forLanguageTag(t);
        Locale.setDefault(l);
        config.locale = l;
        config.layoutDirection = rtl(l) ? 1 : 0;
        table = null;
    }
    public static String hostLocale() { return tag; }
    /**
     * Developer options' "Force RTL layout direction": right to left whatever the language, its words kept (the mirror
     * checks compare the same words both ways); hostLocale clears it
     */
    public static void hostForceRtl(boolean on) { config.layoutDirection = on || rtl(config.locale) ? 1 : 0; }
    /** the font scale the views are told (Configuration.fontScale) */
    public static void hostFontScale(float s) { config.fontScale = s; }
    /** right to left: Arabic, Hebrew, Persian, Urdu and the ar-XB pseudo-locale (as TextUtils.getLayoutDirectionFromLocale) */
    static boolean rtl(Locale l) {
        String g = l.getLanguage();
        return g.equals("ar") || g.equals("he") || g.equals("iw") || g.equals("fa") || g.equals("ur") || "XB".equals(l.getCountry());
    }

    public Configuration getConfiguration() { return config; }

    public String getString(int id) {
        String n = name(id), s = words().strings.get(n);
        if (s == null) throw new NotFoundException("String resource ID #0x" + Integer.toHexString(id) + " (" + n + ")");
        return s;
    }
    public String getString(int id, Object... args) { return String.format(config.locale, getString(id), args); }
    public CharSequence getText(int id) { return getString(id); }
    public String getQuantityString(int id, int quantity) {
        String n = name(id);
        Map<String, String> q = words().plurals.get(n);
        if (q == null) throw new NotFoundException("Plurals resource ID #0x" + Integer.toHexString(id) + " (" + n + ")");
        String s = q.get(quantity(quantity));
        return s != null ? s : q.get("other");
    }
    public String getQuantityString(int id, int quantity, Object... args) {
        return String.format(config.locale, getQuantityString(id, quantity), args);
    }

    /**
     * CLDR's plural category of a whole count in the host's language, as ICU picks it on a device (the languages the
     * launcher is translated into; any other as English): ar zero/one/two/few/many/other; ru and pl one/few/many/other;
     * fr and pt one for 0 and 1; es, it, fr, pt many for a million's multiples; ja, ko, zh other only
     */
    public String hostQuantity(int n) { return quantity(n); }
    String quantity(int n) {
        String g = config.locale.getLanguage();
        if ("XB".equals(config.locale.getCountry()) || "XA".equals(config.locale.getCountry())) g = "en";
        int t = n % 10, h = n % 100;
        switch (g) {
            case "ar": return n == 0 ? "zero" : n == 1 ? "one" : n == 2 ? "two" : h >= 3 && h <= 10 ? "few" : h >= 11 ? "many" : "other";
            case "ru": case "uk": return t == 1 && h != 11 ? "one" : t >= 2 && t <= 4 && (h < 12 || h > 14) ? "few" : "many";
            case "pl": return n == 1 ? "one" : t >= 2 && t <= 4 && (h < 12 || h > 14) ? "few" : "many";
            case "ja": case "ko": case "zh": return "other";
            case "fr": case "pt": return n == 0 || n == 1 ? "one" : n != 0 && n % 1000000 == 0 ? "many" : "other";
            case "es": case "it": return n == 1 ? "one" : n != 0 && n % 1000000 == 0 ? "many" : "other";
            default: return n == 1 ? "one" : "other";
        }
    }
    /** the plural categories a language's translation must give (CLDR's, as above) */
    public static String[] hostCategories(String language) {
        switch (language) {
            case "ar": return new String[] { "zero", "one", "two", "few", "many", "other" };
            case "ru": case "uk": case "pl": return new String[] { "one", "few", "many", "other" };
            case "ja": case "ko": case "zh": return new String[] { "other" };
            case "fr": case "pt": case "es": case "it": return new String[] { "one", "many", "other" };
            default: return new String[] { "one", "other" };
        }
    }

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String s) { super(s); }
    }

    // ---- the tables -----------------------------------------------------------------------------------------------------
    private static final Map<String, HostXml.Table> folders = new HashMap<>();
    private static File dir;

    /** the words for the host's locale: its folders' over the default's, or the default pseudo-localized */
    private static HostXml.Table words() {
        if (table != null) return table;
        HostXml.Table base = folder("values"), t = new HostXml.Table();
        if (tag.equals("en-XA") || tag.equals("ar-XB")) {
            boolean accent = tag.equals("en-XA");
            for (Map.Entry<String, String> e : base.strings.entrySet())
                t.strings.put(e.getKey(), base.fixed.contains(e.getKey()) ? e.getValue() : accent ? HostXml.accent(e.getValue()) : HostXml.bidi(e.getValue()));
            for (Map.Entry<String, Map<String, String>> e : base.plurals.entrySet()) {
                Map<String, String> q = new HashMap<>();
                for (Map.Entry<String, String> i : e.getValue().entrySet()) q.put(i.getKey(), accent ? HostXml.accent(i.getValue()) : HostXml.bidi(i.getValue()));
                t.plurals.put(e.getKey(), q);
            }
        } else {
            String[] fs = HostXml.folders(tag);
            for (int i = fs.length - 1; i >= 0; i--) {
                HostXml.Table f = folder(fs[i]);
                if (f == null) continue;
                t.strings.putAll(f.strings);
                t.plurals.putAll(f.plurals);
            }
        }
        return table = t;
    }

    private static HostXml.Table folder(String name) {
        if (dir == null) {
            try (java.io.InputStream in = Resources.class.getResourceAsStream("/hypnos-res.path")) {
                if (in == null) throw new IllegalStateException("no hypnos-res.path: run HostXml first (tests/preview.sh does)");
                dir = new File(new String(in.readAllBytes(), "UTF-8").trim());
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
        return folders.computeIfAbsent(name, n -> HostXml.read(new File(dir, n)));
    }

    /** a resource id's name (R's fields, read once) */
    private static String name(int id) {
        if (names == null) {
            names = new HashMap<>();
            for (String type : new String[] { "string", "plurals" }) {
                try {
                    for (java.lang.reflect.Field f : Class.forName("org.hypnos.launcher.R$" + type).getFields()) names.put(f.getInt(null), f.getName());
                } catch (ReflectiveOperationException e) { throw new IllegalStateException("no R." + type, e); }
            }
        }
        String n = names.get(id);
        if (n == null) throw new NotFoundException("Resource ID #0x" + Integer.toHexString(id));
        return n;
    }
}
