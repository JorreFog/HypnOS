package org.hypnos.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The top screen's sheet past its options (HomeActivity's own rows): a shelf's sort and filter (L3, or the options'
 * row), the player's collections (the options' row: rename, move, delete) and a game's (its page's Collections
 * pill: tick the ones it is in, or start a new one), and the backup (back up, restore and add, restore and replace,
 * the result). Each is a menu of the sheet (TopView.setSheet): A on a row does what it says and the sheet shows what
 * changed; B goes back up a level (the stack of menus opened from the options), and from the first closes.
 * One per TopView (the top screen's, the TV's). Preferences in "hypnos", read through Prefs.
 */
final class HomeMenus {
    /** the menus (TopView.setSheet's menu numbers; MAIN is the options, HomeActivity's) */
    static final int MAIN = TopView.SHEET_OPTIONS, SORT = 1, COLLECTIONS = 2, COLLECTION = 3, DELETE = 4, ADD_TO = 5, BACKUP = 6,
            RESTORE = 7, RESULT = 8;

    // (weak both ways: the view's listener holds its menus, nothing here keeps a view or its activity once it is let go)
    private static final WeakHashMap<TopView, WeakReference<HomeMenus>> all = new WeakHashMap<>();

    /** the view's menus (made with its listener, which keeps them) */
    static HomeMenus of(Activity a, TopView v) {
        HomeMenus m = of(v);
        if (m == null) { m = new HomeMenus(a, v); all.put(v, new WeakReference<>(m)); }
        return m;
    }

    /** the view's menus, or null (a view no listener was made for) */
    static HomeMenus of(TopView v) {
        WeakReference<HomeMenus> r = all.get(v);
        return r == null ? null : r.get();
    }

    private final Activity a;
    private final TopView v;
    private int menu = MAIN;
    /** the menu's subject: the shelf's tab id (SORT), the collection's id (COLLECTION, DELETE) */
    private String arg;
    /** the game the Collections sheet is for (ADD_TO) */
    private Library.Game game;
    private final Deque<Object[]> stack = new ArrayDeque<>();
    /** each shelf's games as the library has them (before its sort and filter), by tab id: the sort sheet's choices */
    final Map<String, List<Library.Game>> shelves = new HashMap<>();
    // the backup's: the file found, restore by replacing, the result's words
    private Backup.Found found;
    private boolean replace;
    private String resultTitle, resultNote;
    /** what each row of the menu shown does (ROW_*, or an index into a list) */
    private int[] rowIds = new int[0];

    private HomeMenus(Activity a, TopView v) { this.a = a; this.v = v; }

    int menu() { return menu; }

    private SharedPreferences prefs() { return a.getSharedPreferences("hypnos", Context.MODE_PRIVATE); }

    // ---- opening, going down and back up ----------------------------------------------------------------------------------

    /** the sheet opens (TopView.Listener.sheetOpening): which from the start; -1 (the listener opened it): as it is */
    void opening(int which, TopView.Row row) {
        if (which < 0) return;
        // (the options' Sort and filter: the shelf the sheet opened over, if it is one)
        sortShelf = row != null && row.sortable && !row.tiles.isEmpty() ? row.id : null;
        stack.clear();
        if (which == TopView.SHEET_SORT && row != null) { menu = SORT; arg = row.id; }
        else { menu = MAIN; arg = null; }
        show();
    }

    /** the shelf the options opened over (its Sort and filter row), or null: none to sort */
    static String sortShelf;

    /** the options' row: a menu, the options kept to come back to with B */
    void open(int to, String subject) {
        if (to == SORT && subject == null) return;
        go(to, subject);
    }

    /** to another menu, the one shown kept to come back to with B */
    private void go(int to, String subject) {
        stack.push(new Object[] { menu, arg });
        menu = to;
        arg = subject;
        show();
    }

    /** B: up a level; false: this was the first, the sheet closes */
    boolean back() {
        if (stack.isEmpty()) return false;
        Object[] s = stack.pop();
        menu = (Integer) s[0];
        arg = (String) s[1];
        show();
        return true;
    }

