package org.hypnos.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HOME, on display 0 (the top screen): TopView with the games. It also starts the bottom screen's activity on display
 * 1 (which the system starts by itself too, as SECONDARY_HOME). The Home intent while this is already in front with a
 * game behind it takes the player back to the game.
 */
public class HomeActivity extends Activity {
    static HomeActivity current;
    private boolean stopped = true;
    private TopView view;
    private TopView.Listener listener;
    private final Runnable libraryChanged = this::fill, statusChanged = this::status;
    /** what the view was made for: a change of any (font size, display size, dark theme) makes it again, in place */
    private float madeScale, madeDensity;
    private int madeNight;

    @Override
    protected void onCreate(Bundle b) {
        long t0 = SystemClock.uptimeMillis();
        super.onCreate(b);
        Core.start(this);
        Core.paletteAgain(this);
        makeView();
        immersive(this);
        motionScale();
        if (firstAppearance(this)) { view.enterWait(); afterBootAnimation(view::enterPlay); }
        // (the process was ended in the background and is back: the tab, the focus, the page or the sheet as they were;
        // applied once the library has the tab: TopView.restore)
        view.restore(b != null ? b.getBundle(STATE) : kept(this));
        fill();
        Core.listen(libraryChanged);
        Apps.setListener(HomeActivity::appsChanged);
        startBottom();
        askFilesAccess();
        // (the main thread's share of making Home: perf.md, startup)
        Log.i(Core.TAG, "Home made in " + (SystemClock.uptimeMillis() - t0) + " ms on the main thread");
    }

    // ---- motion -----------------------------------------------------------------------------------------------------

    /** the springs follow Developer options' animator duration scale (0: nothing animates), read when shown */
    static void motionScale() { Spring.durationScale = ValueAnimator.getDurationScale(); }

    private static final Set<String> appeared = new HashSet<>();

    /**
     * True once per screen kind ("top", "bottom", "tv") in the process's life: the entrance is for the launcher's
     * first appearance after the process starts (after a boot, or a restart), never for coming back Home.
     */
    static boolean firstAppearance(Activity a) {
        return appeared.add(a.getClass().getSimpleName() + (a instanceof HomeActivity ? "" : a.getDisplay() == null ? "" : a.getDisplay().getDisplayId()));
    }

    private static final List<Runnable> afterBoot = new ArrayList<>();
    private static long bootWaitFrom;

    /**
     * r once the boot animation is gone: at a boot the launcher's first window is drawn (black, Entrance waiting)
     * under the boot animation, which only then is told to end; it fades to black over 133 ms and its service stops.
     * Read from system properties (service.bootanim.completed set when it has ended; init.svc.bootanim "stopped";
     * after sys.boot_completed, nothing to wait for), polled every 50 ms, for 8 s at most. Unreadable (a sideloaded
     * copy without the platform signature): at once.
     */
    static void afterBootAnimation(Runnable r) {
        afterBoot.add(r);
        if (afterBoot.size() > 1) return;	// (already waiting)
        bootWaitFrom = SystemClock.uptimeMillis();
        Core.ui.post(bootPoll);
    }

    private static final Runnable bootPoll = new Runnable() {
        @Override public void run() {
            if (!bootAnimationGone() && SystemClock.uptimeMillis() - bootWaitFrom < 8000) { Core.ui.postDelayed(this, 50); return; }
            List<Runnable> l = new ArrayList<>(afterBoot);
            afterBoot.clear();
            for (Runnable x : l) x.run();
        }
    };

    private static boolean bootAnimationGone() {
        try {
            java.lang.reflect.Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class);
            if ("1".equals(get.invoke(null, "service.bootanim.completed", ""))) return true;
            String svc = (String) get.invoke(null, "init.svc.bootanim", "");
            if ("running".equals(svc)) return false;
            if ("stopped".equals(svc)) return true;
            // (the service's state unreadable: the animation is gone once the boot has completed)
            return "1".equals(get.invoke(null, "sys.boot_completed", ""));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }

