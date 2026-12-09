package org.hypnos.launcher;

import android.content.Context;
import android.view.View;
import java.text.NumberFormat;
import java.util.Locale;

/**
 * The launcher's words in the person's language (docs/gaming-lineage/launcher.md, Languages): the strings live in
 * src/main/res/values (strings.xml: words both screens say; strings_top.xml, strings_bottom.xml, strings_firstrun.xml:
 * each screen's own), are resolved when the view is made and again on a configuration change (never per frame), and
 * these helpers put them together the locale's way: the direction, numbers, names of the other direction isolated
 * inside a sentence, and the system's "High contrast text".
 *
 * Plain Java on purpose: the host checks run it against tests/preview/shim, which reads the same XML.
 */
final class Lang {
    private Lang() {}

    /** the locale the words are in (the configuration's first) */
    static Locale locale(Context c) { return c.getResources().getConfiguration().getLocales().get(0); }

    /** right to left (Arabic, Hebrew, Persian, ar-XB): rows run from the right, text starts at the right */
    static boolean rtl(Context c) { return c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL; }

    /**
     * a name inside a sentence of the other direction (a Latin game title in Arabic, an Arabic one in English) between
     * Unicode's first-strong isolate and its pop (U+2068, U+2069), as BidiFormatter.unicodeWrap does: it keeps its own
     * direction and doesn't pull the sentence's punctuation or numbers into it. Empty for null.
     */
    static String isolate(String s) { return s == null || s.isEmpty() ? "" : "⁨" + s + "⁩"; }

    /** a count the locale's way ("1,234"; Arabic digits in Arabic) */
    static String number(Context c, long n) { return NumberFormat.getIntegerInstance(locale(c)).format(n); }

    /** a percentage the locale's way ("80%", "% 80", "٨٠٪"), from 0 to 100 */
    static String percent(Context c, int pct) { return NumberFormat.getPercentInstance(locale(c)).format(pct / 100.0); }

    /**
     * the system's "High contrast text" (Settings, Accessibility): the framework draws TextViews' text pure black or
     * white with an outline then; the launcher's own drawn text does the same. AccessibilityManager's
     * isHighTextContrastEnabled is hidden, so it is reached by reflection, and the setting is read itself if that fails.
     */
    static boolean highTextContrast(Context c) {
        try {
            Object am = c.getSystemService(android.view.accessibility.AccessibilityManager.class);
            if (am != null) return (Boolean) am.getClass().getMethod("isHighTextContrastEnabled").invoke(am);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // (not there: the setting below)
        }
        try {
            Class<?> secure = Class.forName("android.provider.Settings$Secure");
            Object cr = c.getClass().getMethod("getContentResolver").invoke(c);
            return (Integer) secure.getMethod("getInt", Class.forName("android.content.ContentResolver"), String.class, int.class)
                    .invoke(null, cr, "high_text_contrast_enabled", 0) == 1;	// (not shown: the setting's key)
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
