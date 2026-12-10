package org.hypnos.thormenu;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-game profiles, ThorMenu's side (android/gaming/profiles is hypnos-hwd's; GameProfile says which half is whose).
 * hypnos-hwd keeps hwd's half and applies perf, gpuboost, fan and system itself; it passes the profile in front on to
 * ThorMenu, which applies the rest through the framework:
 *
 *   EVENT profile <pkg> key=value...   a profiled game came to the front: fps=N (the top screen's refresh held at N
 *                                      Hz), dnd=on|off (Do Not Disturb: Dnd), and ThorMenu's own half for <pkg>
 *                                      (Extra dim, the strip's mode, the button remaps: round 10)
 *   EVENT profile none                 no profiled game in front: the owner's own values come back
 *
 * The owner's own values are recorded before the first change a profile makes and put back after (kept in the
 * preferences, written at once (commit), so a ThorMenu killed the moment after still puts them back: resync; a write
 * lost to the kill would have the restarted menu record the game's value as the owner's). A change the owner makes in the
 * menu while a profile holds that key edits the profile instead (Menu: the performance, fan, Extra dim and strip rows);
 * the frame rate row's change becomes the owner's own (ownRate).
 *
 * ThorMenu's half is kept here, one preference per package ("profile.<pkg>": GameProfile.format's words).
 */
final class Profiles {
    private static final String TAG = "ThorMenu";
    static final String STORE = "profile.";
    static final String OWN_DIM = "own_dim", OWN_BUTTONS = "own_buttons";

    /** an "EVENT profile" line: the package (null for none) and its keys */
    static final class Event {
        final String pkg;
        final Map<String, String> keys;
        Event(String pkg, Map<String, String> keys) { this.pkg = pkg; this.keys = keys; }
    }

    /** parse "EVENT profile <pkg> k=v..." / "EVENT profile none"; null if the line isn't one */
    static Event parse(String line) {
        String l = line.trim();
        if (!l.startsWith("EVENT profile ")) return null;
        String rest = l.substring("EVENT profile ".length()).trim();
        int sp = rest.indexOf(' ');
        String pkg = sp < 0 ? rest : rest.substring(0, sp);
        if (pkg.isEmpty()) return null;
        if (pkg.equals("none")) return new Event(null, Collections.emptyMap());
        return new Event(pkg, Options.kv(sp < 0 ? "" : rest.substring(sp + 1)));
    }

    /** a "PROFILE ACTIVE" answer as the event it stands for (null: no answer) */
    static Event active(String payload) {
        if (payload == null) return null;
        final Map<String, String> kv = Options.kv(payload);
        final String a = kv.get("active");
        if (a == null || a.equals("none")) return new Event(null, Collections.emptyMap());
        kv.remove("active");
        return new Event(a, kv);
    }

    /** fps=N as a refresh rate in Hz within the protocol's 30-144, or -1 */
    static int fps(Map<String, String> keys) { return GameProfile.fps(keys); }

    /** what one of ThorMenu's keys does at an event: the game's value held, the owner's given back, or nothing */
    static final int KEEP = 0, HOLD = 1, GIVE_BACK = 2;
    static int step(boolean gameSets, boolean ownRecorded) { return gameSets ? HOLD : ownRecorded ? GIVE_BACK : KEEP; }

    private final ContentResolver cr;
    private final SharedPreferences prefs;
    private Controls controls;
    private Hud hud;
    private Dnd dnd;
    private volatile String active;
    private volatile Map<String, String> activeKeys = Collections.emptyMap(), activeMenu = Collections.emptyMap();

    Profiles(Context c) {
        cr = c.getContentResolver();
        prefs = c.createDeviceProtectedStorageContext().getSharedPreferences("thormenu", Context.MODE_PRIVATE);
    }

    /** what it applies through (Menu, once they're made) */
    void wire(Controls controls, Hud hud, Dnd dnd) { this.controls = controls; this.hud = hud; this.dnd = dnd; }

    /** the package whose profile holds now, or null (the menu's rows edit that profile) */
    String active() { return active; }

    /** the profile in front sets this key of ThorMenu's half (GameProfile.DIM, HUD) */
    boolean holds(String key) { return active != null && activeMenu.containsKey(key); }

    // ---- the store (ThorMenu's half) -----------------------------------------------------------------------------------
    /** a package's keys of ThorMenu's half (empty: none) */
    Map<String, String> menuKeys(String pkg) {
        return pkg == null ? new HashMap<>() : GameProfile.parse(Prefs.getString(prefs, STORE + pkg, ""));
    }

    /** a package's keys kept (none: the entry goes); true when written */
    boolean putMenuKeys(String pkg, Map<String, String> keys) {
        final String text = GameProfile.format(keys);
        return text.isEmpty() ? prefs.edit().remove(STORE + pkg).commit() : prefs.edit().putString(STORE + pkg, text).commit();
    }