    static void immersive(Activity a) {
        a.getWindow().setDecorFitsSystemWindows(false);
        WindowInsetsController c = a.getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    /** what pressing a tile on a TopView does: games and apps start on the display the view is on */
    static TopView.Listener listener(Activity a, TopView v) {
        return new TopView.Listener() {
            private long lastLeds;
            private Tile lights;	// (the tile the stick lights are to show, sent at most every 250 ms)
            private final Runnable lightsLater = this::lights;
            private boolean gone;	// (its view was let go: nothing more is posted for it, a late picture is dropped)
            @Override public void gone() { gone = true; want = null; Core.ui.removeCallbacks(load); Core.ui.removeCallbacks(lightsLater); }
            // the hero's backdrop: the focused game's screenshot, asked for once the focus has rested
            private Tile want;
            private File shown;	// (the game whose screenshot is up: a reload's new tile for it decodes nothing again)
            private final Runnable load = () -> {
                if (gone) return;
                final Tile t = want;
                if (!backdrops || t == null || !(t.payload instanceof Library.Game)) { shown = null; v.setBackdrop(null); return; }
                final File game = ((Library.Game) t.payload).file;
                if (game.equals(shown)) return;	// (the same game after a reload: no decode, no crossfade to itself)
                float dp = a.getResources().getDisplayMetrics().density;
                Art.backdrop((Library.Game) t.payload, v.getWidth(), (int) (TopView.BACKDROP_H * dp), b -> {
                    if (want == t) { shown = game; v.setBackdrop(b); }
                    else if (b != null) b.recycle();	// (the focus moved on while it was decoded)
                });
            };
            private void lights() {
                Tile t = lights;
                // (safe mode: no stick lights, hwd's requests are an extra)
                if (t == null || t.average == 0 || Safe.on) return;
                lastLeds = SystemClock.uptimeMillis();
                Hwd.latest("LEDS SCREEN " + String.format(java.util.Locale.ROOT, "%06x", t.average & 0xffffff));	// (a command: never the locale's digits)
            }
            @Override public void open(Tile t, int row) {
                // (a start already on its way: this press waits for it to be decided; the indicator shows one card)
                if (Games.starting()) return;
                int display = a.getDisplay() != null ? a.getDisplay().getDisplayId() : Display.DEFAULT_DISPLAY;
                // the loading indicator on the card from now until the launcher is hidden (onStop) or it fails; the
                // start itself is on a thread (Games.starts), its outcome back here
                v.launching(t);
                java.util.function.Consumer<String> done = failed -> {
                    if (failed == null) return;
                    // (why, on the hero for 5 s: an error chip, and "Set up" where there is a way)
                    v.loaded(true);
                    setupWay = Games.setup;
                    v.failed(Games.chip != null ? Games.chip : a.getString(R.string.top_error_start), setupWay != null);
                };
                if (t.payload instanceof Library.Game) Games.launch(a, (Library.Game) t.payload, display, done);
                else if (t.payload instanceof Apps.Entry) Games.app(a, (Apps.Entry) t.payload, display, done);
                else v.loaded(true);
            }
            // the cards holding a cover, bounded in bytes (Covers): a library's size never sets the memory used
            private final Covers held = covers(a, v, () -> shown = null);
            // (the cards near the view as last reported: Art's worker skips a cover whose card the view has left)
            private final Covers.Near near = new Covers.Near();
            @Override public void showing(TopView.Row row, int first, int last) {
                float dp = a.getResources().getDisplayMetrics().density;
                // (box art decoded for the focused tile, the largest it is drawn: the carousel grows any tile to it)
                int w = (int) (Tokens.TILE_FOCUSED * dp), h = w;
                last = Math.min(last, row.tiles.size() - 1);
                near.set(row, first, last);
                held.begin();
                // (the focused card's cover first, then outward: the screen's before the margins')
                for (int k : Covers.order(first, last, v.focusIndex())) {
                    Tile t = row.tiles.get(k);
                    if (!(t.payload instanceof Library.Game)) continue;
                    File cover = ((Library.Game) t.payload).cover;
                    if (cover == null) continue;
                    held.near(t);
                    final int at = k;
                    if (t.image == null) Art.cover(t, cover, w, h, held::holds, () -> near.near(row, at), () -> { held.bound(); v.invalidate(); });
                }
                held.bound();
            }
            @Override public void focused(Tile t) {
                if (gone) return;
                want = t;
                Core.ui.removeCallbacks(load);
                Core.ui.postDelayed(load, Tokens.BACKDROP_DELAY_MS);
                // the stick lights in mode "screen": the focused picture's colour, at most 4 times a second, and the
                // last one always (a move within 250 ms of the one before is sent when the 250 ms are up)
                lights = t;
                Core.ui.removeCallbacks(lightsLater);
                long wait = lastLeds + 250 - SystemClock.uptimeMillis();
                if (wait > 0) Core.ui.postDelayed(lightsLater, wait);
                else lights();
            }
            @Override public void favourite(Tile t) {
                if (!(t.payload instanceof Library.Game)) return;
                Library.Game g = (Library.Game) t.payload;
                Set<String> f = favourites(a);
                String key = g.sys.id + "/" + g.rel;
                if (!f.remove(key)) f.add(key);
                a.getSharedPreferences("hypnos", MODE_PRIVATE).edit().putStringSet("favourites", f).apply();
                // (the tabs made again: the game is in Favourites or out of it, and its star is on each of its tiles)
                fill(a, v);
            }
            @Override public void rescan() {
                // (the empty panel's pill: "Allow" with no access to the storage yet, else read the games again)
                if (Core.emptyWhy() == TopView.EMPTY_NO_ACCESS) allFilesPage(a);
                else Core.reload();
            }
            @Override public void setup() {
                Intent i = setupWay;
                setupWay = null;
                if (i == null) return;
                try { a.startActivity(i, Games.on(a.getDisplay() != null ? a.getDisplay().getDisplayId() : Display.DEFAULT_DISPLAY).toBundle()); }
                catch (RuntimeException e) { Log.w(Core.TAG, "set-up page", e); }
            }
            @Override public TopView.Page page(Tile t) { return t.payload instanceof Library.Game ? GamePage.facts(a, v, (Library.Game) t.payload) : null; }
            @Override public void pageCover(Tile t, int w, int h) {
                if (t.payload instanceof Library.Game) Art.page(((Library.Game) t.payload).cover, w, h, b -> v.setPageCover(t, b));
            }
            // the sheet's menus past the options (HomeMenus): sort and filter, collections, the backup
            private final HomeMenus menus = HomeMenus.of(a, v);
            @Override public void sheetOpening(int which, TopView.Row row) { menus.opening(which, row); }
            @Override public boolean sheetBack() { return menus.back(); }
            @Override public boolean resumeRunning() {
                // (R3 with a game running: back to it, as Home's own press does; else the view starts the last one)
                if (!Games.running()) return false;
                Games.backToGame(a);
                return true;
            }
            @Override public void pageAction(Tile t, int pill) {
                if (!(t.payload instanceof Library.Game)) return;
                Library.Game g = (Library.Game) t.payload;
                if (pill == TopView.PILL_COLL) { menus.addTo(g); return; }
                if (pill == TopView.PILL_HIDE) {
                    GamePage.hide(a, g, true);
                    fill(a, v);
                    setOptions(a, v);
                    if (BottomActivity.current != null) BottomActivity.current.games();
                }
                else if (pill == TopView.PILL_PERF) GamePage.nextPerf(a, v, g);
                else if (pill == TopView.PILL_EMU) GamePage.nextEmulator(a, v, g);
            }
            @Override public boolean option(int index) {
                if (menus.menu() != HomeMenus.MAIN) return menus.option(index);
                // (by what the row is, not its place: a row added to the sheet moves no other row's meaning)
                int[] ids = optionIds(a);
                int row = index >= 0 && index < ids.length ? ids[index] : OPTION_ANDROID;
                if (row == OPTION_SAFE) { restartNormally(a); return false; }
                if (row == OPTION_RESCAN) { Core.reload(); return false; }
                if (row == OPTION_SHOW_HIDDEN) {
                    GamePage.unhideAll(a);
                    fill(a, v);
                    if (BottomActivity.current != null) BottomActivity.current.games();
                    setOptions(a, v);
                    return false;
                }
                if (row == OPTION_BACKDROPS) {
                    SharedPreferences p = a.getSharedPreferences("hypnos", MODE_PRIVATE);
                    p.edit().putBoolean("backdrop", !Prefs.bool(p, "backdrop", true)).apply();
                    fill(a, v);
                    setOptions(a, v);
                    focused(v.focusedTile());
                    return true;
                }
                if (row == OPTION_CARE) {
                    // screen care on or off (kept across reboots); off: the chrome back in place, no dim
                    SharedPreferences p = a.getSharedPreferences("hypnos", MODE_PRIVATE);
                    p.edit().putBoolean(Care.PREF, !careOn(a)).apply();
                    setOptions(a, v);
                    if (!careOn(a)) v.careOff();
                    else if (a instanceof HomeActivity) ((HomeActivity) a).careStart();
                    return true;
                }
                if (row == OPTION_HUB) { HubBridge.open(a); return false; } // (HypnOS settings: ThorMenu's hub, on the bottom screen)
                if (row == OPTION_SORT) { menus.open(HomeMenus.SORT, HomeMenus.sortShelf); return true; }
                if (row == OPTION_COLLECTIONS) { menus.open(HomeMenus.COLLECTIONS, null); return true; }
                if (row == OPTION_BACKUP) { menus.open(HomeMenus.BACKUP, null); return true; }
                try {
                    a.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    Log.w(Core.TAG, "the system's settings didn't open", e);
                }
                return false;
            }
        };
    }

    /** a game started from the bottom screen's search: a failure is said on this screen's hero */
    java.util.function.Consumer<String> startedFromBelow() {
        return failed -> {
            if (failed == null) return;
            setupWay = Games.setup;
            view.failed(Games.chip != null ? Games.chip : getString(R.string.top_error_start), setupWay != null);
        };
    }

    /** the way to set up the emulator of the last failed start (its store page), for the hero's "Set up" */
    static Intent setupWay;

    /** the options sheet's rows, by what they are (optionIds) */
    static final int OPTION_RESCAN = 0, OPTION_BACKDROPS = 1, OPTION_SHOW_HIDDEN = 2, OPTION_HUB = 3, OPTION_ANDROID = 4, OPTION_CARE = 5,
            OPTION_SAFE = 6, OPTION_SORT = 7, OPTION_COLLECTIONS = 8, OPTION_BACKUP = 9;

    /** the options sheet's rows (Start on the top screen), what each is: Listener.option reads a row by it */
    static int[] optionIds(Context c) {
        boolean hidden = !GamePage.hidden(c).isEmpty();
        // (Sort and filter: the shown shelf's, where it is one; Collections; Backup and restore: always, a backup is
        // what safe mode is for. Safe mode: no sort and no collections, the player's own shelves are an extra)
        boolean sort = !Safe.on && HomeMenus.sortShelf != null;
        List<Integer> l = new ArrayList<>(Arrays.asList(OPTION_RESCAN));
        if (sort) l.add(OPTION_SORT);
        if (!Safe.on) l.add(OPTION_COLLECTIONS);
        l.addAll(Arrays.asList(OPTION_BACKDROPS, OPTION_CARE));
        if (hidden) l.add(OPTION_SHOW_HIDDEN);
        l.addAll(Arrays.asList(OPTION_BACKUP, OPTION_HUB, OPTION_ANDROID));
        int[] ids = new int[l.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = l.get(i);
        // (safe mode (Safe): "Restart normally" first, the way out the notice names)
        if (!Safe.on) return ids;
        int[] safe = new int[ids.length + 1];
        safe[0] = OPTION_SAFE;
        System.arraycopy(ids, 0, safe, 1, ids.length);
        return safe;
    }

    /**
     * the options sheet's rows in the person's language (res/values: top_option_*). "Show hidden games (n)" only while
     * games are hidden (a game page's Hide): A on it shows them all again.
     */
    static String[] options(Context c) {
        int[] ids = optionIds(c);
        String[] l = new String[ids.length];
        for (int i = 0; i < ids.length; i++) l[i] = option(c, ids[i]);
        return l;
    }

    private static boolean backdropsOn(Context c) { return Prefs.bool(c.getSharedPreferences("hypnos", MODE_PRIVATE), "backdrop", true); }

    private static String option(Context c, int id) {
        switch (id) {
            case OPTION_RESCAN: return c.getString(R.string.top_option_rescan);
            case OPTION_BACKDROPS: return c.getString(R.string.top_option_state, c.getString(R.string.top_option_backdrops),
                    c.getString(backdropsOn(c) ? R.string.state_on : R.string.state_off));
            case OPTION_CARE: return c.getString(R.string.top_option_state, c.getString(R.string.top_option_screen_care),
                    c.getString(careOn(c) ? R.string.state_on : R.string.state_off));
            case OPTION_SHOW_HIDDEN: {
                int n = GamePage.hidden(c).size();
                return c.getResources().getQuantityString(R.plurals.top_option_show_hidden, n, Lang.number(c, n));
            }
            case OPTION_HUB: return c.getString(R.string.top_option_hub, c.getString(R.string.product_name));
            case OPTION_SAFE: return c.getString(R.string.safe_mode_restart);
            case OPTION_SORT: return c.getString(R.string.top_sort_title);
            case OPTION_COLLECTIONS: return c.getString(R.string.top_collections);
            case OPTION_BACKUP: return c.getString(R.string.top_option_backup);
            default: return c.getString(R.string.top_option_android);
        }
    }

    /** the options to a top screen: the rows, which is a switch (Game backdrops) and its name for TalkBack */
    static void setOptions(Context c, TopView v) {
        int[] ids = optionIds(c), switches = new int[ids.length];
        String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            switches[i] = ids[i] == OPTION_BACKDROPS ? (backdropsOn(c) ? 1 : 0) : ids[i] == OPTION_CARE ? (careOn(c) ? 1 : 0) : -1;
            if (ids[i] == OPTION_BACKDROPS) names[i] = c.getString(R.string.top_option_backdrops);
            if (ids[i] == OPTION_CARE) names[i] = c.getString(R.string.top_option_screen_care);
        }
        v.setOptions(options(c), switches, names);
    }

    /** the options, the sheet's first menu (HomeMenus.MAIN) */
    static void mainOptions(Context c, TopView v) { setOptions(c, v); }

    /** the favourite games (Y on a game), as "<system>/<file under its folder>": a copy, to change and store */
    static Set<String> favourites(Context c) {
        return Prefs.set(c.getSharedPreferences("hypnos", MODE_PRIVATE), "favourites");
    }

    // (static: the process-wide listener must not keep this activity once a new one replaced it)
    private static void appsChanged() {
        refresh();
        if (BottomActivity.current != null) BottomActivity.current.appsChanged();
        if (BottomActivity.onTv != null) BottomActivity.onTv.appsChanged();
    }

    /** the rows: the games played last, then each system with games; the dock: the pinned apps */
    private void fill() { fill(this, view); }

    /** the dock or the library changed outside this activity (a pin from the bottom screen) */
    static void refresh() { if (current != null) current.fill(); }

    /**
     * a backup restored (Home's options, or HypnOS settings through HubBridge): what it changed, shown. The library
     * read again (its play times), the tabs and the sheet's rows, screen care as the restore set it, the bottom
     * screen's games.
     */
    static void restored() {
        Core.reload();
        HomeActivity h = current;
        if (h != null) {
            h.fill();
            if (!careOn(h)) h.view.careOff();
            else if (!h.stopped) h.careStart();
        }
        if (BottomActivity.current != null) BottomActivity.current.games();
    }

    /**
     * Screenshot backdrops behind the scene: on unless the preference "backdrop" is false or the card's settings.conf
     * says "backdrop = off" (a device short of memory: each is up to width x 270dp x 2 bytes, two while they fade).
     */
    static boolean backdrops = true;

    static void fill(Activity a, TopView v) {
        // (safe mode: no backdrops, a decode of a picture from the card is one of the things that may have crashed)
        backdrops = backdropsOn(a) && !"off".equals(Core.setting("backdrop")) && !Safe.on;
        float dp = a.getResources().getDisplayMetrics().density;
        Library lib = Core.library;
        List<TopView.Row> rows = new ArrayList<>();
        // (each game's facts said once per value: a library of thousands says a few things; Played.Memo)
        Played.Memo said = new Played.Memo(a);
        Set<String> fav = favourites(a), hidden = GamePage.hidden(a);
        // (no favourite or no hidden game, the common case: no key made per game to look for)
        boolean anyFav = !fav.isEmpty(), anyHidden = !hidden.isEmpty();
        SharedPreferences p = a.getSharedPreferences("hypnos", MODE_PRIVATE);
        HomeMenus menus = HomeMenus.of(v);
        Shelving shelve = new Shelving(a, p, menus, said, fav, anyFav);
        // Jump back in: the 10 played last (hidden ones left out), R3's the one played last of all
        List<Library.Game> recent = new ArrayList<>(lib.recent(10));
        if (anyHidden) recent.removeIf(g -> hidden.contains(GamePage.key(g)));
        TopView.Row jump = shelve.row(Systems.RECENTS, a.getString(R.string.top_row_recents), recent);
        jump.resume = recent.isEmpty() ? -1 : shelve.shown.indexOf(recent.get(0));
        rows.add(jump);
        // the favourites (Y on a game): a tab of their own after the games played last; filled from the systems below
        List<Library.Game> starred = new ArrayList<>();
        // Recently added: the 10 newest files, for a week after something new came (GamePage.arrived)
        List<Library.Game> added = null;
        if (GamePage.arrived(a, lib)) {
            added = new ArrayList<>();
            for (Library.Game g : lib.newest(10 + hidden.size())) {
                if (added.size() >= 10 || anyHidden && hidden.contains(GamePage.key(g))) continue;
                added.add(g);
            }
        }
        // (every shown game by its key: the collections' games)
        Map<String, Library.Game> byKey = new HashMap<>();
        List<TopView.Row> systems = new ArrayList<>();
        for (Library.Sys s : lib.systems) {
            if (s.games.isEmpty()) continue;
            List<Library.Game> l = new ArrayList<>();
            for (Library.Game g : s.games) {
                String k = GamePage.key(g);
                if (anyHidden && hidden.contains(k)) continue;	// (hidden from its page; Options shows them again)
                l.add(g);
                byKey.put(k, g);
                if (anyFav && fav.contains(k)) starred.add(g);
            }
            if (!l.isEmpty()) systems.add(shelve.row(s.name, s.name, l));
        }
        rows.add(shelve.row(Systems.FAVOURITES, a.getString(R.string.top_row_favourites), starred));
        if (added != null) rows.add(shelve.row(Systems.ADDED, a.getString(R.string.top_row_added), added));
        // the player's collections (HomeMenus, the options' Collections), after the built-in tabs; an empty one only in
        // the options. Safe mode: none, the player's own shelves are an extra
        if (!Safe.on) {
            Shelves coll = Shelves.parse(Prefs.string(p, Shelves.PREF, null));
            for (Shelves.Coll c : coll.list) {
                List<Library.Game> l = new ArrayList<>();
                for (String k : c.games) { Library.Game g = byKey.get(k); if (g != null) l.add(g); }
                if (!l.isEmpty()) rows.add(shelve.row(Shelves.TAB + c.id, c.name, l));
            }
        }
        rows.addAll(systems);
        v.setFolder(Core.romsLabel(a));
        // (no games: why, in calm words: none found, no access to the storage yet, or their read failed)
        v.setEmpty(Core.emptyWhy());
        v.setData(rows, dock(a, (int) (TopView.DOCK_ICON * dp), v));
        notices(a, v);
        player(a, v);
        // (the sheet's menu, whichever it is, shown again: a shelf's or a collection's, or the options, whose rows a
        // restore or HypnOS settings' backdrop switch may have changed while they were open)
        if (menus != null) menus.show();
    }

    /**
     * a shelf's tab: its games sorted and filtered as the player chose (Shelf; "shelf.<id>" in the preferences, kept
     * across reboots), each a tile with its star. Safe mode: the shelf's own order, nothing filtered, no L3 sheet.
     */
    private static final class Shelving {
        final Activity a;
        final SharedPreferences p;
        final HomeMenus menus;
        final Played.Memo said;
        final Set<String> fav;
        final boolean anyFav;
        /** the last row's games as shown */
        List<Library.Game> shown;

        Shelving(Activity a, SharedPreferences p, HomeMenus menus, Played.Memo said, Set<String> fav, boolean anyFav) {
            this.a = a; this.p = p; this.menus = menus; this.said = said; this.fav = fav; this.anyFav = anyFav;
        }

        TopView.Row row(String id, String title, List<Library.Game> games) {
            if (menus != null) menus.shelves.put(id, games);
            Shelf.Choice c = Safe.on ? new Shelf.Choice(Shelf.defaultSort(id)) : Shelf.parse(id, Prefs.string(p, Shelf.pref(id), null));
            shown = Safe.on ? games : Shelf.arrange(games, c, g -> anyFav && fav.contains(GamePage.key(g)));
            List<Tile> tiles = new ArrayList<>(shown.size());
            for (Library.Game g : shown) {
                Tile t = tile(g, said);
                t.favourite = anyFav && fav.contains(GamePage.key(g));
                tiles.add(t);
            }
            boolean system = !id.equals(Systems.RECENTS) && !id.equals(Systems.FAVOURITES) && !id.equals(Systems.ADDED)
                    && !id.startsWith(Shelves.TAB);
            TopView.Row r = new TopView.Row(id, title, !system, tiles);
            r.sortable = !Safe.on;
            r.byName = Shelf.offers(Shelf.mixed(games), c.sort) ? c.sort == Shelf.NAME : true;
            return r;
        }
    }

    /**
     * the notice that stays on the top screen (TopView.setNotice): safe mode after two crashes within a minute (Safe),
     * else the storage full (nothing more can be saved), else none
     */
    static void notices(Context c, TopView v) {
        if (Safe.on) v.setNotice(c.getString(R.string.safe_mode), c.getString(R.string.safe_mode_body));
        else if (Core.storageFull) v.setNotice(c.getString(R.string.top_notice_full), c.getString(R.string.top_notice_full_body));
        else v.setNotice(null, null);
    }

    /** the system's page that gives the launcher all-files access (the empty panel's "Allow") */
    static void allFilesPage(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) {
            // (no such page in this build: the list of all apps' access, else the app's own page)
            try { a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
            catch (RuntimeException x) { Log.w(Core.TAG, "no all-files access page", x); }
        }
    }

    /**
     * "Restart normally" (safe mode's options row): the crashes forgotten and the process ended; Android starts the
     * persistent HOME app again at once, as usual. The bottom screen's options call it too (one way out, both screens;
     * its row's words: R.string.safe_mode_restart, shown only while Safe.on)
     */
    static void restartNormally(Context c) {
        Safe.leave(App.crashDir(c));
        Log.w(Safe.TAG, "safe mode left from the options: the launcher starts again");
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    // ---- the player in the bar's avatar --------------------------------------------------------------------------
    /** the device user's name, once read ("": none worth showing); null until then */
    private static String owner;
    private static boolean ownerAsked;

    /**
     * The avatar's letter: "player = <name>" in the card's settings.conf, else the name of the device's user (Settings,
     * System, Multiple users), unless it is still the system's stand-in ("Owner"); else none, and the avatar shows the
     * HypnOS glyph. The user's name is a binder call: read once, on a thread, then given to the screens.
     */
    static void player(Activity a, TopView v) {
        String set = Core.setting("player");
        if (!set.isEmpty()) { v.setPlayer(set); return; }
        if (owner != null) { v.setPlayer(owner); return; }
        if (ownerAsked) return;
        ownerAsked = true;
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            String n = "";
            try {
                android.os.UserManager um = app.getSystemService(android.os.UserManager.class);
                String name = um == null ? null : um.getUserName();
                int id = android.content.res.Resources.getSystem().getIdentifier("owner_name", "string", "android");
                String stand = id != 0 ? android.content.res.Resources.getSystem().getString(id) : "Owner";	// (not shown: the system's stand-in, compared)
                if (name != null && !name.trim().isEmpty() && !name.trim().equalsIgnoreCase(stand) && !name.trim().equalsIgnoreCase("Owner"))
                    n = name.trim();
            } catch (RuntimeException e) {
                Log.w(Core.TAG, "the user's name", e);
            }
            final String got = n;
            Core.ui.post(() -> {
                owner = got;
                if (Core.setting("player").isEmpty()) {
                    if (current != null) current.view.setPlayer(got);
                    if (BottomActivity.onTv != null) BottomActivity.onTv.playerChanged(got);
                }
            });
        }, "hypnos-player").start();
    }

