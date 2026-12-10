package org.hypnos.thormenu;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ThorMenu's heart: the Thor key's presses, the menu's model and its two ways onto the screen, and every control's
 * change sent to its backend on the worker thread.
 *
 * Where the menu is drawn: the bottom screen, as on the stock Thor (the top screen when the bottom one is off). How:
 *   - the game on another screen (the usual case: the game on top, the menu on the bottom): an activity on the
 *     bottom display (MenuActivity). Android resumes the top activity of each display at once (multi-resume), so the
 *     game is neither paused nor stopped, and launching it moves the key focus to the bottom display, which is what
 *     gives the menu the pad. Back to the game: the game's task brought to the front again, which moves the focus
 *     back to its display.
 *   - the game on the same screen (bottom-only mode, or a game the owner put on the bottom): an overlay window
 *     (TYPE_APPLICATION_OVERLAY) over it. The game's activity keeps running; only its window loses the key focus
 *     while the menu is up, and gets it back when the window goes.
 */
final class Menu implements MenuView.Callbacks, ThorKey.Listener {
    static final String TAG = "ThorMenu";
    static final long HOLD_MS = 2000; // (stock's long press time isn't published; S5 in thormenu.md asked its users)
    static final long APP_SWITCH_HOLD_MS = 500; // (Android's own long press is 400-500 ms)
    // the tabs (MenuRows): Quick, Apps, Device
    private static final int TAB_MODE = MenuRows.TAB_MODE, TAB_TASK = MenuRows.TAB_TASK, TAB_SETTINGS = MenuRows.TAB_SETTINGS;
    private String[] tabs;

    final Context app;
    /** the main thread's jobs: one that throws (a receiver's, a timer's, a posted one) is logged under ThorMenuCrash
     *  and dropped, and the menu goes on: a crash here would end the process, and the screen state it holds */
    final Handler ui = new Handler(Looper.getMainLooper()) {
        @Override public void dispatchMessage(Message m) {
            try {
                super.dispatchMessage(m);
            } catch (RuntimeException e) {
                Crash.caught("a main-thread job", e);
            }
        }
    };
    final Handler worker;
    final Controls controls;
    final Tasks tasks;
    final Foreground foreground;
    final Profiles profiles;
    final Dock dock;
    final Recorder recorder;
    final DeepSleep deepSleep;
    final Hud hud;                  // the in-game strip (docs/gaming-lineage/hud.md)
    final Dnd dnd;                  // Do not disturb while playing (round 10)
    /** the statistics chip's battery time left (worker) */
    private final BatteryLeft batteryLeft = new BatteryLeft();
    final ThorKey key;
    final ThorKey appSwitch;        // the pad's APP_SWITCH (cocoon mode): tap the switcher, hold the last app
    final ThorKey guide;            // another controller's Guide (Home, PS) button: a tap is the Thor key's tap

    private List<Row>[] rows;
    /** what open() needs at once, kept fresh on the worker (Front): the game in front, the display the menu goes on */
    final Front<Tasks.Entry> front;
    final Front<Display> screen;
    /** "High contrast text" (Lang), read at the start and kept by an observer */
    private volatile boolean highContrast;
    private Controls.Snapshot snap = new Controls.Snapshot();
    /** the switcher's app icons (worker): each a bitmap at the size MenuView draws it, 0.5 MB in all at most */
    private final ByteCache<String, BitmapDrawable> iconCache = new ByteCache<>(ICON_BYTES, d -> d.getBitmap().getAllocationByteCount());
    static final int ICON_DP = 36;
    static final long ICON_BYTES = 512 * 1024;

    // what is on screen
    private boolean shown;
    private MenuView view;           // the overlay's view, or the activity's
    private WindowManager overlayWm;
    private MenuActivity activity;
    private Tasks.Entry game;        // the game behind the menu, at open
    /** Close game's and an app row's question (asked once); GAME: Close game's subject, else a task id */
    private final Confirm confirm = new Confirm();
    private static final Object GAME = "game";
    private Row askingRow;           // the row whose X asks now, or null
    private int firstTab;
    private final Runnable tick = this::tick;
    private Runnable closing;        // the last menu's window, still springing out

    /** everything start() registers and the worker thread, each with its undo (close) */
    final Subs subs = new Subs();

    /** (any thread) a backup was restored (BackupBridge): the strip, Do not disturb and the profile in front as the
     *  restored preferences say (not in safe mode: none of them run then) */
    void restored() {
        if (safe) return;
        worker.post(() -> {
            hud.reload();
            dnd.setMode(dnd.mode());
            profiles.resync();
        });
    }

    Menu(Context app, boolean safe) {
        this.app = app;
        this.safe = safe;
        HandlerThread t = new HandlerThread("thormenu-worker", Process.THREAD_PRIORITY_DEFAULT);
        t.start();
        subs.add("worker", t::quitSafely);
        // (what a worker job throws is logged and that job dropped: left to the thread, it would end this persistent
        // process mid-game, and with it the screen state held for its life: dock mode, a screen turned off)
        worker = new Handler(t.getLooper()) {
            @Override public void dispatchMessage(Message m) {
                try {
                    super.dispatchMessage(m);
                } catch (RuntimeException e) {
                    Crash.caught("a worker job", e);
                }
            }
        };
        Lang.apply(app);
        controls = new Controls(app);
        tasks = new Tasks(app);
        front = new Front<>(tasks::game);
        screen = new Front<>(controls::menuDisplay);
        foreground = new Foreground(tasks, worker, front);
        profiles = new Profiles(app);
        dock = new Dock(app, controls, tasks, worker);
        recorder = new Recorder(app);
        final android.content.SharedPreferences prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("thormenu", Context.MODE_PRIVATE);
        deepSleep = new DeepSleep(prefs);
        hud = new Hud(app, controls, tasks, ui, worker, prefs);
        dnd = new Dnd(app, prefs);
        profiles.wire(controls, hud, dnd);
        // (the three keys' hold timers, on the main thread)
        final ThorKey.Scheduler onUi = new ThorKey.Scheduler() {
            @Override public void schedule(Runnable r, long ms) { ui.postDelayed(r, ms); }
            @Override public void cancel(Runnable r) { ui.removeCallbacks(r); }
        };
        key = new ThorKey(onUi, this, HOLD_MS);
        appSwitch = new ThorKey(onUi, new ThorKey.Listener() {
            @Override public void onTap() { if (shown) dismiss(true); else open(TAB_TASK); }
            @Override public void onHold() { if (shown) dismiss(false); worker.post(tasks::lastApp); }
        }, APP_SWITCH_HOLD_MS);
        guide = new ThorKey(onUi, new ThorKey.Listener() {
            @Override public void onTap() { Menu.this.onTap(); }
            @Override public void onHold() { } // (the Thor key's hold turns a screen off: not another controller's)
        }, HOLD_MS);
        buildRows();
    }

