package android.service.notification;

import android.app.Notification;

public class StatusBarNotification {
    final String key, pkg;
    final Notification n;
    public StatusBarNotification(String key, String pkg, String title, String text, long when) {
        this.key = key; this.pkg = pkg; n = new Notification();
        n.extras.m.put(Notification.EXTRA_TITLE, title); n.extras.m.put(Notification.EXTRA_TEXT, text); n.when = when;
    }
    public Notification getNotification() { return n; }
    public String getKey() { return key; }
    public String getPackageName() { return pkg; }
    public long getPostTime() { return n.when; }
    public boolean isClearable() { return true; }
    public String getGroupKey() { return key; }
}