    /**
     * a game's tile: its system as the subtitle, its play time for the hero, a plate in its system's tone. Its cover
     * is decoded once the card comes near the view (the listener's showing), not here for every game of the library.
     */
    private static Tile tile(Library.Game g, Played.Memo said) {
        Tile t = new Tile(g.title, g.sys.name, g);
        // (a game with a last-played time was played, whatever its counters say: never "Not played yet" in the recent row)
        t.meta = said.of(g.seconds, Math.max(g.plays, g.last > 0 ? 1 : 0));
        if (g.sys.name != null) t.tone = (g.sys.name.hashCode() & 0x7fffffff) % 3;
        return t;
    }

    // each screen's covers (the top's, the TV's), for onTrimMemory; weak: a screen gone takes its own with it
    private static final java.util.WeakHashMap<Activity, Covers> covers = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<Activity, TopView> coverViews = new java.util.WeakHashMap<>();

    private static Covers covers(Activity a, TopView v, Runnable backdropGone) {
        Covers c = new Covers(Covers.MAX_BYTES);
        c.backdropGone = backdropGone;
        covers.put(a, c);
        coverViews.put(a, v);
        return c;
    }

    /**
     * Memory back to the system when it asks. Home hidden (a game in front, TRIM_MEMORY_UI_HIDDEN): Art's cache goes,
     * and every cover but those on the screen, so coming back shows the same picture at once; in the background
     * (TRIM_MEMORY_BACKGROUND and past, the process likely to be ended): every cover and the backdrop. What goes is
     * decoded again once its card comes near the view.
     */
    static void trimMemory(int level) {
        int plan = Covers.plan(level);
        if (plan == Covers.KEEP) return;
        Art.trim();
        boolean all = plan == Covers.ALL;
        for (java.util.Map.Entry<Activity, Covers> e : covers.entrySet()) {
            TopView v = coverViews.get(e.getKey());
            e.getValue().trim(all || v == null ? null : v::onScreen);
            if (all && v != null) { v.releaseBackdrop(); e.getValue().backdropGone.run(); }
        }
        trimmed = true;
    }
    private static boolean trimmed;

