package org.hypnos.launcher;

import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import fake.Fake;

import java.util.Collections;
import java.util.List;

/**
 * The bottom screen's notifications listener and player through their lifecycle (docs/gaming-lineage/launcher.md,
 * "Notifications, quick settings and the player"): the real Notices and Media, compiled against stand-ins of the
 * Android classes they call (tests/shade/shim), every thread played by this one (a Looper is a queue the test drains).
 *   - a list read on the worker while the system unbinds the listener is not shown after the unbind cleared it;
 *   - safe mode's start gives back a Do Not Disturb the crashed launcher asked for, then unbinds; the next normal
 *     start binds the listener again (Android keeps it unbound until asked, or the next boot);
 *   - the player let go at stop is not followed again by the system's word posted before it (a callback left on a
 *     session, holding the activity); a new session never shows the last one's title; a pause keeps its time through
 *     a stop and start, so the player leaves the row on time;
 *   - Quiet while playing's Do Not Disturb is a rule of the launcher's own: turned off as a game leaves, it ends no
 *     other (the Thor menu's "Playing games" stays on while its row holds it), and safe mode turns it off;
 *   - the quick settings' Bluetooth switch works in place: what Android 13+ asks of an app that calls
 *     BluetoothAdapter.enable (BLUETOOTH_CONNECT granted at first boot, BLUETOOTH_PRIVILEGED allowed by name).
 *
 *   sh android/launcher/tests/shade/run.sh [src-dir]   (src-dir: an older copy, to see these fail on it)
 */
