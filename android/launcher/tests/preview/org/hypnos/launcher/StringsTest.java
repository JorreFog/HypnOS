package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.view.View;

/**
 * The words' host support on its own (docs/gaming-lineage/launcher.md, Languages): the stand-in Resources reads the
 * real XML, switches locale, makes the pseudo-locales, picks plurals, and Lang puts things together the locale's way.
 */
public final class StringsTest {
    static int checks;
    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { System.out.println("FAIL  " + what); System.exit(1); }
    }

    public static void main(String[] a) {
        Context c = new Context();
        Resources.hostLocale("en");
        check(c.getString(R.string.action_resume).equals("Resume"), "en: action_resume reads Resume");
        check(c.getResources().getQuantityString(R.plurals.count_games, 1, Lang.number(c, 1)).equals("1 game"), "en: 1 game");
        check(c.getResources().getQuantityString(R.plurals.count_games, 1234, Lang.number(c, 1234)).equals("1,234 games"), "en: 1,234 games");
        check(!Lang.rtl(c), "en: left to right");
        check(Lang.percent(c, 80).equals("80%"), "en: 80%");

        Resources.hostLocale("en-XA");
        String r = c.getString(R.string.action_resume);
        check(r.startsWith("[Ŕéšûɱé") && r.endsWith("]") && r.length() >= "Resume".length() * 1.3, "en-XA: accented and longer: " + r);
        check(c.getString(R.string.button_select).equals("SELECT"), "en-XA: a translatable=\"false\" name is left as it is");
        String g = c.getResources().getQuantityString(R.plurals.count_games, 8, Lang.number(c, 8));
        check(g.startsWith("[8 ĝåɱéš"), "en-XA: the placeholder kept, the words accented: " + g);
        check(!Lang.rtl(c), "en-XA: left to right");

        Resources.hostLocale("ar-XB");
        r = c.getString(R.string.action_resume);
        check(r.equals("‏‮Resume‬‏"), "ar-XB: the word in a right-to-left override");
        check(Lang.rtl(c) && new View(c).getLayoutDirection() == View.LAYOUT_DIRECTION_RTL, "ar-XB: right to left");
        check(c.getString(R.string.button_a).equals("A"), "ar-XB: button names untouched");

        Resources.hostLocale("ar");
        check(Lang.rtl(c), "ar: right to left");
        check(Lang.number(c, 12).equals(java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("ar")).format(12)), "ar: the locale's digits");
        check(Lang.isolate("Zelda").equals("⁨Zelda⁩") && Lang.isolate(null).isEmpty(), "isolate: FSI name PDI");

        // the host's fonts for the real languages (Typeface's fallbacks: /usr/share/fonts, the test only): each script
        // has letters, measured wider than nothing and laid out in its own font (no boxes)
        for (String w : new String[] { "Продолжить", "Wznów", "再開", "계속", "继续", "استئناف", "Devam et", "Fortsetzen" }) {
            check(android.graphics.Typeface.hostHasGlyphs(w), "the host has letters for " + w + " (install fonts-noto-cjk or fonts-wqy-zenhei, fonts-dejavu)");
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTextSize(20);
            check(p.measureText(w) > w.codePointCount(0, w.length()) * 4, "measured as letters: " + w + " " + p.measureText(w));
        }
        // plurals: CLDR's category for each count, as ICU picks it
        String[][] q = { { "ru", "1:one 2:few 5:many 11:many 21:one 22:few 112:many" }, { "pl", "1:one 2:few 5:many 22:few 21:many 112:many" },
            { "ar", "0:zero 1:one 2:two 3:few 11:many 100:other 102:other 103:few" }, { "ja", "1:other 2:other" },
            { "fr", "0:one 1:one 2:other" }, { "de", "0:other 1:one 2:other" }, { "pt-BR", "0:one 1:one 2:other" } };
        for (String[] l : q) {
            Resources.hostLocale(l[0]);
            for (String e : l[1].split(" ")) {
                String[] kv = e.split(":");
                check(c.getResources().hostQuantity(Integer.parseInt(kv[0])).equals(kv[1]), l[0] + ": " + kv[0] + " is " + kv[1]);
            }
        }

        Resources.hostLocale("en");
        System.out.println("StringsTest: " + checks + " checks (the XML read, en-XA, ar-XB, plurals in 7 languages, numbers, direction, the host fonts for 8 scripts)");
    }
}
