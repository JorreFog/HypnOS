package android.app;

public class Notification {
    public static final String EXTRA_TITLE = "android.title", EXTRA_TEXT = "android.text", EXTRA_BIG_TEXT = "android.bigText";
    public static final int FLAG_AUTO_CANCEL = 16, FLAG_GROUP_SUMMARY = 512;
    public android.os.Bundle extras = new android.os.Bundle();
    public long when;
    public int flags, color;
    public PendingIntent contentIntent;
}
