package org.hypnos.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The first run (docs/gaming-lineage/firstrun.md): FirstRun's pages, drawn by FirstRunView, with the real settings
 * behind them. It is an ordinary activity of the launcher in a task of its own, offered by Home once Home is up
 * (offer(), HomeActivity's one hook): it is never part of the boot, and if it fails, Home is what is left. It is
 * offered until it was finished once (every page skipped counts), at most FirstRun.MAX_OFFERS starts of the launcher.
 *
 * The settings are changed by HypnosFirstRun (android/homeboot/firstrun: a platform-signed provider; the launcher
 * holds none of those permissions): the system language (LocalePicker), Wi-Fi on, off and an open network joined
 * (WifiManager), the time zone (AlarmManager.setTimeZone) and network time, the card's state and its format
 * (StorageManager). What is too much for a page goes to the system's own screen: a network with a password to the
 * Wi-Fi panel (Settings.Panel.ACTION_WIFI). An image built without the helper (HYPNOS_FIRSTRUN=false) has no first
 * run: offer() looks for it. A helper that is there but does not answer leaves the pages running: the card is read
 * with the public StorageManager, and language, Wi-Fi and time zone are rows that open Settings' screens.
 *
 * Every call to the helper is made on a worker thread and posted back; one that throws is logged and the row simply
 * does not change. Nothing here is on Home's path.
 */
public final class FirstRunActivity extends Activity implements FirstRun.Host {
    private static final String TAG = "HypnosFirstRun";	// (not shown: a name for the system, a log or a check)
    /** the button guide's intent: the Thor menu's Help page answers it (docs/gaming-lineage/firstrun.md, "The guide") */
    public static final String ACTION_GUIDE = "org.hypnos.action.BUTTON_GUIDE";	// (not shown: a name for the system, a log or a check)
    public static final String EXTRA_FROM = "org.hypnos.extra.FROM";	// (not shown: a name for the system, a log or a check)
    private static final Uri HELPER = Uri.parse("content://org.hypnos.firstrun");
    private static final String PREFS = "firstrun", KEY_DONE = "done", KEY_OFFERS = "offers";	// (not shown: a name for the system, a log or a check)
    private static final long OFFER_DELAY_MS = 1500;

    // ---- the hook ---------------------------------------------------------------------------------------------------
    private static boolean offered;

    /**
     * Home is up (HomeActivity.onResume): once per start of the launcher, a moment later, the first run is started
     * if it was never finished. Whatever goes wrong here is logged and Home stays as it is.
     */
    static void offer(final Activity home) {
        if (offered) return;
        offered = true;
        // (safe mode, Safe.on: the launcher just crashed twice; the first run waits for a normal start)
        if (Safe.on) { Log.i(TAG, "the first run waits: the launcher is in safe mode"); return; }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                SharedPreferences p = prefs(home);
                // (through Prefs: a value of another type, a file from another build, read as its default, not a throw)
                int offers = Prefs.integer(p, KEY_OFFERS, 0);
                if (!FirstRun.shouldOffer(Prefs.bool(p, KEY_DONE, false), offers)) return;
                if (home.isFinishing() || home.isDestroyed()) return;
                // (the helper's presence is the build's switch, HYPNOS_FIRSTRUN: an image without it has no first run)
                if (home.getPackageManager().resolveContentProvider(HELPER.getAuthority(), 0) == null) return;
                p.edit().putInt(KEY_OFFERS, offers + 1).apply();
                home.startActivity(new Intent(home, FirstRunActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) {
                Log.w(TAG, "the first run was not started", e);
            }
        }, OFFER_DELAY_MS);
    }

    /**
     * The first run isn't finished (and this image has it): nothing opens by itself at startup meanwhile (AutoLaunch),
     * the first run's pages come first.
     */
    static boolean pending(Context c) {
        try {
            return !Prefs.bool(prefs(c), KEY_DONE, false) && c.getPackageManager().resolveContentProvider(HELPER.getAuthority(), 0) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static SharedPreferences prefs(Context c) {
        // (device-protected: the answer is the same before and after the first unlock)
        return c.getApplicationContext().createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- the activity -----------------------------------------------------------------------------------------------
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Handler worker;
    private HandlerThread thread;
    private FirstRun model;
    private FirstRunView view;
    private volatile boolean helper;
    private int page = -1;
    private boolean away, resumed;
    private String diskId, cardPath;

    // ---- told, not polled (FirstRunWatch): what each page listens to while it is in front ------------------------------
    private final FirstRunWatch watch = new FirstRunWatch(new FirstRunWatch.Sink() {
        @Override public void wifi(boolean on) {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (on) {
                IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
                f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
                registerReceiver(wifiChanged, f, null, ui, Context.RECEIVER_NOT_EXPORTED);
                if (cm != null) cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), network, ui);
                work(() -> readWifi(false));
            } else {
                unregisterReceiver(wifiChanged);
                if (cm != null) try { cm.unregisterNetworkCallback(network); } catch (IllegalArgumentException e) { Log.i(TAG, "network callback: " + e); }
            }
        }
        @Override public void storage(boolean on) {
            StorageManager sm = getSystemService(StorageManager.class);
            if (on) { sm.registerStorageVolumeCallback(Runnable::run, volumes); work(FirstRunActivity.this::readCard); }
            else sm.unregisterStorageVolumeCallback(volumes);
        }
        @Override public void scans(boolean on) {
            ui.removeCallbacks(scan);
            if (on) ui.post(scan);
        }
    });
    private final BroadcastReceiver wifiChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { work(() -> readWifi(false)); }
    };
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { work(() -> readWifi(false)); }
        @Override public void onLost(Network n) { work(() -> readWifi(false)); }
    };
    // (the volumes' callback runs where it is called from, the binder's thread: the card read on the worker)
    private final StorageManager.StorageVolumeCallback volumes = new StorageManager.StorageVolumeCallback() {
        @Override public void onStateChanged(StorageVolume v) { work(FirstRunActivity.this::readCard); }
    };
    private final Runnable scan = new Runnable() {
        @Override public void run() {
            work(() -> readWifi(true));
            ui.postDelayed(this, FirstRunWatch.SCAN_MS);
        }
    };
    /** a join's clock: started as it starts, ticked again when it is due (FirstRun.JOIN_TIMEOUT_MS) */
    private final Runnable joinTick = () -> {
        int v = model.version;
        model.tick(android.os.SystemClock.uptimeMillis());
        if (model.version != v) view.changed();
    };

    /** what is heard follows the page, the pages in front and Wi-Fi's switch */
    private void watchAgain() { if (model != null) watch.set(page, resumed, model.finished(), model.wifiOn()); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // (safe mode, Safe.on: the pages brought back by the system after the crashes (its task restored, a process
        // death) are not started again: their helper calls, receivers and scans could be what crashed; the first run
        // is offered again at a normal start, as offer() does)
        if (Safe.on) {
            Log.i(TAG, "the first run waits: the launcher is in safe mode");
            finish();
            return;
        }
        // (Back on Android 16+: replayed as the key the view reads; without it the system sent this task behind Home, BackKey)
        back = BackKey.register(this);
        thread = new HandlerThread("firstrun");	// (not shown: a name for the system, a log or a check)
        thread.start();
        worker = new Handler(thread.getLooper());
        Core.paletteAgain(this);
        model = new FirstRun(this, b != null ? b.getInt(S_PAGE, 0) : 0);
        if (b != null) model.restoreFocus(b.getIntArray(S_IDS), b.getStringArray(S_ARGS));
        view = new FirstRunView(this, Core.tokens != null ? Core.tokens : Tokens.fallback(), getResources().getDisplayMetrics().density,
                getResources().getConfiguration().fontScale, model);
        setContentView(view);
        view.requestFocus();
        HomeActivity.immersive(this);
        HomeActivity.motionScale();
        // (what the first frame needs is above; the rest is read on the worker: load)
        work(this::load);
    }

    /**
     * A change taken in place (the manifest's configChanges): a language or a direction is the view's own
     * (FirstRunView.onConfigurationChanged); a new density (Display size) makes the view again on the same model (the
     * page, its focus and what the system said are the model's), the old one let go. A new font scale or palette makes
     * the activity again (onSaveInstanceState).
     */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (view == null || !FirstRunView.remake(view, getResources().getDisplayMetrics().density, c.fontScale)) return;
        view = new FirstRunView(this, Core.tokens != null ? Core.tokens : Tokens.fallback(), getResources().getDisplayMetrics().density, c.fontScale, model);
        setContentView(view);
        view.requestFocus();
    }

    /**
     * The process killed in the background (another app in front, the pages under it) and started again: the page and
     * each page's focused row come back (FirstRun.focusIds: by what the row is); the rows' contents are read again.
     */
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt(S_PAGE, model.page());
        b.putIntArray(S_IDS, model.focusIds());
        b.putStringArray(S_ARGS, model.focusArgs());
    }
    private static final String S_PAGE = "page", S_IDS = "firstrun.rows", S_ARGS = "firstrun.args";	// (not shown: a Bundle's keys)

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        away = false;
        HomeActivity.immersive(this);
        watchAgain();
    }

    @Override protected void onPause() { super.onPause(); resumed = false; watchAgain(); }

    @Override
    protected void onStop() {
        super.onStop();
        // Home pressed (or anything else in front that the pages did not open themselves): the pages go; they are
        // offered again at the launcher's next start, since nothing was finished
        if (!away && !isFinishing() && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onDestroy() {
        BackKey.unregister(this, back);
        super.onDestroy();
        watch.stop();
        ui.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();	// (none: finished at once in safe mode, onCreate)
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && view != null) {
            // the kind of input in use (a pad's, a full keyboard's): the foot names its keys (Input)
            android.view.InputDevice dev = e.getDevice();
            Input.seen(Input.kindOfKey(e.getKeyCode(), e.getSource(), dev != null && dev.getKeyboardType() == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC));
            view.kindCheck();
        }
        if (Keys.repeat(e)) return true;
        if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_START) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) view.skip();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // the Back callback (BackKey: Android 16 and later call it instead of sending the key)
    private Object back;

    // (Back is the view's: B and Back go a page back there; on the first page nothing happens)
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { }

    /** a job on the worker; what it throws is logged and dropped */
    private void work(Runnable r) {
        worker.post(() -> {
            try { r.run(); } catch (Throwable e) { Log.w(TAG, "a first-run step failed", e); }
        });
    }

    /** the model told on the main thread, then the view */
    private void tell(Runnable r) {
        ui.post(() -> {
            if (isDestroyed()) return;
            r.run();
            view.changed();
            watchAgain();	// (Wi-Fi switched on or off: the scans with it)
        });
    }

    /** a call to HypnosFirstRun: its Bundle, or null (no helper, not ok, anything thrown) */
    private Bundle call(String method, String arg, Bundle extras) {
        try {
            Bundle b = getContentResolver().call(HELPER, method, arg, extras);
            if (b == null) return null;
            if (!b.getBoolean("ok", false)) { Log.i(TAG, method + ": " + b.getString("error")); return null; }
            return b;
        } catch (Throwable e) {
            Log.i(TAG, method + ": " + e);
            return null;
        }
    }

    // ---- what the pages show (worker) --------------------------------------------------------------------------------
    private void load() {
        helper = call("state", null, null) != null;	// (not shown: a name for the system, a log or a check)
        Log.i(TAG, helper ? "with HypnosFirstRun" : "no HypnosFirstRun in this image: Settings' screens for language, Wi-Fi and time");
        loadLocales();
        loadZones();
        readCard();
        // (the last page's guide row: a package manager call, off the first frame's path; that page is pages away)
        final boolean guide = getPackageManager().resolveActivity(new Intent(ACTION_GUIDE), 0) != null;
        tell(() -> model.guideAvailable(guide));
        loadStartups();
    }

    /**
     * Open at startup's list on the last page (optional; none by default): the apps as the drawer lists them, by name,
     * and the choice now (one made before from an app's or a game's options listed first, by its name)
     */
    private void loadStartups() {
        final String current = AutoLaunch.choice(this);
        List<Apps.Entry> apps = Apps.list();
        List<String> c = new ArrayList<>(), n = new ArrayList<>();
        for (Apps.Entry e : apps) { c.add(AutoRules.app(e.pkg, e.activity)); n.add(e.label); }
        final boolean listed = current == null || c.contains(current);
        final String[] choices = c.toArray(new String[0]), names = n.toArray(new String[0]);
        tell(() -> {
            if (listed) { model.startups(choices, names, current); return; }
            // (a game's, named on the main thread where the library is)
            String[] cc = new String[choices.length + 1], nn = new String[names.length + 1];
            cc[0] = current; nn[0] = AutoLaunch.nameOf(current);
            System.arraycopy(choices, 0, cc, 1, choices.length);
            System.arraycopy(names, 0, nn, 1, names.length);
            model.startups(cc, nn, current);
        });
    }

    private void loadLocales() {
        Bundle b = helper ? call("locales", null, null) : null;	// (not shown: a name for the system, a log or a check)
        String[] tags = b != null ? b.getStringArray("locales") : null;	// (not shown: a name for the system, a log or a check)
        if (tags == null) tags = new String[0];
        final String current = b != null && b.getString("current") != null ? b.getString("current") : Locale.getDefault().toLanguageTag();
        // each language under its own name, in that name's order
        final List<String[]> list = new ArrayList<>();
        for (String t : tags) {
            Locale l = Locale.forLanguageTag(t);
            if (l.getLanguage().isEmpty()) continue;
            String n = l.getDisplayName(l);
            if (n.isEmpty()) continue;
            list.add(new String[] { t, n.substring(0, 1).toUpperCase(l) + n.substring(1) });
        }
        final Collator col = Collator.getInstance(Locale.ROOT);
        list.sort((x, y) -> col.compare(x[1], y[1]));
        final String[] t = new String[list.size()], n = new String[list.size()];
        for (int i = 0; i < t.length; i++) { t[i] = list.get(i)[0]; n[i] = list.get(i)[1]; }
        tell(() -> model.locales(t, n, current));
    }

    private void loadZones() {
        if (!helper) { tell(() -> model.zones(new String[0], new String[0], "")); return; }
        final long now = System.currentTimeMillis();
        List<String> ids = new ArrayList<>();
        for (String id : android.icu.util.TimeZone.getAvailableIDs(android.icu.util.TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null))
            if (FirstRun.zoneListed(id)) ids.add(id);
        // west to east, then by name
        ids.sort((x, y) -> {
            int a = java.util.TimeZone.getTimeZone(x).getOffset(now), c = java.util.TimeZone.getTimeZone(y).getOffset(now);
            return a != c ? Integer.compare(a, c) : x.substring(x.lastIndexOf('/') + 1).compareTo(y.substring(y.lastIndexOf('/') + 1));
        });
        final String[] i = ids.toArray(new String[0]), l = new String[i.length];
        for (int k = 0; k < i.length; k++) l[k] = FirstRun.zoneLabel(i[k], java.util.TimeZone.getTimeZone(i[k]).getOffset(now) / 60000, getString(R.string.firstrun_gmt));
        String cur = java.util.TimeZone.getDefault().getID();
        String canon = android.icu.util.TimeZone.getCanonicalID(cur);
        final String current = canon != null ? canon : cur;
        final boolean auto = Settings.Global.getInt(getContentResolver(), Settings.Global.AUTO_TIME, 1) != 0;
        tell(() -> { model.zones(i, l, current); model.autoTime(auto); });
    }

    private void readWifi(boolean scan) {
        boolean on;
        String ssid = "";
        Bundle s = helper ? call("wifiState", null, null) : null;	// (not shown: a name for the system, a log or a check)
        if (s != null) {
            on = s.getBoolean("enabled");
            ssid = s.getString("ssid", "");
        } else {
            WifiManager w = getSystemService(WifiManager.class);
            on = w != null && w.isWifiEnabled();
            // (the network's name needs a permission the launcher does not hold: connected is all that is known)
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (on && nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) ssid = getString(R.string.firstrun_some_network);
        }
        final boolean o = on;
        final String id = ssid;
        tell(() -> model.wifi(o, id));
        if (!scan || !on || !helper) return;
        Bundle n = call("wifiScan", null, null);	// (not shown: a name for the system, a log or a check)
        if (n == null) return;
        final String[] names = n.getStringArray("ssid"), sec = n.getStringArray("security");	// (not shown: a name for the system, a log or a check)
        final int[] level = n.getIntArray("level");	// (not shown: a name for the system, a log or a check)
        if (names == null || sec == null || level == null) return;
        // strongest first; one row per name (the strongest of a name's entries)
        Integer[] order = new Integer[names.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (x, y) -> level[y] != level[x] ? Integer.compare(level[y], level[x]) : names[x].compareTo(names[y]));
        List<Integer> keep = new ArrayList<>();
        for (Integer i : order) {
            boolean dup = false;
            for (Integer k : keep) dup |= names[k].equals(names[i]);
            if (!dup) keep.add(i);
        }
        final String[] a = new String[keep.size()], b = new String[keep.size()];
        final int[] c = new int[keep.size()];
        for (int i = 0; i < a.length; i++) { a[i] = names[keep.get(i)]; b[i] = sec[keep.get(i)]; c[i] = level[keep.get(i)]; }
        tell(() -> model.networks(a, b, c));
    }

    private void readCard() {
        int state = FirstRun.CARD_NONE;
        String name = getString(R.string.firstrun_the_card), path = null, id = null;
        long size = 0;
        boolean format = false;
        Bundle b = helper ? call("card", null, null) : null;	// (not shown: a name for the system, a log or a check)
        if (b != null) {
            String s = b.getString("state", "none");
            id = b.getString("diskId");
            String desc = b.getString("description");
            if (desc != null && !desc.isEmpty()) name = desc;
            size = b.getLong("size", 0);
            switch (s) {
                case "mounted": path = b.getString("path"); state = FirstRun.CARD_PLAIN; break;
                case "checking": state = FirstRun.CARD_CHECKING; break;	// (not shown: a name for the system, a log or a check)
                case "formatting": state = FirstRun.CARD_FORMATTING; break;	// (not shown: a name for the system, a log or a check)
                case "unmountable": case "unsupported": state = FirstRun.CARD_UNREADABLE; format = id != null; break;	// (not shown: a name for the system, a log or a check)
                default: state = FirstRun.CARD_NONE;
            }
        } else {
            // the public API: a removable volume and its state
            StorageManager sm = getSystemService(StorageManager.class);
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (!v.isRemovable()) continue;
                String d = v.getDescription(this);
                if (d != null && !d.isEmpty()) name = d;
                String st = v.getState();
                if (Environment.MEDIA_MOUNTED.equals(st) && v.getDirectory() != null) {
                    path = v.getDirectory().getPath();
                    state = FirstRun.CARD_PLAIN;
                } else if (Environment.MEDIA_CHECKING.equals(st)) state = FirstRun.CARD_CHECKING;
                else if (Environment.MEDIA_UNMOUNTABLE.equals(st) || Environment.MEDIA_NOFS.equals(st)) state = FirstRun.CARD_UNREADABLE;
                else continue;
                break;
            }
        }
        String games = "";
        if (state == FirstRun.CARD_PLAIN && path != null) {
            File dir = new File(path);
            if (size <= 0) size = dir.getTotalSpace();
            if (new File(dir, "roms").isDirectory()) { state = FirstRun.CARD_READY; games = name + " > roms"; }
        }
        final int st = state;
        final String n = name, sz = FirstRun.size(size, getString(R.string.firstrun_size_gb), getString(R.string.firstrun_size_mb)), g = games, p = path, disk = id;
        final boolean f = format;
        tell(() -> { cardPath = p; diskId = disk; model.card(st, n, sz, g, f); });
    }

    // ---- FirstRun.Host (main thread) ---------------------------------------------------------------------------------
    @Override public String word(int id, Object... args) { return args.length == 0 ? getString(id) : getString(id, args); }

    @Override public void page(int p) {
        page = p;
        watchAgain();
    }

    @Override public void autoLaunch(String choice) { AutoLaunch.set(this, choice); }

    @Override public void setLocale(String tag) { work(() -> call("setLocale", tag, null)); }	// (not shown: a name for the system, a log or a check)

    @Override public void localeSettings() { open(new Intent(Settings.ACTION_LOCALE_SETTINGS), null); }

    @Override public void dateSettings() { open(new Intent(Settings.ACTION_DATE_SETTINGS), null); }

    @Override public void setWifi(boolean on) {
        if (!helper) { wifiPanel(); return; }
        work(() -> { call("setWifiEnabled", Boolean.toString(on), null); readWifi(false); });	// (not shown: a name for the system, a log or a check)
    }

    @Override public void connect(String ssid) {
        Bundle x = new Bundle();
        x.putString("ssid", ssid);
        x.putString("security", "open");
        // (refused: the row says it could not connect and A tries again; "Other network" is the panel; never
        // answered: the join's clock ends it after FirstRun.JOIN_TIMEOUT_MS, the row retryable)
        ui.removeCallbacks(joinTick);
        model.tick(android.os.SystemClock.uptimeMillis());
        ui.postDelayed(joinTick, FirstRun.JOIN_TIMEOUT_MS);
        work(() -> { if (call("wifiConnect", null, x) == null) tell(() -> model.joinFailed(ssid)); });	// (not shown: a name for the system, a log or a check)
    }

    @Override public void wifiPanel() { open(new Intent(Settings.Panel.ACTION_WIFI), new Intent(Settings.ACTION_WIFI_SETTINGS)); }

    @Override public void setTimeZone(String id) { work(() -> call("setTimeZone", id, null)); }	// (not shown: a name for the system, a log or a check)

    @Override public void setAutoTime(boolean on) { work(() -> call("setAutoTime", Boolean.toString(on), null)); }	// (not shown: a name for the system, a log or a check)

    @Override public void useCard() {
        final String p = cardPath;
        if (p == null) return;
        work(() -> {
            File roms = new File(p, "roms");
            if (!roms.mkdirs() && !roms.isDirectory()) Log.w(TAG, "the games folder could not be made: " + roms);
            readCard();
            Core.storageChanged(); // (the launcher reads its games from the card from now on)
        });
    }

    @Override public void formatCard() {
        final String id = diskId;
        if (id == null) return;
        Bundle x = new Bundle();
        x.putString("diskId", id);
        x.putBoolean("confirm", true); // (FirstRun asked twice on the row that names the card)
        work(() -> { call("formatCard", null, x); readCard(); });	// (not shown: a name for the system, a log or a check)
    }

    @Override public void guide() {
        try {
            startActivity(new Intent(ACTION_GUIDE).putExtra(EXTRA_FROM, "firstrun").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.i(TAG, "no button guide answers: " + e);
        }
    }

    @Override public void finish() {
        if (model != null && model.finished()) {
            prefs(this).edit().putBoolean(KEY_DONE, true).apply();
            final Context app = getApplicationContext();
            // (the helper's own record, for whoever else asks it; on a thread that outlives the activity's)
            if (helper) new Thread(() -> {
                try { app.getContentResolver().call(HELPER, "finish", null, null); } catch (Throwable e) { Log.i(TAG, "finish: " + e); }
            }, "firstrun-finish").start();	// (not shown: a name for the system, a log or a check)
        }
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** one of the system's own screens over the pages (they stay under it and are read again on return) */
    private void open(Intent first, Intent second) {
        away = true;
        try {
            startActivity(first);
        } catch (RuntimeException e) {
            if (second == null) { away = false; Log.i(TAG, "no screen for " + first.getAction()); return; }
            try { startActivity(second); } catch (RuntimeException e2) { away = false; Log.i(TAG, "no screen for " + second.getAction()); }
        }
    }
}
