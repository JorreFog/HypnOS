package android.media.session;

public class PlaybackState {
    public static final int STATE_NONE = 0, STATE_PAUSED = 2, STATE_PLAYING = 3;
    final int s;
    public PlaybackState(int s) { this.s = s; }
    public int getState() { return s; }
}
