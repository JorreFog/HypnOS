package android.service.notification;

import fake.Fake;

/** the system's side as the fake sees it: what the listener asks is logged in Fake.log, in order */
public abstract class NotificationListenerService extends android.app.Service {
    public static final class RankingMap { }
    public void onListenerConnected() { }
    public void onListenerDisconnected() { }
    public void onNotificationPosted(StatusBarNotification sbn) { }
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap r) { }
    public void onNotificationRemoved(StatusBarNotification sbn) { }
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap r) { }
    public void onInterruptionFilterChanged(int f) { }
    public final void requestUnbind() { Fake.log.add("unbind"); }
    public static void requestRebind(android.content.ComponentName c) { Fake.log.add("rebind " + c); }
    public final void cancelNotification(String key) { Fake.log.add("cancel " + key); }
    public final void cancelAllNotifications() { Fake.log.add("cancel all"); }
    public final int getCurrentInterruptionFilter() { return Fake.filter; }
    /** (as a release may have it: asked for "all", every rule in force ends, the Thor menu's too) */
    public final void requestInterruptionFilter(int f) { Fake.log.add("filter " + f); Fake.filter = f; if (f == 1) Fake.rules.replaceAll((k, v) -> false); }
    public StatusBarNotification[] getActiveNotifications() {
        if (Fake.whileReading != null) { Runnable r = Fake.whileReading; Fake.whileReading = null; r.run(); }
        return Fake.active.toArray(new StatusBarNotification[0]);
    }
}
