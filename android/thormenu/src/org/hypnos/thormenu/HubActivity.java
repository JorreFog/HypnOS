package org.hypnos.thormenu;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * HypnOS settings on the screen (docs/gaming-lineage/settings.md): HubModel's pages drawn by a MenuView, on the bottom
 * screen. It is opened by an intent anyone may send (ACTION, optionally EXTRA_PAGE = one of HubModel.KEYS): the
 * launcher's options sheet, the Thor menu's "HypnOS settings" and "More controller settings" rows. Started on another
 * screen (the launcher's top one), it starts itself again on the menu's screen, so a caller needs no display logic.
 *
 * This class is the device's side of HubModel (Port: hypnos-hwd, the launcher's bridge, the navigation bar's property,
 * what the build and the storage say) and its view (Screen: a MenuView in hub mode). Everything slow runs on ThorMenu's
 * worker thread. It needs no permission ThorMenu didn't have, but one: the launcher's signature permission for its
 * bridge (org.hypnos.launcher.permission.HUB).
 */
public final class HubActivity extends Activity implements MenuView.Callbacks, HubModel.Port, HubModel.Screen {
    public static final String ACTION = "org.hypnos.settings.OPEN", EXTRA_PAGE = "page";
    private static final String EXTRA_MOVED = "org.hypnos.thormenu.moved";
    static final Uri LAUNCHER = Uri.parse("content://org.hypnos.launcher.hub");
    static final String NAVBAR = "persist.hypnos.navbar", UPDATER = "org.lineageos.updater";
    private static final String TAG = "ThorMenu";

    private MenuView view;
    private HubModel model;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean gone, started;

    /** the intent that opens the hub (page: one of HubModel.KEYS, or null for the list of pages) */
    static Intent intent(Context c, String page) {
        Intent i = new Intent(c, HubActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (page != null) i.putExtra(EXTRA_PAGE, page);
        return i;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        // the bottom screen (the Thor menu's own rule: the top one when the bottom is off, the TV when docked)
        Lang.apply(this);
        final Menu menu = App.menu(); // (null: ThorMenu idle after failing to start; the hub opens where it was asked)
        final Display want = menu == null ? null : menu.screen.now();
        final Display here = getDisplay();
        if (here != null && want != null && here.getDisplayId() != want.getDisplayId() && !Extras.flag(getIntent(), EXTRA_MOVED)) {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(want.getDisplayId());
            try {
                startActivity(intent(this, Extras.string(getIntent(), EXTRA_PAGE)).putExtra(EXTRA_MOVED, true), o.toBundle());
                gone = true;
                finish();
                overridePendingTransition(0, 0);
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "the hub stays on this screen", e);
            }
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        view = new MenuView(this, this, Palette.read(this));
        view.setHub(HubModel.footer(), HubModel.footerKeys(), HubModel.footerHelp());
        view.setHighContrast(Lang.highTextContrast(this));
        final android.database.ContentObserver contrast = Lang.watch(this, on -> { if (view != null) view.setHighContrast(on); });
        subs.add("contrast", () -> getContentResolver().unregisterContentObserver(contrast));
        setContentView(view);
        view.requestFocus();
        model = new HubModel(this);
        model.attach(this, pageOf(getIntent()));
        // (made again after a process death: the page, Help's tab, the focus and the list's place as they were)
        if (state != null) { model.restoreState(state.getIntArray(STATE_HUB)); view.restoreState(state.getIntArray(STATE_VIEW)); }
        // a display that comes, goes or changes (a panel off, a TV plugged in): the Screens page read again
        final DisplayManager dm = getSystemService(DisplayManager.class);
        final DisplayManager.DisplayListener displays = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { reread(); }
            @Override public void onDisplayRemoved(int id) { reread(); }
            @Override public void onDisplayChanged(int id) { reread(); }
        };
        dm.registerDisplayListener(displays, ui);
        subs.add("displays", () -> dm.unregisterDisplayListener(displays));
    }