    /** a game's page's Collections: the sheet over the page with the collections it is in */
    void addTo(Library.Game g) {
        stack.clear();
        game = g;
        menu = ADD_TO;
        arg = null;
        show();
        v.showSheet();
    }

    /** the sheet closed (a row that did what it said): the options next time */
    private void done() {
        stack.clear();
        menu = MAIN;
        v.hideSheet();
    }

    // ---- what each menu shows --------------------------------------------------------------------------------------

    private static final int ROW_NAME = 0, ROW_RECENT = 1, ROW_MOST = 2, ROW_ADDED = 3, ROW_SYSTEM = 4, ROW_FAVOURITES = 10, ROW_SHOW = 11,
            ROW_NEW = 20, ROW_RENAME = 21, ROW_EARLIER = 22, ROW_LATER = 23, ROW_DELETE = 24, ROW_CANCEL = 25, ROW_BACK_UP = 30,
            ROW_MERGE = 31, ROW_REPLACE = 32, ROW_RESTORE = 33, ROW_OK = 34;
    private static final int[] SORT_WORDS = { R.string.top_sort_name, R.string.top_sort_recent, R.string.top_sort_most, R.string.top_sort_added,
            R.string.top_sort_system };

    private final List<String> labels = new ArrayList<>(), names = new ArrayList<>();
    private final List<Integer> marks = new ArrayList<>(), ids = new ArrayList<>();

    private void row(int id, String label, int mark, String name) { ids.add(id); labels.add(label); marks.add(mark); names.add(name); }

