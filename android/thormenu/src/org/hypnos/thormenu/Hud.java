package org.hypnos.thormenu;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.window.TaskFpsCallback;

import java.lang.reflect.Method;
import java.util.TimeZone;
import java.util.concurrent.Executor;

/**
 * The in-game strip (docs/gaming-lineage/hud.md): a thin pill in the top right corner of the top screen while a game
 * plays there. Off, Battery and time, or Full (frame rate, temperature, battery, time), chosen on the Thor menu's
 * Quick tab ("In-game display") and kept across boots.
 *
 * What it must never do, and how:
 *   - take focus or input: its window is FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE with no input channel at all
 *     (INPUT_FEATURE_NO_INPUT_CHANNEL), and a trusted overlay (INTERNAL_SYSTEM_WINDOW), so a touch under it reaches
 *     the game as if it were not there. If the trusted flag can't be set, the window is drawn at 0.8 opacity, the
 *     most an untrusted window may have without blocking the touches under it.
 *   - cost anything while Off: nothing is registered, no window exists, no timer runs (stop()).
 *   - cost frames while on: the window is 288 x 28 dp, one small layer for the compositor; it is redrawn only when
 *     its text changed, at most once a second (Battery and time: once a minute, and when the percent changes), and
 *     for the few frames of a change's motion (HudView: it fades in and out, its width springs).
 *     Nothing is allocated per frame (HudView) or per tick (the time is arithmetic on the clock; the battery arrives
 *     by broadcast). Full asks hypnos-hwd for the temperature every third tick on the worker thread.
 *
 * On, with no game in front of the top screen: only the task-stack listener is registered (it runs when a task
 * changes, never on a timer); there is no window and no tick.
 *
 * The frame rate is the system's own count for the game's task: WindowManager.registerTaskFpsCallback (a system API
 * since Android 13; ACCESS_FPS_COUNTER, which the platform signature grants), fed by SurfaceFlinger's FpsReporter.
 * Unverified on a Thor: where it can't be registered, or reports nothing, the field is simply not there.
 */
final class Hud {
    private static final String TAG = "ThorMenu";
    private static final String KEY = "hud";
    private static final long SETTLE_MS = 250;
    /** how long a field just asked for (the frame rate, the temperature) keeps its place before it is given up */
    private static final long EXPECT_MS = 2000;
    /** a strip fading out is taken away at the latest this long after (no frame drawn: the screen went off) */
    private static final long FADE_OUT_MAX_MS = 600;

    private final Context app;
    private final Controls controls;
    private final Tasks tasks;
    private final Handler ui, worker;
    /** the time the battery lasts (worker) */
    private final BatteryLeft left = new BatteryLeft();
    /** a per-game profile's mode for the strip (Profiles: the game in front's), -1: the owner's own (kept: KEY) */
    private int held = -1;
    private final SharedPreferences prefs;
    final HudModel model = new HudModel();

