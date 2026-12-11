package org.hypnos.launcher;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Round 10's top screen (tests only; docs/gaming-lineage/launcher.md, Sort and filter, Collections, Backup, Resume):
 * the sheet's new menus as HomeMenus gives them (TopView.setSheet), L3 and R3, the game page's Collections pill, a
 * collection's tab.
 *   - sort        L3 on a system's shelf: the orders as radio buttons, "Favourites only" a switch;
 *   - sortmixed   L3 on Favourites (several systems): by system too, "Show: All systems";
 *   - options     Start: the options with Sort and filter, Collections, Backup and restore;
 *   - collections the options' Collections: the player's, and New collection;
 *   - collection  one collection: Rename, Move earlier, Move later, Delete;
 *   - delete      its question: Delete, Cancel, the note;
 *   - addto       a game's page, its Collections pill: the collections as check boxes over the page;
 *   - backup      Backup and restore: where, the last backup, Back up now, Restore and add, Restore and replace;
 *   - restore     the question: when the backup was made, what it does;
 *   - result      Backed up: where the file is;
 *   - tab         a collection's tab, its shelf glyph in the strip.
 * checks: the keys (L3 on a shelf and not elsewhere, A, B up a level, X and L3 closing, R3 from any tab and over the
 * page, R3 with a game running, Ctrl+S and Ctrl+R), TalkBack's roles and states (radio buttons, a switch, check
 * boxes), the foot's L3 and R3 only where there is room, a change of menu crossfading (never a single-frame cut), and
 * in English, the 12 languages, en-XA and ar-XB, font scales 1, 1.3 and 2, both palettes: no word over another, off
 * the screen or cut. alloc: menus changing and the selection moving, 0 bytes a frame (-Xint; a control).
 * render DIR: shelves-<state>-<lang>-<palette>.png and before-after-sheet.png (round 9 against round 10).
 */