    /** the menu shown now, given to the view again (a value changed, the language, the library read again) */
    void show() {
        if (menu == MAIN) { HomeActivity.mainOptions(a, v); return; }
        labels.clear(); names.clear(); marks.clear(); ids.clear();
        String title = null, sub = "", note = null;
        Shelves coll = collections();
        switch (menu) {
            case SORT: {
                TopView.Row r = shownRow(arg);
                List<Library.Game> games = shelves.get(arg);
                if (games == null) games = new ArrayList<>();
                Shelf.Choice c = choice(arg);
                boolean mixed = Shelf.mixed(games);
                title = a.getString(R.string.top_sort_title);
                sub = r != null ? r.title : "";
                for (int k = Shelf.NAME; k <= Shelf.SYSTEM; k++) {
                    if (!Shelf.offers(mixed, k)) continue;
                    row(k, a.getString(SORT_WORDS[k]), c.sort == k ? TopView.RADIO_ON : TopView.RADIO_OFF, null);
                }
                if (!Systems.FAVOURITES.equals(arg)) {
                    String fav = a.getString(R.string.top_filter_favourites);
                    row(ROW_FAVOURITES, a.getString(R.string.top_option_state, fav, a.getString(c.favourites ? R.string.state_on : R.string.state_off)),
                            c.favourites ? TopView.MARK_ON : TopView.MARK_OFF, fav);
                    // (on, but none of the shelf's games is a favourite: they are all shown, and the sheet says why)
                    if (c.favourites && noFavourite(games)) note = a.getString(R.string.top_filter_empty);
                }
                if (mixed) {
                    String shown = a.getString(R.string.top_filter_all);
                    for (Library.Sys s : Shelf.systems(games)) if (s.id.equals(c.system)) shown = s.name;
                    row(ROW_SHOW, a.getString(R.string.top_option_state, a.getString(R.string.top_filter_system), Lang.isolate(shown)), TopView.MARK_NONE, null);
                }
                break;
            }
            case COLLECTIONS: {
                title = a.getString(R.string.top_collections);
                for (int i = 0; i < coll.list.size(); i++) row(i, coll.list.get(i).name, TopView.MARK_NONE, null);
                row(ROW_NEW, a.getString(R.string.top_collection_new), TopView.MARK_NONE, null);
                if (coll.list.isEmpty()) note = a.getString(R.string.top_collections_none);
                break;
            }
            case COLLECTION: {
                Shelves.Coll c = coll.byId(arg);
                if (c == null) { back(); return; }
                title = c.name;
                sub = a.getResources().getQuantityString(R.plurals.count_games, c.games.size(), Lang.number(a, c.games.size()));
                row(ROW_RENAME, a.getString(R.string.top_collection_rename), TopView.MARK_NONE, null);
                if (coll.list.indexOf(c) > 0) row(ROW_EARLIER, a.getString(R.string.top_collection_earlier), TopView.MARK_NONE, null);
                if (coll.list.indexOf(c) < coll.list.size() - 1) row(ROW_LATER, a.getString(R.string.top_collection_later), TopView.MARK_NONE, null);
                row(ROW_DELETE, a.getString(R.string.top_collection_delete), TopView.MARK_NONE, null);
                break;
            }
            case DELETE: {
                Shelves.Coll c = coll.byId(arg);
                if (c == null) { back(); return; }
                title = a.getString(R.string.top_collection_delete_title, Lang.isolate(c.name));
                note = a.getString(R.string.top_collection_delete_note);
                row(ROW_DELETE, a.getString(R.string.top_collection_delete), TopView.MARK_NONE, null);
                row(ROW_CANCEL, a.getString(R.string.top_cancel), TopView.MARK_NONE, null);
                break;
            }
            case ADD_TO: {
                title = a.getString(R.string.top_collection_add);
                sub = game == null ? "" : game.title;
                String key = game == null ? "" : GamePage.key(game);
                for (int i = 0; i < coll.list.size(); i++) {
                    Shelves.Coll c = coll.list.get(i);
                    row(i, c.name, c.games.contains(key) ? TopView.CHECK_ON : TopView.CHECK_OFF, null);
                }
                row(ROW_NEW, a.getString(R.string.top_collection_new), TopView.MARK_NONE, null);
                if (coll.list.isEmpty()) note = a.getString(R.string.top_collection_none);
                break;
            }
            case BACKUP: {
                title = a.getString(R.string.top_option_backup);
                List<File> where = Backup.folders();
                sub = where.isEmpty() ? "" : Backup.label(a, where.get(0));
                long at = Prefs.number(prefs(), Backup.PREF_AT, 0);
                if (at > 0) note = a.getString(R.string.top_backup_last, Backup.when(a, at));
                row(ROW_BACK_UP, a.getString(R.string.top_backup_now), TopView.MARK_NONE, null);
                // (safe mode: no restore, a backup's settings may be what crashed; backing up is what safe mode is for)
                if (!Safe.on) {
                    row(ROW_MERGE, a.getString(R.string.top_restore_merge), TopView.MARK_NONE, null);
                    row(ROW_REPLACE, a.getString(R.string.top_restore_replace), TopView.MARK_NONE, null);
                }
                break;
            }
            case RESTORE: {
                title = a.getString(R.string.top_restore_title);
                sub = found == null ? "" : a.getString(R.string.top_restore_made, Backup.when(a, found.made));
                note = a.getString(replace ? R.string.top_restore_replace_note : R.string.top_restore_merge_note);
                row(ROW_RESTORE, a.getString(R.string.top_restore_do), TopView.MARK_NONE, null);
                row(ROW_CANCEL, a.getString(R.string.top_cancel), TopView.MARK_NONE, null);
                break;
            }
            case RESULT: {
                title = resultTitle;
                note = resultNote;
                row(ROW_OK, a.getString(R.string.top_ok), TopView.MARK_NONE, null);
                break;
            }
            default: menu = MAIN; HomeActivity.mainOptions(a, v); return;
        }
        rowIds = new int[ids.size()];
        int[] mk = new int[ids.size()];
        for (int i = 0; i < rowIds.length; i++) { rowIds[i] = ids.get(i); mk[i] = marks.get(i); }
        // (one menu number per subject: another collection's menu, or the same menu for another game, crossfades)
        int number = menu * 1000 + (arg == null ? 0 : Math.floorMod(arg.hashCode(), 997)) + (menu == ADD_TO && game != null ? Math.floorMod(GamePage.key(game).hashCode(), 997) : 0);
        v.setSheet(number, title, sub, note, labels.toArray(new String[0]), mk, names.toArray(new String[0]));
    }

