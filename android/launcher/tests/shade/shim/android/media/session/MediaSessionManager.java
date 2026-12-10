package android.media.session;

import java.util.ArrayList;
import java.util.List;

public class MediaSessionManager {
    public interface OnActiveSessionsChangedListener { void onActiveSessionsChanged(List<MediaController> l); }
    public final List<OnActiveSessionsChangedListener> listeners = new ArrayList<>();
    public final List<MediaController> sessions = new ArrayList<>();
    public void addOnActiveSessionsChangedListener(OnActiveSessionsChangedListener l, android.content.ComponentName c, android.os.Handler h) { listeners.add(l); }
    public void removeOnActiveSessionsChangedListener(OnActiveSessionsChangedListener l) { listeners.remove(l); }
    public List<MediaController> getActiveSessions(android.content.ComponentName c) { return new ArrayList<>(sessions); }
}
