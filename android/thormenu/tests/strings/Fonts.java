package org.hypnos.thormenu;

import android.graphics.Typeface;

import java.awt.Font;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Host stand-in (tests only, never packaged): the font the drawing tests measure and draw with in each language, as a
 * Thor finds one for its script (Roboto for Latin and Cyrillic, Noto CJK and Noto Arabic on the device). The host's
 * own fonts stand in (Debian's packages, test only): Roboto (fonts-roboto-unhinted) for Latin and Cyrillic, IPAGothic
 * (fonts-ipafont-gothic) for Japanese, WenQuanYi Zen Hei (fonts-wqy-zenhei) for Chinese and Korean, DejaVu Sans
 * (fonts-dejavu-core) for Arabic. A font that isn't installed leaves Java's logical sans-serif (fontconfig's fallback)
 * in its place. Fonts.install() makes HostStr.use switch them with the language; the English and pseudo-locale modes
 * keep the fonts the run was given (font.regular, font.medium), as before.
 */
public final class Fonts {
    private Fonts() { }

    static final String ROBOTO = "/usr/share/fonts/truetype/roboto/unhinted/RobotoTTF/";
    static final String[] JA = { "/usr/share/fonts/opentype/ipafont-gothic/ipag.ttf", "/usr/share/fonts/truetype/fonts-japanese-gothic.ttf" };
    static final String[] CJK = { "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc" };
    static final String[] AR = { "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf" };
    private static final Map<String, Font> loaded = new HashMap<>();
    private static Font baseRegular, baseMedium;

    /** HostStr.use(lang) from now on also puts lang's script font in use */
    public static void install() {
        if (baseRegular == null) { baseRegular = Typeface.hostFont(false); baseMedium = Typeface.hostFont(true); }
        HostStr.onUse = Fonts::use;
    }

    /** the fonts for this mode: a translation's script font, else the run's own */
    static void use(String mode) {
        final String[] files = files(mode);
        if (files == null) { Typeface.host(baseRegular, baseMedium); return; }
        Font regular = null, medium = null;
        if (files.length == 2) { regular = load(files[0]); medium = load(files[1]); if (medium == null) medium = regular; }
        else for (String f : files) if ((regular = load(f)) != null) { medium = regular; break; }
        if (regular == null) { regular = new Font(Font.SANS_SERIF, Font.PLAIN, 1); medium = regular; missing = true; }
        Typeface.host(regular, medium);
    }

    /** a script's font file was not found: the logical font measured instead */
    static boolean missing;

    /** the files for a mode: null for the run's own */
    static String[] files(String mode) {
        switch (mode) {
            case "ja": return JA;
            case "ko": case "zh-rCN": return CJK;
            case "ar": case "ar-ltr": return AR;
            case "de": case "es": case "fr": case "it": case "pt-rBR": case "ru": case "pl": case "tr":
                return new String[] { ROBOTO + "Roboto-Regular.ttf", ROBOTO + "Roboto-Medium.ttf" };
            default: return null;
        }
    }

    static Font load(String f) {
        if (loaded.containsKey(f)) return loaded.get(f);
        Font font = null;
        try {
            if (new File(f).isFile()) font = f.endsWith(".ttc") ? Font.createFonts(new File(f))[0] : Font.createFont(Font.TRUETYPE_FONT, new File(f));
        } catch (Exception e) {
            font = null;
        }
        loaded.put(f, font);
        return font;
    }
}