    private static TopView.Row shownRowOf(TopView v, String id) { return v.tabById(id); }
    private TopView.Row shownRow(String id) { return shownRowOf(v, id); }

    // ---- what A does --------------------------------------------------------------------------------------------------

    /** A on row index of the menu shown (not MAIN's: HomeActivity's); true: the sheet stays open */
    boolean option(int index) {
        if (index < 0 || index >= rowIds.length) return true;
        // (a backup or a restore on its way: a second press waits for it)
        if (Backup.busy) return true;
        int id = rowIds[index];
        switch (menu) {
            case SORT: return sort(id);
            case COLLECTIONS: {
                Shelves s = collections();
                if (id == ROW_NEW) {
                    Shelves.Coll c = s.add(a.getString(R.string.top_collection_named, Lang.number(a, s.list.size() + 1)));
                    if (c != null) { save(s); go(COLLECTION, c.id); }
                    return true;
                }
                if (id >= 0 && id < s.list.size()) go(COLLECTION, s.list.get(id).id);
                return true;
            }
            case COLLECTION: {
                Shelves s = collections();
                Shelves.Coll c = s.byId(arg);
                if (c == null) { back(); return true; }
                if (id == ROW_RENAME) { rename(c.id); return true; }
                if (id == ROW_EARLIER || id == ROW_LATER) { if (s.move(c, id == ROW_EARLIER ? -1 : 1)) { save(s); refill(); } show(); return true; }
                if (id == ROW_DELETE) go(DELETE, c.id);
                return true;
            }
            case DELETE: {
                if (id == ROW_DELETE) {
                    Shelves s = collections();
                    Shelves.Coll c = s.byId(arg);
                    if (c != null) { s.delete(c); save(s); prefs().edit().remove(Shelf.pref(c.tab())).apply(); refill(); }
                    // (back past the deleted collection's own menu, to the list)
                    stack.poll();
                    menu = COLLECTIONS;
                    arg = null;
                    show();
                    return true;
                }
                if (!back()) done();
                return true;
            }
            case ADD_TO: {
                if (game == null) return true;
                Shelves s = collections();
                String key = GamePage.key(game);
                if (id == ROW_NEW) {
                    Shelves.Coll c = s.add(a.getString(R.string.top_collection_named, Lang.number(a, s.list.size() + 1)));
                    if (c != null) Shelves.toggle(c, key);
                } else if (id >= 0 && id < s.list.size()) Shelves.toggle(s.list.get(id), key);
                save(s);
                refill();
                show();
                return true;
            }
            case BACKUP: {
                if (id == ROW_BACK_UP) {
                    Backup.backUp(a, f -> {
                        if (f != null) result(R.string.top_backup_done, a.getString(R.string.top_backup_done_note, BackupFormat.FILE, Backup.label(a, f.getParentFile())));
                        else result(R.string.top_backup_failed, a.getString(R.string.top_backup_failed_note));
                    });
                    return true;
                }
                if (id == ROW_MERGE || id == ROW_REPLACE) {
                    replace = id == ROW_REPLACE;
                    Backup.find(f -> {
                        found = f;
                        if (f.problem == Backup.Found.NONE) result(R.string.top_restore_none, a.getString(R.string.top_restore_none_note, BackupFormat.FILE));
                        else if (f.problem == BackupFormat.NEWER) result(R.string.top_restore_newer, a.getString(R.string.top_restore_newer_note));
                        else if (f.problem != BackupFormat.OK) result(R.string.top_restore_bad, a.getString(R.string.top_restore_bad_note));
                        else if (menu == BACKUP) go(RESTORE, null);
                    });
                }
                return true;
            }
            case RESTORE: {
                if (id == ROW_RESTORE && found != null) {
                    Backup.restore(a, found, replace, ok -> {
                        // (what was restored, shown: the library's play times read again, the tabs, the options, the bottom screen)
                        Core.reload();
                        refill();
                        if (BottomActivity.current != null) BottomActivity.current.games();
                        // (an area that couldn't take its part, another app's not there or refusing: said, calmly)
                        result(R.string.top_restore_done, a.getString(ok ? R.string.top_restore_done_note : R.string.top_restore_part_note));
                    });
                    return true;
                }
                if (!back()) done();
                return true;
            }
            case RESULT:
                done();
                return false;
            default:
                return true;
        }
    }

