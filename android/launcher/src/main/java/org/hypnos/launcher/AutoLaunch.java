package org.hypnos.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Toast;

import java.util.List;

/**
 * Open at startup (parity row apps.auto_launch; docs/gaming-lineage/launcher.md): the one app or game a person chose in
 * its options on the bottom screen opens by itself once per boot. The rules are AutoRules' (host-tested); this is their
 * Android side: the choice kept in the launcher's preferences (credential storage: the launcher starts after the first
 * unlock), the boot's number (Settings.Global.BOOT_COUNT), safe mode (PackageManager.isSafeMode), the first frame (a
 * frame-commit callback on the window that offered), the boot animation's end (HomeActivity.afterBootAnimation), the
 * notice (a toast on the top screen), B (key()) and the start itself, on the top screen as the drawer starts apps
 * and games (Games.app, Games.launch).
 */
final class AutoLaunch {
    private AutoLaunch() {}

    private static final String TAG = "HypnosAutoLaunch";	// (not shown: a name for the system, a log or a check)
    private static final String KEY = "autostart", KEY_BOOT = "autostart.boot";	// (not shown: preferences' keys)
    /** a chosen game not in the library yet (the card read late): waited for this long at most */
    private static final long LIBRARY_WAIT_MS = 30_000;

    private static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("hypnos", Context.MODE_PRIVATE); }

    /**
     * the choice now (AutoRules' string), or null: none; whatever the file holds under the key (AutoRules.choiceOf: an
     * int there was a ClassCastException on the main thread)
     */
    static String choice(Context c) {
        // (through Prefs, as every read of the launcher's preferences: another type there is logged, removed and read as
        // none; AutoRules.choiceOf then drops a string that names nothing)
        try { return AutoRules.choiceOf(Prefs.string(prefs(c), KEY, null)); }
        catch (RuntimeException e) { Log.e(TAG, "the preferences can't be read: " + e); return null; }
    }

    /** the boot last handled (-1: never), through Prefs: another type there is as good as none */
    private static int lastBoot(Context c) {
        try { return Prefs.integer(prefs(c), KEY_BOOT, -1); }
        catch (RuntimeException e) { Log.e(TAG, "the preferences can't be read: " + e); return -1; }
    }

    /** whether this app's or game's option is on */
    static boolean chosen(Context c, String item) { return item != null && item.equals(choice(c)); }

    /** the option flipped on item (AutoRules.toggle): true: it is the one now, false: none is */
    static boolean toggle(Context c, String item) {
        String now = AutoRules.toggle(choice(c), item);
        SharedPreferences.Editor e = prefs(c).edit();
        if (now == null) e.remove(KEY); else e.putString(KEY, now);
        save(c, e);
        return now != null;
    }

    /** the choice set as it is (the first run's list: an app's choice, or null: none) */
    static void set(Context c, String choice) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (AutoRules.target(choice) == null) e.remove(KEY); else e.putString(KEY, choice);
        save(c, e);
    }

    /**
     * The change written, on a thread (commit, not apply: apply never says whether the disk took it). A full disk (or a
     * read-only data partition) keeps it in memory only, until the launcher restarts: the person is told it wasn't
     * saved (bottom_not_saved), where before the switch showed on and the next boot had forgotten it.
     */
    private static void save(Context c, SharedPreferences.Editor e) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            boolean ok;
            try { ok = e.commit(); } catch (RuntimeException x) { ok = false; }
            if (ok) return;
            Log.e(TAG, "the choice could not be written (the storage full?)");
            Core.ui.post(() -> Toast.makeText(app, R.string.bottom_not_saved, Toast.LENGTH_LONG).show());
        }, "hypnos-autostart-save").start();
    }

    /** an app's or a game's choice string, from the tile the bottom screen shows (null: neither) */
    static String of(Tile t) {
        if (t == null) return null;
        if (t.payload instanceof Apps.Entry) { Apps.Entry e = (Apps.Entry) t.payload; return AutoRules.app(e.pkg, e.activity); }
        if (t.payload instanceof Library.Game) return AutoRules.game(GamePage.key((Library.Game) t.payload));
        return null;
    }

    private static boolean offered;
    private static AutoRules.Countdown countdown;
    private static Toast notice;

    /**
     * A screen of the launcher is up (Home's or the bottom screen's onCreate, onResume): once per start of the process,
     * the rules decide; if the choice is to open, it waits for this window's first frame and the boot animation, shows
     * the notice and opens it GRACE_MS later unless B came meanwhile.
     */
    static void offer(Activity a) {
        if (offered) return;
        offered = true;
        // (the preferences' first read, the boot count, safe mode and the first run's helper are disk and binder calls:
        // on a thread of their own, off the first frame's path; the rules then decide on the main thread)
        final Context c = a.getApplicationContext();
        new Thread(() -> {
            try {
                String choice = choice(c);
                if (choice == null) { Log.i(TAG, "not opened at this start: nothing chosen"); return; }
                int boot = Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
                // (the launcher's own safe mode, Safe.on, as Android's: a launcher that just crashed twice opens nothing by itself)
                boolean safe = Safe.on || c.getPackageManager().isSafeMode(), pending = FirstRunActivity.pending(c);
                int last = lastBoot(c);
                Core.ui.post(() -> decide(a, c, choice, safe, pending, boot, last));
            } catch (RuntimeException e) {
                Log.w(TAG, "open at startup: not offered", e);
            }
        }, "hypnos-autostart").start();
    }

    private static void decide(Activity a, Context c, String choice, boolean safe, boolean pending, int boot, int last) {
        try {
            int why = AutoRules.decide(choice, safe, pending, boot, last, SystemClock.elapsedRealtime(), Games.running() || Games.starting());
            if (why != AutoRules.START) { Log.i(TAG, "not opened at this start: " + why); return; }
            // (the screen that offered gone meanwhile: the other one's, if it is up)
            if (a.isDestroyed() || a.isFinishing()) a = HomeActivity.current != null ? HomeActivity.current : BottomActivity.current;
            if (a == null) return;
            // (kept at once: a launcher that dies while it counts doesn't open it again in the same boot)
            prefs(c).edit().putInt(KEY_BOOT, boot).apply();
            final AutoRules.Countdown cd = countdown = new AutoRules.Countdown(now());
            View decor = a.getWindow().getDecorView();
            decor.getViewTreeObserver().registerFrameCommitCallback(() -> Core.ui.post(() -> { if (countdown == cd && cd.frame(now())) counting(c, choice); }));
            decor.invalidate();
            HomeActivity.afterBootAnimation(() -> { if (countdown == cd && cd.bootGone(now())) counting(c, choice); });
            // (the window made again or hidden before it drew: its frame never comes; the start goes on without it)
            Core.ui.postDelayed(() -> { if (countdown == cd && cd.late(now())) counting(c, choice); }, AutoRules.FRAME_WAIT_MS);
        } catch (RuntimeException e) {
            Log.w(TAG, "open at startup: not offered", e);
        }
    }

    private static long now() { return SystemClock.uptimeMillis(); }

    /** the notice up (the top screen's, else this one's), the start GRACE_MS later */
    private static void counting(Context c, String choice) {
        Context on = HomeActivity.current != null ? HomeActivity.current : BottomActivity.current != null ? BottomActivity.current : c;
        String name = nameOf(choice);
        notice = Toast.makeText(on, on.getString(R.string.bottom_autostart_notice, Lang.isolate(name)), Toast.LENGTH_LONG);
        notice.show();
        Core.ui.postDelayed(AutoLaunch::fire, AutoRules.GRACE_MS);
    }

    /**
     * Any key of either screen's activity, first (BottomActivity's and HomeActivity's dispatchKeyEvent): while the
     * start waits or counts, B (Back, Esc) keeps Home. true: taken.
     */
    static boolean key(KeyEvent e) {
        if (countdown == null || e.getAction() != KeyEvent.ACTION_DOWN) return false;
        int was = countdown.state();
        if (!countdown.key(e.getKeyCode())) return false;
        Log.i(TAG, "kept Home: B held");
        if (notice != null) notice.cancel();
        if (was == AutoRules.Countdown.COUNT && Core.app != null) {
            Toast.makeText(HomeActivity.current != null ? HomeActivity.current : Core.app, R.string.bottom_autostart_kept, Toast.LENGTH_SHORT).show();
        }
        countdown = null;
        // (the up of the B that kept Home is no Back for the screen: Keys.back acts on an up whose down it saw)
        return true;
    }

    private static void fire() {
        if (countdown == null || !countdown.fire(now())) return;
        countdown = null;
        Context c = Core.app;
        String choice = choice(c);
        // (something started meanwhile, by the person: it isn't covered over)
        if (choice == null || Games.running() || Games.starting()) return;
        if (AutoRules.isApp(choice)) openApp(c, AutoRules.target(choice));
        else openGame(c, AutoRules.target(choice), SystemClock.uptimeMillis());
    }

    private static void openApp(Context c, String target) {
        new Thread(() -> {
            Apps.Entry found = null;
            for (Apps.Entry e : Apps.list()) if ((e.pkg + "/" + e.activity).equals(target)) { found = e; break; }
            final Apps.Entry e = found;
            Core.ui.post(() -> {
                if (e == null) { Log.w(TAG, "the app to open at startup isn't installed: " + target); return; }
                if (!Games.starting()) Games.app(c, e, Display.DEFAULT_DISPLAY, null);
            });
        }, "hypnos-autostart").start();
    }

    /** the game, once the library has it (the card can be read after Home is up), for LIBRARY_WAIT_MS at most */
    private static void openGame(Context c, String key, long since) {
        Library.Game g = game(key);
        if (g != null) { if (!Games.starting() && !Games.running()) Games.launch(c, g, Display.DEFAULT_DISPLAY, null); return; }
        if (SystemClock.uptimeMillis() - since > LIBRARY_WAIT_MS) { Log.w(TAG, "the game to open at startup isn't in the library: " + key); return; }
        Core.ui.postDelayed(() -> openGame(c, key, since), 1000);
    }

    private static Library.Game game(String key) {
        for (Library.Sys s : Core.library.systems) for (Library.Game g : s.games) if (GamePage.key(g).equals(key)) return g;
        return null;
    }

    /** the choice's name for the notice: the app's label or the game's title as known now, else what it is kept as */
    static String nameOf(String choice) {
        String t = AutoRules.target(choice);
        if (AutoRules.isGame(choice)) { Library.Game g = game(t); if (g != null) return g.title; }
        else {
            List<Apps.Entry> l = Apps.ready();
            if (l != null) for (Apps.Entry e : l) if ((e.pkg + "/" + e.activity).equals(t)) return e.label;
            String p = AutoRules.pkg(choice);
            if (p != null) return p;
        }
        int s = t.lastIndexOf('/');
        return Library.title(s >= 0 ? t.substring(s + 1).replaceFirst("\\.[^.]*$", "") : t);
    }
}