    /** one key changed (value null: taken out), then applied at once if that game is in front */
    boolean putMenuKey(String pkg, String key, String value) {
        final Map<String, String> m = menuKeys(pkg);
        if (value == null) m.remove(key); else m.put(key, value);
        final boolean ok = putMenuKeys(pkg, m);
        if (ok) reapply(pkg);
        return ok;
    }

    /** the packages with a half kept here */
    List<String> menuPackages() {
        final List<String> l = new ArrayList<>();
        for (String k : Prefs.keys(prefs, STORE)) l.add(k.substring(STORE.length()));
        Collections.sort(l);
        return l;
    }

    /**
     * (worker) "Save for this game": ThorMenu's half kept first (so the event hwd sends for the new profile finds it),
     * then hwd's. False when hwd didn't take it (the half kept here stays: hwd's next PROFILE SET finds it).
     */
    boolean save(String pkg, String hwdLine, Map<String, String> menu) {
        if (pkg == null || hwdLine == null) return false;
        if (!putMenuKeys(pkg, menu)) return false;
        final boolean ok = Hwd.ok(hwdLine);
        if (ok) reapply(pkg);
        return ok;
    }

    /** (worker) a profile deleted: hwd's half (CLEAR: hwd gives the owner's settings back if it is in front) and ours */
    boolean delete(String pkg) {
        final String r = Hwd.request("PROFILE GET " + pkg);
        final boolean hwdHas = r != null && !r.trim().endsWith(" none");
        final boolean ok = !hwdHas || Hwd.ok("PROFILE CLEAR " + pkg);
        if (ok) prefs.edit().remove(STORE + pkg).commit();
        if (ok && pkg.equals(active)) apply(new Event(null, Collections.emptyMap()));
        return ok;
    }

    /** (worker) the packages with a profile in hwd (PROFILE LIST, page by page), or null: hwd didn't answer */
    static java.util.Set<String> hwdPackages() {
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
        return pkgs;
    }

    // ---- applying ------------------------------------------------------------------------------------------------------
    /** (worker) the game in front's profile applied again (its half here changed) */
    void reapply(String pkg) {
        if (pkg != null && pkg.equals(active)) apply(new Event(pkg, activeKeys));
    }

    /** (worker) hwd's event connection opened (again): what it holds now, applied (a ThorMenu that restarted while a
     *  game played, or one that missed the event) */
    void resync() {
        final Event e = active(Hwd.request("PROFILE ACTIVE"));
        if (e != null) apply(e);
    }

    /** apply one event (worker thread) */
    void apply(Event e) {
        active = e.pkg;
        activeKeys = e.keys;
        final Map<String, String> menu = menuKeys(e.pkg);
        activeMenu = menu;
        rate(e.pkg == null ? -1 : fps(e.keys));
        if (dnd != null) dnd.profile(e.pkg, "on".equals(e.keys.get("dnd")));
        // ThorMenu's own half (each on its own: one that fails leaves the others applied)
        try { dim(GameProfile.dim(menu)); } catch (RuntimeException x) { Log.w(TAG, "profile: Extra dim", x); }
        if (hud != null) hud.hold(GameProfile.hud(menu));
        try { buttons(GameProfile.hasButtons(menu) ? menu : null); } catch (RuntimeException x) { Log.w(TAG, "profile: buttons", x); }
    }

    /** Extra dim (ExtraDim's mode, or -1: the owner's) */
    private void dim(int mode) {
        if (controls == null) return;
        switch (step(mode >= 0, prefs.contains(OWN_DIM))) {
            case HOLD: {
                final int now = controls.extraDimMode();
                if (now < 0) return; // (no Extra dim on this Android)
                if (!prefs.contains(OWN_DIM)) prefs.edit().putInt(OWN_DIM, now).commit();
                if (now != mode) controls.setExtraDim(mode);
                break;
            }
            case GIVE_BACK: {
                final int own = Prefs.getInt(prefs, OWN_DIM, ExtraDim.OFF);
                if (controls.setExtraDim(own)) prefs.edit().remove(OWN_DIM).commit();
                break;
            }
            default: break;
        }
    }

    /** the button remaps (a profile's keys, or null: the owner's) */
    private void buttons(Map<String, String> game) {
        switch (step(game != null, prefs.contains(OWN_BUTTONS))) {
            case HOLD: {
                if (!prefs.contains(OWN_BUTTONS)) {
                    final String now = Hwd.request("PAD REMAP");
                    if (now == null) return; // (no daemon: nothing changed, nothing to put back)
                    prefs.edit().putString(OWN_BUTTONS, GameProfile.format(GameProfile.buttons(Options.kv(now)))).commit();
                }
                Hwd.ok(GameProfile.buttonsLine(game));
                break;
            }
            case GIVE_BACK: {
                final Map<String, String> own = GameProfile.parse(Prefs.getString(prefs, OWN_BUTTONS, ""));
                // (kept until hwd took it: a daemon that is down gets it at the next event or resync)
                if (Hwd.ok(GameProfile.buttonsLine(own))) prefs.edit().remove(OWN_BUTTONS).commit();
                break;
            }
            default: break;
        }
    }

