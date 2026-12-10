package org.hypnos.thormenu;

import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.service.notification.Condition;
import android.service.notification.ZenPolicy;
import android.util.Log;

/**
 * Do not disturb while playing: the Quick tab's row, Off / On / Auto (on whenever a game is in front: a CATEGORY_GAME
 * app resumed, or a package whose profile holds), and a per-game profile's "dnd=on" (hypnos-hwd passes it on:
 * Profiles). What is in front comes in two parts and in this order: the resumed packages (Foreground, which then tells
 * hwd) and hwd's "EVENT profile" for them (Profiles); each is kept on its own (Wants), so neither reads the other's
 * stale half.
 *
 * The platform's way: one automatic zen rule of ThorMenu's own ("Playing games", AutomaticZenRule.TYPE_IMMERSIVE),
 * turned on and off with setAutomaticZenRuleState. While it is on, notifications make no sound and don't pop up (no
 * heads-up, no full-screen intent, no light); they still arrive in the shade and the status bar, and media (the
 * game's own sound) and alarms are let through. The owner's own Do Not Disturb is never written: when the rule goes
 * off, whatever they had before is what holds, and Android's Settings > Modes shows the rule by its name and lets
 * them change what it lets through. Needs Do Not Disturb access, which the ROM grants at first boot
 * (config_defaultDndAccessPackages, overlay/framework); without it the row is dimmed and says so.
 *
 * An older ThorMenu set the interruption filter itself and kept the owner's ("own_filter"): put back once, at start.
 * Not in safe mode (Menu: the rule is only turned off there).
 */
final class Dnd {
    private static final String TAG = "ThorMenu";
    static final int OFF = 0, ON = 1, AUTO = 2;
    /** the row's choices: Off, On, Auto (the same words as Extra dim's) */
    static final int[] LABELS = ExtraDim.LABELS;
    static final String PREF_MODE = "dnd_mode", PREF_RULE = "dnd_rule", LEGACY_FILTER = "own_filter";
    /** the rule's condition (a string: Uri.parse is the platform's, kept out of class set-up so want() tests on a host) */
    static final String CONDITION = "condition://org.hypnos.thormenu/playing";

    /** whether the rule should be on: the row's mode, a game in front, the profile in front asking for it */
    static boolean want(int mode, boolean game, boolean profile) {
        return mode == ON || (mode == AUTO && game) || profile;
    }

    /**
     * What the rule is wanted for, kept apart: a game app resumed (Foreground), a profile holds (hwd's event, which
     * comes after Foreground told hwd), that profile asks for it. Pure: tested on the host.
     */
    static final class Wants {
        boolean game, profiled, asks;
        /** the resumed packages looked at: one of them is a game app; true when that changed */
        boolean front(boolean anyGame) { final boolean c = anyGame != game; game = anyGame; return c; }
        /** hwd's profile event: the package whose profile holds (null: none) and whether it asks; true when changed */
        boolean profile(String pkg, boolean asksFor) {
            final boolean p = pkg != null, a = p && asksFor, c = p != profiled || a != asks;
            profiled = p;
            asks = a;
            return c;
        }
        boolean want(int mode) { return Dnd.want(mode, game || profiled, asks); }
    }

    /** a kept mode in range (another version's value: Off) */
    static int clamp(int m) { return m < OFF || m > AUTO ? OFF : m; }

    private final Context c;
    private final SharedPreferences prefs;
    private final NotificationManager nm;
    // (the worker's)
    private final Wants wants = new Wants();
    private Boolean on; // what was last asked of the rule (null: nothing yet, so the first update always writes)

    Dnd(Context c, SharedPreferences prefs) {
        this.c = c;
        this.prefs = prefs;
        this.nm = c.getSystemService(NotificationManager.class);
    }

    int mode() { return clamp(Prefs.getInt(prefs, PREF_MODE, OFF)); }

