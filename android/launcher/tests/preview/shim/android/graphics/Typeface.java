// Host stand-in (tests/preview only, never packaged): just enough of the Android class for the views, drawn with
// Java2D, so their onDraw runs unchanged on the host (the preview renders and the allocation check).
package android.graphics;
import java.awt.Font;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.io.File;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
public class Typeface {
    public static final int NORMAL = 0;
    static Font load(String f) {
        if (f == null || f.isEmpty()) return new Font(Font.SANS_SERIF, Font.PLAIN, 1);
        try { return Font.createFont(Font.TRUETYPE_FONT, new java.io.File(f)); } catch (Exception e) { throw new RuntimeException(e); }
    }
    public static final Typeface DEFAULT = new Typeface(load(System.getProperty("font.regular")));
    static final Typeface MEDIUM = new Typeface(load(System.getProperty("font.medium")));
    public static final Typeface DEFAULT_BOLD = MEDIUM;
    final Font font;
    private Font sized;
    Typeface(Font f) { font = f; }
    /** the font at a size (the last one is kept: a render asks for few sizes in a row) */
    Font at(float size) {
        if (sized == null || sized.getSize2D() != size) sized = font.deriveFont(size);
        return sized;
    }
    // ---- font fallback (as Android's: a character the font lacks is drawn in the first font that has it) ---------------
    /**
     * the host's fonts for the scripts Roboto lacks (CJK, Arabic, and any other): -Dfont.fallback=<file>:<file>..., or
     * those of /usr/share/fonts found (Noto, DejaVu Sans: Arabic, Cyrillic, Greek; Noto CJK, WenQuanYi Zen Hei: Chinese,
     * Korean, kana; IPAGothic and fonts-japanese-gothic: Japanese). For the renders and checks only, never in the APK.
     */
    static final String[] FALLBACK_FILES = {
        "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf", "/usr/share/fonts/truetype/noto/NotoSansArabic-Regular.ttf",
        "/usr/share/fonts/truetype/noto/NotoNaskhArabic-Regular.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc",
        "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc", "/usr/share/fonts/opentype/ipafont-gothic/ipag.ttf",
        "/usr/share/fonts/truetype/fonts-japanese-gothic.ttf", "/usr/share/fonts/truetype/freefont/FreeSans.ttf" };
    /** the fallbacks in order, and the same with Japanese fonts first (Han characters drawn the Japanese way for ja) */
    static final Font[] FALLBACK, FALLBACK_JA;
    static {
        String p = System.getProperty("font.fallback");
        String[] files = p != null && !p.isEmpty() ? p.split(File.pathSeparator) : FALLBACK_FILES;
        List<Font> all = new ArrayList<>(), ja = new ArrayList<>();
        for (String f : files) {
            if (!new File(f).isFile()) continue;
            try {
                Font[] fs = Font.createFonts(new File(f));
                if (fs.length == 0) continue;
                all.add(fs[0]);
                if (f.contains("japanese") || f.contains("ipa")) ja.add(fs[0]);
            } catch (Exception e) { /* not a font Java2D reads: skipped */ }
        }
        FALLBACK = all.toArray(new Font[0]);
        for (Font f : all) if (!ja.contains(f)) ja.add(f);
        FALLBACK_JA = ja.toArray(new Font[0]);
    }
    /** true: every character of s[start, end) is in this typeface's own font (drawn and measured as before) */
    boolean covers(String s, int start, int end) {
        for (int i = start; i < end; ) {
            int cp = s.codePointAt(i);
            // (the bidi marks and overrides ar-XB uses are drawn as nothing in any font)
            if (!font.canDisplay(cp) && Character.getType(cp) != Character.FORMAT) return false;
            i += Character.charCount(cp);
        }
        return true;
    }
    /** true: the host has a letter for every character of s (in the words' font or a fallback): no boxes drawn */
    public static boolean hostHasGlyphs(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.getType(cp) == Character.FORMAT || DEFAULT.font.canDisplay(cp)) continue;
            boolean any = false;
            for (Font f : FALLBACK) any |= f.canDisplay(cp);
            if (!any) return false;
        }
        return true;
    }
    /** the font a character is drawn in: this one's if it has it, else the first fallback's that has it */
    private Font pick(int cp, Font prev) {
        // (spaces, digits and marks after a run in a fallback stay in its font: a word's script run is not cut by them)
        if (prev != null && prev != font && !Character.isLetter(cp) && prev.canDisplay(cp)) return prev;
        if (font.canDisplay(cp)) return font;
        for (Font f : "ja".equals(Locale.getDefault().getLanguage()) ? FALLBACK_JA : FALLBACK) if (f.canDisplay(cp)) return f;
        return font;
    }
    /** s[start, end) laid out at a size with each character in the font pick gives it (shaped, in bidi order) */
    TextLayout layout(String s, int start, int end, float size) {
        String t = s.substring(start, end);
        AttributedString a = new AttributedString(t);
        Font prev = null;
        int runStart = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            Font f = pick(cp, prev);
            if (f != prev && prev != null) { a.addAttribute(TextAttribute.FONT, prev.deriveFont(size), runStart, i); runStart = i; }
            prev = f;
            i += Character.charCount(cp);
        }
        a.addAttribute(TextAttribute.FONT, (prev == null ? font : prev).deriveFont(size), runStart, t.length());
        return new TextLayout(a.getIterator(), Paint.FRC);
    }
    public static Typeface create(String family, int style) { return "sans-serif-medium".equals(family) ? MEDIUM : DEFAULT; }
}
