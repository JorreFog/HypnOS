package org.hypnos.launcher;

import android.content.Context;
import android.content.res.HostXml;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The top screen in every language (docs/gaming-lineage/launcher.md, Languages), tests only:
 *   - en-XA (every word accented and ~40% longer) and ar-XB (right to left) at font scale 1 and 1.3, both palettes,
 *     every state (a row, a system, the dock, the game page, the options, an error, no games): no words over words,
 *     off the screen or cut mid-character; in en-XA no English word of the strings left on the screen or in TalkBack;
 *   - right to left: each state drawn with Force RTL (the same words) is the left-to-right one reflected, item by item
 *     within 1 px (every word, picture and opaque fill drawn, and every node's bounds), no word or picture drawn back
 *     to front, the hero's words at the right; left and right on the pad and L1 and R1 keep the screen's sides;
 *   - high contrast text: every word drawn pure black or white, each of the screen's text and surface pairs 7:1 or more.
 *   checks          (preview.sh)
 *   render <dir>    contact sheets: lang-en-XA.png, lang-ar-XB.png, lang-hc.png (both palettes, font scale 1 and 1.3)
 */
public final class TopLang {
    static int fails, passed;
    static final int W = Preview.TOP_W, H = Preview.TOP_H;
    static final int X = KeyEvent.KEYCODE_BUTTON_X, B = KeyEvent.KEYCODE_BUTTON_B, R1 = KeyEvent.KEYCODE_BUTTON_R1, L1 = KeyEvent.KEYCODE_BUTTON_L1,
            START = 108, LEFT = KeyEvent.KEYCODE_DPAD_LEFT, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;
    static final String[] STATES = { "row", "system", "dock", "page", "options", "error", "empty", "long" };

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top lang: " + what);
    }

    // ---- the made-up library, as HomeActivity gives it: its words from res/values in the host's language -------------
    static String s(int id, Object... a) { return Resources.HOST.getString(id, a); }
    static String n(long v) { return java.text.NumberFormat.getIntegerInstance(java.util.Locale.getDefault()).format(v); }

    static String played(long seconds, int plays) {
        Resources r = Resources.HOST;
        if (seconds >= 3600) return r.getQuantityString(R.plurals.top_played_hours, (int) (seconds / 3600), n(seconds / 3600));
        if (seconds >= 60) return r.getQuantityString(R.plurals.top_played_minutes, (int) (seconds / 60), n(seconds / 60));
        return plays >= 1 ? r.getQuantityString(R.plurals.top_played_times, plays, n(plays)) : s(R.string.top_not_played);
    }

    /** Preview's rows with the tabs named and the play facts said in the host's language */
    static List<TopView.Row> rows(boolean games, String longTitle) {
        List<TopView.Row> out = new ArrayList<>();
        int k = 0;
        for (TopView.Row r : Preview.rows(true, games)) {
            List<Tile> l = new ArrayList<>();
            for (Tile t : r.tiles) {
                String title = longTitle != null && r.title.equals(Preview.SYSTEMS[0]) && t == r.tiles.get(0) ? longTitle : t.title;
                Tile c = new Tile(title, t.subtitle, t.payload);
                c.image = t.image; c.average = t.average; c.tone = t.tone; c.favourite = t.favourite;
                int i = k++ % 4;
                c.meta = i == 0 ? played(3600L * (2 + k % 9), 4) : i == 1 ? played(0, 0) : i == 2 ? played(60L * (10 + k), 2) : played(30, 1);
                l.add(c);
            }
            String id = r.title, title = id.equals("Jump back in") ? s(R.string.top_row_recents) : id.equals("Favourites") ? s(R.string.top_row_favourites) : id;
            out.add(new TopView.Row(id.equals("Jump back in") ? Systems.RECENTS : id.equals("Favourites") ? Systems.FAVOURITES : id, title, r.big, l));
        }
        return out;
    }

    static TopView.Page facts() {
        TopView.Page p = new TopView.Page();
        // (DateUtils on a device: over a week ago it is the date, the locale's way, as here; "3 days ago" is ICU's words)
        p.last = s(R.string.top_last_played, Lang.date(new Context(), LAST, "MMMd"));
        p.perf = s(R.string.top_perf_balanced);
        p.emulator = Preview.EMULATORS[0];
        return p;
    }

    static TopView top(Tokens tk, float fs, boolean games, String longTitle) {
        Resources.hostFontScale(fs);
        TopView v = new TopView(new Context(), tk, Preview.DENSITY, fs);
        v.setOther(true);
        v.setData(rows(games, longTitle), TopStress.dock(false));
        String[] opts = { s(R.string.top_option_rescan), s(R.string.top_option_state, s(R.string.top_option_backdrops), s(R.string.state_on)),
            s(R.string.top_option_state, s(R.string.top_option_screen_care), s(R.string.state_on)),
            s(R.string.top_option_hub, s(R.string.product_name)), s(R.string.top_option_android) };
        v.setOptions(opts, new int[] { -1, 1, 1, -1, -1 }, new String[] { null, s(R.string.top_option_backdrops), s(R.string.top_option_screen_care), null, null });
        v.setFolder(s(R.string.top_storage_card) + "/roms");
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return facts(); }
        });
        status(v, 82, false, 3);
        v.hostLayout(W, H);
        return v;
    }

    /** the moment the renders show (Sunday 6 December, 9:41) and a game's last play (two weeks before) */
    static final java.util.Date NOW = java.util.Date.from(java.time.LocalDateTime.of(2026, 12, 6, 9, 41).atZone(java.time.ZoneId.systemDefault()).toInstant()),
            LAST = new java.util.Date(NOW.getTime() - 14 * 86_400_000L);

    /** the status as Status makes it on a device: the time and both dates through the locale (Lang), never fixed words */
    static void status(TopView v, int battery, boolean charging, int wifi) {
        Context c = v.getContext();
        v.setStatus(Lang.time(c, NOW), Lang.date(c, NOW, Lang.DATE_SHORT), Lang.date(c, NOW, Lang.DATE_LONG), battery, charging, wifi);
    }

    static void key(TopView v, int code) { v.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code)); Preview.settle(v); }

    /** a key by what it does in the layout: right to left, the screen's other side (so both ways reach the same state) */
    static void logical(TopView v, int code) {
        if (Lang.rtl(v.getContext()))
            code = code == LEFT ? RIGHT : code == RIGHT ? LEFT : code == L1 ? R1 : code == R1 ? L1 : code;
        key(v, code);
    }

    /** the view in one of STATES */
    static TopView state(String st, Tokens tk, float fs) {
        TopView v = top(tk, fs, !st.equals("empty"), st.equals("long") ? TopStress.LONG_TITLE : null);
        Preview.settle(v);
        switch (st) {
            case "system": logical(v, R1); logical(v, R1); logical(v, RIGHT); logical(v, RIGHT); break;
            case "dock": logical(v, L1); break;
            case "page": logical(v, R1); logical(v, R1); key(v, X); break;
            case "options": key(v, START); break;
            case "error": logical(v, R1); logical(v, R1); v.failed(s(R.string.top_error_no_emulator, Lang.isolate(Preview.SYSTEMS[0])), true); break;
            case "long": logical(v, R1); logical(v, R1); key(v, X); break;
            default: break;
        }
        Preview.settle(v);
        return v;
    }

    static List<Canvas.Logged> draw(TopView v, BufferedImage img) {
        Graphics2D g = img == null ? new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics() : img.createGraphics();
        Canvas c = new Canvas(g, W, H);
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    // ---- the checks -----------------------------------------------------------------------------------------------------
    /** the default strings' words a person would see in English (translatable, 4 letters or more), to find left over */
    static List<String> english() {
        List<String> out = new ArrayList<>();
        HostXml.Table t = HostXml.read(new File(resDir(), "values"));
        List<String> all = new ArrayList<>();
        for (Map.Entry<String, String> e : t.strings.entrySet()) if (!t.fixed.contains(e.getKey())) all.add(e.getValue());
        for (Map<String, String> q : t.plurals.values()) all.addAll(q.values());
        for (String v : all)
            for (String f : v.split("%(\\d+\\$)?[sd]|[\\[\\]():·.,]"))
                if (f.trim().replaceAll("[^A-Za-z]", "").length() >= 4) out.add(f.trim());
        return out;
    }

    static File resDir() {
        try (java.io.InputStream in = TopLang.class.getResourceAsStream("/hypnos-res.path")) {
            return new File(new String(in.readAllBytes(), "UTF-8").trim());
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    static boolean containsWord(String text, String f) {
        int i = text.indexOf(f);
        while (i >= 0) {
            boolean a = i == 0 || !Character.isLetter(text.charAt(i - 1)), b = i + f.length() >= text.length() || !Character.isLetter(text.charAt(i + f.length()));
            if (a && b) return true;
            i = text.indexOf(f, i + 1);
        }
        return false;
    }

    /** the words of a frame: none over another (beyond 1.5 px), off the screen or cut mid-character */
    static void words(String what, List<Canvas.Logged> log) {
        List<Canvas.Logged> texts = new ArrayList<>();
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < log.size(); i++) {
            Canvas.Logged l = log.get(i);
            if (l.text != null && l.alpha > 0.3f && !Robust.coveredAfter(log, i, l.box)) { texts.add(l); at.add(i); }
        }
        int over = 0, off = 0, cut = 0;
        String first = null;
        for (int i = 0; i < texts.size(); i++) {
            Rectangle2D b = texts.get(i).box;
            String t = texts.get(i).text;
            // (a card's name cut by the screen's side, in the row's band, is the row going on, not words off the screen)
            boolean row = b.getMinY() > H * 0.55f && b.getMaxY() < H - 56 * Preview.DENSITY;
            if ((!row && (b.getMinX() < -1 || b.getMaxX() > W + 1)) || b.getMinY() < -1 || b.getMaxY() > H + 1) { off++; if (first == null) first = "off the screen: \"" + t + "\" " + Robust.fmt(b); }
            if (!Robust.whole(t)) { cut++; if (first == null) first = "cut mid-character: \"" + t + "\""; }
            for (int k = i + 1; k < texts.size(); k++) {
                Canvas.Logged o = texts.get(k);
                if (Robust.overlap(b, o.box, 1.5) && !Robust.coveredAfter(log, Math.min(at.get(i), at.get(k)), b.createIntersection(o.box))) {
                    over++;
                    if (first == null) first = "\"" + t + "\" " + Robust.fmt(b) + " over \"" + o.text + "\" " + Robust.fmt(o.box);
                }
            }
        }
        check(over == 0 && off == 0 && cut == 0, what + ": " + texts.size() + " words, " + over + " over others, " + off + " off the screen, " + cut
                + " cut mid-character" + (first != null ? " (" + first + ")" : ""));
    }

    static void pseudo(String locale, Tokens tk, String pal, List<String> english) {
        Resources.hostLocale(locale);
        for (float fs : new float[] { 1f, 1.3f }) {
            for (String st : STATES) {
                String what = locale + " " + pal + " " + st + " at " + fs;
                TopView v = state(st, tk, fs);
                List<Canvas.Logged> log = draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
                words(what, log);
                int flipped = 0;
                for (Canvas.Logged l : log) if (l.flipped && !l.cover) flipped++;
                check(flipped == 0, what + ": no word or picture drawn back to front (" + flipped + ")");
                String cut = ellipsized(log, st.equals("page") || st.equals("long"));
                check(cut == null, what + ": no word of the tab strip, the foot or the page cut with an ellipsis (" + cut + ")");
                if (!locale.equals("en-XA")) continue;
                // (no English word of the strings left: on the screen, or said by TalkBack)
                String left = null;
                for (Canvas.Logged l : log) if (l.text != null) for (String e : english) if (containsWord(l.text, e)) left = "\"" + l.text + "\" has \"" + e + "\"";
                AccessibilityManager.enabled = true;
                for (AccessibilityNodeInfo n : NodeCheck.tree(v)) {
                    String said = NodeCheck.label(n) + " " + (n.getStateDescription() == null ? "" : n.getStateDescription());
                    for (String e : english) if (containsWord(said, e)) left = "TalkBack's \"" + said + "\" has \"" + e + "\"";
                }
                AccessibilityManager.enabled = false;
                check(left == null, what + ": every word from res/values, in the language (" + left + ")");
            }
        }
    }

    // ---- the real languages (values-<lang>: machine-made, the words of strings.xml and strings_top.xml) ---------------
    /** the launcher's languages, as the host's locale tags (values-pt-rBR is pt-BR) */
    static final String[] LANGS = { "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar" };

    /**
     * the English words (4 letters or more) of the top screen's default strings that a language says otherwise: none
     * of them may be left on the screen or in TalkBack in it (a word its own translations use too is not counted)
     */
    static List<String> englishFor(String lang) {
        File res = resDir();
        String folder = "values-" + lang.replace("-", "-r");
        List<String> out = new ArrayList<>();
        StringBuilder theirs = new StringBuilder();
        for (String file : new String[] { "strings.xml", "strings_top.xml" }) {
            HostXml.Table d = HostXml.read(new File(res, "values"), file), t = HostXml.read(new File(res, folder), file);
            for (String v : t.strings.values()) theirs.append(v).append('\n');
            for (Map<String, String> q : t.plurals.values()) for (String v : q.values()) theirs.append(v).append('\n');
            for (Map.Entry<String, String> e : d.strings.entrySet()) {
                if (d.fixed.contains(e.getKey()) || e.getValue().equals(t.strings.get(e.getKey()))) continue;
                for (String f : e.getValue().split("%(\\d+\\$)?[sd]|[\\[\\]():·.,]"))
                    if (f.trim().replaceAll("[^A-Za-z]", "").length() >= 4) out.add(f.trim());
            }
        }
        out.removeIf(e -> containsWord(theirs.toString(), e));
        return out;
    }

    /**
     * a word cut with an ellipsis in the tab strip (the top band) or the foot (the bottom one): there the words get
     * the room they need, or the foot sheds whole hints; with page, anywhere (the game page's pills: Favourite keeps
     * its star alone before a value is cut); what is cut, and where (null: nothing)
     */
    static String ellipsized(List<Canvas.Logged> log, boolean page) {
        for (Canvas.Logged l : log)
            if (l.text != null && l.alpha > 0.3f && l.text.endsWith("…") && (page || l.box.getMaxY() < 64 * Preview.DENSITY || l.box.getMinY() > H - 56 * Preview.DENSITY))
                return "\"" + l.text + "\" " + Robust.fmt(l.box);
        return null;
    }

    /** each language at font scale 1 and 1.3, every state: as the pseudo-locales, and nothing English left */
    static void real(Tokens tk, String pal, String[] langs) {
        for (String lang : langs) {
            Resources.hostLocale(lang);
            List<String> english = englishFor(lang);
            for (float fs : new float[] { 1f, 1.3f }) {
                for (String st : STATES) {
                    String what = lang + " " + pal + " " + st + " at " + fs;
                    TopView v = state(st, tk, fs);
                    List<Canvas.Logged> log = draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB));
                    words(what, log);
                    int flipped = 0, boxes = 0;
                    for (Canvas.Logged l : log) {
                        if (l.flipped && !l.cover) flipped++;
                        if (l.text != null && !android.graphics.Typeface.hostHasGlyphs(l.text)) boxes++;
                    }
                    check(flipped == 0, what + ": no word or picture drawn back to front (" + flipped + ")");
                    check(boxes == 0, what + ": every word in letters the host's fonts have (" + boxes + " not)");
                    String cut = ellipsized(log, st.equals("page") || st.equals("long"));
                    check(cut == null, what + ": no word of the tab strip, the foot or the page cut with an ellipsis (" + cut + ")");
                    String left = null;
                    for (Canvas.Logged l : log) if (l.text != null) for (String e : english) if (containsWord(l.text, e)) left = "\"" + l.text + "\" has \"" + e + "\"";
                    AccessibilityManager.enabled = true;
                    for (AccessibilityNodeInfo n : NodeCheck.tree(v)) {
                        String said = NodeCheck.label(n) + " " + (n.getStateDescription() == null ? "" : n.getStateDescription());
                        for (String e : english) if (containsWord(said, e)) left = "TalkBack's \"" + said + "\" has \"" + e + "\"";
                    }
                    AccessibilityManager.enabled = false;
                    check(left == null, what + ": the words in the language, none left in English (" + left + ")");
                    if (st.equals("row")) {
                        // (the date beside the clock through the locale, as Status makes it on a device: not English)
                        String day = Lang.date(v.getContext(), NOW, Lang.DATE_SHORT);
                        boolean drawn = false;
                        for (Canvas.Logged l : log) drawn |= l.text != null && l.text.equals(day);
                        check(drawn && !day.equals("Sun, Dec 6"), what + ": the date in the language's words and order (\"" + day + "\" drawn: " + drawn + ")");
                    }
                    check(Lang.rtl(v.getContext()) == lang.equals("ar"), what + ": " + (lang.equals("ar") ? "right to left" : "left to right"));
                }
            }
        }
        Resources.hostLocale("en");
    }

    /** the frame and the nodes right to left (Force RTL, the same words) against left to right, reflected */
    static void mirror(Tokens tk, String pal) {
        for (String st : STATES) {
            Resources.hostLocale("en");
            TopView l = state(st, tk, 1f);
            List<Canvas.Logged> a = draw(l, null);
            AccessibilityManager.enabled = true;
            List<AccessibilityNodeInfo> na = NodeCheck.tree(l);
            AccessibilityManager.enabled = false;
            Resources.hostForceRtl(true);
            TopView r = state(st, tk, 1f);
            List<Canvas.Logged> b = draw(r, null);
            AccessibilityManager.enabled = true;
            List<AccessibilityNodeInfo> nb = NodeCheck.tree(r);
            AccessibilityManager.enabled = false;
            Resources.hostForceRtl(false);
            String first = null;
            int bad = 0;
            if (a.size() != b.size()) { bad++; first = a.size() + " things drawn left to right, " + b.size() + " right to left"; }
            for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
                // (words by their advance boxes: a word isn't mirrored, so its ink sits as its letters' side bearings put it)
                Rectangle2D p = a.get(i).text != null ? a.get(i).advance : a.get(i).box, q = b.get(i).text != null ? b.get(i).advance : b.get(i).box;
                // (allowlisted: the shoulder buttons' names, L1 at the screen's left end of the strip and R1 at its right
                // whichever way the tabs run; L1's place is R1's reflected, from the strip's end)
                boolean shoulder = isShoulderSwap(a.get(i).text, b.get(i).text);
                boolean same = (shoulder || java.util.Objects.equals(a.get(i).text, b.get(i).text))
                        && (shoulder || Math.abs(q.getMinX() - (W - p.getMaxX())) <= 1)
                        && Math.abs(q.getMaxX() - (W - p.getMinX())) <= 1 && Math.abs(q.getMinY() - p.getMinY()) <= 1 && Math.abs(q.getMaxY() - p.getMaxY()) <= 1;
                if (!same) { bad++; if (first == null) first = (a.get(i).text != null ? "\"" + a.get(i).text + "\" " : "a picture ") + Robust.fmt(p) + " became " + Robust.fmt(q); }
                if (b.get(i).flipped && !b.get(i).cover) { bad++; if (first == null) first = "\"" + b.get(i).text + "\" drawn back to front"; }
            }
            check(bad == 0, pal + " " + st + ": right to left is left to right reflected, " + a.size() + " things drawn (" + first + ")");
            Rect ra = new Rect(), rb = new Rect();
            bad = 0; first = null;
            if (na.size() != nb.size()) { bad++; first = na.size() + " nodes left to right, " + nb.size() + " right to left"; }
            for (int i = 0; i < Math.min(na.size(), nb.size()); i++) {
                na.get(i).getBoundsInScreen(ra);
                nb.get(i).getBoundsInScreen(rb);
                if (Math.abs(rb.left - (W - ra.right)) > 1 || Math.abs(rb.right - (W - ra.left)) > 1 || rb.top != ra.top || rb.bottom != ra.bottom) {
                    bad++;
                    if (first == null) first = NodeCheck.label(na.get(i)) + " " + fmt(ra) + " became " + fmt(rb);
                }
            }
            check(bad == 0, pal + " " + st + ": the nodes' bounds reflected too, " + na.size() + " nodes (" + first + ")");
        }
        Resources.hostLocale("en");
    }

    /** the pad right to left: left and right, L1 and R1 keep the screen's sides */
    static void pad(Tokens tk) { pad(tk, "ar-XB"); }

    static void pad(Tokens tk, String locale) {
        Resources.hostLocale(locale);
        TopView v = state("system", tk, 1f);
        AccessibilityManager.enabled = true;
        // (the focus keeps its place on the screen and the row moves under it: the card after it is at its left)
        int col = indexOf(v);
        float here = cardX(v, col), next = cardX(v, col + 1), prev = cardX(v, col - 1);
        check(col > 0 && next < here && prev > here, locale + ": the row runs right to left, the card after the focus at its left (" + prev + ", " + here + ", " + next + ")");
        key(v, KeyEvent.KEYCODE_DPAD_LEFT);
        check(indexOf(v) == col + 1, locale + ": left on the pad goes to the card that was on the left, the next one (" + col + " -> " + indexOf(v) + ")");
        key(v, KeyEvent.KEYCODE_DPAD_RIGHT);
        check(indexOf(v) == col, locale + ": right goes back to the card on the right");
        int tab = v.tab();
        key(v, KeyEvent.KEYCODE_BUTTON_L1);
        check(v.tab() == (tab + 1) % v.tabCount(), locale + ": L1 goes to the tab on the left, the next one");
        key(v, KeyEvent.KEYCODE_BUTTON_R1);
        check(v.tab() == tab, locale + ": R1 to the one on the right");
        // (the hero's words start at the right)
        List<Canvas.Logged> log = draw(v, null);
        String name = v.focusedTile().hero;
        boolean right = false;
        for (Canvas.Logged l : log) if (l.text != null && l.text.equals(name)) right = l.box.getMaxX() > W * 0.75f;
        check(right, locale + ": the hero's name starts at the right");
        AccessibilityManager.enabled = false;
        Resources.hostLocale("en");
    }

    static boolean isShoulderSwap(String a, String b) {
        return a != null && b != null && (a.equals("L1") && b.equals("R1") || a.equals("R1") && b.equals("L1"));
    }

    static String fmt(Rect r) { return "[" + r.left + "," + r.top + " - " + r.right + "," + r.bottom + "]"; }

    static int indexOf(TopView v) {
        for (AccessibilityNodeInfo n : NodeCheck.tree(v)) if (n.isSelected() && n.getClassName() != null && n.getClassName().toString().endsWith("Button") && n.isFocusable()) return n.getCollectionItemInfo() == null ? -1 : n.getCollectionItemInfo().getColumnIndex();
        return -1;
    }

    /** the center of card k's node on the screen (-1: none) */
    static float cardX(TopView v, int k) {
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : NodeCheck.tree(v))
            if (n.getCollectionItemInfo() != null && n.getClassName() != null && n.getClassName().toString().endsWith("Button") && n.isFocusable()
                    && n.getCollectionItemInfo().getColumnIndex() == k) { n.getBoundsInScreen(r); return (r.left + r.right) / 2f; }
        return -1;
    }

    static float focusX(TopView v) {
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : NodeCheck.tree(v)) if (n.isSelected() && n.getClassName() != null && n.getClassName().toString().endsWith("Button") && n.isFocusable()) { n.getBoundsInScreen(r); return (r.left + r.right) / 2f; }
        return -1;
    }

    /** high contrast text: every word black or white; the screen's pairs at 7:1 */
    static void contrast(Tokens tk, String pal) {
        AccessibilityManager.highTextContrast = true;
        for (String st : STATES) {
            TopView v = state(st, tk, 1f);
            int other = 0;
            for (Canvas.Logged l : draw(v, null)) if (l.text != null && (l.color & 0xFFFFFF) != 0 && (l.color & 0xFFFFFF) != 0xFFFFFF) other++;
            check(other == 0, pal + " " + st + ": high contrast text, every word pure black or white (" + other + " not)");
        }
        AccessibilityManager.highTextContrast = false;
        int[][] pairs = { { tk.onSurface, tk.surface }, { tk.onSurfaceVariant, tk.surface }, { tk.onSurfaceVariant, tk.surfaceContainerLowest },
            { tk.onSurface, tk.surfaceContainerHigh }, { tk.onSurfaceVariant, tk.surfaceContainerHigh }, { tk.onSurfaceVariant, tk.surfaceContainerHighest },
            { tk.onPrimary, tk.primary }, { tk.onSecondaryContainer, tk.secondaryContainer }, { tk.onPrimaryContainer, tk.primaryContainer },
            { tk.onTertiaryContainer, tk.tertiaryContainer }, { tk.onSurface, tk.surfaceContainerHighest }, { tk.onSurface, tk.surfaceContainer },
            { tk.onSurface, tk.surfaceContainerLow }, { tk.onSurfaceVariant, tk.surfaceContainerLow }, { TopView.errorInk(tk), tk.error },
            { tk.onSurfaceVariant, tk.surfaceContainer }, { Tokens.INK, tk.primary } };
        float worst = 99;
        for (int[] p : pairs) worst = Math.min(worst, Draw.contrast(Draw.highContrastInk(p[0]), p[1]));
        check(worst >= 7f, pal + ": high contrast text, every text and surface pair 7:1 or more (worst " + String.format("%.2f", worst) + ":1)");
        // (and the word against its own outline, whatever is under both: 21:1)
        check(Draw.contrast(Draw.highContrastInk(tk.onSurface), 0xFF000000 | ~Draw.highContrastInk(tk.onSurface)) >= 20.9f, pal + ": a word against its outline 21:1");
    }

    static final List<String> LANG_ONLY = java.util.Arrays.asList(LANGS);

    static void checks() {
        android.graphics.Paint.realMetrics = true;
        List<String> english = english();
        String only = System.getProperty("lang.only", "");
        for (int pal = 0; pal < 2; pal++) {
            Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE);
            String p = pal == 0 ? "violet" : "blue";
            if (only.isEmpty() || only.equals("pseudo")) { pseudo("en-XA", tk, p, english); pseudo("ar-XB", tk, p, english); }
            if (only.isEmpty() || only.equals("real") || LANG_ONLY.contains(only)) real(tk, p, only.isEmpty() || only.equals("real") ? LANGS : new String[] { only });
            if (only.isEmpty() || only.equals("mirror")) mirror(tk, p);
            if (only.isEmpty() || only.equals("contrast")) contrast(tk, p);
        }
        if (only.isEmpty() || only.equals("pad")) { pad(Preview.tokens(null)); pad(Preview.tokens(null), "ar"); }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        System.out.println("top lang: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : "") + " (en-XA, ar-XB, " + LANGS.length + " languages, Force RTL, high contrast text)");
        if (fails > 0) System.exit(1);
    }

    // ---- contact sheets ---------------------------------------------------------------------------------------------------
    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        String[] states = { "row", "system", "dock", "page", "options", "error", "empty" };
        int cw = 480, ch = 270;
        for (String sheet : new String[] { "en-XA", "ar-XB", "hc" }) {
            BufferedImage out = new BufferedImage(cw * states.length, ch * 4, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            int row = 0;
            for (int pal = 0; pal < 2; pal++) {
                Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE);
                for (float fs : new float[] { 1f, 1.3f }) {
                    Resources.hostLocale(sheet.equals("hc") ? (row % 2 == 0 ? "en" : "ar-XB") : sheet);
                    AccessibilityManager.highTextContrast = sheet.equals("hc");
                    for (int i = 0; i < states.length; i++) {
                        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                        draw(state(states[i], tk, sheet.equals("hc") ? 1f : fs), img);
                        g.drawImage(img.getScaledInstance(cw, ch, java.awt.Image.SCALE_AREA_AVERAGING), i * cw, row * ch, null);
                        if (row == 0 && i == 3 && !sheet.equals("hc")) javax.imageio.ImageIO.write(img, "png", new File(dir, "lang-" + sheet + "-page.png"));
                    }
                    row++;
                }
            }
            AccessibilityManager.highTextContrast = false;
            g.dispose();
            javax.imageio.ImageIO.write(out, "png", new File(dir, "lang-" + sheet + ".png"));
        }
        Resources.hostLocale("en");
        langs(dir);
    }

    /**
     * the real languages' contact sheets: lang-<tag>.png, every state at font scale 1 (above) and 1.3 (below) in the
     * violet palette; lang-all.png, each language's row and game page at 1.3, side by side
     */
    static void langs(String dir) throws Exception {
        String[] states = { "row", "system", "dock", "page", "options", "error", "empty" };
        int cw = 480, ch = 270;
        Tokens tk = Preview.tokens(null);
        BufferedImage all = new BufferedImage(cw * 4, ch * ((LANGS.length + 1) / 2), BufferedImage.TYPE_INT_RGB);
        Graphics2D ga = all.createGraphics();
        ga.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        for (int k = 0; k < LANGS.length; k++) {
            String lang = LANGS[k];
            Resources.hostLocale(lang);
            BufferedImage out = new BufferedImage(cw * states.length, ch * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            for (int row = 0; row < 2; row++)
                for (int i = 0; i < states.length; i++) {
                    BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                    draw(state(states[i], tk, row == 0 ? 1f : 1.3f), img);
                    java.awt.Image small = img.getScaledInstance(cw, ch, java.awt.Image.SCALE_AREA_AVERAGING);
                    g.drawImage(small, i * cw, row * ch, null);
                    if (row == 1 && (i == 0 || i == 3)) ga.drawImage(small, (k % 2) * 2 * cw + (i == 0 ? 0 : cw), (k / 2) * ch, null);
                    if (row == 1 && i == 0) javax.imageio.ImageIO.write(img, "png", new File(dir, "lang-" + lang + "-row-1.3.png"));
                    if (row == 1 && i == 3) javax.imageio.ImageIO.write(img, "png", new File(dir, "lang-" + lang + "-page-1.3.png"));
                }
            g.dispose();
            javax.imageio.ImageIO.write(out, "png", new File(dir, "lang-" + lang + ".png"));
        }
        ga.dispose();
        javax.imageio.ImageIO.write(all, "png", new File(dir, "lang-all.png"));
        Resources.hostLocale("en");
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        if (a.length > 0 && a[0].equals("render")) render(a[1]);
        else checks();
    }
}
