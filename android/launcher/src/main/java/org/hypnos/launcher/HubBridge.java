package org.hypnos.launcher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The launcher's side of HypnOS settings (docs/gaming-lineage/settings.md). The hub itself lives in ThorMenu
 * (org.hypnos.thormenu.HubActivity); what it shows about the library is the launcher's to know, so it asks here:
 * content://org.hypnos.launcher.hub, call() only, for holders of org.hypnos.launcher.permission.HUB (signature).
 *
 *   state              a Bundle: roms (the games folder), games, systems, noCover (games without box art), backdrop,
 *                      and per system that has games: emuSystem (its name), emuApp (its emulator's name) and
 *                      emuState (0 no entry in the launch table, 1 not installed, 2 installed)
 *   rescan             the library read again; returns when it has been (20 s at most)
 *   backdrop on|off    the "backdrop" preference, as the options sheet's row sets it
 *   backup             a backup made, as Home's options make it (docs/gaming-lineage/backup.md); null: none written
 *   restore [replace]  the newest backup restored (merge, or replace); null: none there, unreadable, or not all of it
 *
 * Backup and restore wait their turn behind one on its way (Home's own) and answer once done, BACKUP_WAIT_S at most.
 * And the one call the launcher makes: open(), the options sheet's "HypnOS settings".
 */
public class HubBridge extends ContentProvider {

    static final String PERMISSION = "org.hypnos.launcher.permission.HUB";	// (not shown: a permission's name)
    static final String ACTION_OPEN = "org.hypnos.settings.OPEN";
    static final int NONE = 0, MISSING = 1, INSTALLED = 2;

    /** HypnOS settings, from the options sheet: ThorMenu's activity puts itself on the bottom screen */
    static void open(Context c) {
        try {
            c.startActivity(new Intent(ACTION_OPEN).setPackage("org.hypnos.thormenu").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(Core.TAG, "HypnOS settings didn't open", e);
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        final Context c = getContext();
        // (the manifest's android:permission guards query/insert/update/delete, not call(): checked here, as the Thor
        // menu's BackupBridge does, so only apps signed with the platform key can back up, restore or change Home)
        if (c == null || c.checkCallingPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            Log.w(Core.TAG, "HubBridge: " + method + " refused: the caller lacks " + PERMISSION);
            return null;
        }
        if (method == null) return null;
        switch (method) {
            case "state":
                return state(c);
            case "rescan": {
                final CountDownLatch done = new CountDownLatch(1);
                final Runnable heard = done::countDown;
                Core.ui.post(() -> { Core.listen(heard); Core.reload(); });
                try { done.await(20, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                Core.ui.post(() -> Core.unlisten(heard));
                return new Bundle();
            }
            case "backdrop":
                c.getSharedPreferences("hypnos", Context.MODE_PRIVATE).edit().putBoolean("backdrop", !"off".equals(arg)).apply();	// (a write: no read to fail)
                // (the tabs, and the options' switch if Home's sheet is open: HomeActivity.fill)
                Core.ui.post(HomeActivity::refresh);
                return new Bundle();
            // HypnOS settings' Back up / Restore rows (docs/gaming-lineage/backup.md): the same as Home's options,
            // answered once done (one already on its way: after it); null: it didn't work
            case "backup":
                return backup(c) ? new Bundle() : null;
            case "restore":
                return restore(c, "replace".equals(arg)) ? new Bundle() : null;
            default:
                return null;
        }
    }

    /**
     * how long a backup or restore asked through the bridge may take, its turn waited for included: one of Home's own
     * on its way first, then this one (the Thor menu's bridge, Backup.BRIDGE_MS, within it); the Thor menu waits on
     * its worker for the answer, never its main thread
     */
    static final long BACKUP_WAIT_S = 30;
    /** how long a turn is waited for (the job then has the rest of BACKUP_WAIT_S), and how often it is looked for */
    private static final long TURN_WAIT_MS = 20_000;
    private static final long TURN_MS = 100;

    /** (binder thread) a backup made, as Home's options make it: true, a file was written */
    private static boolean backup(Context c) {
        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] ok = { false };
        inTurn(done, () -> Backup.backUp(c, f -> { ok[0] = f != null; done.countDown(); }));
        return await(done) && ok[0];
    }

    /** (binder thread) the newest backup restored (merge, or replace): true, it was read and every area took its part */
    private static boolean restore(Context c, boolean replace) {
        final CountDownLatch done = new CountDownLatch(1);
        final boolean[] ok = { false };
        inTurn(done, () -> {
            // (safe mode: restoring is off, as in Home's options)
            if (Safe.on) { done.countDown(); return; }
            Backup.find(found -> {
                if (found.file == null || found.problem != BackupFormat.OK) { done.countDown(); return; }
                Backup.restore(c, found, replace, all -> {
                    HomeActivity.restored();
                    ok[0] = all;
                    done.countDown();
                });
            });
        });
        return await(done) && ok[0];
    }

    /**
     * job on the main thread once it is this call's turn: no backup or restore on its way (Home's own, or another
     * call's: this one waits for it rather than answer that it didn't work) and the storage picked (a process just
     * started for this call: the games folder isn't known before). Past the wait, not at all: the caller is told it didn't work.
     */
    private static void inTurn(CountDownLatch done, Runnable job) {
        final long until = SystemClock.uptimeMillis() + TURN_WAIT_MS;
        Core.ui.post(new Runnable() {
            @Override public void run() {
                if (done.getCount() == 0) return;
                if (!Backup.busy && Core.picked) { job.run(); return; }
                if (SystemClock.uptimeMillis() < until) Core.ui.postDelayed(this, TURN_MS);
                else done.countDown();
            }
        });
    }

    private static boolean await(CountDownLatch done) {
        try { return done.await(BACKUP_WAIT_S, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }

    private static Bundle state(Context c) {
        final Library lib = Core.library;
        final LaunchTable table = Core.table;
        final PackageManager pm = c.getPackageManager();
        int games = 0, with = 0, noCover = 0;
        final List<String> names = new ArrayList<>(), apps = new ArrayList<>();
        final List<Integer> states = new ArrayList<>();
        for (Library.Sys s : lib.systems) {
            if (s.games.isEmpty()) continue;
            with++;
            games += s.games.size();
            for (Library.Game g : s.games) if (g.cover == null) noCover++;
            final LaunchTable.Entry e = table.find(s.id, Core.setting("launch." + s.id));
            names.add(s.name.isEmpty() ? s.id : s.name);
            if (e == null) { apps.add(""); states.add(NONE); continue; }
            if (!e.page().isEmpty()) { apps.add("HypnOS"); states.add(INSTALLED); continue; }
            final String core = LaunchTable.coreOf(s.run, Core.setting("core." + s.id), e.core);
            final String pkg = LaunchTable.expand(e.pkg, "", core);
            String label = pkg;
            int state = MISSING;
            try {
                label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                state = INSTALLED;
            } catch (PackageManager.NameNotFoundException | RuntimeException x) { /* (not installed: its package name is all there is) */ }
            apps.add(core == null || core.isEmpty() || label.contains(core) ? label : label + " (" + core + ")");
            states.add(state);
        }
        final Bundle b = new Bundle();
        b.putString("roms", String.valueOf(Core.roms));
        b.putInt("games", games);
        b.putInt("systems", with);
        b.putInt("noCover", noCover);
        b.putBoolean("backdrop", Prefs.bool(c.getSharedPreferences("hypnos", Context.MODE_PRIVATE), "backdrop", true));
        b.putStringArray("emuSystem", names.toArray(new String[0]));
        b.putStringArray("emuApp", apps.toArray(new String[0]));
        final int[] st = new int[states.size()];
        for (int i = 0; i < st.length; i++) st[i] = states.get(i);
        b.putIntArray("emuState", st);
        return b;
    }

    // (call() only: nothing to query or change through the other verbs)
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