    private boolean screenOn() {
        android.os.PowerManager pm = app.getSystemService(android.os.PowerManager.class);
        return pm == null || pm.isInteractive();
    }

    void start() {
        // each part on its own (part): one that throws is logged under ThorMenuCrash and named in the Quick tab's
        // notice, and the rest start; in safe mode the extras don't start at all (the in-game strip, per-game
        // profiles, Extra dim's Auto, the settings applied at start-up, the warm-up)
        // the key from our DeviceKeyHandler in system_server (KeyHandler.java); only a sender holding INJECT_EVENTS
        part("key", () -> {
            IntentFilter f = new IntentFilter(KeyHandler.ACTION_KEY);
            receiver("key", new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    boolean down = i.getBooleanExtra(KeyHandler.EXTRA_DOWN, false);
                    if (KeyHandler.KEY_THOR_CANCEL.equals(i.getStringExtra(KeyHandler.EXTRA_KEY))) { key.cancel(); return; } // (a window chord: gestures.md)
                    if (KeyHandler.KEY_APP_SWITCH.equals(i.getStringExtra(KeyHandler.EXTRA_KEY))) appSwitch.edge(down, ThorKey.KEY_HANDLER);
                    else if (KeyHandler.KEY_GUIDE.equals(i.getStringExtra(KeyHandler.EXTRA_KEY))) guide.edge(down, ThorKey.KEY_HANDLER);
                    else key.edge(down, ThorKey.KEY_HANDLER);
                }
            }, f, KeyHandler.SENDER_PERMISSION, ui, Context.RECEIVER_EXPORTED);
        });
        // the key from hypnos-hwd, where the key handler isn't loaded
        // and per-game profiles' events (fps, dnd: Profiles; not in safe mode); a daemon that (re)starts gets the
        // foreground again
        part("hwd-events", () -> {
            final Runnable unsubscribe = Hwd.subscribe(line -> {
                Profiles.Event pe = Profiles.parse(line);
                if (pe != null) { if (!safe) worker.post(() -> { profiles.apply(pe); ui.post(this::profileChanged); }); }
                else ui.post(() -> key.hwdLine(line, screenOn())); // (a press that wakes the Thor is not the menu's)
            }, safe ? () -> { } : () -> { foreground.resend(); worker.post(profiles::resync); }, () -> ui.post(key::forget));
            subs.add("hwd-events", unsubscribe);
        });
        // the screen going off: the menu goes, a recording stops (a dark screen), deep sleep (if chosen) begins;
        // on again: Doze back to its own rules
        part("screen-power", () -> {
            IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            screen.addAction(Intent.ACTION_SCREEN_ON);
            receiver("screen-power", new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    // (hypnos-hwd is told both: lit, the stick lights keep the SoC awake; PROTOCOL.md, SUSPEND / RESUME)
                    if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) { worker.post(() -> { Hwd.ok("RESUME"); deepSleep.unforce(); }); return; }
                    if (shown) dismiss(false);
                    worker.post(() -> { recorder.stop(); deepSleep.screenOff(); Hwd.ok("SUSPEND"); });
                }
            }, screen, null, ui, Context.RECEIVER_NOT_EXPORTED);
        });
        // the recording notification's Stop (our own PendingIntent, so a receiver closed to others)
        part("record-stop", () -> receiver("record-stop", new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { worker.post(() -> { recorder.stop(); ui.post(Menu.this::recordRow); }); }
        }, new IntentFilter(Recorder.ACTION_STOP), null, ui, Context.RECEIVER_NOT_EXPORTED));
        // a package installed, updated, changed (an app enabled or disabled) or removed: the launchers, the labels and
        // the icons are looked up again (the launchers at once, here on the worker: open reads them on the main thread)
        part("packages", () -> {
            IntentFilter pkgs = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            pkgs.addAction(Intent.ACTION_PACKAGE_REMOVED);
            pkgs.addAction(Intent.ACTION_PACKAGE_CHANGED);
            pkgs.addAction(Intent.ACTION_PACKAGE_REPLACED);
            pkgs.addDataScheme("package");
            receiver("packages", new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { tasks.packagesChanged(); iconCache.clear(); front.invalidate(); front.refresh(); }
            }, pkgs, null, worker, Context.RECEIVER_NOT_EXPORTED);
        });
        // the display the menu opens on, looked up again on the worker when a display comes, goes or changes (its power
        // state: a panel turned off) and when the screen state changes: open() then asks nothing on the main thread
        // (the in-game strip looks again too: the top screen it is on may have gone dark, or the game moved off it)
        final Runnable relook = () -> { this.screen.invalidate(); worker.removeCallbacks(lookScreen); worker.postDelayed(lookScreen, 50); hud.displaysChanged(); };
        // (and the menu shown on a display that went, or went dark: closed, as the screen going off closes it; the
        // next open finds a lit display: Options.menuDisplay)
        part("displays", () -> {
            final DisplayManager dm = app.getSystemService(DisplayManager.class);
            final DisplayManager.DisplayListener displays = new DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int id) { relook.run(); }
                @Override public void onDisplayRemoved(int id) { relook.run(); lost(id, false, false); }
                @Override public void onDisplayChanged(int id) {
                    relook.run();
                    final Display d = dm.getDisplay(id);
                    lost(id, d != null, d != null && Controls.isLit(d.getState()));
                }
            };
            dm.registerDisplayListener(displays, worker);
            subs.add("displays", () -> dm.unregisterDisplayListener(displays));
        });
        part("device-states", () -> {
            controls.onScreenState(relook);
            subs.add("device-states", controls::close);
        });
        worker.post(lookScreen);
        part("contrast", () -> {
            highContrast = Lang.highTextContrast(app);
            final android.database.ContentObserver contrast = Lang.watch(app, on -> { highContrast = on; if (view != null) view.setHighContrast(on); hud.restyle(); });
            subs.add("contrast", () -> app.getContentResolver().unregisterContentObserver(contrast));
        });
        worker.post(deepSleep::unforce); // (a forced idle left by a ThorMenu that died while the screen was off)
        worker.post(tasks::homePackages); // (the launchers looked up now, not on the main thread at the first open)
        // Do not disturb while playing: the rule as the row says (an older ThorMenu's filter put back; in safe mode
        // only turned off), and its Auto told whether a game is in front (a profiled package counts as one)
        worker.post(() -> part("dnd", () -> dnd.start(safe)));
        // (a package with a profile counts too: Dnd hears of it from hwd's event, which comes after this, not from
        // profiles.active() here, which is still the last front's)
        if (!safe) foreground.onFront(pkgs -> {
            boolean g = false;
            for (String p : pkgs) if (!g) g = tasks.isGame(p);
            dnd.game(g);
        });
        if (!safe) part("foreground", () -> {
            foreground.start();
            subs.add("tasks", foreground::stop);
        });
        if (!safe) part("hud", () -> {
            hud.start();
            subs.add("hud", () -> ui.post(hud::close));
        });
        // Extra dim's Auto: the panels' brightness watched while it is chosen (Controls.extraDimWatch), from boot on
        if (!safe) part("extra-dim", () -> {
            worker.post(() -> controls.extraDimWatch(worker::post));
            subs.add("extra-dim", () -> controls.extraDimWatch(null));
        });
        // a theme or wallpaper color change arrives as a configuration change: the open menu takes the new colors
        // and the system short of memory: the icons go (closed, at any level; drawn again when the Apps tab opens)
        part("config", () -> {
            final android.content.ComponentCallbacks2 config = new android.content.ComponentCallbacks2() {
                @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
                    // (a language picked: the words again, and the rows made again in it with the values they had; the
                    // open menu takes the new sizes too, a font size or a display size changed: in place, where it was)
                    // (rowsWords: whichever of this and MenuActivity's own callback took the new language first)
                    Lang.apply(app);
                    if (Str.generation() != rowsWords) relang();
                    if (view != null) {
                        final android.content.res.Resources r = view.getContext().getResources();
                        view.configure(r.getDisplayMetrics().density, r.getConfiguration().fontScale, Palette.read(app));
                    }
                    hud.restyle(); // (the strip shown over the game takes the new colors too)
                }
                @Override public void onTrimMemory(int level) {
                    final boolean up = shown;
                    worker.post(() -> iconCache.trim(level, up));
                }
                @Override public void onLowMemory() { worker.post(iconCache::clear); }
            };
            app.registerComponentCallbacks(config);
            subs.add("config", () -> app.unregisterComponentCallbacks(config));
        });
        // (the controller's screen and force landscape applied as they were left: not in safe mode, where one of them
        // may be what failed)
        worker.post(() -> {
            if (!safe) part("start-settings", controls::applyAutoLock);
            final Controls.Snapshot s = controls.load();
            if (!safe && s.landscape == Boolean.TRUE) part("start-settings", controls::applyLandscape);
            ui.post(() -> bind(s));
        });
        // the menu's drawing run once off screen, a while after the start, so the first press after a boot doesn't
        // pay for it (MenuView.warm); once, never again
        if (!safe) {
            ui.postDelayed(warm, WARM_MS);
            subs.add("warm-up", () -> ui.removeCallbacks(warm));
        }
        renotice();
    }

    /** ThorMenu started in safe mode (Crash: two crashes in a minute): the extras stay off, and the menu says so */
    final boolean safe;
    /** the start-up parts that failed (part), in order: named in the Quick tab's notice */
    private final List<String> failed = new ArrayList<>();

    /**
     * One part of the start: run, or (it threw) logged under ThorMenuCrash, kept in failed and the notice shown; the
     * start goes on. Any thread; the notice is made again on the main thread.
     */
    void part(String name, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException | LinkageError e) {
            Crash.caught("the start's part " + name, e);
            synchronized (failed) { if (!failed.contains(name)) failed.add(name); }
            if (Looper.myLooper() == Looper.getMainLooper()) renotice(); else ui.post(this::renotice);
        }
    }

    /** the parts that failed so far (for the checks) */
    List<String> failed() { synchronized (failed) { return new ArrayList<>(failed); } }

    /** (main) the Quick tab's notice made again (MenuRows.notice): put on top, or taken away, the open menu too */
    private void renotice() {
        final List<Row> q = rows[TAB_MODE];
        for (int i = q.size() - 1; i >= 0; i--) if (q.get(i).key.equals(MenuRows.SAFE) || q.get(i).key.equals(MenuRows.PARTIAL)) q.remove(i);
        final Row n = MenuRows.notice(safe, failed());
        if (n != null) q.add(0, n);
        if (safe) MenuRows.offInSafeMode(find(TAB_MODE, "hud"));
        if (view != null) view.setModel(tabs, rows);
    }

    /** how long after ThorMenu's start the menu's drawing is warmed up (the boot's own work mostly done) */
    static final long WARM_MS = 5000;
    private boolean warmed;
    private final Runnable warm = this::warm;

    /**
     * (main, once) MenuView.warm into a recording nobody shows, with throwaway rows: the classes loaded, the drawing
     * run once, before the Thor key is first pressed. Skipped when the menu has been opened already (that did it).
     */
    private void warm() {
        if (warmed || shown) return;
        warmed = true;
        final android.util.DisplayMetrics m = app.getResources().getDisplayMetrics();
        final int w = Math.max(1, m.widthPixels), h = Math.max(1, m.heightPixels);
        final android.graphics.RenderNode node = new android.graphics.RenderNode("ThorMenuWarm");
        node.setPosition(0, 0, w, h);
        final android.graphics.RecordingCanvas c = node.beginRecording(w, h);
        try {
            final List<Row>[] copy = MenuRows.build(deepSleep.enabled(), hud.mode());
            copy[TAB_TASK].add(MenuRows.task(" ", MenuRows.where(-1), true, true));
            copy[TAB_TASK].add(MenuRows.cleanAll(true, true));
            MenuView.warm(app, tabs, copy, Palette.read(app), c, w, h);
        } catch (RuntimeException e) {
            Log.w(TAG, "warm-up", e); // (only time lost: the first press pays as before)
        } finally {
            node.endRecording();
            node.discardDisplayList();
        }
    }

    /** a receiver registered, and its undo kept */
    private void receiver(String what, BroadcastReceiver r, IntentFilter f, String permission, Handler on, int flags) {
        app.registerReceiver(r, f, permission, on, flags);
        subs.add(what, () -> app.unregisterReceiver(r));
    }

    /**
     * Everything start() registered undone, the worker thread stopped (the process's end: ThorMenu is persistent, so
     * this is for an orderly stop and the checks: the system drops them with the process otherwise).
     */
    void stop() {
        if (shown) dismiss(false);
        subs.close();
    }

    /** (worker) display id changed: present, lit. The menu shown there, the display gone or dark: closed (main) */
    private void lost(int id, boolean present, boolean lit) {
        ui.post(() -> { if (Options.menuLost(shownOn, id, present, lit) && shown) dismiss(false); });
    }

    /** the display the menu is shown on now (-1: none) */
    private int shownOn = -1;

    // ---- the key ----------------------------------------------------------------------------------------------------
    @Override public void onTap() {
        if (shown) dismiss(true); else open();
    }

    /** held: the bottom screen off, or both screens on again (stock's long press) */
    @Override public void onHold() {
        final int next = Options.stateAfterHold(controls.screenState());
        Log.i(TAG, "Thor key held: screen state -> " + next);
        if (shown) dismiss(false);
        worker.post(() -> applyScreen(next));
    }

    /** (worker) a screen state from the Screens row or the held key: dock mode in and out through Dock */
    private boolean applyScreen(int state) {
        final int d = controls.dockState();
        if (d >= 0 && state == d) return dock.enter();
        return dock.leave(state);
    }

    // ---- open and close ----------------------------------------------------------------------------------------------
    void open() { open(TAB_MODE); }

    /** open on a tab (the Task tab for the pad's APP_SWITCH) */
    void open(int firstTab) {
        if (shown) return;
        if (closing != null) closing.run(); // (still springing out: gone now)
        shown = true;
        warmed = true; // (a real open has warmed it up)
        // (both as the worker last looked them up: no binder call here unless something changed a moment ago: Front)
        game = front.now();
        Display target = screen.now();
        boolean sameScreen = game != null && (game.displayId == target.getDisplayId() || game.displayId < 0);
        this.firstTab = firstTab;
        shownOn = target.getDisplayId();
        refresh(firstTab);
        if (sameScreen) showOverlay(target);
        else showActivity(target);
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    private void showOverlay(Display d) {
        Context c = app.createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        overlayWm = c.getSystemService(WindowManager.class);
        MenuView v = new MenuView(c, this, Palette.read(app));
        v.setHighContrast(highContrast);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("ThorMenu");
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        // nothing about this window may move the game's: it provides no insets, never touches the input method (no
        // resize, no keyboard), and is drawn into its own hardware-accelerated surface over the game's
        lp.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        try {
            overlayWm.addView(v, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "overlay refused; the activity instead", e);
            overlayWm = null;
            showActivity(d);
            return;
        }
        attach(v);
        v.requestFocus();
    }

    private void showActivity(Display d) {
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(d.getDisplayId());
        Intent i = new Intent(app, MenuActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            app.startActivity(i, o.toBundle());
        } catch (RuntimeException e) {
            Log.w(TAG, "menu activity", e);
            shown = false;
        }
    }

    /** MenuActivity is up: its view is the menu */
    void attached(MenuActivity a, MenuView v) {
        if (!shown) { a.finish(); return; }
        v.setHighContrast(highContrast);
        activity = a;
        attach(v);
    }

    /** MenuActivity went away by itself (another app over it, Home): the menu is closed */
    void detached(MenuActivity a) {
        if (activity != a || !shown) return;
        activity = null;
        closed();
        view = null;
    }

    /**
     * The menu is gone from the screen, however it went (dismiss, or its activity stopped by itself: Home, another
     * app over it): the tick stopped, Close game's or an app row's question withdrawn (asked before, a press within
     * its 3 s after the menu opened again would have closed the game at once), the Apps tab's icons let go.
     */
    private void closed() {
        shown = false;
        shownOn = -1;
        ui.removeCallbacks(tick);
        disarm.run();
        // nothing of the Apps tab is kept closed: its icons (up to ICON_BYTES; a list's worth is 10 x 20 KB) are drawn
        // again when it opens next (on the worker, with its rows); the closing view keeps the ones it draws
        worker.post(iconCache::clear);
        worker.post(batteryLeft::reset); // (the next open's estimate starts from its own readings)
        saveFailed = false;
    }

    private void attach(MenuView v) {
        view = v;
        v.setModel(tabs, rows);
        v.setTab(firstTab);
        if (firstTab == TAB_TASK) loadTasks();
        v.setTitle(game == null ? MenuRows.noGame() : game.label);
        v.setGame(game != null);
        v.setStats("");
        // (the view draws its own entrance on springs from its first frame, and takes keys from it)
    }

    /**
     * Close the menu; toGame: and give the key focus back to the game (its task to the front where it is). The
     * focus goes back first, at once: the overlay stops taking keys and touches (FLAG_NOT_FOCUSABLE |
     * FLAG_NOT_TOUCHABLE) and the game's task comes to the front; only then does the menu spring out, and its
     * window goes when the spring settles. Input never waits on the animation.
     */
    void dismiss(boolean toGame) {
        if (!shown) return;
        closed();
        final MenuView v = view;
        final WindowManager wm = overlayWm;
        final MenuActivity a = activity;
        overlayWm = null;
        view = null;
        activity = null;
        if (v != null && wm != null) {
            try {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                wm.updateViewLayout(v, lp);
            } catch (RuntimeException e) { Log.w(TAG, "overlay", e); }
        }
        if (toGame && a != null && game != null) {
            final int id = game.taskId;
            try { app.getSystemService(ActivityManager.class).moveTaskToFront(id, 0); } catch (RuntimeException e) { Log.w(TAG, "back to game", e); }
        }
        closing = new Runnable() {
            private boolean done;
            @Override public void run() {
                if (done) return;
                done = true;
                if (v != null && wm != null) {
                    try { wm.removeView(v); } catch (RuntimeException e) { Log.w(TAG, "overlay", e); }
                }
                if (a != null) a.finishQuietly();
                if (closing == this) closing = null;
            }
        };
        if (v != null) v.animateOut(closing); else closing.run();
    }

    boolean shown() { return shown; }

    // ---- statistics, once a second while the menu is up ------------------------------------------------------------
    /** a STATS on its way (main thread): one at a time, so a daemon slow to answer (up to its 1.5 s timeout) never
     *  queues a second's request behind another, nor a row's change behind them */
    private boolean statsAsked;

    private void tick() {
        if (!shown) return;
        if (!statsAsked) {
            statsAsked = true;
            worker.post(() -> {
                String s;
                try { s = statsLine(withLeft(controls.stats())); }
                finally { ui.post(() -> statsAsked = false); }
                ui.post(() -> { if (view != null) view.setStats(s); });
            });
        }
        recordRow();
        ui.postDelayed(tick, 1000);
    }

    /** the Screen recording row's text: Start, or the time so far and Stop */
    private void recordRow() {
        Row r = find(TAB_MODE, "record");
        // (why it couldn't start stays on the row RECORD_SAID_MS, then Start again)
        if (recordSaid >= 0 && SystemClock.uptimeMillis() - recordSaid < RECORD_SAID_MS && !recorder.recording()) return;
        recordSaid = -1;
        String t = MenuRows.record(recorder.seconds());
        if (!t.equals(r.valueText)) { r.valueText = t; if (view != null) view.invalidate(); }
    }

    /** when the recording row last said why it couldn't start (-1: it doesn't); it says so for RECORD_SAID_MS */
    private long recordSaid = -1;
    static final long RECORD_SAID_MS = 4000;

    static String statsLine(Map<String, String> m) { return MenuRows.statsLine(m); }

    /** (worker) the statistics with the battery's time left at the current draw (BatteryLeft: left_min) */
    private Map<String, String> withLeft(Map<String, String> m) {
        try {
            final long[] b = controls.battery();
            final int left = batteryLeft.update(b[0], b[1], b[2] != 0);
            if (left >= 0) m.put("left_min", Integer.toString(left));
        } catch (RuntimeException e) {
            Log.w(TAG, "battery counters", e); // (the line without it)
        }
        return m;
    }

    // ---- the model -------------------------------------------------------------------------------------------------
    /** (worker) the display the menu goes on, looked up again (screen) */
    private final Runnable lookScreen = this::refreshScreen;
    /** (and Extra dim's Auto looked at again: the screen it follows is the bottom one while the top one is dark) */
    private void refreshScreen() { screen.refresh(); controls.extraDimAuto(); }

    /** the words the rows were made in (Str.generation) */
    private int rowsWords;

    /** the language changed: the rows made again in it (with the values read last), the open menu's too */
    private void relang() {
        final List<Row>[] old = rows;
        buildRows();
        renotice();
        rows[TAB_TASK].addAll(old[TAB_TASK]); // (the apps' rows are made again by the next loadTasks)
        bind(snap);
        tasks.packagesChanged(); // (the apps' labels are in the new language too)
        front.invalidate();
        worker.post(front::refresh);
        if (view != null) { view.setModel(tabs, rows); if (view.tab() == TAB_TASK) loadTasks(); }
    }

    /** the rows (MenuRows: their words and order) and what each change does (on the worker) */
    private void buildRows() {
        rowsWords = Str.generation();
        tabs = MenuRows.tabs();
        rows = MenuRows.build(deepSleep.enabled(), hud.mode());
        apply(TAB_MODE, "perf", r -> controls.setPerf(r.index, profiles.active()));
        // (the top screen's brightness is the one the stick lights follow: the screen the game is on)
        apply(TAB_MODE, "top", r -> {
            boolean ok = controls.setBrightness(controls.topDisplay(), r.value);
            if (ok) controls.ledsFollow(r.value);
            return ok;
        });
        apply(TAB_MODE, "bottom", r -> controls.setBrightness(controls.bottomDisplay(), r.value));
        apply(TAB_MODE, "fan", r -> controls.setFan(r.index, profiles.active(), snap.profiledFan));
        apply(TAB_MODE, "volume", r -> { controls.setVolume(r.value); return true; });
        apply(TAB_MODE, "screen", r -> applyScreen(r.index < 3 ? r.index : snap.dock));
        // (the strip and Extra dim: the game in front's own while its profile sets them, as the performance row)
        apply(TAB_MODE, "hud", r -> profiles.holds(GameProfile.HUD) ? profiles.holdHud(r.index) : hud.setMode(r.index));
        apply(TAB_MODE, "extradim", r -> profiles.holds(GameProfile.DIM) ? profiles.holdDim(r.index) : controls.setExtraDim(r.index));
        apply(TAB_MODE, "dnd", r -> dnd.setMode(r.index));
        apply(TAB_MODE, "dimlevel", r -> controls.setExtraDimLevel(r.value));
        apply(TAB_SETTINGS, "pad", r -> controls.setPadLayout(r.index));
        apply(TAB_SETTINGS, "triggers", r -> controls.setTriggers(r.index));
        apply(TAB_SETTINGS, "autolock", r -> controls.setAutoLock(r.index));
        apply(TAB_SETTINGS, "leds", r -> controls.setLeds(r.index));
        apply(TAB_SETTINGS, "ledlevel", r -> controls.setLedLevel(r.index));
        apply(TAB_SETTINGS, "haptics", r -> controls.setHaptics(r.on));
        apply(TAB_SETTINGS, "padlock", r -> controls.setPadLock(r.on));
        apply(TAB_SETTINGS, "rate", r -> { profiles.ownRate(snap.rates[r.index]); return controls.setRate(snap.rates[r.index]); });
        apply(TAB_SETTINGS, "landscape", r -> controls.setLandscape(r.on));
        apply(TAB_SETTINGS, "bypass", r -> controls.setBypass(snap.caps, r.on));
        // (the Charge limit row: in only where hwd has a charge limit, bindChargeLimit)
        chargeRow = MenuRows.chargeLimit();
        chargeRow.apply = r -> controls.setChargeLimit(r.index);
        apply(TAB_SETTINGS, "deepsleep", r -> deepSleep.setEnabled(r.on));
        apply(TAB_SETTINGS, "wifi", r -> controls.setWifi(r.on));
        apply(TAB_SETTINGS, "bt", r -> controls.setBluetooth(r.on));
        apply(TAB_SETTINGS, "usb", r -> controls.setUsb(r.index));
    }

    private void apply(int tab, String key, Row.Apply a) { find(tab, key).apply = a; }

    /** the Charge limit row: in the Device tab's Power group only where hwd has a charge limit (bindChargeLimit) */
    private Row chargeRow;

    private Row find(int tab, String key) {
        for (Row r : rows[tab]) if (r.key.equals(key)) return r;
        return null;
    }

    /** the snapshot's values into the rows (UI thread) */
    private void bind(Controls.Snapshot s) {
        snap = s;
        Row r;
        r = find(TAB_MODE, "screen");
        r.choices = Options.screenChoices(Options.dockOffered(s.dock, s.external, s.screen));
        r.index = Options.screenIndex(s.screen, s.dock);
        r.text();
        r = find(TAB_MODE, "perf");
        // (a profiled game in front: the row edits that game's own profile; say so, not its package name)
        r.hint = s.profiled == null ? "" : MenuRows.profiled();
        find(TAB_MODE, "fan").hint = s.profiledFan ? MenuRows.profiled() : "";
        find(TAB_MODE, "hud").hint = profiles.holds(GameProfile.HUD) ? MenuRows.profiled() : "";
        find(TAB_MODE, "extradim").hint = profiles.holds(GameProfile.DIM) ? MenuRows.profiled() : "";
        // (the in-game strip's row shows the mode in force: a game's profile may hold another)
        r = find(TAB_MODE, "hud");
        r.index = hud.mode();
        r.text();
        choose(find(TAB_MODE, "dnd"), s.dnd, s.dndAccess != Boolean.FALSE && s.dnd >= 0);
        bindChargeLimit(s);
        set(find(TAB_MODE, "top"), s.top);
        set(find(TAB_MODE, "bottom"), s.bottom);
        set(find(TAB_MODE, "volume"), s.volume);
        find(TAB_MODE, "volume").step = controls.volumeStep();
        choose(find(TAB_MODE, "extradim"), s.extraDim, s.extraDim >= 0);
        set(find(TAB_MODE, "dimlevel"), s.extraDimLevel);
        choose(find(TAB_MODE, "perf"), s.perf, true);
        r = find(TAB_MODE, "fan"); choose(r, s.fan, true);
        if (s.fan < 0 && s.fanRaw != null) r.valueText = s.fanRaw;
        choose(find(TAB_SETTINGS, "pad"), s.padLayout, s.padLayout >= 0 || Options.hasCap(s.caps, "pad"));
        flag(find(TAB_SETTINGS, "padlock"), s.padLocked);
        choose(find(TAB_SETTINGS, "triggers"), s.triggers, s.triggers >= 0);
        choose(find(TAB_SETTINGS, "autolock"), s.autoLock, true);
        flag(find(TAB_SETTINGS, "bypass"), s.bypass);
        flag(find(TAB_SETTINGS, "haptics"), s.haptics);
        choose(find(TAB_SETTINGS, "leds"), s.leds, Options.hasCap(s.caps, "leds") || s.leds >= 0);
        choose(find(TAB_SETTINGS, "ledlevel"), s.ledLevel, Options.hasCap(s.caps, "leds") || s.ledLevel >= 0);
        flag(find(TAB_SETTINGS, "landscape"), s.landscape);
        r = find(TAB_SETTINGS, "rate");
        r.choices = MenuRows.rates(s.rates);
        choose(r, s.rate, s.rates.length > 1);
        flag(find(TAB_SETTINGS, "wifi"), s.wifi);
        flag(find(TAB_SETTINGS, "bt"), s.bluetooth);
        choose(find(TAB_SETTINGS, "usb"), s.usb, s.usb >= 0);
        // (a dimmed row says why: short under its label, whole at the foot while focused: T11)
        for (int t = 0; t < rows.length; t++)
            if (t != TAB_TASK) for (Row x : rows[t]) {
                x.off = x.enabled ? "" : Options.offReason(x.key, s.caps);
                x.offShort = x.enabled ? "" : Options.offShort(x.key, s.caps);
            }
        final Row rate = find(TAB_SETTINGS, "rate");
        if (!rate.enabled && s.topOff) { rate.off = Str.t(Options.OFF_TOP_OFF); rate.offShort = Str.t(Options.SHORT_TOP_OFF); }
        final Row dndRow = find(TAB_MODE, "dnd");
        if (!dndRow.enabled && s.dndAccess == Boolean.FALSE) { dndRow.off = Str.t(Options.OFF_DND); dndRow.offShort = Str.t(Options.SHORT_DND); }
        bindSave(s); // (after the loop: its own reasons)
        if (safe) {
            MenuRows.offInSafeMode(find(TAB_MODE, "hud"));         // (the strip isn't started in safe mode)
            MenuRows.offInSafeMode(dndRow);                         // (nor Do not disturb's rule)
            MenuRows.offInSafeMode(find(TAB_MODE, MenuRows.SAVE)); // (nor are profiles applied)
        }
        if (view != null) { view.setTag(s.profiled != null && !safe ? MenuRows.profileTag() : ""); view.invalidate(); }
    }

    /** the Save for this game row: what it saves for, whether that game has a profile now, or why it can't */
    private void bindSave(Controls.Snapshot s) {
        final Row r = find(TAB_MODE, MenuRows.SAVE);
        final Tasks.Entry g = game;
        final boolean daemon = !s.caps.isEmpty();
        r.enabled = g != null && daemon;
        if (!r.busy() && !saveFailed) r.valueText = MenuRows.saveValue(g != null && g.packageName.equals(s.profiled));
        r.help = g == null ? "" : MenuRows.saveHelp(g.label);
        r.off = g == null ? Str.t(Options.OFF_SAVE_NO_GAME) : daemon ? "" : Str.t(Options.OFF_HWD);
        r.offShort = g == null ? Str.t(Options.SHORT_NO_GAME) : daemon ? "" : Str.t(Options.SHORT_HWD);
    }
    /** the last save didn't take: the row says so until the menu closes */
    private boolean saveFailed;

    /** the Charge limit row put in (after Direct power supply) or taken out, as hwd has a charge limit or not */
    private void bindChargeLimit(Controls.Snapshot s) {
        final List<Row> d = rows[TAB_SETTINGS];
        final boolean in = d.contains(chargeRow);
        if (s.chargeLimitCap && !in) d.add(d.indexOf(find(TAB_SETTINGS, "bypass")) + 1, chargeRow);
        else if (!s.chargeLimitCap && in) d.remove(chargeRow);
        if (s.chargeLimitCap) choose(chargeRow, s.chargeLimit, s.chargeLimit >= 0);
        if (in != s.chargeLimitCap && view != null) view.setModel(tabs, rows);
    }

    /** (main) a profile came or went while the menu is up: its rows and its tag read again */
    private void profileChanged() {
        if (shown && view != null) refresh(view.tab());
    }

    private static void set(Row r, float v) { r.value = v; r.enabled = v >= 0; r.text(); }
    private static void choose(Row r, int i, boolean enabled) { r.index = i; r.enabled = enabled && r.choices.length > 0; r.text(); }
    private static void flag(Row r, Boolean b) { r.on = b != null && b; r.enabled = b != null; r.text(); }

    /**
     * read every backend again (worker), then show it; the switcher's list too when on the Task tab. One read waits at
     * most: tabs changed in a row (R1, R1, R1) read once, not once a tab, so a row's change (a slider's write) never
     * waits behind a queue of reads (each is seven hypnos-hwd round trips and a dozen binder calls)
     */
    private void refresh(int tab) {
        worker.removeCallbacksAndMessages(LOAD);
        worker.postAtTime(load, LOAD, SystemClock.uptimeMillis());
        if (tab == TAB_TASK) loadTasks();
    }

    private static final Object LOAD = "load", TASKS = "tasks";
    private final Runnable load = this::load;

    /** (worker) every backend read, then shown (main) */
    private void load() {
        final Controls.Snapshot s = controls.load();
        s.dnd = dnd.mode();
        s.dndAccess = dnd.access();
        ui.post(() -> bind(s));
    }

    private void loadTasks() {
        final Tasks.Entry game = this.game;	// (the UI thread's, taken once: Close game may clear it meanwhile)
        worker.removeCallbacksAndMessages(TASKS); // (one list read waits at most, the newest)
        worker.postAtTime(() -> {
            List<Tasks.Entry> es = tasks.recents(10);
            final Drawable[] icons = new Drawable[es.size() + 1];
            final List<Row> rs = new ArrayList<>();
            for (int i = 0; i < es.size(); i++) {
                Tasks.Entry e = es.get(i);
                boolean playing = game != null && e.taskId == game.taskId;
                // (X closes an app from its row, asked once; on the game's row X stays Close game, which asks too)
                Row r = MenuRows.task(e.label, MenuRows.where(screenOf(e.displayId)), playing, i == 0);
                r.tag = e;
                rs.add(r);
                icons[i] = icon(e.packageName);
            }
            rs.add(MenuRows.cleanAll(game != null, !rs.isEmpty()));
            ui.post(() -> {
                if (askingRow != null) disarm.run(); // (its row is replaced: the question goes with it)
                rows[TAB_TASK].clear();
                rows[TAB_TASK].addAll(rs);
                if (view != null) { view.setModel(tabs, rows); if (view.tab() == TAB_TASK) view.setIcons(icons); }
            });
        }, TASKS, SystemClock.uptimeMillis());
    }

    /** (worker) which screen a task is on, for the switcher (Options.SCREEN_*, -1: unknown): by the panel's physical
     *  address, not its logical id */
    private int screenOf(int displayId) {
        if (displayId < 0) return -1;
        Display t = controls.topDisplay(), b = controls.bottomDisplay();
        if (t != null && t.getDisplayId() == displayId) return Options.SCREEN_TOP;
        if (b != null && b.getDisplayId() == displayId) return Options.SCREEN_BOTTOM;
        return Options.SCREEN_EXTERNAL;
    }

    /**
     * (worker) an app's icon, drawn once into a bitmap the size MenuView draws it (36 dp): kept, the full icon (an
     * adaptive icon's layers, hundreds of pixels a side) is not, and the row draws one bitmap, not the layers
     */
    private Drawable icon(String pkg) {
        BitmapDrawable d = iconCache.get(pkg);
        if (d != null) return d;
        final Drawable full;
        try { full = app.getPackageManager().getApplicationIcon(pkg); } catch (Exception e) { return null; }
        final int px = Math.max(1, (int) (ICON_DP * app.getResources().getDisplayMetrics().density));
        final Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        full.setBounds(0, 0, px, px);
        full.draw(new android.graphics.Canvas(b));
        d = new BitmapDrawable(app.getResources(), b);
        iconCache.put(pkg, d);
        return d;
    }

    // ---- MenuView's callbacks (UI thread) --------------------------------------------------------------------------
    @Override public void changed(Row r) {
        if (r.apply == null) return;
        // (a slider dragged sends many: only the last is applied; each row is its own token)
        worker.removeCallbacksAndMessages(r);
        // a switch or a choice waits on its backend (a profile applied, hwd, a radio): the row shows the loading
        // indicator if that lasts (MenuView: after 150 ms), until it is done
        final boolean wait = r.kind != Row.SLIDER;
        if (wait) r.busyAt = SystemClock.uptimeMillis();
        worker.postAtTime(() -> {
            boolean ok;
            try { ok = r.apply.apply(r); } catch (RuntimeException e) { Log.w(TAG, r.key, e); ok = false; }
            if (!ok) {
                Log.i(TAG, "didn't take: " + r.key);
                load();
            }
            if (wait) ui.post(() -> idle(r));
        }, r, SystemClock.uptimeMillis());
        if (r.key.equals("screen")) dismiss(false); // (a display may go away under the menu)
    }

    /**
     * X on an app's row (the Apps tab): asked once as Close game is (the row says "Press X again" in the error color
     * for 3 s), then that app's task is closed, as the bottom screen's Running tab does, and the list read again. The
     * game's own row is left to Close game, so X never ends a game without Close game's own question.
     */
    @Override public boolean closeRow(Row r) {
        if (!r.key.equals("task") || !(r.tag instanceof Tasks.Entry)) return false;
        final Tasks.Entry e = (Tasks.Entry) r.tag;
        if (game != null && e.taskId == game.taskId) return false;
        if (r.busy()) return true;
        if (!confirm.press(e.taskId, SystemClock.uptimeMillis())) {
            if (view != null) view.setConfirm(false);
            unask();
            askingRow = r;
            r.asking = MenuRows.askRow();
            r.askingHelp = MenuRows.askRowHelp(e.label);
            ui.removeCallbacks(disarm);
            ui.postDelayed(disarm, Confirm.WINDOW_MS);
            if (view != null) view.invalidate();
            return true;
        }
        disarm.run();
        r.valueText = MenuRows.closing();
        r.busyAt = SystemClock.uptimeMillis();
        if (view != null) view.invalidate();
        worker.post(() -> {
            boolean ok = tasks.close(e);
            ui.post(() -> {
                if (!ok) r.valueText = MenuRows.didntClose();
                idle(r);
                if (view != null && view.tab() == TAB_TASK) loadTasks();
            });
        });
        return true;
    }

    /** r's wait is over (UI thread): its loading indicator fades out */
    private void idle(Row r) {
        r.idleAt = SystemClock.uptimeMillis();
        if (view != null) view.invalidate();
    }

    @Override public void action(Row r) {
        if (r.key.equals("task") && r.tag instanceof Tasks.Entry) {
            Tasks.Entry e = (Tasks.Entry) r.tag;
            dismiss(false);
            worker.post(() -> tasks.switchTo(e));
        } else if (r.key.equals("record")) {
            if (recorder.recording()) {
                worker.post(() -> { recorder.stop(); ui.post(this::recordRow); });
            } else {
                // the game's screen, without the menu over it: asked first whether it can start (unlocked, room on
                // the storage, the display there), the menu still up, so a reason shows on the row; then the menu
                // goes, and a start that fails after all says so in a notification
                final int target = game != null && game.displayId >= 0 ? game.displayId : android.view.Display.DEFAULT_DISPLAY;
                if (r.busy()) return;
                r.busyAt = SystemClock.uptimeMillis();
                if (view != null) view.invalidate();
                worker.post(() -> {
                    final Display d = app.getSystemService(DisplayManager.class).getDisplay(target);
                    final int why = recorder.blocked(d);
                    ui.post(() -> {
                        idle(r);
                        if (why != 0) { r.valueText = MenuRows.recordBlocked(why); recordSaid = SystemClock.uptimeMillis(); if (view != null) view.invalidate(); return; }
                        if (!shown) return; // (the menu closed meanwhile: no recording it didn't see start)
                        dismiss(true);
                        worker.post(() -> {
                            if (!recorder.start(d)) { Log.w(TAG, "recording did not start"); recorder.failed(); }
                        });
                    });
                });
            }
        } else if (r.key.equals(MenuRows.SAVE)) {
            saveProfile(r);
        } else if (r.key.startsWith("hub")) {
            // HypnOS settings (HubActivity) on the menu's own screen: its list of pages, or the page the row names
            final int target = screen.now().getDisplayId();
            final String page = r.key.length() > 4 ? r.key.substring(4) : null;
            dismiss(false);
            worker.post(() -> {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setLaunchDisplayId(target);
                try {
                    app.startActivity(HubActivity.intent(app, page), o.toBundle());
                } catch (RuntimeException e) { Log.w(TAG, "HypnOS settings", e); }
            });
        } else if (r.key.equals("settings")) {
            // Android's Settings on the menu's own screen (the touch screen, as a rule): the game stays where it is
            final int target = screen.now().getDisplayId();
            dismiss(false);
            worker.post(() -> {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setLaunchDisplayId(target);
                try {
                    app.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
                } catch (RuntimeException e) { Log.w(TAG, "settings", e); }
            });
        } else if (r.key.equals("clean")) {
            r.valueText = MenuRows.closing();
            r.busyAt = SystemClock.uptimeMillis();
            if (view != null) view.invalidate();
            final Tasks.Entry keep = game;
            worker.post(() -> {
                long mb = tasks.cleanMemory(keep);
                ui.post(() -> {
                    r.valueText = MenuRows.freed(mb);
                    idle(r);
                    if (view != null && view.tab() == TAB_TASK) loadTasks();
                });
            });
        }
    }

    /**
     * Save for this game: the menu's values now (performance, fan, the top screen's rate, Extra dim, the strip, the
     * button remaps) kept as the game's profile (GameProfile, Profiles.save); hwd applies its half at once (the game
     * is in front), the event brings the rest and the tag. The row says Saved, or that it didn't.
     */
    private void saveProfile(Row r) {
        final Tasks.Entry g = game;
        if (g == null || r.busy() || !r.enabled) return;
        final Controls.Snapshot s = snap;
        final int hudMode = hud.mode();
        r.busyAt = SystemClock.uptimeMillis();
        if (view != null) view.invalidate();
        worker.post(() -> {
            final int hz = s.rate >= 0 && s.rate < s.rates.length ? s.rates[s.rate] : -1;
            boolean ok;
            try {
                ok = profiles.save(g.packageName, GameProfile.saveLine(g.packageName, s.perf, s.fan, hz),
                    GameProfile.menuKeys(s.extraDim, hudMode, s.remap));
            } catch (RuntimeException e) {
                Log.w(TAG, "save for this game", e);
                ok = false;
            }
            final boolean took = ok;
            ui.post(() -> {
                saveFailed = !took;
                r.valueText = took ? MenuRows.saveValue(true) : MenuRows.saveFailed();
                idle(r);
                if (shown && view != null) refresh(view.tab());
            });
        });
    }

    @Override public void footer(int i) {
        switch (i) {
            case 0: dismiss(true); break;                                   // Return to game
            case 1: dismiss(false); worker.post(this::home); break;        // Home (Cocoon)
            case 2: screenshot(); break;
            case 3: closeGame(); break;
            default: break;
        }
    }

    @Override public void tab(int t) {
        if (t == TAB_TASK) loadTasks();
        else refresh(t);
    }

    @Override public void close() { dismiss(true); }

    /** Screenshot: the menu goes, then the screenshot key (KEYCODE_SYSRQ, which PhoneWindowManager takes as one) */
    private void screenshot() {
        dismiss(true);
        worker.postDelayed(() -> {
            try { new Instrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_SYSRQ); } catch (RuntimeException e) { Log.w(TAG, "screenshot", e); }
        }, 400);
    }

    /**
     * Close game: asks once (a second press within 3 s), then the game's task is removed and Home shown. The
     * question is on the button itself ("Press again": MenuView.setConfirm), where the thumb and the eye already
     * are, and goes away by itself after the 3 s. With no game behind the menu the button is off.
     */
    private void closeGame() {
        if (game == null) return;
        if (!confirm.press(GAME, SystemClock.uptimeMillis())) {
            unask();
            if (view != null) view.setConfirm(true);
            ui.removeCallbacks(disarm);
            ui.postDelayed(disarm, Confirm.WINDOW_MS);
            return;
        }
        final Tasks.Entry g = game;
        game = null;
        dismiss(false);
        worker.post(() -> { tasks.close(g); home(); });
    }

    /** (worker) Home where the player is: the TV's while docked (the top panel is dark then), else the top screen's */
    private void home() {
        if (dock.active()) dock.home(); else tasks.home();
    }

    /** the question is withdrawn (3 s passed, or the menu closed): Close game's and a row's */
    private final Runnable disarm = new Runnable() {
        @Override public void run() {
            ui.removeCallbacks(this);
            confirm.clear();
            if (view != null) view.setConfirm(false);
            unask();
        }
    };

    /** the row that asked (if one did) shows its value again */
    private void unask() {
        if (askingRow == null) return;
        askingRow.asking = "";
        askingRow.askingHelp = "";
        askingRow = null;
        if (view != null) view.invalidate();
    }

    /** for MenuActivity: the key events its window gets that are the Thor key itself (when no key handler ran) */
    boolean thorKey(KeyEvent e) {
        if (!KeyHandler.isThorKey(e)) return false;
        if (e.getAction() == KeyEvent.ACTION_UP && e.isCanceled()) key.forget(); // (the focus gone mid-press: no tap)
        else if (e.getRepeatCount() == 0) key.edge(e.getAction() == KeyEvent.ACTION_DOWN, ThorKey.HWD);
        return true;
    }

    View view() { return view; }
}
