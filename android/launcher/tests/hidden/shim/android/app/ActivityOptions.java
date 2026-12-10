package android.app;

public class ActivityOptions {
    public static ActivityOptions makeBasic() { return new ActivityOptions(); }
    public ActivityOptions setLaunchDisplayId(int d) { return this; }
    public android.os.Bundle toBundle() { return new android.os.Bundle(); }
}