    /** Android lets ThorMenu change Do Not Disturb (null: it can't say) */
    Boolean access() {
        try {
            return nm == null ? null : nm.isNotificationPolicyAccessGranted();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** (worker) the row: kept, then applied */
    boolean setMode(int mode) {
        prefs.edit().putInt(PREF_MODE, clamp(mode)).apply();
        return update();
    }

    /** (worker) the resumed packages looked at: a game app among them or not (Foreground) */
    void game(boolean anyGame) { if (wants.front(anyGame)) update(); }

    /** (worker) hwd's profile event: the package whose profile holds (null: none), and whether it asks (Profiles) */
    void profile(String pkg, boolean asks) { if (wants.profile(pkg, asks)) update(); }

    /** (worker, at start) an older ThorMenu's filter put back, the rule set as the mode says (safe: off) */
    void start(boolean safe) {
        if (prefs.contains(LEGACY_FILTER)) {
            final int own = Prefs.getInt(prefs, LEGACY_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL);
            prefs.edit().remove(LEGACY_FILTER).apply();
            try { nm.setInterruptionFilter(own); } catch (RuntimeException e) { Log.w(TAG, "DND: the older filter", e); }
        }
        if (safe) { on = null; set(false); return; }
        update();
    }

    /** (worker) the rule on or off as wanted now; true: done (or nothing to do) */
    private boolean update() {
        final boolean want = wants.want(mode());
        if (on != null && on == want) return true;
        final boolean ok = set(want);
        if (ok) on = want;
        return ok;
    }

    private boolean set(boolean want) {
        try {
            final String id = rule(want);
            if (id == null) return !want; // (no rule and none wanted: nothing to turn off)
            nm.setAutomaticZenRuleState(id, new Condition(Uri.parse(CONDITION), Str.t(R.string.dnd_rule_name),
                want ? Condition.STATE_TRUE : Condition.STATE_FALSE, Condition.SOURCE_CONTEXT));
            return true;
        } catch (SecurityException e) {
            Log.w(TAG, "DND: no Do Not Disturb access (config_defaultDndAccessPackages)", e);
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "DND: the rule", e);
        }
        return false;
    }

    /** of the rules Android keeps for ThorMenu (id: condition), the one that is this rule's, or null */
    static String ours(java.util.Map<String, String> conditions) {
        for (java.util.Map.Entry<String, String> e : new java.util.TreeMap<>(conditions).entrySet())
            if (CONDITION.equals(e.getValue())) return e.getKey();
        return null;
    }

    /**
     * the rule's id: the kept one while Android still has it, else ThorMenu's own rule Android has (its id not kept: a
     * ThorMenu that ended before writing it), else made now (make: false, and none: null). Never a second "Playing
     * games": one left on with no id here would hold Do Not Disturb with nothing to turn it off.
     */
    private String rule(boolean make) {
        final String kept = Prefs.getString(prefs, PREF_RULE, null);
        if (kept != null && nm.getAutomaticZenRule(kept) != null) return kept;
        final java.util.Map<String, String> mine = new java.util.HashMap<>();
        final java.util.Map<String, AutomaticZenRule> all = nm.getAutomaticZenRules();
        if (all != null) for (java.util.Map.Entry<String, AutomaticZenRule> e : all.entrySet()) {
            final Uri cond = e.getValue() == null ? null : e.getValue().getConditionId();
            if (cond != null) mine.put(e.getKey(), cond.toString());
        }
        final String found = ours(mine);
        if (found != null) {
            prefs.edit().putString(PREF_RULE, found).commit();
            return found;
        }
        if (!make) return null;
        final ZenPolicy policy = new ZenPolicy.Builder()
            .disallowAllSounds().allowMedia(true).allowAlarms(true)
            .showPeeking(false).showFullScreenIntent(false).showLights(false).showInAmbientDisplay(false)
            .showStatusBarIcons(true).showBadges(true).showInNotificationList(true)
            .build();
        final AutomaticZenRule r = new AutomaticZenRule.Builder(Str.t(R.string.dnd_rule_name), Uri.parse(CONDITION))
            .setType(AutomaticZenRule.TYPE_IMMERSIVE)
            .setTriggerDescription(Str.t(R.string.dnd_rule_trigger))
            .setConfigurationActivity(new ComponentName(c, HubActivity.class))
            .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            .setZenPolicy(policy)
            .setManualInvocationAllowed(false)
            .setEnabled(true)
            .build();
        final String id = nm.addAutomaticZenRule(r);
        if (id != null) prefs.edit().putString(PREF_RULE, id).commit();
        return id;
    }
}
