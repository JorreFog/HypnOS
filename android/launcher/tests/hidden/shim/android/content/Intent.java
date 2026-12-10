package android.content;

public class Intent {
    public static final String ACTION_MAIN = "android.intent.action.MAIN", CATEGORY_HOME = "android.intent.category.HOME",
            ACTION_LOCALE_CHANGED = "l", ACTION_CONFIGURATION_CHANGED = "c";
    public static final int FLAG_ACTIVITY_NEW_TASK = 1, FLAG_ACTIVITY_RESET_TASK_IF_NEEDED = 2, FLAG_ACTIVITY_REORDER_TO_FRONT = 4;
    private ComponentName cn;
    private String pkg;
    public Intent(String a) { }
    public Intent(Context c, Class<?> k) { cn = new ComponentName("org.hypnos.launcher", k.getName()); }
    public Intent(ComponentName cn) { this.cn = cn; }
    public Intent addCategory(String c) { return this; }
    public String getAction() { return null; }
    public Intent addFlags(int f) { return this; }
    public ComponentName getComponent() { return cn; }
    public String getPackage() { return pkg; }
}
