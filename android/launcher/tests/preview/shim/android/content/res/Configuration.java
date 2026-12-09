// Host stand-in (tests only, never packaged): the configuration the views are told (Resources.hostLocale and
// hostFontScale set it).
package android.content.res;
public final class Configuration {
    public java.util.Locale locale = java.util.Locale.ENGLISH;
    public float fontScale = 1f;
    int layoutDirection;
    /** View.LAYOUT_DIRECTION_LTR (0) or View.LAYOUT_DIRECTION_RTL (1), from the locale */
    public int getLayoutDirection() { return layoutDirection; }
    public android.os.LocaleList getLocales() { return new android.os.LocaleList(locale); }
}