    @Override public void onTrimMemory(int level) { super.onTrimMemory(level); trimMemory(level); }

    /** "12 h played", "40 min played", "Played once", or "Not played yet", in the person's language */
    static String played(long seconds, int plays) { return Played.of(Core.app, seconds, plays); }

    // ---- the dock: pinned apps (BottomActivity's Apps tab pins and unpins with X or a long press) -----------------
    static final String[] DEFAULT_DOCK = { "com.android.settings", "com.android.documentsui", "org.lineageos.aperture",	// (not shown: packages)
            "com.android.camera2", "org.lineageos.eleven", "com.android.vending", "com.retroarch.aarch64" };	// (not shown: packages)

    static List<String> pins(Context c) {
        SharedPreferences p = c.getSharedPreferences("hypnos", MODE_PRIVATE);
        String s = Prefs.string(p, "dock", null);
        if (s == null) return new ArrayList<>(Arrays.asList(DEFAULT_DOCK));
        List<String> l = new ArrayList<>();
        for (String x : s.split("\n")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    /** pkg pinned or unpinned; false: the dock is full and nothing changed */
    static boolean togglePin(Context c, String pkg) {
        List<Apps.Entry> apps = Apps.list();
        List<String> l = TaskRules.togglePin(pins(c), pkg, p -> entry(apps, p) != null);
        if (l == null) return false;
        c.getSharedPreferences("hypnos", MODE_PRIVATE).edit().putString("dock", String.join("\n", l)).apply();
        return true;
    }

    private static Apps.Entry entry(List<Apps.Entry> apps, String pkg) {
        for (Apps.Entry e : apps) if (e.pkg.equals(pkg)) return e;
        return null;
    }

    // (the default dock names apps an image may leave out: only the installed ones are shown. The apps' list as
    // Apps has it ready, never made here on the main thread: before the first is made, no dock, which comes when it is)
    private static List<Tile> dock(Context c, int iconPx, TopView v) {
        List<Tile> out = new ArrayList<>();
        List<Apps.Entry> apps = Apps.ready();
        if (apps == null) return out;
        for (String p : TaskRules.dockShown(pins(c), x -> entry(apps, x) != null)) {
            Apps.Entry e = entry(apps, p);
            Tile t = new Tile(e.label, null, e);
            Art.icon(t, e, iconPx, v::invalidate);
            out.add(t);
        }
        return out;
    }

    /**
     * A language or a direction picked (locale and layoutDirection are handled here, so Home is not made again: the
     * view resolves its own words, onConfigurationChanged): the tabs' names, the play facts and the options again.
     * The font size, the display size or the dark theme changed (fontScale, density, uiMode: handled here too): the
     * view is made again for them in place, carrying what it showed (TopView.save and restore), the old one's
     * callbacks let go (Listener.gone).
     */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        int night = c.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        if (c.fontScale != madeScale || getResources().getDisplayMetrics().density != madeDensity || night != madeNight) {
            Bundle s = new Bundle();
            view.save(s);
            if (listener != null) listener.gone();
            Core.paletteAgain(this);
            makeView();
            view.restore(s);
            status();
            otherCheck();
        }
        setOptions(this, view);
        fill();
    }

    /** the top screen's view for the configuration as it is, with its listener and options, shown and focused */
    private void makeView() {
        android.content.res.Configuration c = getResources().getConfiguration();
        madeScale = c.fontScale;
        madeDensity = getResources().getDisplayMetrics().density;
        madeNight = c.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        view = new TopView(this, Core.tokens, madeDensity, madeScale);
        view.setListener(listener = listener(this, view));
        setOptions(this, view);
        setContentView(view);
        view.requestFocus();
    }

    /** the key of the view's state in the activity's saved state */
    private static final String STATE = "top";	// (not shown: a Bundle's key)

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        Bundle s = new Bundle();
        view.save(s);
        out.putBundle(STATE, s);
        keep(this, s);
    }

