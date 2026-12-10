package org.hypnos.launcher;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * The bottom screen's notifications, quick settings and player joined to Android (docs/gaming-lineage/launcher.md,
 * "Notifications, quick settings and the player"): BottomActivity's part. The status row's bell and player and the
 * sheet (ShadeView) are told what Notices, Media and Quick read; what the person does on them is done through those.
 * Quiet while playing (a setting, kept: "bottom.quiet", on by default): with a game in front no notification is
 * announced on the bottom screen, and the launcher's own Do Not Disturb rule comes on, off when the game goes
 * (Shade.Dnd, Notices.quietRule: never the person's own nor the Thor menu's). Its settings are in the backup's
 * "bottom" area.
 *
 * Safe mode (Safe.on): no listener, no player, no Do Not Disturb; the quick settings stay, with Restart normally first.
 */
final class ShadeLink {
    private static final String TAG = "HypnosShade";	// (not shown: a name for the system, a log or a check)
    // the settings (BottomActivity's preferences file, "hypnos"): quiet while playing; whether its Do Not Disturb rule is on by it
    static final String KEY_QUIET = Shade.KEY_QUIET, KEY_DND_OURS = Shade.KEY_DND_OURS;
    /** how often, while started and quiet while playing is on, the game in front is looked at again (ms) */
    static final long GAME_CHECK_MS = 3000;
    /** the switches read again this long after one is flipped (ms: Wi-Fi and Bluetooth take a moment) */
    static final long AGAIN_MS = 600, AGAIN_LATE_MS = 2500;

    private final Activity a;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BottomView view;
    private ShadeView shade;
    private Media media;
    private boolean started;
    // what Do Not Disturb was last looked at for, and whether the mode in force is ours (Shade.Dnd)
    private final Shade.Dnd dnd = new Shade.Dnd();
    private int arrivalsSeen;

    ShadeLink(Activity a) { this.a = a; }

    private SharedPreferences prefs() { return a.getSharedPreferences("hypnos", Activity.MODE_PRIVATE); }

    boolean quiet() { return Prefs.bool(prefs(), KEY_QUIET, true); }

    /** the views (made again with a new density): told what there is now */
    void attach(BottomView v, ShadeView s) {
        view = v;
        shade = s;
        shade.setListener(sheet);
        shade.setPlaces(Safe.on, Quick.rotates(a), !Safe.on);
        noticesChanged();
        mediaChanged();
    }

    void start() {
        if (started) return;
        started = true;
        if (!Safe.on) {
            // (a listener safe mode unbound is bound again: Notices.rebind)
            Notices.rebind(a);
            Notices.listen(noticesChanged);
            if (media == null) media = new Media(a, this::mediaChanged);
            media.start();
            main.postDelayed(gameCheck, GAME_CHECK_MS);
        }
        noticesChanged();
    }

    void stop() {
        if (!started) return;
        started = false;
        Notices.unlisten(noticesChanged);
        if (media != null) media.stop();
        main.removeCallbacks(gameCheck);
        main.removeCallbacks(switchesAgain);
        main.removeCallbacks(mediaExpiry);
    }

    // ---- the notifications -------------------------------------------------------------------------------------------
    private final Runnable noticesChanged = this::noticesChanged;

    private void noticesChanged() {
        if (view == null) return;
        boolean on = !Safe.on;
        List<Shade.Notice> l = on ? Notices.list() : java.util.Collections.<Shade.Notice>emptyList();
        boolean allowed = on && Notices.allowed(a);
        view.setNotices(on, l.size());
        shade.setWhens(whens(l));
        shade.setNotices(l, allowed);
        int now = Notices.arrivals();
        if (now > arrivalsSeen && !Shade.quiet(quiet(), gameInFront())) view.pulse();
        arrivalsSeen = now;
        dnd();
    }

    /** each notification's time as the list says it: today's a time, another day's a date (the language's own) */
    private String[] whens(List<Shade.Notice> l) {
        String[] w = new String[l.size()];
        long now = System.currentTimeMillis();
        TimeZone z = TimeZone.getDefault();
        for (int i = 0; i < w.length; i++) {
            Date d = new Date(l.get(i).when);
            w[i] = Shade.today(l.get(i).when, now, z) ? Lang.time(a, d) : Lang.date(a, d, "MMMd");	// (not shown: a date's skeleton)
        }
        return w;
    }

    // ---- the player --------------------------------------------------------------------------------------------------
    private final Runnable mediaExpiry = this::mediaChanged;

    private void mediaChanged() {
        if (view == null) return;
        boolean shown = media != null && !Safe.on && media.shown();
        view.setPlayer(shown, media == null ? null : media.title(), media != null && media.playing());
        // (paused: the player goes from the row once the pause is long, Shade.MEDIA_KEEP_MS)
        main.removeCallbacks(mediaExpiry);
        // (from the pause, not from now: a look meanwhile, a start of the screen, doesn't keep it longer)
        long left = shown ? media.leavesIn() : -1;
        if (left >= 0) main.postDelayed(mediaExpiry, left);
    }

    void media(int what) { if (media != null && !media.control(what)) Log.i(TAG, "no session to tell"); }

    // ---- quiet while playing: Do Not Disturb -------------------------------------------------------------------------
    private boolean gameInFront() { return Games.running() && !HomeActivity.inFront(); }

    private final Runnable gameCheck = new Runnable() {
        @Override public void run() { dnd(); if (started) main.postDelayed(this, GAME_CHECK_MS); }
    };

