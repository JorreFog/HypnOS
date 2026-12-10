package org.hypnos.thormenu;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;

import java.util.Locale;

/**
 * The device's side of Str (ThorMenu's words from its string resources in the configuration's language) and of the
 * system's "High contrast text" (Settings > Accessibility > Color and motion). Lang.apply runs when the process
 * starts and on every configuration change (a language picked, ar or he: the layout mirrored), from the app's own
 * Context, whose Resources follow the configuration.
 */
final class Lang implements Str.Source {
    private final Resources res;
    private final Locale locale;
    private final boolean rtl;

    private Lang(Context c) {
        res = c.getResources();
        final Configuration cfg = res.getConfiguration();
        locale = cfg.getLocales().isEmpty() ? Locale.getDefault() : cfg.getLocales().get(0);
        rtl = cfg.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    /** Str's words from now on: c's configuration (its locale, its direction), when they are another language's
     *  (Str.change: a font size, a display size or new colors leave the words as they are) */
    static void apply(Context c) { Str.change(new Lang(c)); }

    @Override public String text(int id) { return res.getString(id); }
    @Override public String plural(int id, int n) { return res.getQuantityString(id, n); }
    @Override public Locale locale() { return locale; }
    @Override public boolean rtl() { return rtl; }

    /** the Settings.Secure key behind "High contrast text" (AccessibilityManager.isHighTextContrastEnabled reads it) */
    static final String HIGH_TEXT_CONTRAST = "high_text_contrast_enabled";

    /**
     * "High contrast text" is on: AccessibilityManager.isHighTextContrastEnabled() (hidden: by reflection), else its
     * Settings.Secure key. Read when a screen opens and when the setting changes (Lang.watch), never while drawing.
     */
    static boolean highTextContrast(Context c) {
        try {
            final AccessibilityManager am = c.getSystemService(AccessibilityManager.class);
            if (am != null) return (Boolean) AccessibilityManager.class.getMethod("isHighTextContrastEnabled").invoke(am);
        } catch (ReflectiveOperationException | RuntimeException e) { /* (the key instead) */ }
        try {
            return Settings.Secure.getInt(c.getContentResolver(), HIGH_TEXT_CONTRAST, 0) == 1;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** on a change of "High contrast text": changed runs on the main thread with the new value; returns the observer
     *  (unwatch it with c.getContentResolver().unregisterContentObserver) */
    static android.database.ContentObserver watch(Context c, java.util.function.Consumer<Boolean> changed) {
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final android.database.ContentObserver o = new android.database.ContentObserver(main) {
            @Override public void onChange(boolean self) { changed.accept(highTextContrast(c)); }
        };
        try {
            c.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(HIGH_TEXT_CONTRAST), false, o);
        } catch (RuntimeException e) { /* (no observer: the value read at open stays) */ }
        return o;
    }
}
