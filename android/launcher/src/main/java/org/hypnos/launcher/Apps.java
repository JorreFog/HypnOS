package org.hypnos.launcher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The installed apps, as the app drawer shows them: every launchable activity of every profile (LauncherApps), sorted by
 * label, without this launcher. The list is built once and kept until a package is added, removed or changed (LauncherApps'
 * callback) or the language changes; list() between those returns the same List, so a UI may call it every frame.
 *
 * Icons: Entry.drawable() is the app's own icon (an AdaptiveIconDrawable when the app has one); Entry.icon(size) renders it
 * to a Bitmap in the system's icon shape (config_icon_mask, the theme's shape), legacy square icons wrapped onto a white
 * adaptive background so every icon has the same outline; Entry.icon(size, mask) does the same for a shape of our own.
 * Rendering is slow (a package's resources): call icon() off the main thread. Results are kept in a small LRU.
 *
 * Call init(Context) once (App.onCreate) before anything here or in Switcher.
 */
final class Apps {
    private static final String TAG = "HypnosApps";	// (not shown: a name for the system, a log or a check)
    private static final int ICON_CACHE = 160;		// (the drawer's window and the dock, a few pages back)
    /** the icons kept at most, in bytes: 4 MB, 64 drawer icons at 128 px (the bottom screen holds its window, about 49) */
    static final long ICON_BYTES = 4L << 20;
    /** a legacy (non-adaptive) icon sits this far inside the 108-unit foreground layer on each side (fits the 66-unit safe zone) */
    private static final float LEGACY_INSET = 0.2f;

    static Context app;
    private static LauncherApps la;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile Runnable listener;
    private static List<Entry> entries;			// (null: rebuild at the next list())
    private static List<Entry> last;			// (the list before it was dropped: shown until the new one is made)
    private static boolean warming;
    private static final Lru<String, Icon> icons = new Lru<>(ICON_CACHE, ICON_BYTES, i -> i.bitmap.getByteCount());
    /**
     * bumped (holding icons) each time icons are dropped: a render begun before is returned but not kept, since it may
     * be the icon of the app as it was before an update
     */
    private static volatile int iconGen;

    private Apps() {}

    /** the icon cache let go (BottomActivity.onTrimMemory, when memory is short): icons are made again as asked */
    static void trim() { synchronized (icons) { iconGen++; icons.clear(); } }

    /** one launchable activity */
    static final class Entry {
        final String label, pkg, activity;
        final UserHandle user;
        final LauncherActivityInfo info;
        final String key;			// (user/pkg/activity: the icon cache's key, kept across list rebuilds)
        private final String[] order;		// (TaskRules.labelOrder's row)

        Entry(LauncherActivityInfo i) {
            CharSequence l = i.getLabel();
            ComponentName cn = i.getComponentName();
            info = i;
            user = i.getUser();
            pkg = cn.getPackageName();
            activity = cn.getClassName();
            label = l != null ? l.toString() : pkg;
            key = user.hashCode() + "/" + pkg + "/" + activity;
            order = new String[] { label, pkg, activity };
        }

        ComponentName component() { return new ComponentName(pkg, activity); }

        /**
         * The app's icon as it ships it, at a density (0: the display's): an AdaptiveIconDrawable for apps with one, so a
         * View may draw it (and animate its layers) itself. Not badged for work profiles. null if it cannot be loaded.
         */
        Drawable drawable(int densityDpi) {
            try { return info.getIcon(densityDpi); } catch (Exception e) { Log.w(TAG, "icon " + key + ": " + e); return null; }
        }

        /** the icon at sizePx x sizePx in the system's icon shape (cached; null if it cannot be loaded). Off the main thread. */
        Bitmap icon(int sizePx) { return icon(sizePx, null); }

        /**
         * The icon in a shape of our own: mask is a Path in a 100 x 100 box (as config_icon_mask is written), scaled to
         * sizePx; null for the system's shape. Cached per size (the dock and the drawer ask for different sizes of the
         * same app; one mask per size, the last asked for). Off the main thread.
         */
        Bitmap icon(int sizePx, Path mask) {
            if (sizePx <= 0) return null;
            Icon c = icons.get(key + "@" + sizePx);
            if (c != null && c.size == sizePx && c.mask == mask) return c.bitmap;
            int gen = iconGen;
            Bitmap b = render(drawable(densityFor(sizePx)), sizePx, mask);
            if (b != null) synchronized (icons) { if (gen == iconGen) icons.put(key + "@" + sizePx, new Icon(b, sizePx, mask)); }
            return b;
        }

        /** the system-shaped icon at sizePx if it is cached already, else null: no rendering, so any thread may ask */
        Bitmap cachedIcon(int sizePx) {
            Icon c = icons.get(key + "@" + sizePx);
            return c != null && c.mask == null ? c.bitmap : null;
        }

        /** starts the app as the drawer does (its launch activity, its profile); false if it could not */
        boolean start(Bundle options) {
            try { la.startMainActivity(component(), user, null, options); return true; }
            catch (Exception e) { Log.w(TAG, "start " + key + ": " + e); return false; }
        }

        @Override public String toString() { return label + " (" + pkg + "/" + activity + ")"; }
    }

    private static final class Icon {
        final Bitmap bitmap; final int size; final Path mask;
        Icon(Bitmap b, int s, Path m) { bitmap = b; size = s; mask = m; }
    }

    static synchronized void init(Context c) {
        if (app != null) return;
        app = c.getApplicationContext();
        la = app.getSystemService(LauncherApps.class);
        // (no LauncherApps, or its callback refused: the list is still asked for, and says it failed: list())
        try { if (la != null) la.registerCallback(callback, main); }
        catch (RuntimeException e) { Log.e(TAG, "no LauncherApps callback: the drawer is not told of installs", e); }
        IntentFilter f = new IntentFilter(Intent.ACTION_LOCALE_CHANGED);
        f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);	// (an icon-shape or density change: icons drawn again)
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                synchronized (icons) { iconGen++; icons.clear(); }
                if (Intent.ACTION_LOCALE_CHANGED.equals(i.getAction())) changed((String) null);
            }
        // (the system's own broadcasts only: not exported, which Android 14 and up require said, or registerReceiver throws)
        }, f, null, main, Context.RECEIVER_NOT_EXPORTED);
    }

    /**
     * The list without making it on the calling thread: the list (or, while it is made again after a change, the one
     * before), else null before the first is made. When the list is to be made, it is made on a thread of its own and
     * the listener is told on the main thread (the screens ask again). Listing asks the package manager for every
     * launchable activity and loads each app's label from its resources: hundreds of milliseconds with many apps, never
     * on the main thread while Home starts.
     */
    static List<Entry> ready() {
        List<Entry> l;
        boolean make;
        synchronized (Apps.class) { l = entries != null ? entries : last; make = entries == null; }
        if (make) warm();
        return l;
    }

    /** the list made off the main thread now (Core.start), then the listener told */
    static void warm() {
        synchronized (Apps.class) {
            if (warming || entries != null || la == null) return;
            warming = true;
        }
        new Thread(() -> {
            try { list(); }
            catch (RuntimeException e) { Log.w(TAG, "listing the apps", e); }
            finally { synchronized (Apps.class) { warming = false; } }
            // (the listener read on the main thread: one set meanwhile, by a Home being made, is told too)
            main.post(() -> { Runnable r = listener; if (r != null) r.run(); });
        }, "hypnos-apps").start();
    }

    /** onChanged runs on the main thread after any package add, remove or change (or a language change); null: none */
    static void setListener(Runnable onChanged) { listener = onChanged; }

    /**
     * The apps, sorted by label, without this launcher. The same List until something changes; do not modify it.
     * Never throws: when LauncherApps refuses or fails (a SecurityException, the system server restarting under it:
     * DeadObjectException as a RuntimeException), the list before (or an empty one) is returned, failed() says so, and
     * the system is asked again at the next call no sooner than RETRY_MS later (a UI may call this every frame).
     * Its callers on worker threads (the drawer's, the gestures', Open at startup's) catch nothing: an exception here
     * ended the process, the HOME app.
     */
    static synchronized List<Entry> list() {
        if (entries != null) return entries;
        if (failedAt != 0 && android.os.SystemClock.uptimeMillis() - failedAt < RETRY_MS) return fallback();
        if (la == null) { failed("LauncherApps", new IllegalStateException("no LauncherApps")); return fallback(); }	// (not shown: a name for the system, a log or a check)
        ArrayList<Entry> l = new ArrayList<>();
        try {
            for (UserHandle u : la.getProfiles()) {
                for (LauncherActivityInfo i : la.getActivityList(null, u)) {
                    if (TaskRules.SELF.equals(i.getComponentName().getPackageName())) continue;
                    l.add(new Entry(i));
                }
            }
        } catch (RuntimeException e) {
            failed("getActivityList", e);	// (not shown: a name for the system, a log or a check)
            return fallback();
        }
        final Comparator<String[]> o = TaskRules.labelOrder();
        Collections.sort(l, (a, b) -> o.compare(a.order, b.order));
        entries = last = Collections.unmodifiableList(l);
        failedAt = 0;
        return entries;
    }

    /** a listing asked again no sooner than this after one failed (ms) */
    static final long RETRY_MS = 2000;
    // (uptime of the last failed listing; 0: the last one worked)
    private static long failedAt;

    /** whether the last listing failed (the drawer says so and tries again: BottomActivity, TaskRules.appsRetry) */
    static synchronized boolean failed() { return failedAt != 0; }

    private static void failed(String what, RuntimeException e) {
        failedAt = Math.max(1, android.os.SystemClock.uptimeMillis());
        Log.e(TAG, "the apps could not be listed (" + what + "): the drawer says so and tries again", e);
    }

    private static List<Entry> fallback() { return last != null ? last : Collections.<Entry>emptyList(); }

    /**
     * The system's icon shape (config_icon_mask, or the theme's) as a Path at sizePx x sizePx: the outline to draw
     * focus rings or shadows around an icon from icon(size).
     */
    static Path systemShape(int sizePx) {
        AdaptiveIconDrawable a = new AdaptiveIconDrawable(new ColorDrawable(Color.WHITE), null);
        a.setBounds(0, 0, sizePx, sizePx);
        return new Path(a.getIconMask());
    }

    // (the density whose resources best fit a size: launchers pick one bucket up from the display's)
    private static int densityFor(int sizePx) {
        if (sizePx > 144) return 640;		// xxxhdpi
        if (sizePx > 96) return 480;		// xxhdpi
        if (sizePx > 72) return 320;		// xhdpi
        return 0;
    }

    /** d in an adaptive shape at size x size; mask null: the system's shape, else a 100 x 100 Path */
    static Bitmap render(Drawable d, int size, Path mask) {
        if (d == null) return null;
        try {
            AdaptiveIconDrawable a = d instanceof AdaptiveIconDrawable ? (AdaptiveIconDrawable) d
                    : new AdaptiveIconDrawable(new ColorDrawable(Color.WHITE), new InsetDrawable(d, LEGACY_INSET));
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            if (mask == null) {
                a.setBounds(0, 0, size, size);	// (draw() clips to the system shape itself)
                a.draw(cv);
                return b;
            }
            // Our own shape: the layers are 108 units for a 72-unit icon, so a quarter of the size spills out each side;
            // then everything outside the mask is cut away with an anti-aliased path.
            int out = size / 4;
            Drawable bg = a.getBackground(), fg = a.getForeground();
            if (bg != null) { bg.setBounds(-out, -out, size + out, size + out); bg.draw(cv); }
            if (fg != null) { fg.setBounds(-out, -out, size + out, size + out); fg.draw(cv); }
            Path p = new Path(mask);
            Matrix m = new Matrix();
            m.setScale(size / 100f, size / 100f);
            p.transform(m);
            Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
            cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            cv.drawPath(p, cut);
            return b;
        } catch (Exception e) {
            Log.w(TAG, "render: " + e);
            return null;
        }
    }

    // (pkg null: everything changed)
    private static void changed(final String pkg) {
        synchronized (Apps.class) { entries = null; }
        synchronized (icons) {
            iconGen++;
            if (pkg == null) icons.clear();
            else icons.removeIf(k -> k.contains("/" + pkg + "/"));
        }
        Switcher.packagesChanged();
        Runnable r = listener;
        if (r == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) r.run(); else main.post(r);
    }

    private static void changed(String[] pkgs) {
        if (pkgs == null || pkgs.length != 1) changed((String) null); else changed(pkgs[0]);
    }

    private static final LauncherApps.Callback callback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String pkg, UserHandle u) { changed(pkg); }
        @Override public void onPackageAdded(String pkg, UserHandle u) { changed(pkg); }
        @Override public void onPackageChanged(String pkg, UserHandle u) { changed(pkg); }
        @Override public void onPackagesAvailable(String[] pkgs, UserHandle u, boolean replacing) { changed(pkgs); }
        @Override public void onPackagesUnavailable(String[] pkgs, UserHandle u, boolean replacing) { changed(pkgs); }
        @Override public void onPackagesSuspended(String[] pkgs, UserHandle u) { changed(pkgs); }
        @Override public void onPackagesUnsuspended(String[] pkgs, UserHandle u) { changed(pkgs); }
    };
}