    private static final String STATE_HUB = "hub", STATE_VIEW = "view";
    /** what this activity registered (Subs), undone in onDestroy */
    private final Subs subs = new Subs();
    private final Runnable reread = () -> { if (model != null && !gone) model.reload(); };

    /** (a display's change comes in bursts: the page read once they settle) */
    private void reread() { ui.removeCallbacks(reread); ui.postDelayed(reread, 300); }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (model == null) return;
        out.putIntArray(STATE_HUB, model.saveState());
        out.putIntArray(STATE_VIEW, view.saveState());
    }

    /** the font size, the display size, the language, the direction or the colors changed: in place (the manifest's
     *  configChanges), the page where it was, in the new words */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (view == null) return;
        Lang.apply(this);
        view.setHub(HubModel.footer(), HubModel.footerKeys(), HubModel.footerHelp());
        view.configure(getResources().getDisplayMetrics().density, cfg.fontScale, Palette.read(this));
        model.reconfigure();
    }

    /** the first run's "Show the button guide" (FirstRunActivity.ACTION_GUIDE): the Help page */
    public static final String ACTION_GUIDE = "org.hypnos.action.BUTTON_GUIDE";

    private static int pageOf(Intent i) {
        final String p = i == null ? null : ACTION_GUIDE.equals(i.getAction()) ? "help" : Extras.string(i, EXTRA_PAGE);
        for (int k = 0; p != null && k < HubModel.KEYS.length; k++) if (HubModel.KEYS[k].equals(p)) return k;
        return HubModel.HUB;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        final int p = pageOf(i);
        if (model != null && p != HubModel.HUB && p != model.page()) model.open(p);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // back from Android's Settings or the updater: what they changed is read again
        if (model != null && started) model.reload();
        started = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (model != null) model.stop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gone = true;
        ui.removeCallbacksAndMessages(null);
        if (model != null) model.stop();
        subs.close();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (view == null) return super.dispatchKeyEvent(e);
        final Menu menu = App.menu();
        if (menu != null && menu.thorKey(e)) return true;
        if (model.key(e.getKeyCode(), e.getScanCode(), e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount())) return true;
        return view.dispatchKeyEvent(e) || super.dispatchKeyEvent(e);
    }

    // ---- MenuView's callbacks ------------------------------------------------------------------------------------------
    @Override public void changed(Row r) { model.changed(r); }
    @Override public void action(Row r) { model.action(r); }
    @Override public void footer(int i) { model.footer(i); }
    @Override public void tab(int i) { model.tab(i); }
    @Override public void close() { model.back(); }
    @Override public void resized() { model.relayout(); }

    // ---- HubModel.Screen -----------------------------------------------------------------------------------------------
    @Override public void page(String[] tabs, List<Row>[] rows, int tab, int sel, int dir) { view.setPage(tabs, rows, tab, sel, dir); }
    @Override public void title(String s) { view.setTitle(s); }
    @Override public void chip(String s) { view.setStats(s); }
    @Override public void art(int mode, Guide.Label[] labels) { view.setArt(mode, labels); }
    @Override public void lit(int mask) { view.setLit(mask); }
    @Override public void redraw() { view.invalidate(); }
    @Override public int sel() { return view.sel(); }
    @Override public boolean guideFits(Guide.Label[] labels) { return view.guideFits(labels); }

    // ---- HubModel.Port -------------------------------------------------------------------------------------------------
    @Override public String hwd(String line) {
        final String r = Hwd.request(line);
        // (the Controller page's remaps changed while a game's own hold: that game's, kept in its profile: Profiles)
        if (r != null && line.startsWith("PAD REMAP ") && !line.trim().equals("PAD REMAP")) {
            final Menu m = App.menu();
            if (m != null) m.profiles.buttonsEdited();
        }
        return r;
    }

    /** the profiles' store: the menu's (whose events apply them), or one of the hub's own while there is no menu */
    private Profiles profiles() {
        final Menu m = App.menu();
        return m != null ? m.profiles : new Profiles(getApplicationContext());
    }

    @Override
    public boolean profileKeys(String pkg, Map<String, String> changes) {
        final Profiles p = profiles();
        final Map<String, String> keys = p.menuKeys(pkg);
        for (Map.Entry<String, String> e : changes.entrySet()) {
            if (e.getValue() == null) keys.remove(e.getKey()); else keys.put(e.getKey(), e.getValue());
        }
        if (!p.putMenuKeys(pkg, keys)) return false;
        p.reapply(pkg);
        return true;
    }

    @Override public boolean deleteProfile(String pkg) { return profiles().delete(pkg); }

    /**
     * (worker) the per-game profiles: hwd's list (PROFILE LIST, by pages), each one's keys (PROFILE GET) and ThorMenu's
     * half (Profiles' store; a package with only that half is listed too), by the games' names. null: hwd didn't answer.
     */
    private java.util.List<HubModel.Prof> readProfiles() {
        final java.util.Set<String> pkgs = new java.util.TreeSet<>();
        String from = "";
        for (int page = 0; page < 20; page++) {
            final String r = Hwd.request("PROFILE LIST" + from);
            if (r == null) return null;
            String next = null;
            for (String w : r.trim().split("\\s+")) {
                if (w.startsWith("next=")) next = w.substring(5);
                else if (!w.isEmpty()) pkgs.add(w);
            }
            if (next == null) break;
            from = " " + next;
        }
        final Profiles store = profiles();
        pkgs.addAll(store.menuPackages());
        final java.util.List<HubModel.Prof> l = new java.util.ArrayList<>();
        final PackageManager pm = getPackageManager();
        for (String pkg : pkgs) {
            final String got = Hwd.request("PROFILE GET " + pkg);
            final Map<String, String> hwd = GameProfile.hwdKeys(Options.kv(got));
            final Map<String, String> menu = store.menuKeys(pkg);
            if (hwd.isEmpty() && menu.isEmpty()) continue;
            String label;
            try {
                label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                label = pkg; // (not installed: a shipped profile for an emulator not here; its package is its name)
            }
            l.add(new HubModel.Prof(pkg, label, hwd, menu));
        }
        final java.text.Collator c = java.text.Collator.getInstance(Str.locale());
        l.sort((a, b) -> c.compare(a.label, b.label));
        return l;
    }

    @Override
    public boolean launcher(String method, String arg) {
        try {
            return getContentResolver().call(LAUNCHER, method, arg, null) != null;
        } catch (RuntimeException e) {
            Log.i(TAG, "the launcher's bridge: " + e);
            return false;
        }
    }

    @Override
    public boolean navbar(boolean shown) {
        return Sys.setProp(NAVBAR, shown ? "shown" : "hidden");
    }

    @Override
    public void worker(Object token, Runnable job, long delayMs) {
        final Handler w = App.worker();
        if (token != null) w.removeCallbacksAndMessages(token);
        w.postAtTime(job, token, SystemClock.uptimeMillis() + delayMs);
    }

    @Override public void ui(Runnable r) { ui.post(() -> { if (!gone) r.run(); }); }
    @Override public void later(Runnable r, long ms) { ui.postDelayed(r, ms); }
    @Override public void cancel(Runnable r) { ui.removeCallbacks(r); }
    @Override public long now() { return SystemClock.uptimeMillis(); }

    @Override
    public void open(String what) {
        Intent i = what.equals("updater") ? getPackageManager().getLaunchIntentForPackage(UPDATER)
            : new Intent(android.provider.Settings.ACTION_SETTINGS);
        if (i == null) return;
        ActivityOptions o = ActivityOptions.makeBasic();
        final Display d = getDisplay();
        if (d != null) o.setLaunchDisplayId(d.getDisplayId());
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
        } catch (RuntimeException e) {
            Log.w(TAG, what, e);
        }
    }

    /** B from the list of pages: the view's exit plays, then the window goes without an animation of its own */
    @Override
    public void leave() {
        if (gone) return;
        view.animateOut(() -> {
            if (gone) return;
            gone = true;
            finish();
            overridePendingTransition(0, 0);
        });
    }

    /** (worker) everything the pages show; what can't be read is left empty, and its row is then left out or dimmed */
    @Override
    public HubModel.State load() {
        final HubModel.State s = new HubModel.State();
        final String caps = Hwd.request("CAPS");
        s.caps = caps == null ? "" : caps;
        s.pad = Options.kv(Hwd.request("PAD"));
        final String remap = Hwd.request("PAD REMAP");
        final Map<String, String> rm = new HashMap<>(Options.kv(remap));
        if (remap != null) rm.put("state", remap.trim().split("\\s+")[0]); // (its first word: on, off)
        s.remap = rm;
        s.padFirmware = s.pad.get("firmware") == null ? "" : s.pad.get("firmware");

        try {
            final Bundle b = getContentResolver().call(LAUNCHER, "state", null, null);
            if (b != null) {
                s.launcher = true;
                s.roms = b.getString("roms", "");
                s.games = b.getInt("games", -1);
                s.systems = b.getInt("systems", 0);
                s.noCover = b.getInt("noCover", -1);
                s.backdrop = b.getBoolean("backdrop", true);
                final String[] sys = b.getStringArray("emuSystem"), app = b.getStringArray("emuApp");
                final int[] st = b.getIntArray("emuState");
                if (sys != null && app != null && st != null && sys.length == app.length && sys.length == st.length) {
                    s.emuSystem = sys; s.emuApp = app; s.emuState = st;
                }
            }
        } catch (RuntimeException e) {
            Log.i(TAG, "the launcher's bridge: " + e);
        }

        final String nav = Sys.prop(NAVBAR, "");
        s.navbar = nav.equals("shown") ? Boolean.TRUE : nav.equals("hidden") ? Boolean.FALSE : null;
        final Display[] all = getSystemService(DisplayManager.class).getDisplays();
        final java.util.ArrayList<String> names = new java.util.ArrayList<>(), infos = new java.util.ArrayList<>();
        for (Display d : all) {
            final int kind = Options.panelKind(Controls.uniqueId(d));
            final String name = HubModel.screenName(kind, Sys.isExternal(d));
            if (name == null) continue; // (virtual displays: a recording, a cast)
            final Display.Mode m = d.getMode();
            names.add(name);
            if (kind == Options.SCREEN_TOP) s.rates = Controls.rates(d);
            infos.add(HubModel.screenInfo(m.getPhysicalWidth(), m.getPhysicalHeight(), m.getRefreshRate(), Controls.isLit(d.getState())));
        }
        s.display = names.toArray(new String[0]);
        s.displayInfo = infos.toArray(new String[0]);

        final String lineage = Sys.prop("ro.lineage.version", "");
        s.version = lineage.isEmpty() ? Build.DISPLAY : lineage;
        s.edition = Sys.prop("ro.hypnos.edition", "");
        s.android = Build.VERSION.RELEASE_OR_CODENAME;
        s.device = Build.MODEL;
        boolean updater = !Sys.prop("lineage.updater.uri", "").isEmpty();
        if (updater) {
            try { getPackageManager().getPackageInfo(UPDATER, 0); } catch (PackageManager.NameNotFoundException e) { updater = false; }
        }
        s.updater = updater;

        s.storage = space(Environment.getDataDirectory());
        try {
            for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes()) {
                final File dir = v.getDirectory();
                if (dir != null && v.isRemovable() && Environment.MEDIA_MOUNTED.equals(v.getState())) { s.card = space(dir); break; }
            }
        } catch (RuntimeException e) {
            Log.i(TAG, "the card: " + e);
        }
        final ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(mi);
        if (mi.totalMem > 0) s.memory = HubModel.freeOf(mi.availMem, mi.totalMem);
        try {
            s.profiles = readProfiles();
        } catch (RuntimeException e) {
            Log.i(TAG, "the profiles: " + e); // (the page says the service didn't answer)
        }
        return s;
    }

    /** "91 GB free of 235 GB", or "" when the folder can't be measured */
    private static String space(File dir) {
        try {
            final StatFs f = new StatFs(dir.getPath());
            return f.getTotalBytes() <= 0 ? "" : HubModel.freeOf(f.getAvailableBytes(), f.getTotalBytes());
        } catch (RuntimeException e) {
            return "";
        }
    }

}