    /** asks for Do Not Disturb as a game comes to the front, gives it back as it goes (only when the want changes) */
    void dnd() {
        if (Safe.on || !Notices.connected()) return;
        // (ours as kept: a launcher that ended mid-game left its mode on, given back at this process's first look)
        if (dnd.looked < 0) dnd.ours = Prefs.bool(prefs(), KEY_DND_OURS, false);
        if (dnd.look(quiet(), gameInFront(), Notices.filter(), on -> Notices.quietRule(a, a.getString(R.string.bottom_quiet), on)))
            prefs().edit().putBoolean(KEY_DND_OURS, dnd.ours).apply();
    }

    // ---- the quick settings ------------------------------------------------------------------------------------------
    /** the sheet open again as a Bundle kept it (a process death, a remade view), its settings read first */
    void restore(android.os.Bundle b) {
        if (shade == null || !ShadeView.wasOpen(b)) return;
        switchesRead();
        shade.restore(b);
        shade.requestFocus();
    }

    /** the sheet opened on page p, its settings read first */
    void open(int p) {
        if (shade == null) return;
        switchesRead();
        noticesChanged();
        shade.open(p);
        shade.requestFocus();
    }

    private final Runnable switchesAgain = this::switchesRead;

    private void switchesRead() {
        if (shade == null) return;
        for (int q : new int[] { Shade.Q_WIFI, Shade.Q_BT, Shade.Q_AIRPLANE, Shade.Q_ROTATE }) shade.setState(q, Quick.state(a, q));
        shade.setState(Shade.Q_QUIET, quiet() ? Shade.ON : Shade.OFF);
        int b = Quick.brightness(a);
        int[] v = Quick.volume(a);
        shade.setLevels(Math.max(0, b), 255, Math.max(0, v[0]), Math.max(1, v[1]));
    }

    private void again() {
        main.removeCallbacks(switchesAgain);
        main.postDelayed(switchesAgain, AGAIN_MS);
        main.postDelayed(switchesAgain, AGAIN_LATE_MS);
    }

    private void refused(int name) {
        Toast.makeText(a, a.getString(R.string.bottom_setting_failed, a.getString(name)), Toast.LENGTH_SHORT).show();
        if (shade != null) shade.close();
    }

    private static int nameOf(int q) {
        switch (q) {
            case Shade.Q_WIFI: return R.string.firstrun_wifi;
            case Shade.Q_BT: return R.string.bottom_bluetooth;
            case Shade.Q_AIRPLANE: return R.string.bottom_airplane;
            case Shade.Q_ROTATE: return R.string.bottom_rotate;
            case Shade.Q_BRIGHT: return R.string.bottom_brightness;
            default: return R.string.bottom_volume;
        }
    }

    // (a slider refused once: its page opened once, not at every step of a drag)
    private boolean levelRefused;

    private final ShadeView.Listener sheet = new ShadeView.Listener() {
        @Override public void toggle(int q) {
            if (q == Shade.Q_QUIET) {
                boolean on = !quiet();
                prefs().edit().putBoolean(KEY_QUIET, on).apply();
                shade.setState(q, on ? Shade.ON : Shade.OFF);
                dnd();
                return;
            }
            if (q == Shade.Q_NOTICES) { shade.open(ShadeView.NOTICES); return; }
            int s = shade.state(q);
            if (s == Shade.NONE) { Quick.page(a, q); shade.close(); return; }
            if (Quick.flip(a, q, s != Shade.ON)) { shade.setState(q, s == Shade.ON ? Shade.OFF : Shade.ON); again(); }
            else refused(nameOf(q));
        }
        @Override public void level(int q, int value) {
            boolean ok = q == Shade.Q_BRIGHT ? Quick.brightness(a, value) : Quick.volume(a, value);
            if (ok) { levelRefused = false; return; }
            if (levelRefused) return;
            levelRefused = true;
            Quick.page(a, q);
            refused(nameOf(q));
        }
        @Override public void restart() { HomeActivity.restartNormally(a); }
        @Override public void open(Shade.Notice n) {
            shade.close();
            if (!Notices.open(a, n)) Toast.makeText(a, R.string.bottom_notice_failed, Toast.LENGTH_SHORT).show();
        }
        @Override public void dismiss(Shade.Notice n) { Notices.dismiss(n); }
        @Override public void clearAll() { Notices.clearAll(); }
        @Override public void allow() {
            if (Notices.allow(a)) noticesChanged();
            else shade.close();
        }
        @Override public void closed() { if (view != null) view.requestFocus(); }
    };

    // ---- the backup ("bottom": quiet while playing, the app or game opened at startup) -------------------------------
    /** the bottom screen's area in HypnOS's backup (BackupFormat), registered once per process */
    static void backup(Activity a) {
        final SharedPreferences p = a.getApplicationContext().getSharedPreferences("hypnos", Activity.MODE_PRIVATE);
        BackupFormat.register(new BackupFormat.Area() {
            @Override public String name() { return "bottom"; }	// (not shown: the area's name in the file)
            @Override public Map<String, Object> save() {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("version", 1L);	// (not shown: a JSON key)
                m.put("prefs", BackupPrefs.save(p, Shade::backedUp));	// (not shown: a JSON key)
                return m;
            }
            @Override public void restore(Map<String, Object> data, boolean replace) {
                Map<String, Object> saved = BackupFormat.object(data.get("prefs"));	// (not shown: a JSON key)
                if (saved != null) BackupPrefs.restore(p, saved, replace, Shade::backedUp);
            }
        });
    }

}
