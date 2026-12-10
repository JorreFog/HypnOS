package android.media.session;

import android.media.MediaMetadata;

/** a session as the fake has it: its token, title and state; who follows it */
public class MediaController {
    public static class Callback {
        public void onPlaybackStateChanged(PlaybackState s) { }
        public void onMetadataChanged(MediaMetadata m) { }
        public void onSessionDestroyed() { }
    }
    public static class TransportControls {
        public void play() { } public void pause() { } public void skipToNext() { } public void skipToPrevious() { }
    }
    public final Object token = new Object();
    public String title;
    public int state;
    public final java.util.List<Callback> callbacks = new java.util.ArrayList<>();
    public MediaController(String title, int state) { this.title = title; this.state = state; }
    public Object getSessionToken() { return token; }
    public MediaMetadata getMetadata() { return title == null ? null : new MediaMetadata(title); }
    public PlaybackState getPlaybackState() { return new PlaybackState(state); }
    public TransportControls getTransportControls() { return new TransportControls(); }
    public void registerCallback(Callback c, android.os.Handler h) { callbacks.add(c); }
    public void unregisterCallback(Callback c) { callbacks.remove(c); }
}