public final class TopShelves {
    static int fails, passed;
    static final int W = Preview.TOP_W, H = Preview.TOP_H;
    static final String[] STATES = { "sort", "sortmixed", "options", "collections", "collection", "delete", "addto", "backup", "restore", "result", "tab" };
    static final String[] LOCALES = { "en", "de", "es", "fr", "it", "pt-BR", "ru", "pl", "tr", "ja", "ko", "zh-CN", "ar", "en-XA", "ar-XB" };
    static final int L3 = 106, R3 = 107, START = 108, A = KeyEvent.KEYCODE_BUTTON_A, B = KeyEvent.KEYCODE_BUTTON_B, X = KeyEvent.KEYCODE_BUTTON_X,
            R1 = KeyEvent.KEYCODE_BUTTON_R1, L1 = KeyEvent.KEYCODE_BUTTON_L1, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    static final String COLL = "Couch co-op", COLL2 = "RPGs to finish";	// (made-up collections: the player's own words)

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top shelves: " + what);
    }

    static String s(int id, Object... a) { return Resources.HOST.getString(id, a); }

    // ---- what the listener was told, and its menus (as HomeMenus makes them) -------------------------------------------
    static int opening = -9, optionAt = -1, backs, actedPill = -1;
    static String openingRow;
    static Tile opened;
    static boolean running;
    /** the menus B goes back through (as HomeMenus' stack) */
    static final List<Runnable> stack = new ArrayList<>();

    static void options(TopView v, boolean round10) {
        List<String> l = new ArrayList<>();
        l.add(s(R.string.top_option_rescan));
        if (round10) { l.add(s(R.string.top_sort_title)); l.add(s(R.string.top_collections)); }
        l.add(s(R.string.top_option_state, s(R.string.top_option_backdrops), s(R.string.state_on)));
        l.add(s(R.string.top_option_state, s(R.string.top_option_screen_care), s(R.string.state_on)));
        if (round10) l.add(s(R.string.top_option_backup));
        l.add(s(R.string.top_option_hub, s(R.string.product_name)));
        l.add(s(R.string.top_option_android));
        int[] sw = new int[l.size()];
        String[] names = new String[l.size()];
        java.util.Arrays.fill(sw, -1);
        sw[round10 ? 3 : 1] = 1; sw[round10 ? 4 : 2] = 1;
        names[round10 ? 3 : 1] = s(R.string.top_option_backdrops); names[round10 ? 4 : 2] = s(R.string.top_option_screen_care);
        v.setOptions(l.toArray(new String[0]), sw, names);
    }

    static void sort(TopView v, String shelf, boolean mixed, int chosen, boolean fav) {
        List<String> l = new ArrayList<>();
        List<Integer> m = new ArrayList<>();
        int[] words = { R.string.top_sort_name, R.string.top_sort_recent, R.string.top_sort_most, R.string.top_sort_added, R.string.top_sort_system };
        for (int k = 0; k < (mixed ? 5 : 4); k++) { l.add(s(words[k])); m.add(k == chosen ? TopView.RADIO_ON : TopView.RADIO_OFF); }
        String favName = s(R.string.top_filter_favourites);
        String[] names = new String[l.size() + 2];
        if (!mixed) {
            names[l.size()] = favName;
            l.add(s(R.string.top_option_state, favName, s(fav ? R.string.state_on : R.string.state_off)));
            m.add(fav ? TopView.MARK_ON : TopView.MARK_OFF);
        } else {
            l.add(s(R.string.top_option_state, s(R.string.top_filter_system), Lang.isolate(s(R.string.top_filter_all))));
            m.add(TopView.MARK_NONE);
        }
        v.setSheet(1, s(R.string.top_sort_title), shelf, fav && !mixed ? s(R.string.top_filter_empty) : null,
                l.toArray(new String[0]), marks(m), java.util.Arrays.copyOf(names, l.size()));
    }

    static int[] marks(List<Integer> m) { int[] a = new int[m.size()]; for (int i = 0; i < a.length; i++) a[i] = m.get(i); return a; }

    static void collections(TopView v) {
        v.setSheet(2, s(R.string.top_collections), "", null,
                new String[] { COLL, COLL2, s(R.string.top_collection_new) }, new int[] { -1, -1, -1 }, null);
    }

    static void collection(TopView v) {
        v.setSheet(3 * 1000 + 1, COLL, Resources.HOST.getQuantityString(R.plurals.count_games, 3, TopLang.n(3)), null,
                new String[] { s(R.string.top_collection_rename), s(R.string.top_collection_later), s(R.string.top_collection_delete) }, new int[] { -1, -1, -1 }, null);
    }

    static void delete(TopView v) {
        v.setSheet(4 * 1000 + 1, s(R.string.top_collection_delete_title, Lang.isolate(COLL)), "", s(R.string.top_collection_delete_note),
                new String[] { s(R.string.top_collection_delete), s(R.string.top_cancel) }, new int[] { -1, -1 }, null);
    }

    static void addTo(TopView v, String game) {
        v.setSheet(5 * 1000 + 7, s(R.string.top_collection_add), game, null,
                new String[] { COLL, COLL2, s(R.string.top_collection_new) }, new int[] { TopView.CHECK_ON, TopView.CHECK_OFF, -1 }, null);
    }

    static String when() { return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(TopLang.NOW); }

    static void backup(TopView v) {
        v.setSheet(6, s(R.string.top_option_backup), s(R.string.top_storage_card) + "/roms", s(R.string.top_backup_last, when()),
                new String[] { s(R.string.top_backup_now), s(R.string.top_restore_merge), s(R.string.top_restore_replace) }, new int[] { -1, -1, -1 }, null);
    }

    static void restore(TopView v) {
        v.setSheet(7, s(R.string.top_restore_title), s(R.string.top_restore_made, when()), s(R.string.top_restore_merge_note),
                new String[] { s(R.string.top_restore_do), s(R.string.top_cancel) }, new int[] { -1, -1 }, null);
    }

    static void result(TopView v) {
        v.setSheet(8, s(R.string.top_backup_done), "", s(R.string.top_backup_done_note, "HypnOS-backup.json", s(R.string.top_storage_card) + "/roms"),
                new String[] { s(R.string.top_ok) }, new int[] { -1 }, null);
    }

    /** the rows as HomeActivity.fill gives them now: shelves of games sortable, a collection's tab after the built-in ones */
    static List<TopView.Row> rows(boolean round10) {
        List<TopView.Row> out = TopLang.rows(true, null);
        if (!round10) return out;
        for (TopView.Row r : out) r.sortable = true;
        List<Tile> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) l.add(out.get(2 + i).tiles.get(i));
        TopView.Row c = new TopView.Row(Systems.COLLECTION_TAB + "c1", COLL, true, l);
        c.sortable = true;
        out.add(2, c);
        // (Jump back in sorted by name: the game played last is its third card, R3's)
        out.get(0).resume = 2;
        return out;
    }

    static TopView top(Tokens tk, float fs, boolean round10) {
        TopView v = TopLang.top(tk, fs, true, null);
        v.setData(rows(round10), TopStress.dock(false));
        options(v, round10);
        stack.clear();
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { opened = t; }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) {
                TopView.Page p = TopLang.facts();
                p.collections = round10;
                return p;
            }
            @Override public void pageAction(Tile t, int pill) {
                actedPill = pill;
                if (pill == TopView.PILL_COLL) { addTo(v, t.title); v.showSheet(); }
            }
            @Override public void sheetOpening(int which, TopView.Row row) {
                if (which < 0) return;
                opening = which;
                openingRow = row == null ? null : row.id;
                stack.clear();
                if (which == TopView.SHEET_SORT) sort(v, row.title, row.big, row.big ? 4 : 0, false);
                else options(v, round10);
            }
            @Override public boolean sheetBack() {
                backs++;
                if (stack.isEmpty()) return false;
                stack.remove(stack.size() - 1).run();
                return true;
            }
            @Override public boolean option(int index) {
                optionAt = index;
                // (the options' Collections, as HomeMenus: down a level, B comes back)
                if (index == 2) { stack.add(() -> options(v, round10)); collections(v); }
                return true;
            }
            @Override public boolean resumeRunning() { return running; }
        });
        v.hostLayout(W, H);
        return v;
    }

    static void key(TopView v, int code) { TopLang.key(v, code); }

    /** the view in one of STATES */
    static TopView state(String st, Tokens tk, float fs) {
        TopView v = top(tk, fs, true);
        Preview.settle(v);
        switch (st) {
            case "sort": TopLang.logical(v, L1); TopLang.logical(v, L1); key(v, L3); break;	// (the last system's shelf)
            case "sortmixed": TopLang.logical(v, R1); key(v, L3); break;
            case "options": key(v, START); break;
            case "collections": key(v, START); collections(v); break;
            case "collection": key(v, START); collection(v); break;
            case "delete": key(v, START); delete(v); break;
            case "addto": TopLang.logical(v, R1); TopLang.logical(v, R1); TopLang.logical(v, R1); key(v, X); addTo(v, v.pageTile().title); v.showSheet(); break;
            case "backup": key(v, START); backup(v); break;
            case "restore": key(v, START); restore(v); break;
            case "result": key(v, START); result(v); break;
            case "tab": TopLang.logical(v, R1); TopLang.logical(v, R1); break;
            default: break;
        }
        Preview.settle(v);
        return v;
    }

    // ---- checks --------------------------------------------------------------------------------------------------------
    static void keys() {
        Tokens tk = Preview.tokens(null);
        TopView v = top(tk, 1f, true);
        Preview.settle(v);
        // L3: the shown shelf's sheet, asked of the listener with the shelf it is for
        TopLang.logical(v, R1); TopLang.logical(v, R1); TopLang.logical(v, R1);
        String shelf = v.tabTitle(v.tab());
        key(v, L3);
        check(v.sheetOpen() && opening == TopView.SHEET_SORT && shelf.equals(openingRow), "L3 on a shelf opens its sort sheet (" + opening + ", " + openingRow + ")");
        key(v, DOWN); key(v, A);
        check(optionAt == 1 && v.sheetOpen(), "A on the sheet's second row tells the listener (" + optionAt + "), the sheet stays");
        key(v, L3);
        check(!v.sheetOpen(), "L3 again closes it");
        key(v, L3); key(v, X);
        check(!v.sheetOpen(), "X closes it");
        // B: up a level where the listener has one, else closed
        key(v, START);
        check(v.sheetOpen() && opening == TopView.SHEET_OPTIONS, "Start: the options");
        key(v, DOWN); key(v, DOWN); key(v, A);
        int b0 = backs;
        key(v, B);
        check(v.sheetOpen() && backs == b0 + 1, "B from Collections: back to the options, the sheet open");
        key(v, B);
        check(!v.sheetOpen(), "B from the options closes the sheet");
        // L3 where there is no shelf of games: nothing
        while (v.tab() != v.tabCount() - 1) TopLang.logical(v, R1);
        opening = -9;
        key(v, L3);
        check(!v.sheetOpen() && opening == -9, "L3 on the dock: nothing (" + v.tabTitle(v.tab()) + ")");
        // R3: from any tab, the game played last (Jump back in's resume card, wherever its order put it)
        opened = null;
        key(v, R3);
        check(v.tab() == 0 && v.column() == 2 && opened != null && opened == v.focusedTile(), "R3 from the dock: Jump back in, its resume card, started (tab "
                + v.tab() + ", card " + v.column() + ")");
        v.loaded(true);
        TopLang.logical(v, R1); TopLang.logical(v, R1); TopLang.logical(v, R1);
        key(v, X);
        opened = null;
        key(v, R3);
        check(!v.pageOpen() && v.tab() == 0 && opened != null, "R3 over a game's page: the page closes, the last game starts");
        v.loaded(true);
        key(v, START);
        opened = null;
        key(v, R3);
        check(!v.sheetOpen() && opened != null, "R3 over the options: they close, the last game starts");
        v.loaded(true);
        running = true;
        opened = null;
        TopLang.logical(v, R1);
        key(v, R3);
        check(opened == null && v.tab() == 1, "R3 with a game running: the listener's (back to it), nothing started");
        running = false;
        // Ctrl+S and Ctrl+R: L3's and R3's keys on a keyboard
        check(Input.pad(Input.KEYCODE_S, Input.META_CTRL_ON, false) == L3 && Input.pad(Input.KEYCODE_R, Input.META_CTRL_ON, false) == R3,
                "Ctrl+S is L3, Ctrl+R is R3");
        check(Input.pad(Input.KEYCODE_S, 0, false) == Input.KEYCODE_S, "S alone is a letter (the search's)");
        // the game page's Collections pill: A on it, the collections over the page
        TopLang.logical(v, R1); TopLang.logical(v, R1);
        key(v, X);
        check(v.pillLine().contains(s(R.string.top_collections)) || v.pillLine().contains("[shelf]"), "the page has a Collections pill (" + v.pillLine() + ")");
        for (int i = 0; i < 8; i++) key(v, RIGHT);
        key(v, KeyEvent.KEYCODE_DPAD_LEFT);
        key(v, A);
        check(actedPill == TopView.PILL_COLL && v.sheetOpen() && v.pageOpen(), "A on Collections: the sheet over the page (" + actedPill + ")");
        key(v, B);
        check(!v.sheetOpen() && v.pageOpen(), "B: back to the page");
        // safe mode (Page.collections false): no pill
        TopView old = top(tk, 1f, false);
        Preview.settle(old);
        TopLang.logical(old, R1); TopLang.logical(old, R1);
        key(old, X);
        check(!old.pillLine().contains(s(R.string.top_collections)) && !old.pillLine().contains("[shelf]"), "no Collections pill where it is off (" + old.pillLine() + ")");
        // the foot: L3 and R3 where there is room, after every other hint
        v = top(tk, 1f, true);
        Preview.settle(v);
        TopLang.logical(v, R1);
        String foot = v.hintLine();
        check(foot.contains("L3 " + s(R.string.top_hint_sort)), "the foot on Favourites: L3 (" + foot + ")");
        TopLang.logical(v, L1);
        TopLang.logical(v, L1);
        check(v.hintLine().contains("R3 " + s(R.string.top_hint_last)) && !v.hintLine().contains("L3"), "the foot on the dock: R3, no L3 (" + v.hintLine() + ")");
        TopLang.logical(v, R1);
        check(!v.hintLine().contains("R3"), "... and on Jump back in no R3 (" + v.hintLine() + ")");
        TopView o = top(tk, 1f, false);
        Preview.settle(o);
        TopLang.logical(o, R1);
        check(!o.hintLine().contains("L3"), "a shelf that can't be sorted (safe mode): no L3 (" + o.hintLine() + ")");
        // a collection's tab: its glyph, its name
        v = state("tab", tk, 1f);
        check(v.tabTitle(v.tab()).equals(COLL) && Systems.kind(Systems.COLLECTION_TAB + "c1") == Systems.COLLECTION, "a collection's tab, its kind the shelf glyph's");
    }

    /**
     * a process death (or Home made again for a font size) with the sheet open: L3's sort sheet comes back as itself,
     * on its row; a menu further down (the listener's, not kept) comes back as the options on their first row, never
     * on the row number the other menu had (round 11: it came back as the options on that number)
     */
    static void death() {
        Tokens tk = Preview.tokens(null);
        TopView v = state("sort", tk, 1f);
        key(v, DOWN); key(v, DOWN);
        android.os.Bundle b = new android.os.Bundle();
        v.save(b);
        TopView again = top(tk, 1f, true);
        opening = -9;
        again.restore(b);
        Preview.settle(again);
        check(again.sheetOpen() && opening == TopView.SHEET_SORT && again.sheetChosen() == 2,
                "a process death on L3's sheet: the sort sheet again, on its row (" + opening + ", row " + again.sheetChosen() + ")");
        v = state("collections", tk, 1f);
        key(v, DOWN);
        b = new android.os.Bundle();
        v.save(b);
        again = top(tk, 1f, true);
        again.restore(b);
        Preview.settle(again);
        check(again.sheetOpen() && opening == TopView.SHEET_OPTIONS && again.sheetChosen() == 0,
                "a process death on Collections: the options on their first row, not Collections' row number (row " + again.sheetChosen() + ")");
        v = state("options", tk, 1f);
        key(v, DOWN); key(v, DOWN); key(v, DOWN);
        b = new android.os.Bundle();
        v.save(b);
        again = top(tk, 1f, true);
        again.restore(b);
        Preview.settle(again);
        check(again.sheetOpen() && again.sheetChosen() == 3, "a process death on the options: their row kept (row " + again.sheetChosen() + ")");
    }

    static void a11y() {
        Tokens tk = Preview.tokens(null);
        AccessibilityManager.enabled = true;
        TopView v = state("sort", tk, 1f);
        int radios = 0, radiosOn = 0, switches = 0;
        for (AccessibilityNodeInfo n : NodeCheck.tree(v)) {
            String r = NodeCheck.role(n);
            if (r.equals("RadioButton")) { radios++; if (n.isChecked()) radiosOn++; check(n.isCheckable(), "a radio button is checkable"); }
            if (r.equals("Switch") && NodeCheck.label(n).equals(s(R.string.top_filter_favourites))) switches++;
        }
        check(radios == 4 && radiosOn == 1, "the orders: 4 radio buttons, one chosen (" + radios + ", " + radiosOn + ")");
        check(switches == 1, "Favourites only: a switch TalkBack names by its name alone (" + switches + ")");
        v = state("addto", tk, 1f);
        int boxes = 0, ticked = 0;
        for (AccessibilityNodeInfo n : NodeCheck.tree(v)) if (NodeCheck.role(n).equals("CheckBox") && !NodeCheck.label(n).equals(s(R.string.top_favourite))) {
            boxes++;
            if (n.isChecked()) ticked++;
        }
        check(boxes == 2 && ticked == 1, "a game's collections: 2 check boxes, the one it is in ticked (" + boxes + ", " + ticked + ")");
        v = state("delete", tk, 1f);
        boolean said = false;
        for (AccessibilityNodeInfo n : NodeCheck.tree(v)) {
            CharSequence h = n.getHintText();
            if (h != null && h.toString().contains(s(R.string.top_collection_delete_note))) said = true;
        }
        check(said, "the question's note is read with the sheet");
        for (String st : STATES) {
            List<String> p = NodeCheck.problems("shelves " + st, state(st, tk, 1f));
            check(p.isEmpty(), st + ": TalkBack's tree has no problem " + p);
        }
        AccessibilityManager.enabled = false;
    }

    /** a change of menu: the old words fade out, then the new ones in, over several frames */
    static void swap() {
        Tokens tk = Preview.tokens(null);
        TopView v = state("options", tk, 1f);
        String oldWord = s(R.string.top_option_rescan), newWord = s(R.string.top_collection_new);
        collections(v);
        int both = 0, oldOnly = 0, newOnly = 0, frames = 0;
        for (int f = 0; f < 40; f++) {
            boolean o = false, n = false;
            for (Canvas.Logged l : TopLang.draw(v, null)) if (l.text != null) { o |= l.text.equals(oldWord); n |= l.text.equals(newWord); }
            if (o && n) both++;
            if (o && !n) oldOnly++;
            if (n && !o && f < 30) newOnly++;
            frames++;
        }
        check(both == 0, "a change of menu: never both menus' words at once (" + both + " frames)");
        check(oldOnly >= 2, "... the old words fade out over frames, not cut (" + oldOnly + ")");
        check(newOnly >= 2, "... then the new ones come in (" + newOnly + " of " + frames + ")");
        check(Preview.settles(v), "... and it settles");
    }

    static void one(String loc, Tokens tk, String pal, float fs, String st) {
        String what = loc + " " + pal + " " + st + " at " + fs;
        TopView v = state(st, tk, fs);
        List<Canvas.Logged> log = sheetCovers(v, TopLang.draw(v, new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)));
        TopLang.words(what, log);
        // (the sheet's rows cut at the largest sizes as the options' always were: TalkBack reads them whole)
        String cut = null;
        float[] sb = v.sheetOpen() ? v.sheetBox() : null;
        for (Canvas.Logged l : log) {
            boolean inSheet = sb != null && (Lang.rtl(v.getContext()) ? l.box.getMaxX() <= W - sb[0] + 1 : l.box.getMinX() >= sb[0] - 1);
            if (l.text != null && l.alpha > 0.3f && l.text.endsWith("\u2026") && !inSheet && (l.box.getMaxY() < 64 * Preview.DENSITY || l.box.getMinY() > H - 56 * Preview.DENSITY))
                cut = l.text;
        }
        check(cut == null, what + ": no word cut with an ellipsis (" + cut + ")");
        int flipped = 0;
        for (Canvas.Logged l : log) if (l.flipped && !l.cover) flipped++;
        check(flipped == 0, what + ": nothing drawn back to front (" + flipped + ")");
        if (!st.equals("tab")) check(v.sheetOpen(), what + ": the sheet is open");
    }

    /**
     * the log as the screen shows it: the sheet's panel (a rounded fill the stand-in canvas doesn't log) covers what is
     * under it, and its rows scrolled out of it are clipped (the stand-in logs them where they would be)
     */
    static List<Canvas.Logged> sheetCovers(TopView v, List<Canvas.Logged> log) {
        if (!v.sheetOpen()) return log;
        float[] b = v.sheetBox();
        if (Lang.rtl(v.getContext())) { float l = W - b[2], r = W - b[0]; b[0] = l; b[2] = r; }
        java.awt.geom.Rectangle2D box = new java.awt.geom.Rectangle2D.Float(b[0], b[1], b[2] - b[0], b[3] - b[1]);
        String head = bare(v.sheetHeadShown());
        int at = -1;
        for (int i = 0; i < log.size(); i++) if (log.get(i).text != null && head.equals(bare(log.get(i).text)) && box.contains(log.get(i).box)) at = i;
        if (at < 0) return log;
        List<Canvas.Logged> out = new ArrayList<>(log.subList(0, at));
        out.add(new Canvas.Logged(null, box, true, 1f));
        for (int i = at; i < log.size(); i++) {
            Canvas.Logged l = log.get(i);
            boolean inX = l.box.getMinX() >= b[0] - 1 && l.box.getMaxX() <= b[2] + 1;
            if (l.text != null && inX && !box.contains(l.box)) continue;
            out.add(l);
        }
        return out;
    }

    /** words without the isolates around a name (the canvas logs them as drawn) */
    static String bare(String t) { return t.replaceAll("[\u2066-\u2069]", ""); }

    static void contrast(Tokens tk, String pal) {
        // the radio buttons' and check boxes' rings and fills against the sheet and the chosen row (3:1, not text)
        int off = Draw.mix(tk.onSurface, tk.surfaceContainer, 0.25f);
        check(Draw.contrast(off, tk.surfaceContainer) >= 3f, pal + ": an empty radio ring on the sheet 3:1 (" + Draw.contrast(off, tk.surfaceContainer) + ")");
        check(Draw.contrast(tk.primary, tk.surfaceContainer) >= 3f, pal + ": a chosen mark on the sheet 3:1 (" + Draw.contrast(tk.primary, tk.surfaceContainer) + ")");
        check(Draw.contrast(tk.primary, tk.secondaryContainer) >= 3f, pal + ": a chosen mark on the chosen row 3:1 (" + Draw.contrast(tk.primary, tk.secondaryContainer) + ")");
        check(Draw.contrast(tk.onPrimary, tk.primary) >= 4.5f, pal + ": a check box's tick 4.5:1 (" + Draw.contrast(tk.onPrimary, tk.primary) + ")");
        check(Draw.contrast(tk.onSurface, tk.surfaceContainer) >= 4.5f, pal + ": the note's words on the sheet 4.5:1");
    }

    static void checks() {
        Paint.realMetrics = true;
        Resources.hostLocale("en");
        keys();
        death();
        a11y();
        swap();
        for (int pal = 0; pal < 2; pal++) {
            Tokens tk = Preview.tokens(pal == 0 ? null : Preview.BLUE);
            String p = pal == 0 ? "violet" : "blue";
            for (String loc : LOCALES) {
                Resources.hostLocale(loc);
                for (float fs : new float[] { 1f, 1.3f, 2f }) for (String st : STATES) one(loc, tk, p, fs, st);
            }
            Resources.hostLocale("en");
            contrast(tk, p);
        }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        fails += TopLang.fails;
        passed += TopLang.passed;
        System.out.println("top shelves: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : "") + " (" + STATES.length
                + " states, " + LOCALES.length + " locales, font scales 1 to 2, both palettes)");
        if (fails > 0) System.exit(1);
    }

    /** the sheet changing menus and its selection moving, its height gliding: 0 bytes a frame (control: widths again) */
    static long alloc(boolean control) {
        Paint.realMetrics = false;
        Paint.hostFreshFaces = control;
        Tokens tk = Preview.tokens(null);
        TopView v = top(tk, 1f, true);
        Preview.drawn(v);
        TopLang.logical(v, R1);
        v.onKeyDown(L3, new KeyEvent(KeyEvent.ACTION_DOWN, L3));
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        Canvas none = new Canvas(null, 0, 0);
        long total = 0;
        int frames = 0;
        Runnable[] menus = { () -> collections(v), () -> backup(v), () -> delete(v), () -> sort(v, "Favourites", true, 4, false) };
        for (int pass = 0; pass < 2; pass++) {
            for (Runnable m : menus) {
                m.run();	// (the listener's work, between frames: not counted)
                for (int f = 0; f < 50; f++) {
                    if (f == 20) v.onKeyDown(DOWN, new KeyEvent(KeyEvent.ACTION_DOWN, DOWN));
                    SystemClock.now += Preview.FRAME;
                    long s0 = mx.getThreadAllocatedBytes(id);
                    v.hostDraw(none);
                    long d = mx.getThreadAllocatedBytes(id) - s0;
                    if (pass == 1) { total += Math.max(0, d); frames++; }
                }
            }
        }
        Paint.hostFreshFaces = false;
        if (!control) check(total == 0 && frames > 0, "the sheet's menus changing, onDraw allocates nothing (" + total + " bytes over " + frames + " frames)");
        return total;
    }

    // ---- renders --------------------------------------------------------------------------------------------------------
    static BufferedImage shot(TopView v) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(new Canvas(g, W, H));
        g.dispose();
        return img;
    }

    /** round 9 (before) for the sheet: the options as they were, the shelf with no L3, the page with no Collections */
    static TopView before(String st, Tokens tk) {
        TopView v = top(tk, 1f, false);
        Preview.settle(v);
        switch (st) {
            case "options": case "backup": key(v, START); break;
            case "sort": TopLang.logical(v, L1); TopLang.logical(v, L1); break;
            case "addto": TopLang.logical(v, R1); TopLang.logical(v, R1); key(v, X); break;
            default: break;
        }
        Preview.settle(v);
        return v;
    }

    static void render(String dir) throws Exception {
        new File(dir).mkdirs();
        Paint.realMetrics = true;
        String[][] cases = { { "en", "violet" }, { "en", "blue" }, { "ar", "violet" } };
        for (String[] c : cases) {
            Resources.hostLocale(c[0]);
            Tokens tk = Preview.tokens(c[1].equals("violet") ? null : Preview.BLUE);
            for (String st : STATES) {
                File f = new File(dir, "shelves-" + st + "-" + c[0] + "-" + c[1] + ".png");
                javax.imageio.ImageIO.write(shot(state(st, tk, 1f)), "png", f);
            }
        }
        Resources.hostLocale("en");
        Resources.hostFontScale(1f);
        Tokens tk = Preview.tokens(null);
        String[] rows = { "options", "sort", "addto", "backup" };
        String[] what = { "Start: the options (round 10: Sort and filter, Collections, Backup and restore)", "a system's shelf (round 10: L3, its sort sheet)",
            "a game's page (round 10: its Collections pill, the collections over it)", "the options (round 10: Backup and restore's menu)" };
        int sw = W / 2, sh = H / 2, gap = 24, label = 34, head = 56;
        BufferedImage sheet = new BufferedImage(2 * sw + 3 * gap, head + rows.length * (sh + label + gap) + gap, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x1B1B21));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Before (round 9)", gap, 38);
        g.drawString("After (round 10)", sw + 2 * gap, 38);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
        for (int i = 0; i < rows.length; i++) {
            int y = head + i * (sh + label + gap);
            g.setColor(new Color(0xC9C5D0));
            g.drawString(what[i], gap, y + 22);
            g.drawImage(shot(before(rows[i], tk)), gap, y + label, sw, sh, null);
            g.drawImage(shot(state(rows[i], tk, 1f)), sw + 2 * gap, y + label, sw, sh, null);
        }
        g.dispose();
        File f = new File(dir, "before-after-sheet.png");
        javax.imageio.ImageIO.write(sheet, "png", f);
        System.out.println(f);
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        String mode = a.length > 0 ? a[0] : "checks";
        if (mode.equals("render")) render(a[1]);
        else if (mode.equals("alloc")) {
            alloc(false);
            long seen = alloc(true);
            check(seen > 0, "the control (the widths measured again each frame) is counted: " + seen + " bytes");
            System.out.println("top shelves alloc: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
            if (fails > 0) System.exit(1);
        } else checks();
    }
}
