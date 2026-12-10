package android.content.pm;

public class PackageManager {
    public static class NameNotFoundException extends Exception { }
    public ApplicationInfo getApplicationInfo(String p, int f) throws NameNotFoundException { return new ApplicationInfo(); }
    public CharSequence getApplicationLabel(ApplicationInfo i) { return "An app"; }
    public android.graphics.drawable.Drawable getApplicationIcon(String p) throws NameNotFoundException { throw new NameNotFoundException(); }
    public android.content.Intent getLaunchIntentForPackage(String p) { return null; }
}