public final class ShadeLifeTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws Exception {
        listDuringUnbind();
        safeMode();
        player();
        quietRule(a.length > 0 ? java.nio.file.Path.of(a[0]) : null);
        if (a.length > 0) bluetooth(java.nio.file.Path.of(a[0]).resolve("../../../../../..").normalize());
        System.out.println("ShadeLifeTest: " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static final Looper MAIN = Looper.getMainLooper();

    static void connect(Notices n) {
        n.onListenerConnected();
        MAIN.drain();
    }

    /** the worker's read, then whatever it posted to the main thread */
    static void read() {
        if (HandlerThread.last != null) HandlerThread.last.drain();
        MAIN.drain();
    }

    static void listDuringUnbind() {
        Fake.reset();
        Safe.on = false;
        Fake.active.add(new StatusBarNotification("k1", "org.example.chat", "Mia", "Raid tonight?", 100));
        Fake.active.add(new StatusBarNotification("k2", "org.example.mail", "Digest", "Five posts", 50));
        Notices n = new Notices();
        connect(n);
        read();
        check(Notices.connected() && Notices.list().size() == 2, "connected: the list read (" + Notices.list().size() + ")");
        // a notification comes; while the worker reads the list again, the system unbinds the listener
        n.onNotificationPosted(new StatusBarNotification("k3", "org.example.store", "Update", "Ready", 200));
        Fake.whileReading = n::onListenerDisconnected;
        read();
        check(!Notices.connected(), "unbound");
        check(Notices.list().isEmpty(), "unbound while a list was read: the list stays cleared, no count for a listener that's gone ("
                + Notices.list().size() + " shown)");
        n.onDestroy();
    }

    static void safeMode() throws Exception {
        // a launcher crashed twice mid-game with Quiet while playing's Do Not Disturb on: safe mode's start
        Fake.reset();
        Fake.prefsMap.put(Shade.KEY_DND_OURS, true);
        Fake.filter = Shade.FILTER_PRIORITY;
        Safe.on = true;
        Notices s = new Notices();
        connect(s);
        int filter = Fake.log.indexOf("filter " + Shade.FILTER_ALL), unbind = Fake.log.indexOf("unbind");
        check(unbind >= 0 && !Notices.connected(), "safe mode: the listener unbinds itself, reads nothing");
        check(filter >= 0 && filter < unbind, "safe mode: the Do Not Disturb the crashed one asked for is given back first (" + Fake.log + ")");
        check(!Boolean.TRUE.equals(Fake.prefsMap.get(Shade.KEY_DND_OURS)), "and no longer kept as ours");
        Fake.log.clear();
        Notices t = new Notices();
        Fake.prefsMap.put(Shade.KEY_DND_OURS, false);
        connect(t);
        check(!Fake.log.contains("filter " + Shade.FILTER_ALL), "safe mode, nothing ours: no filter asked (" + Fake.log + ")");

        // Restart normally: a normal start of the process; Android still has the listener unbound
        Safe.on = false;
        Fake.log.clear();
        java.lang.reflect.Method rebind;
        try { rebind = Notices.class.getDeclaredMethod("rebind", android.content.Context.class); }
        catch (NoSuchMethodException e) { check(false, "a normal start after safe mode binds the listener again (no Notices.rebind)"); return; }
        rebind.setAccessible(true);
        android.content.Context c = new android.content.Context();
        Fake.services.put(android.app.NotificationManager.class, new android.app.NotificationManager());
        rebind.invoke(null, c);
        check(Fake.log.equals(List.of("rebind org.hypnos.launcher/org.hypnos.launcher.Notices")),
                "a normal start after safe mode: the listener asked to be bound again (" + Fake.log + ")");
        rebind.invoke(null, c);
        check(Fake.log.size() == 1, "asked once a process (" + Fake.log + ")");
    }

    /**
     * Quiet while playing and the Thor menu's Do not disturb, both on, one off while the other holds. The fake's
     * listener filter asked for "all" ends every rule in force (as a release may have it), so giving back that way
     * would end the menu's rule mid-game; the launcher's own rule, turned off, ends only itself.
     */
    static void quietRule(java.nio.file.Path src) throws Exception {
        Fake.reset();
        Safe.on = false;
        Fake.services.put(android.app.NotificationManager.class, new android.app.NotificationManager());
        Fake.rules.put("menu", true);
        Fake.ruleNames.put("menu", "Playing games");
        java.lang.reflect.Method rule;
        try { rule = Notices.class.getDeclaredMethod("quietRule", android.content.Context.class, String.class, boolean.class); }
        catch (NoSuchMethodException e) { rule = null; }
        check(rule != null, "Quiet while playing is a rule of the launcher's own (Notices.quietRule)");
        if (src != null) {
            String link = read(src.resolve("ShadeLink.java"));
            check(link.contains("Notices.quietRule(") && !link.contains("requestFilter"),
                    "ShadeLink turns the launcher's rule on and off, never the listener's filter (which may end the Thor menu's rule)");
        }
        if (rule == null) return;
        rule.setAccessible(true);
        android.content.Context c = new android.content.Context();
        // a game comes to the front: the launcher's rule made and on; the menu's (its Auto) on as well
        check(Boolean.TRUE.equals(rule.invoke(null, c, "Quiet while playing", true)), "the launcher's rule on");
        String id = (String) Fake.prefsMap.get("bottom.dndRule");
        check(id != null && Boolean.TRUE.equals(Fake.rules.get(id)), "made once, its id kept (" + Fake.log + ")");
        // the game leaves (or Quiet while playing is turned off): the launcher's off, the menu's still on
        check(Boolean.TRUE.equals(rule.invoke(null, c, "Quiet while playing", false)), "the launcher's rule off");
        check(Boolean.FALSE.equals(Fake.rules.get(id)) && Boolean.TRUE.equals(Fake.rules.get("menu")),
                "the launcher's rule off, the Thor menu's left on (" + Fake.rules + ")");
        check(!String.join(",", Fake.log).contains("filter"), "no interruption filter asked (" + Fake.log + ")");
        // again: the same rule, not another
        rule.invoke(null, c, "Quiet while playing", true);
        check(Fake.rules.size() == 2 && Collections.frequency(Fake.log, "add rule Quiet while playing") == 1, "the rule kept, not made again (" + Fake.log + ")");
        // the person removed it in Settings > Modes: off is nothing to do, on makes it again
        Fake.rules.remove(id);
        Fake.log.clear();
        check(Boolean.TRUE.equals(rule.invoke(null, c, "Quiet while playing", false)) && Fake.log.isEmpty(), "removed in Settings: off does nothing");
        rule.invoke(null, c, "Quiet while playing", true);
        check(Fake.log.contains("add rule Quiet while playing"), "removed in Settings: made again when wanted (" + Fake.log + ")");

        // the launcher crashed twice mid-game with its rule on: safe mode turns it off, the menu's untouched
        id = (String) Fake.prefsMap.get("bottom.dndRule");
        Fake.prefsMap.put(Shade.KEY_DND_OURS, true);
        Fake.log.clear();
        Safe.on = true;
        connect(new Notices());
        check(Boolean.FALSE.equals(Fake.rules.get(id)) && Boolean.TRUE.equals(Fake.rules.get("menu")) && !Boolean.TRUE.equals(Fake.prefsMap.get(Shade.KEY_DND_OURS)),
                "safe mode: the launcher's rule off, the Thor menu's left on (" + Fake.log + ")");
        check(Fake.log.indexOf("unbind") > 0 && !String.join(",", Fake.log).contains("filter"), "then unbound, no filter asked (" + Fake.log + ")");
        Safe.on = false;
    }

    /** the launcher's folder (android/launcher): its manifest, privapp list, default-permissions and Android.bp */
    static void bluetooth(java.nio.file.Path dir) throws Exception {
        String man = read(dir.resolve("src/main/AndroidManifest.xml")), priv = read(dir.resolve("privapp-permissions-org.hypnos.launcher.xml")),
                grants = read(dir.resolve("default-permissions-org.hypnos.launcher.xml")), bp = read(dir.resolve("Android.bp"));
        check(man.contains("\"android.permission.BLUETOOTH_CONNECT\"") && man.contains("\"android.permission.BLUETOOTH_PRIVILEGED\""),
                "Bluetooth in place: the manifest asks for BLUETOOTH_CONNECT and BLUETOOTH_PRIVILEGED");
        check(priv.contains("\"android.permission.BLUETOOTH_PRIVILEGED\""), "BLUETOOTH_PRIVILEGED allowed by name (privapp-permissions)");
        check(grants.contains("package=\"org.hypnos.launcher\"") && grants.contains("\"android.permission.BLUETOOTH_CONNECT\""),
                "BLUETOOTH_CONNECT granted at first boot (default-permissions: the persistent launcher never asks)");
        check(bp.contains("sub_dir: \"default-permissions\"") && bp.contains("\"default-permissions-org.hypnos.launcher.xml\","),
                "the grant installed with the launcher (Android.bp: prebuilt_etc, required)");
    }

    static String read(java.nio.file.Path p) {
        try { return java.nio.file.Files.readString(p); } catch (java.io.IOException e) { return ""; }
    }

    static void player() throws Exception {
        Fake.reset();
        Safe.on = false;
        MediaSessionManager msm = new MediaSessionManager();
        Fake.services.put(MediaSessionManager.class, msm);
        MediaController song = new MediaController("Song A", PlaybackState.STATE_PLAYING);
        msm.sessions.add(song);
        int[] told = { 0 };
        Media m = new Media(new android.content.Context(), () -> told[0]++);
        check(m.start() && m.shown() && "Song A".equals(m.title()), "started: the song playing shown");
        check(song.callbacks.size() == 1 && msm.listeners.size() == 1, "its session followed, the sessions listened to");
        m.stop();
        check(song.callbacks.isEmpty() && msm.listeners.isEmpty(), "stopped: let go of both");
        // the system's word that the sessions changed, posted before the stop, arrives after it
        int before = told[0];
        MediaController other = new MediaController("Song B", PlaybackState.STATE_PLAYING);
        java.lang.reflect.Field f = Media.class.getDeclaredField("sessions");
        f.setAccessible(true);
        ((MediaSessionManager.OnActiveSessionsChangedListener) f.get(m)).onActiveSessionsChanged(List.of(other, song));
        check(other.callbacks.isEmpty() && song.callbacks.isEmpty(), "a word posted before the stop: no session followed again (a callback holding the activity: "
                + (other.callbacks.size() + song.callbacks.size()) + ")");
        check(told[0] == before, "and the stopped screen isn't told");

        // another session, playing, with nothing to name yet: never the last one's title
        Fake.reset();
        msm = new MediaSessionManager();
        Fake.services.put(MediaSessionManager.class, msm);
        song = new MediaController("Song A", PlaybackState.STATE_PAUSED);
        msm.sessions.add(song);
        m = new Media(new android.content.Context(), () -> { });
        m.start();
        check("Song A".equals(m.title()) && !m.playing() && m.shown(), "a paused song: shown");
        MediaController quiet = new MediaController(null, PlaybackState.STATE_PLAYING);
        msm.sessions.add(0, quiet);
        msm.listeners.get(0).onActiveSessionsChanged(msm.getActiveSessions(null));
        check(m.title() == null && !m.shown(), "another session plays with no title yet: not shown under the last one's ("
                + m.title() + (m.playing() ? ", playing" : "") + ")");
        m.stop();

        // a pause keeps its time through a stop and a start (the screen off and on): the player still goes at 10 minutes
        Fake.reset();
        msm = new MediaSessionManager();
        Fake.services.put(MediaSessionManager.class, msm);
        song = new MediaController("Song A", PlaybackState.STATE_PAUSED);
        msm.sessions.add(song);
        SystemClock.now = 5_000_000L;
        m = new Media(new android.content.Context(), () -> { });
        m.start();
        SystemClock.now += 5 * 60_000L;
        m.stop();
        m.start();
        check(m.shown(), "5 minutes into the pause, the screen back: shown");
        java.lang.reflect.Method leaves;
        try { leaves = Media.class.getDeclaredMethod("leavesIn"); }
        catch (NoSuchMethodException e) { check(false, "the row's timer from the pause (no Media.leavesIn: 11 minutes from each look)"); return; }
        leaves.setAccessible(true);
        long in = (Long) leaves.invoke(m);
        check(in > 0 && in <= 5 * 60_000L + 1, "the player leaves the row 5 minutes later, from the pause (" + in + " ms)");
        SystemClock.now += in;
        check(!m.shown(), "and then it is gone");
        m.stop();
    }
}