    // Home is stateNotNeeded (the system may start it again without its saved state), so the same small state is also
    // kept in the preferences with the boot it was saved in: a process ended in the background and started again in
    // the same boot gets it back; a new boot starts as a boot does (Jump back in, the first game)
    private static final String KEPT = "topState.", KEPT_BOOT = "topStateBoot";	// (not shown: preferences' keys)

    /**
     * this boot's number (Settings.Global.BOOT_COUNT, which the system counts up at each boot): the same in every
     * process of one boot whatever the clock does; -1 unreadable. (Before: the wall clock less the uptime, which moved
     * when the network set the clock after the boot, and the state kept before that was lost.)
     */
    private static long bootAt(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }
        catch (RuntimeException e) { return -1; }
    }

    static void keep(Context c, Bundle b) {
        SharedPreferences p = c.getSharedPreferences("hypnos", MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) if (k.startsWith(KEPT)) e.remove(k);	// (the last save's, all of it)
        for (String k : b.keySet()) {
            Object v = b.get(k);
            if (v instanceof String) e.putString(KEPT + k, 's' + (String) v);
            else if (v instanceof Integer) e.putString(KEPT + k, 'i' + String.valueOf(v));
            else if (v instanceof Boolean) e.putString(KEPT + k, 'b' + String.valueOf(v));
            else if (v instanceof String[]) e.putString(KEPT + k, 'S' + String.join("\u001f", (String[]) v));
            else if (v instanceof int[]) e.putString(KEPT + k, 'I' + Arrays.toString((int[]) v).replaceAll("[\\[\\] ]", ""));
        }
        e.putLong(KEPT_BOOT, bootAt(c)).apply();
    }

    /** the state kept in this boot, or null (none, or from another boot) */
    static Bundle kept(Context c) {
        SharedPreferences p = c.getSharedPreferences("hypnos", MODE_PRIVATE);
        long boot = bootAt(c);
        if (boot < 0 || Prefs.number(p, KEPT_BOOT, -1) != boot) return null;
        Bundle b = new Bundle();
        for (java.util.Map.Entry<String, ?> en : p.getAll().entrySet()) {
            if (!en.getKey().startsWith(KEPT) || !(en.getValue() instanceof String) || ((String) en.getValue()).isEmpty()) continue;
            String k = en.getKey().substring(KEPT.length()), v = (String) en.getValue(), r = v.substring(1);
            try {
                switch (v.charAt(0)) {
                    case 's': b.putString(k, r); break;
                    case 'i': b.putInt(k, Integer.parseInt(r)); break;
                    case 'b': b.putBoolean(k, Boolean.parseBoolean(r)); break;
                    case 'S': b.putStringArray(k, r.isEmpty() ? new String[0] : r.split("\u001f", -1)); break;
                    case 'I': {
                        String[] f = r.isEmpty() ? new String[0] : r.split(",");
                        int[] n = new int[f.length];
                        for (int i = 0; i < f.length; i++) n[i] = Integer.parseInt(f[i]);
                        b.putIntArray(k, n);
                        break;
                    }
                    default: break;
                }
            } catch (NumberFormatException e) { return null; }
        }
        return b;
    }

    // ---- the other screen: on, off, gone and back ------------------------------------------------------------------
    // the bottom panel turned off (Thor's own switch), a display unplugged or plugged in: Select and its hint only
    // while there is a screen on to go to, and the bottom screen's activity started again when it comes back
    private final DisplayManager.DisplayListener displays = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { otherCheck(); startBottom(); }
        @Override public void onDisplayRemoved(int id) { otherCheck(); }
        @Override public void onDisplayChanged(int id) { otherCheck(); }
    };

    private void otherCheck() { view.setOther(otherOn(this)); }

    /** the launcher's other screen is there and on (Select goes to it) */
    static boolean otherOn(Context c) { return Core.bottomOn(c.getSystemService(DisplayManager.class)); }

    private void status() { view.setStatus(Status.time, Status.day, Status.date, Status.battery, Status.charging, Status.wifi); }

    /** the bottom screen's activity on the second display, if there is one */
    private void startBottom() {
        Display d = Core.bottomDisplay(getSystemService(DisplayManager.class));
        if (d == null || BottomActivity.current != null) return;
        try {
            ActivityOptions o = ActivityOptions.makeBasic().setLaunchDisplayId(d.getDisplayId());
            startActivity(new Intent(this, BottomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
        } catch (Exception e) {
            Log.w(Core.TAG, "the bottom screen's activity didn't start on display " + d.getDisplayId(), e);
        }
    }

    /** a sideloaded APK (the ROM's platform signature grants it): the system's page for all-files access, once */
    private void askFilesAccess() {
        if (Environment.isExternalStorageManager()) return;
        SharedPreferences p = getSharedPreferences("hypnos", MODE_PRIVATE);
        if (Prefs.bool(p, "askedFiles", false)) return;
        p.edit().putBoolean("askedFiles", true).apply();
        allFilesPage(this);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // HOME again while already in front (never stopped): back to the game
        if (Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(Intent.CATEGORY_HOME) && !stopped && Games.running())
            Games.backToGame(this);
    }

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
        current = this;
        Status.listen(this, statusChanged);
        getSystemService(DisplayManager.class).registerDisplayListener(displays, Core.ui);
        careStart();
        // (memory given back while hidden: the covers near the view and the backdrop asked for again)
        if (trimmed) { trimmed = false; view.reportAgain(); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive(this);
        motionScale();
        view.contrastCheck();
        startBottom();
        Core.storageCheck();
        // (the hint for Select, only where there is a bottom screen on to go to)
        otherCheck();
        if (Games.earlyExitCheck(this)) view.failed(getString(R.string.top_error_closed), false);
        Games.launcherBack();
        Games.endCheck();
        Core.rescan();
        emptyCheck();
        if (BottomActivity.current != null) BottomActivity.current.tasksChanged();
        // (neither in safe mode: Home alone, with its games, until it restarts normally)
        if (!Safe.on) {
            FirstRunActivity.offer(this); // (the first run, once Home is up: docs/gaming-lineage/firstrun.md)
            AutoLaunch.offer(this); // (the app or game chosen to open at startup, once per boot: AutoLaunch)
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopped = true;
        Status.unlisten(this, statusChanged);
        getSystemService(DisplayManager.class).unregisterDisplayListener(displays);
        Core.ui.removeCallbacks(emptyTick);
        Core.ui.removeCallbacks(careTick);
        view.loaded(false);	// (what was starting is in front now: no indicator when Home comes back)
        Games.launcherLeft(this, HomeActivity::shown);
    }

    @Override protected void onDestroy() {
        Core.unlisten(libraryChanged);
        if (listener != null) listener.gone();
        if (current == this) current = null;
        super.onDestroy();
    }

    // no games yet: the folders looked at again every few seconds while Home is in front, so games copied over USB
    // appear without leaving Home (two stats per folder the last read listed)
    private final Runnable emptyTick = this::emptyCheck;
    private void emptyCheck() {
        Core.ui.removeCallbacks(emptyTick);
        if (stopped || !hasNoGames()) return;
        Core.rescan();
        Core.ui.postDelayed(emptyTick, 5000);
    }
    private static boolean hasNoGames() {
        for (Library.Sys s : Core.library.systems) if (!s.games.isEmpty()) return false;
        return true;
    }

    /** Home is on the top screen (started, not stopped), focused or not */
    static boolean shown() { return current != null && !current.stopped; }

    /** the launcher is what the player sees on the top screen now */
    static boolean inFront() { return current != null && !current.stopped && current.hasWindowFocus(); }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        careInput();
        // (a keyboard's keys as the pad's, and the kind of input for the foot: TopView.keyboard, Input)
        e = view.keyboard(e, alphabetic(e));
        if (AutoLaunch.key(e) || Keys.repeat(e) || Keys.key(e)) return true;
        // (dimmed by screen care: a key only wakes Home; the Thor button above still opens its menu)
        if (view.wakeBy(e)) return true;
        // (B after the views: they have no use for it today, but one that does, a sheet or a page, comes first)
        return Keys.select(this, e) || super.dispatchKeyEvent(e) || Keys.back(e);
    }

    /** a key from a full keyboard (a USB or Bluetooth one; not the Thor's gpio keys nor a pad) */
    private static boolean alphabetic(KeyEvent e) {
        InputDevice d = e.getDevice();
        return d != null && d.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    // (any input counts for screen care's idle time, the keys Keys takes before Activity sees them too)
    @Override public boolean dispatchTouchEvent(MotionEvent e) { careInput(); return super.dispatchTouchEvent(e); }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { careInput(); return super.dispatchGenericMotionEvent(e); }

    // ---- screen care (Care): the chrome's slow orbit while Home sits idle, the dim after two minutes ------------------
    private long lastInput;
    private final Runnable careTick = this::careTick;

    private void careInput() { lastInput = SystemClock.uptimeMillis(); }

    /** screen care is on (the options sheet's switch; the preference kept across reboots) */
    static boolean careOn(Context c) { return Prefs.bool(c.getSharedPreferences("hypnos", MODE_PRIVATE), Care.PREF, Care.DEFAULT_ON); }

    /** every idle minute: the chrome a step on; after Care.DIM_MS idle, dimmed; then again at the next minute */
    private void careTick() {
        Core.ui.removeCallbacks(careTick);
        if (stopped) return;
        if (!careOn(this)) { view.careOff(); return; }
        long idle = SystemClock.uptimeMillis() - lastInput;
        if (Care.shiftDue(idle)) view.careStep();
        if (Care.dimDue(idle)) view.dim();
        // (at the clock's next minute: the step shares the clock's wake, Care.onMinute)
        Core.ui.postDelayed(careTick, Care.onMinute(Care.next(idle), System.currentTimeMillis()));
    }

    private void careStart() {
        careInput();
        view.wake();
        Core.ui.removeCallbacks(careTick);
        if (careOn(this)) Core.ui.postDelayed(careTick, Care.onMinute(Care.SHIFT_MS, System.currentTimeMillis()));
    }

    // (Back: Activity's own key handling ends here; B is Keys.back's, which takes it before Android makes it a Back)
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (Games.running()) Games.backToGame(this); }
}
