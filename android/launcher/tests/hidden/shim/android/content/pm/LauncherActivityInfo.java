package android.content.pm;

public class LauncherActivityInfo {
    final android.content.ComponentName cn;
    public LauncherActivityInfo(String pkg, String cls) { cn = new android.content.ComponentName(pkg, cls); }
    public CharSequence getLabel() { return cn.getClassName(); }
    public android.content.ComponentName getComponentName() { return cn; }
    public android.os.UserHandle getUser() { return new android.os.UserHandle(); }
    public android.graphics.drawable.Drawable getIcon(int d) { return null; }
}
