package org.hypnos.launcher;

import android.app.ActivityOptions;
import android.app.AutomaticZenRule;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.service.notification.Condition;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.Display;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The bottom screen's notifications (docs/gaming-lineage/launcher.md, "Notifications, quick settings and the player"):
 * Android's notification listener, bound by the system once the launcher has notification access (the product's
 * config_defaultListenerAccessPackages grants it on a HypnOS image; otherwise the person allows it in Android's
 * settings, which the empty list's Allow opens). It keeps the list as Shade's Notices (each read on its own thread:
 * the app's name and icon from the package manager), tells the bottom screen on the main thread, opens a notification
 * on the top screen, dismisses one or all, and keeps Quiet while playing's rule (quietRule: Shade.Dnd). Its
 * component is also what MediaSessionManager wants to hand the player's sessions over (Media).
 *
 * Fail soft: every call to the system is caught (a refused access, a dead binder: the list empty, the bell still
 * there with its Allow); in safe mode (Safe.on) it reads nothing and unbinds itself.
 */
public final class Notices extends NotificationListenerService {
    private static final String TAG = "HypnosNotices";	// (not shown: a name for the system, a log or a check)

    // the one connected now (null: none), the list as shown, what to tell, on the main thread
    private static volatile Notices on;
    private static List<Shade.Notice> list = Collections.emptyList();
    private static final List<Runnable> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    /** how many came since the process started that weren't there before (the bell's pulse; Shade.quiet decides) */
    private static int arrivals;
    // the keys seen, so an update to one already there is no arrival
    private static final Set<String> seen = new HashSet<>();
    private static boolean listed;

    private HandlerThread thread;
    private Handler work;
    // the apps' names and icons, by package (a few dozen at most; dropped with the process or a trim)
    private static final Map<String, String> names = new HashMap<>();
    private static final Map<String, Bitmap> icons = new HashMap<>();
    private static final int ICONS_MAX = 48;
    /** quiet after the last change before the list is made again (ms): a burst of posts is one list */
    static final long SETTLE_MS = 150;

    // ---- what the bottom screen asks --------------------------------------------------------------------------------
    /** r runs on the main thread when the list (or the access) changes */
    static void listen(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }
    static void unlisten(Runnable r) { listeners.remove(r); }

    /** the list as shown (newest first: Shade.shown), on the main thread */
    static List<Shade.Notice> list() { return list; }
    /** whether the system has the listener connected now */
    static boolean connected() { return on != null; }
    static int arrivals() { return arrivals; }

    /** the launcher's listener component (for the access check and MediaSessionManager) */
    static ComponentName component(Context c) { return new ComponentName(c.getPackageName(), Notices.class.getName()); }

    /** whether the launcher has notification access (Android's settings, or the image's default) */
    static boolean allowed(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            return nm != null && nm.isNotificationListenerAccessGranted(component(c));
        } catch (RuntimeException e) {
            Log.w(TAG, "access: " + e);
            return false;
        }
    }

    /**
     * Allow: the access given at once where the platform lets the launcher (a platform-signed app holding
     * MANAGE_NOTIFICATION_LISTENERS: NotificationManager's hidden setNotificationListenerAccessGranted), else Android's
     * page for it on the top screen. true: granted here.
     */
    static boolean allow(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            NotificationManager.class.getMethod("setNotificationListenerAccessGranted", ComponentName.class, boolean.class)
                    .invoke(nm, component(c), true);
            if (allowed(c)) return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.i(TAG, "access not granted here (" + e + "): Android's page");
        }
        Intent i = new Intent(DETAIL).putExtra(DETAIL_COMPONENT, component(c).flattenToString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!start(c, i)) start(c, new Intent(LIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return false;
    }

    // Android's pages for the access: the launcher's own, else the list of every app's (Settings' actions)
    private static final String DETAIL = "android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS",	// (not shown: an action's name)
            DETAIL_COMPONENT = "android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME",	// (not shown: an extra's name)
            LIST = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS";	// (not shown: an action's name)

    /** an activity started on the top screen (display 0); false if it could not */
    static boolean start(Context c, Intent i) {
        try { c.startActivity(i, Games.on(Display.DEFAULT_DISPLAY).toBundle()); return true; }
        catch (RuntimeException e) { Log.w(TAG, "start " + i.getAction() + ": " + e); return false; }
    }

    /**
     * A: the notification's own action, on the top screen where the game is (its PendingIntent with the top screen as
     * the launch display, the launcher's right to start an activity from the background lent to it where Android asks
     * for that, 14 and up), and taken off the list when the app asked for that (FLAG_AUTO_CANCEL). No action, or it
     * fails: the app itself. false: nothing could be opened (the bottom screen says so).
     */
    static boolean open(Context c, Shade.Notice n) {
        boolean done = false;
        if (n.open instanceof PendingIntent) {
            try {
                ActivityOptions o = Games.on(Display.DEFAULT_DISPLAY);
                if (Build.VERSION.SDK_INT >= 34) o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                Bundle b = o.toBundle();
                ((PendingIntent) n.open).send(c, 0, null, null, null, null, b);
                done = true;
            } catch (PendingIntent.CanceledException | RuntimeException e) {
                Log.w(TAG, "open " + n.key + ": " + e);
            }
        }
        if (!done) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(n.pkg);
            if (i != null) done = start(c, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        if (done && n.autoCancel) dismiss(n);
        return done;
    }

    /** X: one dismissed (the app is told, as a swipe in Android's shade does); false: no listener now */
    static boolean dismiss(Shade.Notice n) {
        Notices s = on;
        if (s == null || n == null) return false;
        try { s.cancelNotification(n.key); return true; }
        catch (RuntimeException e) { Log.w(TAG, "dismiss " + n.key + ": " + e); return false; }
    }

    /** Clear all: the ones the apps let go (Android's own Clear all) */
    static boolean clearAll() {
        Notices s = on;
        if (s == null) return false;
        try { s.cancelAllNotifications(); return true; }
        catch (RuntimeException e) { Log.w(TAG, "clear all: " + e); return false; }
    }

    /** the interruption filter now (Shade.FILTER_*; FILTER_UNKNOWN with no listener) */
    static int filter() {
        Notices s = on;
        if (s == null) return Shade.FILTER_UNKNOWN;
        try { return s.getCurrentInterruptionFilter(); }
        catch (RuntimeException e) { return Shade.FILTER_UNKNOWN; }
    }

    /** Quiet while playing's rule's condition (only marks it the launcher's: Settings > Modes shows the rule's name) */
    static final String CONDITION = "condition://org.hypnos.launcher/playing";	// (not shown: a name for the system)

    /**
     * Quiet while playing's Do Not Disturb: an automatic zen rule of the launcher's own (named as the setting,
     * TYPE_IMMERSIVE, priority only as the person's Settings > Modes has it), on while a game is in front, off after.
     * Off ends only this rule: never the person's own Do Not Disturb nor the Thor menu's "Playing games" rule (the
     * listener's requestInterruptionFilter is not used: what asking it for "all" does to other rules is the
     * platform's to decide). Made the first time it is wanted, its id kept (KEY_DND_RULE); needs Do Not Disturb
     * access, which Android gives an enabled notification listener. false: refused (no access, a dead binder).
     */
    static boolean quietRule(Context c, String name, boolean want) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            android.content.SharedPreferences p = c.getSharedPreferences("hypnos", Context.MODE_PRIVATE);	// (not shown)
            String id = Prefs.string(p, Shade.KEY_DND_RULE, null);
            if (id != null && nm.getAutomaticZenRule(id) == null) id = null;	// (removed in Settings > Modes)
            if (id == null) {
                if (!want) return true;
                id = nm.addAutomaticZenRule(new AutomaticZenRule.Builder(name, Uri.parse(CONDITION))
                        .setType(AutomaticZenRule.TYPE_IMMERSIVE)
                        .setConfigurationActivity(new ComponentName(c, HomeActivity.class))
                        .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                        .setManualInvocationAllowed(false)
                        .build());
                if (id == null) return false;
                p.edit().putString(Shade.KEY_DND_RULE, id).apply();
            }
            nm.setAutomaticZenRuleState(id, new Condition(Uri.parse(CONDITION), name,
                    want ? Condition.STATE_TRUE : Condition.STATE_FALSE, Condition.SOURCE_CONTEXT));
            return true;
        } catch (RuntimeException | LinkageError e) { Log.w(TAG, "quiet rule " + want + ": " + e); return false; }
    }

    // (asked once a process)
    private static boolean rebound;

    /**
     * A normal start (not safe mode): the listener bound again if the system has it unbound. Safe mode's start unbinds
     * it (requestUnbind), and Android keeps it so until asked (requestRebind) or the next boot: Restart normally alone
     * would leave the bell, the list and Quiet while playing without it for the rest of the boot.
     */
    static void rebind(Context c) {
        if (rebound || Safe.on || on != null || !allowed(c)) return;
        rebound = true;
        try { requestRebind(component(c)); }
        catch (RuntimeException e) { Log.w(TAG, "rebind: " + e); }
    }

    /** memory given back: the apps' icons (they come back with the next list) */
    static void trim() { synchronized (icons) { icons.clear(); } }

    // ---- the system's side -------------------------------------------------------------------------------------------
    @Override
    public void onListenerConnected() {
        android.content.SharedPreferences p = getSharedPreferences("hypnos", MODE_PRIVATE);	// (not shown: a preferences file's name)
        if (Prefs.bool(p, Shade.KEY_DND_OURS, false) && Prefs.string(p, Shade.KEY_DND_RULE, null) == null) {
            // (an older launcher asked the listener's own filter and ended mid-game: given back as it was asked)
            try { requestInterruptionFilter(Shade.FILTER_ALL); p.edit().putBoolean(Shade.KEY_DND_OURS, false).apply(); }
            catch (RuntimeException e) { Log.w(TAG, "filter: " + e); }
        }
        if (Safe.on) {
            // (safe mode: the launcher just crashed twice; nothing read until a normal start, which binds it again:
            // rebind. Quiet while playing's rule, left on by the crashed one mid-game, is turned off first)
            Log.i(TAG, "safe mode: the listener stays idle");
            if (Prefs.bool(p, Shade.KEY_DND_OURS, false) && quietRule(this, "", false))
                p.edit().putBoolean(Shade.KEY_DND_OURS, false).apply();
            try { requestUnbind(); } catch (RuntimeException e) { Log.w(TAG, "unbind: " + e); }
            return;
        }
        thread = new HandlerThread("notices");	// (not shown: a thread's name)
        thread.start();
        work = new Handler(thread.getLooper());
        on = this;
        again();
    }

    @Override
    public void onListenerDisconnected() {
        if (on == this) on = null;
        stopWork();
        main.post(() -> { list = Collections.emptyList(); listed = false; seen.clear(); tell(); });
    }

    @Override public void onDestroy() { if (on == this) on = null; stopWork(); super.onDestroy(); }

    private void stopWork() {
        if (work != null) work.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        work = null; thread = null;
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) { again(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap r) { again(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { again(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn, RankingMap r) { again(); }
    @Override public void onInterruptionFilterChanged(int f) { main.post(Notices::tell); }

    private final Runnable read = this::read;

    /** the list made again on the worker, SETTLE_MS after the last change */
    private void again() {
        Handler w = work;
        if (w == null) return;
        w.removeCallbacks(read);
        w.postDelayed(read, SETTLE_MS);
    }

    private void read() {
        StatusBarNotification[] a;
        try { a = getActiveNotifications(); }
        catch (RuntimeException e) { Log.w(TAG, "the list: " + e); a = null; }
        List<Shade.Notice> all = new ArrayList<>();
        if (a != null) for (StatusBarNotification s : a) {
            Shade.Notice n = notice(s);
            if (n != null) all.add(n);
        }
        final List<Shade.Notice> shown = Collections.unmodifiableList(Shade.shown(all));
        main.post(() -> {
            // (disconnected while this was read: the list it cleared stays clear)
            if (on != this) return;
            int fresh = 0;
            Set<String> now = new HashSet<>();
            for (Shade.Notice n : shown) { now.add(n.key); if (!seen.contains(n.key)) fresh++; }
            // (the first list after connecting is what was there already: no arrival)
            if (listed) arrivals += fresh;
            listed = true;
            seen.clear();
            seen.addAll(now);
            list = shown;
            tell();
        });
    }

    private static void tell() { for (Runnable r : new ArrayList<>(listeners)) r.run(); }

    /** a StatusBarNotification as the list shows it; null: one that can't be read (Shade.shown leaves out the empty ones) */
    private Shade.Notice notice(StatusBarNotification s) {
        try {
            Notification n = s.getNotification();
            if (n == null) return null;
            Bundle x = n.extras;
            Shade.Notice o = new Shade.Notice(s.getKey(), s.getPackageName());
            o.title = text(x, Notification.EXTRA_TITLE);
            CharSequence big = x == null ? null : x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            o.text = big != null ? big.toString() : text(x, Notification.EXTRA_TEXT);
            o.when = n.when > 0 ? n.when : s.getPostTime();
            o.clearable = s.isClearable();
            o.autoCancel = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;
            o.summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
            o.group = s.getGroupKey();
            o.open = n.contentIntent;
            o.color = n.color;
            o.app = name(s.getPackageName());
            o.icon = icon(s.getPackageName());
            return o;
        } catch (RuntimeException e) {
            Log.w(TAG, "a notification: " + e);
            return null;
        }
    }

    private static String text(Bundle x, String key) {
        CharSequence t = x == null ? null : x.getCharSequence(key);
        return t == null ? null : t.toString();
    }

    private String name(String pkg) {
        synchronized (names) {
            String n = names.get(pkg);
            if (n != null) return n;
        }
        String n = pkg;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence l = pm.getApplicationLabel(ai);
            if (l != null) n = l.toString();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { /* the package's name, then */ }
        synchronized (names) { names.put(pkg, n); }
        return n;
    }

    private Bitmap icon(String pkg) {
        synchronized (icons) {
            if (icons.containsKey(pkg)) return icons.get(pkg);
        }
        Bitmap b = null;
        try {
            int size = Math.round(32 * getResources().getDisplayMetrics().density);
            b = Apps.render(getPackageManager().getApplicationIcon(pkg), size, null);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) { /* its letter, then */ }
        synchronized (icons) {
            if (icons.size() >= ICONS_MAX) icons.clear();
            icons.put(pkg, b);
        }
        return b;
    }
}
