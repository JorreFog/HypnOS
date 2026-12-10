package android.content;

public final class ComponentName {
    private final String p, c;
    public ComponentName(String p, String c) { this.p = p; this.c = c; }
    public String getPackageName() { return p; }
    public String getClassName() { return c; }
    public String flattenToShortString() { return p + "/" + c; }
}