    private volatile boolean armed;     // a mode other than Off: the task listener is registered (read by displaysChanged)
    private TaskStackListener listener;
    // while shown (main thread)
    private HudView view;
    private WindowManager wm;
    private int shownTask = -1;
    private boolean fpsOn, screenOn = true, h24 = true;
    private int ticks;
    private TimeZone zone;
    private final Runnable look = this::look, tick = this::tick, readTemp = this::readTemp, refresh = this::refresh;
    /** the screen going off and on, the clock's zone and format, the language: while the strip is shown */
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { received(i); }
    };
    /** the battery: only while the strip is shown and the screen is on (HudModel.listening) */
    private final BroadcastReceiver battery = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { received(i); }
    };
    private boolean batteryOn;
    /**
     * the frame-rate callback (a TaskFpsCallback), made when Full first wants it, in fps's try: not with Hud, where a
     * hidden class that's gone or changed would stop ThorMenu's start, not only the frame rate; null until then
     */
    private Object fpsCallback;

    private static final Executor DIRECT = Runnable::run;

    Hud(Context app, Controls controls, Tasks tasks, Handler ui, Handler worker, SharedPreferences prefs) {
        this.app = app;
        this.controls = controls;
        this.tasks = tasks;
        this.ui = ui;
        this.worker = worker;
        this.prefs = prefs;
        model.mode(HudModel.clamp(Prefs.getInt(prefs, KEY, HudModel.OFF)));
    }

    int mode() { return model.mode(); }

    /** the process started: the strip as it was left */
    void start() { ui.post(this::apply); }

    /** the Quick tab's row (worker thread): kept, then applied (while a game's profile holds the strip, kept only:
     *  Menu edits the profile then, so this is the owner's own for after it) */
    boolean setMode(int mode) {
        final int m = HudModel.clamp(mode);
        prefs.edit().putInt(KEY, m).apply();
        ui.post(() -> { if (held < 0) { model.mode(m); apply(); } });
        return true;
    }

    /** (worker) the kept mode applied again (a backup restored it) */
    void reload() { setMode(Prefs.getInt(prefs, KEY, HudModel.OFF)); }

    /** (any thread) a per-game profile's mode while its game is in front, or -1: the owner's own again. Not kept */
    void hold(int mode) {
        final int m = mode < 0 ? -1 : HudModel.clamp(mode);
        ui.post(() -> {
            if (m == held) return;
            held = m;
            final int now = m >= 0 ? m : HudModel.clamp(Prefs.getInt(prefs, KEY, HudModel.OFF));
            if (now == model.mode()) return;
            model.mode(now);
            apply();
        });
    }

    // ---- on and off (main thread) --------------------------------------------------------------------------------
    private void apply() {
        if (model.mode() == HudModel.OFF) { stop(); return; }
        if (!armed) {
            armed = true;
            try {
                listener = new TaskStackListener() {
                    @Override public void onTaskStackChanged() { changed(); }
                    @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) { changed(); }
                    @Override public void onTaskRemoved(int taskId) { changed(); }
                    // (the game moved to the other screen: the strip is the top screen's)
                    @Override public void onTaskDisplayChanged(int taskId, int displayId) { changed(); }
                };
                ActivityTaskManager.getInstance().registerTaskStackListener(listener);
            } catch (Throwable e) {
                Log.w(TAG, "hud: no task listener", e);
            }
        }
        // (a mode changed while shown: the same window, no blink; the frame-rate callback comes or goes with Full, and
        // the fields Full adds keep their places until they arrive)
        if (view != null) remode();
        changed();
    }

    /** the process's end (Menu.stop): everything goes, as Off */
    void close() { stop(); }

    /** Off: everything goes */
    private void stop() {
        hide();
        worker.removeCallbacks(look);
        if (!armed) return;
        armed = false;
        try {
            ActivityTaskManager.getInstance().unregisterTaskStackListener(listener);
        } catch (Throwable e) {
            Log.w(TAG, "hud: task listener", e);
        }
        listener = null;
    }

    private void changed() {
        worker.removeCallbacks(look);
        worker.postDelayed(look, SETTLE_MS);
    }

    /**
     * (any thread: Menu's display listener and the screens' state) a display came, went or changed, or the screens'
     * mode did: the top screen may have gone dark or come back without a task changing. Off: nothing (no lookup).
     */
    void displaysChanged() { if (armed) changed(); }

    /** (main) the colors or "High contrast text" changed: the strip shown takes them now, not at the next game */
    void restyle() {
        if (view == null) return;
        view.setTheme(Palette.read(app));
        view.setHighContrast(Lang.highTextContrast(app));
    }

    /** (worker) after a burst of task changes: is a game in front on the top screen? */
    private void look() {
        final Tasks.Entry game = tasks.game();
        final Display top = controls.topDisplay();
        final boolean on = game != null && top != null && game.displayId == top.getDisplayId();
        ui.post(() -> {
            if (!armed) return;
            final boolean lit = top != null && Controls.isLit(top.getState());
            if (!HudModel.visible(model.mode(), on, lit)) { hide(); return; }
            if (view != null && shownTask == game.taskId) return;
            hide();
            show(top, game.taskId);
        });
    }

    // ---- the window (main thread) ----------------------------------------------------------------------------------
    private void show(Display d, int taskId) {
        Context c;
        try {
            c = app.createDisplayContext(d).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "hud: no window context", e);
            return;
        }
        float dp = c.getResources().getDisplayMetrics().density;
        WindowManager w = c.getSystemService(WindowManager.class);
        model.words(words());
        HudView v = new HudView(c, model, Palette.read(app), dp);
        v.setHighContrast(Lang.highTextContrast(app));
        v.setRtl(Str.rtl());
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            Math.round(HudView.WINDOW_W * dp), Math.round(HudView.WINDOW_H * dp),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.x = Math.round(HudView.MARGIN * dp);
        lp.y = Math.round(HudView.MARGIN * dp);
        lp.setTitle("ThorMenuHud");
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.windowAnimations = 0;
        if (!trusted(lp)) lp.alpha = 0.8f; // (InputManager's maximum obscuring opacity: touches still pass under it)
        noInputChannel(lp);
        try {
            w.addView(v, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "hud: the window was refused", e);
            return;
        }
        view = v;
        wm = w;
        v.fadeIn();
        shownTask = taskId;
        screenOn = true;
        ticks = 0;
        zone = TimeZone.getDefault();
        h24 = DateFormat.is24HourFormat(app);
        model.noFps();
        model.temp(HudModel.UNKNOWN);
        // the screen and the clock's zone and format; the battery (sticky: the first answer comes at once) and the
        // frame rate while the screen is on (listen)
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_LOCALE_CHANGED);
        app.registerReceiver(receiver, f, null, ui, Context.RECEIVER_NOT_EXPORTED);
        listen();
        expect();
        ui.removeCallbacks(tick);
        tick();
    }

    /**
     * (main) the battery's broadcasts and the frame-rate callback registered or not, as HudModel.listening says for
     * now: with the screen off, or the strip gone, neither (only the screen's broadcast, to come back on)
     */
    private void listen() {
        final int want = HudModel.listening(model.mode(), view != null, screenOn);
        final boolean bat = (want & HudModel.LISTEN_BATTERY) != 0, f = (want & HudModel.LISTEN_FPS) != 0;
        if (bat && !batteryOn) {
            batteryOn = true;
            final Intent sticky = app.registerReceiver(battery, new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, ui,
                Context.RECEIVER_NOT_EXPORTED);
            if (sticky != null) received(sticky);
        } else if (!bat && batteryOn) {
            batteryOn = false;
            try { app.unregisterReceiver(battery); } catch (RuntimeException e) { Log.w(TAG, "hud: battery", e); }
        }
        if (f && !fpsOn) fpsOn = fps(wm, true, shownTask);
        else if (!f && fpsOn) { fps(wm, false, shownTask); fpsOn = false; }
    }

    /**
     * The strip's words and clock in the language now (HudModel.Words): the resources' templates, the locale's best
     * time patterns for hours and minutes (12 and 24 hours: is24HourFormat picks one at each tick) and its digits.
     */
    private HudModel.Words words() {
        Lang.apply(app);
        final java.util.Locale l = Str.locale();
        final java.text.DecimalFormatSymbols d = java.text.DecimalFormatSymbols.getInstance(l);
        return HudModel.Words.of(Str.t(R.string.hud_fps), Str.t(R.string.hud_temp), Str.t(R.string.hud_battery),
            Str.t(R.string.hud_left), DateFormat.getBestDateTimePattern(l, "Hm"), DateFormat.getBestDateTimePattern(l, "hm"),
            d.getZeroDigit(), d.getMinusSign());
    }

    /** the mode changed while the strip is up: the frame rate's callback follows it, then a tick at once */
    private void remode() {
        listen();
        ticks = 0;
        expect();
        ui.removeCallbacks(tick);
        tick();
    }

    /** the fields Full shows that are on their way keep their places a while (the strip grows once, not per field) */
    private void expect() {
        final long until = SystemClock.uptimeMillis() + EXPECT_MS;
        model.expect(HudModel.FPS, fpsOn ? until : 0);
        model.expect(HudModel.TEMP, HudModel.wantsTemp(model.mode()) ? until : 0);
        model.expect(HudModel.LEFT, HudModel.wantsTemp(model.mode()) && !model.charging ? until : 0); // (read with it)
    }

    private void hide() {
        ui.removeCallbacks(tick);
        worker.removeCallbacks(readTemp);
        if (view == null) return;
        try { app.unregisterReceiver(receiver); } catch (RuntimeException e) { Log.w(TAG, "hud: receiver", e); }
        // the strip fades out, then its window goes (or a little later at the latest, if no frame is drawn)
        final HudView v = view;
        final WindowManager w = wm;
        view = null;
        listen(); // (nothing: the battery and the frame rate go)
        final Runnable remove = new Runnable() {
            private boolean done;
            @Override public void run() {
                if (done) return;
                done = true;
                ui.removeCallbacks(this);
                try { w.removeViewImmediate(v); } catch (RuntimeException e) { Log.w(TAG, "hud: window", e); }
            }
        };
        v.fadeOut(remove);
        ui.postDelayed(remove, FADE_OUT_MAX_MS);
        view = null;
        wm = null;
        shownTask = -1;
    }

    private void received(Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
            int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            model.battery(level < 0 || scale <= 0 ? HudModel.UNKNOWN : level * 100 / scale,
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL);
            refresh(); // (at once: the tick may be most of a minute away)
        } else if (Intent.ACTION_SCREEN_OFF.equals(a)) {
            // (dark: no tick, no temperature, no battery, no frame rate until it is lit again)
            screenOn = false;
            ui.removeCallbacks(tick);
            worker.removeCallbacks(readTemp);
            worker.post(left::reset); // (the draw while dark is not the game's: the estimate starts again when lit)
            listen();
        } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
            screenOn = true;
            listen(); // (the battery as it is now, at once: sticky)
            ticks = 0;
            expect();
            ui.removeCallbacks(tick);
            tick();
        } else {
            zone = TimeZone.getDefault();
            h24 = DateFormat.is24HourFormat(app);
            // (another language: its words and its clock's shape; another 12/24-hour setting comes as TIME_CHANGED)
            if (Intent.ACTION_LOCALE_CHANGED.equals(a)) {
                model.words(words());
                if (view != null) view.setRtl(Str.rtl());
            }
            // (the clock moved: read again now, and the minute's tick from the new time)
            if (screenOn) { ui.removeCallbacks(tick); tick(); }
        }
    }

    /** while shown and the screen is on (each second; when the minute turns in Battery and time): the clock, then a
     * redraw if the text changed */
    private void tick() {
        if (view == null || !screenOn) return;
        int mod = HudModel.minuteOfDay(System.currentTimeMillis(), zone.getOffset(System.currentTimeMillis()));
        model.time(mod / 60, mod % 60, h24);
        if (HudModel.wantsTemp(model.mode()) && ticks++ % HudModel.TEMP_EVERY == 0) worker.post(readTemp);
        if (model.format(SystemClock.uptimeMillis())) view.invalidate();
        ui.postDelayed(tick, HudModel.nextTickMs(model.mode(), System.currentTimeMillis()));
    }

    /** (worker) the temperature from hypnos-hwd; none (no daemon, no zone it may read): the field stays out. And the
     *  time the battery lasts (BatteryLeft, from Android's battery counters: no daemon needed) */
    private void readTemp() {
        final int t = HudModel.tempOf(Hwd.request("STATS"));
        int l = -1;
        try {
            final long[] b = controls.battery();
            l = left.update(b[0], b[1], b[2] != 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "hud: battery counters", e);
        }
        final int minutes = l;
        ui.post(() -> {
            final boolean first = model.len[HudModel.TEMP] == 0;
            model.temp(t);
            model.left(minutes);
            if (first) refresh(); // (the first reading shows at once, in its kept place; later ones with the tick)
        });
    }

    /** a field arrived between ticks: the strip shows it now if it changed */
    private void refresh() {
        if (view != null && screenOn && model.format(SystemClock.uptimeMillis())) view.invalidate();
    }

    // ---- the hidden corners (reflection: the app also compiles against the public SDK) ---------------------------------
    /** the frame-rate callback registered or unregistered for a task; false: not available here */
    private boolean fps(WindowManager w, boolean on, int taskId) {
        try {
            if (on) {
                if (fpsCallback == null) fpsCallback = new TaskFpsCallback() {
                    // (a binder thread, through DIRECT: two volatile writes; the next tick shows it, or at once the first
                    // one, into the place kept for it)
                    @Override public void onFpsReported(float f) {
                        model.fps(f, SystemClock.uptimeMillis());
                        if (model.len[HudModel.FPS] == 0) ui.post(refresh);
                    }
                };
                Method m = WindowManager.class.getMethod("registerTaskFpsCallback", int.class, Executor.class, TaskFpsCallback.class);
                m.invoke(w, taskId, DIRECT, fpsCallback);
            } else {
                if (fpsCallback != null) WindowManager.class.getMethod("unregisterTaskFpsCallback", TaskFpsCallback.class).invoke(w, fpsCallback);
                model.noFps();
            }
            return true;
        } catch (Throwable e) {
            // (no such method on this Android, ACCESS_FPS_COUNTER not granted, the task gone meanwhile)
            Log.i(TAG, "hud: no frame-rate source: " + (e.getCause() != null ? e.getCause() : e));
            model.noFps();
            return false;
        }
    }

    private static boolean trusted(WindowManager.LayoutParams lp) {
        try {
            WindowManager.LayoutParams.class.getMethod("setTrustedOverlay").invoke(lp);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static void noInputChannel(WindowManager.LayoutParams lp) {
        try {
            java.lang.reflect.Field f = WindowManager.LayoutParams.class.getField("inputFeatures");
            f.setInt(lp, f.getInt(lp) | 1 /* INPUT_FEATURE_NO_INPUT_CHANNEL */);
        } catch (Throwable e) {
            // (FLAG_NOT_TOUCHABLE and FLAG_NOT_FOCUSABLE alone already keep input away)
        }
    }
}
