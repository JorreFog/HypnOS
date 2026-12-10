package android.content;

public class Intent {
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    private final String action;
    public Intent(String action) { this.action = action; }
    public String getAction() { return action; }
    public Intent putExtra(String k, String v) { return this; }
    public Intent addFlags(int f) { return this; }
}