    /**
     * (worker) the remap layer changed by hand (HypnOS settings' Controller page) while a game's own remaps hold: the
     * change is that game's, kept in its profile (as the performance row edits the game's profile), so the owner's
     * own remaps come back unchanged when it leaves
     */
    void buttonsEdited() {
        final String pkg = active;
        if (pkg == null || !GameProfile.hasButtons(activeMenu)) return;
        final String now = Hwd.request("PAD REMAP");
        if (now == null) return;
        final Map<String, String> m = menuKeys(pkg);
        m.putAll(GameProfile.buttons(Options.kv(now)));
        if (putMenuKeys(pkg, m)) activeMenu = m;
    }

    /** the strip's mode for the game in front changed in the menu: kept in its profile, applied */
    boolean holdHud(int mode) {
        final String pkg = active;
        if (pkg == null || hud == null) return false;
        final Map<String, String> m = menuKeys(pkg);
        m.put(GameProfile.HUD, GameProfile.HUD_WORDS[HudModel.clamp(mode)]);
        if (!putMenuKeys(pkg, m)) return false;
        activeMenu = m;
        hud.hold(HudModel.clamp(mode));
        return true;
    }

    /** Extra dim for the game in front changed in the menu: kept in its profile, applied */
    boolean holdDim(int mode) {
        final String pkg = active;
        if (pkg == null || controls == null) return false;
        final Map<String, String> m = menuKeys(pkg);
        m.put(GameProfile.DIM, GameProfile.DIM_WORDS[Math.max(0, Math.min(2, mode))]);
        if (!putMenuKeys(pkg, m)) return false;
        activeMenu = m;
        return controls.setExtraDim(mode);
    }

    // ---- the refresh rate (fps) ----------------------------------------------------------------------------------------
    private void rate(int hz) {
        if (hz > 0) {
            if (!prefs.contains(OWN_PEAK) && !prefs.contains(LEGACY_PEAK)) {
                prefs.edit().putString(OWN_PEAK, recorded(Settings.System.getString(cr, PEAK)))
                    .putString(OWN_MIN, recorded(Settings.System.getString(cr, MIN))).commit();
            }
            Settings.System.putFloat(cr, PEAK, hz);
            Settings.System.putFloat(cr, MIN, hz);
        } else if (prefs.contains(OWN_PEAK) || prefs.contains(LEGACY_PEAK)) {
            String peak, min;
            if (prefs.contains(OWN_PEAK)) { peak = Prefs.getString(prefs, OWN_PEAK, UNSET); min = Prefs.getString(prefs, OWN_MIN, UNSET); }
            else { peak = legacy(Prefs.getFloat(prefs, LEGACY_PEAK, 0f)); min = legacy(Prefs.getFloat(prefs, LEGACY_MIN, 0f)); }
            putBack(PEAK, restored(peak));
            putBack(MIN, restored(min));
            prefs.edit().remove(OWN_PEAK).remove(OWN_MIN).remove(LEGACY_PEAK).remove(LEGACY_MIN).commit();
        }
    }

    /** the owner chose a refresh rate in the menu: it is their own one now, whatever a profile holds */
    void ownRate(int hz) {
        if (prefs.contains(OWN_PEAK) || prefs.contains(LEGACY_PEAK)) {
            String v = Float.toString(hz);
            prefs.edit().putString(OWN_PEAK, v).putString(OWN_MIN, v).remove(LEGACY_PEAK).remove(LEGACY_MIN).commit();
        }
    }

    // ---- the owner's own refresh rates: recorded as they were, "unset" included --------------------------------------
    // Settings.System.PEAK_REFRESH_RATE / MIN_REFRESH_RATE (hidden names). Never set (a fresh install: the display's
    // own defaults rule) is recorded as UNSET and put back by deleting the setting, not by writing 0: a peak of 0 is a
    // value DisplayModeDirector reads, not "no setting".
    static final String PEAK = "peak_refresh_rate", MIN = "min_refresh_rate";
    static final String OWN_PEAK = "own_peak_rate", OWN_MIN = "own_min_rate";
    /** (an older ThorMenu's record: floats, 0 for unset as well as for a real 0) */
    static final String LEGACY_PEAK = "own_peak", LEGACY_MIN = "own_min";
    static final String UNSET = "unset";

    /** a setting's value as recorded: UNSET when it isn't set */
    static String recorded(String current) { return current == null ? UNSET : current; }

    /** a recorded value as it goes back: null, delete the setting */
    static String restored(String rec) { return rec == null || UNSET.equals(rec) ? null : rec; }

    /** an older record: its 0 (what it wrote for unset) as UNSET */
    static String legacy(float f) { return f <= 0f ? UNSET : Float.toString(f); }

    /** a setting put back: its value, or (null) the setting deleted, so the system's default rules again */
    private void putBack(String name, String value) {
        if (value != null) { Settings.System.putString(cr, name, value); return; }
        try {
            cr.delete(Settings.System.getUriFor(name), null, null);
        } catch (RuntimeException x) {
            Log.w(TAG, "couldn't clear " + name, x);
        }
    }
}
