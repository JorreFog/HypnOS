// Host stand-in (tests only, never packaged): the dates and the time in the host's locale as Android's DateFormat gives
// them, from the JDK's CLDR data (Android's come from ICU's CLDR: the same patterns, words and digits for a locale).
package android.text.format;

import java.time.ZoneId;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DecimalStyle;
import java.time.format.FormatStyle;
import java.util.Date;
import java.util.Locale;

public class DateFormat {
    /** the locale's best pattern for a skeleton ("EEEMMMd" -> "EEE, MMM d" in English, "M月d日(EEE)" in Japanese) */
    public static String getBestDateTimePattern(Locale l, String skeleton) {
        // (java.time wants the skeleton's fields in CLDR's order: year, month, weekday, day, then the time's)
        StringBuilder b = new StringBuilder();
        for (char f : "GyQMLwEcdBhHjCmsvz".toCharArray())
            for (int i = 0; i < skeleton.length(); i++) if (skeleton.charAt(i) == f) b.append(f == 'L' ? 'M' : f == 'c' ? 'E' : f);
        // (JDK 19's getLocalizedDateTimePattern(skeleton, ...), reached by reflection: the harness builds for Java 17)
        try {
            return (String) DateTimeFormatterBuilder.class.getMethod("getLocalizedDateTimePattern", String.class, java.time.chrono.Chronology.class, Locale.class)
                    .invoke(null, b.toString(), IsoChronology.INSTANCE, l);
        } catch (ReflectiveOperationException e) {
            // (an older JDK: the locale's medium date without its year, a rougher stand-in)
            return DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, l).replaceAll("[,.]?\\s*y+[^\\s]*", "").trim();
        }
    }

    /** a date by a pattern, in the host's locale and its digits (Arabic's in ar) */
    public static CharSequence format(CharSequence pattern, Date d) {
        Locale l = Locale.getDefault();
        return DateTimeFormatter.ofPattern(pattern.toString(), l).withDecimalStyle(DecimalStyle.of(l)).format(d.toInstant().atZone(ZoneId.systemDefault()));
    }

    /** the time the way the locale writes it (the 12 or 24 hour clock its CLDR data says; a device also has the setting) */
    public static java.text.DateFormat getTimeFormat(android.content.Context c) {
        Locale l = Locale.getDefault();
        String p = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, l);
        return new java.text.DateFormat() {
            @Override public StringBuffer format(Date d, StringBuffer to, java.text.FieldPosition at) {
                return to.append(DateTimeFormatter.ofPattern(p, l).withDecimalStyle(DecimalStyle.of(l)).format(d.toInstant().atZone(ZoneId.systemDefault())));
            }
            @Override public Date parse(String s, java.text.ParsePosition at) { throw new UnsupportedOperationException(); }
        };
    }
}
