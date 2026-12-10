package org.hypnos.launcher;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.List;

/**
 * The status row's player (docs/gaming-lineage/launcher.md, "Notifications, quick settings and the player"): the media
 * session playing now (MediaSessionManager's active sessions, which it hands to the launcher's notification listener,
 * Notices), its title, playing or paused, and its transport controls: the one before, play or pause, the next.
 * Shade.playerShown decides when it shows (a pause of a few minutes keeps it).
 *
 * Fail soft: no notification access (SecurityException) or a session that died under it: no player, nothing thrown;
 * in safe mode it is not started (BottomActivity).
 */
final class Media {
    private static final String TAG = "HypnosMedia";	// (not shown: a name for the system, a log or a check)

    private final Context app;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController controller;
    private boolean listening;

    // what the row shows
    private String title;
    private boolean playing;
    private long pausedAt;
    // the session followed last (its token; kept through stop)
    private Object last;

    /** changed: run on the main thread when the player's title or state changes */
    Media(Context c, Runnable changed) {
        this.app = c.getApplicationContext();
        this.changed = changed;
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::pick;

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { read(); }
        @Override public void onMetadataChanged(MediaMetadata m) { read(); }
        @Override public void onSessionDestroyed() { pick(null); }
    };

    /** listens (with notification access); false: refused, no player */
    boolean start() {
        if (listening) return true;
        try {
            msm = app.getSystemService(MediaSessionManager.class);
            if (msm == null) return false;
            msm.addOnActiveSessionsChangedListener(sessions, Notices.component(app), main);
            listening = true;
            pick(msm.getActiveSessions(Notices.component(app)));
            return true;
        } catch (RuntimeException e) {
            Log.i(TAG, "no player: " + e);
            return false;
        }
    }

    void stop() {
        if (!listening) return;
        listening = false;
        try { msm.removeOnActiveSessionsChangedListener(sessions); } catch (RuntimeException e) { Log.w(TAG, "stop: " + e); }
        follow(null);
    }

    /**
     * The session to show: the first playing, else the first with a title (the system lists the latest first). Not
     * after stop: the system's word posted before it was let go is dropped (it would follow a session again, its
     * callback holding the activity, with nothing to let it go).
     */
    private void pick(List<MediaController> l) {
        if (!listening) return;
        if (l == null) {
            try { l = msm.getActiveSessions(Notices.component(app)); }
            catch (RuntimeException e) { l = null; }
        }
        MediaController best = null;
        if (l != null) {
            for (MediaController m : l) if (state(m) == PlaybackState.STATE_PLAYING) { best = m; break; }
            if (best == null) for (MediaController m : l) if (name(m) != null) { best = m; break; }
        }
        follow(best);
    }

    private void follow(MediaController m) {
        if (controller != null && m != null && controller.getSessionToken().equals(m.getSessionToken())) { read(); return; }
        if (controller != null) try { controller.unregisterCallback(callback); } catch (RuntimeException e) { Log.w(TAG, "unfollow: " + e); }
        // (another session than the one followed last: that one's title and pause are not its own; the same one
        // picked again after a stop keeps its pause, so the player still leaves the row on time)
        if (m != null && !m.getSessionToken().equals(last)) { title = null; pausedAt = 0; last = m.getSessionToken(); }
        controller = m;
        if (m != null) try { m.registerCallback(callback, main); } catch (RuntimeException e) { controller = null; }
        read();
    }

    private void read() {
        MediaController m = controller;
        String t = m == null ? null : name(m);
        boolean p = m != null && state(m) == PlaybackState.STATE_PLAYING;
        // (paused: since when, so a pause of a few minutes keeps the player and a long one lets it go)
        if (p) pausedAt = 0;
        else if (pausedAt == 0 && t != null) pausedAt = SystemClock.uptimeMillis();
        if (t != null || m == null) title = t;
        playing = p;
        changed.run();
    }

    private static int state(MediaController m) {
        try { PlaybackState s = m.getPlaybackState(); return s == null ? PlaybackState.STATE_NONE : s.getState(); }
        catch (RuntimeException e) { return PlaybackState.STATE_NONE; }
    }

    private static String name(MediaController m) {
        try {
            MediaMetadata d = m.getMetadata();
            if (d == null) return null;
            CharSequence t = d.getText(MediaMetadata.METADATA_KEY_TITLE);
            CharSequence a = d.getText(MediaMetadata.METADATA_KEY_ARTIST);
            if (t == null || t.toString().trim().isEmpty()) return null;
            return a == null || a.toString().trim().isEmpty() ? t.toString() : t + " · " + a;	// (not shown: a separator)
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- what the row asks -------------------------------------------------------------------------------------------
    String title() { return title; }
    boolean playing() { return playing; }
    boolean shown() { return Shade.playerShown(title, playing, pausedAt, SystemClock.uptimeMillis()); }
    /** ms until a paused player leaves the row (Shade.playerLeaves), -1: not paused */
    long leavesIn() { return playing || pausedAt == 0 ? -1 : Shade.playerLeaves(pausedAt, SystemClock.uptimeMillis()); }

    /** Shade.MEDIA_PREV, MEDIA_PLAY (play or pause, by its state), MEDIA_NEXT; false: no session to tell */
    boolean control(int what) {
        MediaController m = controller;
        if (m == null) return false;
        try {
            MediaController.TransportControls t = m.getTransportControls();
            if (what == Shade.MEDIA_PREV) t.skipToPrevious();
            else if (what == Shade.MEDIA_NEXT) t.skipToNext();
            else if (playing) t.pause();
            else t.play();
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "control " + what + ": " + e);
            return false;
        }
    }
}