    /** a backup's outcome, as the sheet's next menu (B from it: the backup's) */
    private void result(int title, String note) {
        resultTitle = a.getString(title);
        resultNote = note;
        // (only if the sheet is still on the backup: a player who left meanwhile is not sent back to it)
        if (menu == BACKUP) go(RESULT, null);
        else if (menu == RESTORE) {
            // (in the question's place: B from the result is the backup's menu, never the question again)
            menu = RESULT;
            arg = null;
            show();
        }
    }

    // ---- the sort and filter ---------------------------------------------------------------------------------------

    /** the shelf's choice now */
    Shelf.Choice choice(String shelf) { return Shelf.parse(shelf, Prefs.string(prefs(), Shelf.pref(shelf), null)); }

    private boolean noFavourite(List<Library.Game> games) {
        java.util.Set<String> fav = HomeActivity.favourites(a);
        for (Library.Game g : games) if (fav.contains(GamePage.key(g))) return false;
        return true;
    }

    private boolean sort(int id) {
        Shelf.Choice c = choice(arg);
        if (id >= Shelf.NAME && id <= Shelf.SYSTEM) c.sort = id;
        else if (id == ROW_FAVOURITES) c.favourites = !c.favourites;
        else if (id == ROW_SHOW) {
            // (the next system of the shelf, then all again)
            List<Library.Sys> sys = Shelf.systems(shelves.getOrDefault(arg, new ArrayList<>()));
            int at = -1;
            for (int i = 0; i < sys.size(); i++) if (sys.get(i).id.equals(c.system)) at = i;
            c.system = at + 1 < sys.size() ? sys.get(at + 1).id : null;
        }
        String value = Shelf.format(arg, c);
        SharedPreferences.Editor e = prefs().edit();
        if (value == null) e.remove(Shelf.pref(arg)); else e.putString(Shelf.pref(arg), value);
        e.apply();
        refill();
        show();
        return true;
    }

    // ---- collections ------------------------------------------------------------------------------------------------

    Shelves collections() { return Shelves.parse(Prefs.string(prefs(), Shelves.PREF, null)); }

    private void save(Shelves s) { prefs().edit().putString(Shelves.PREF, s.write()).apply(); }

    /** the tabs again (the screen this is on), and the bottom screen's games */
    private void refill() {
        HomeActivity.fill(a, v);
        if (a instanceof HomeActivity && BottomActivity.current != null) BottomActivity.current.games();
    }

    /** the rename window: the name typed (40 characters at most) on the screen's keyboard, a pad's or a real one */
    private void rename(String id) {
        Shelves.Coll c = collections().byId(id);
        if (c == null) return;
        try {
            final EditText field = new EditText(a);
            field.setSingleLine(true);
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(40) });
            field.setText(c.name);
            field.setSelection(field.getText().length());
            new AlertDialog.Builder(a)
                    .setTitle(R.string.top_collection_rename_title)
                    .setView(field)
                    .setPositiveButton(R.string.top_save, (d, w) -> {
                        Shelves s = collections();
                        Shelves.Coll now = s.byId(id);
                        if (now != null && s.rename(now, field.getText().toString())) { save(s); refill(); }
                        show();
                    })
                    .setNegativeButton(R.string.top_cancel, null)
                    .show();
        } catch (RuntimeException e) {
            // (no window for it: the name stays; logged, never the launcher's end)
            Log.w(Core.TAG, "the rename window didn't open", e);
        }
    }
}
