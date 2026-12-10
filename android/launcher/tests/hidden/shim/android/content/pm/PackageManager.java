package android.content.pm;

public class PackageManager {
    public static final int PERMISSION_GRANTED = 0, PERMISSION_DENIED = -1, MATCH_DEFAULT_ONLY = 0x10000;
    public static class NameNotFoundException extends Exception { private static final long serialVersionUID = 1; }
    public ResolveInfo resolveActivity(android.content.Intent i, int f) {
        if (hypnos.fake.Fake.resolveThrows != null) throw hypnos.fake.Fake.resolveThrows;
        ResolveInfo r = new ResolveInfo(); r.activityInfo = new ActivityInfo(); r.activityInfo.packageName = "org.hypnos.launcher"; return r;
    }
    public ActivityInfo getActivityInfo(android.content.ComponentName cn, int f) throws NameNotFoundException { throw new NameNotFoundException(); }
    public ApplicationInfo getApplicationInfo(String p, int f) throws NameNotFoundException { throw new NameNotFoundException(); }
    public android.content.Intent getLaunchIntentForPackage(String p) { return new android.content.Intent(new android.content.ComponentName(p, p + ".Main")); }
}
