package android.app;

public final class ActivityTaskManager {
    // a platform whose class can't start in this process (a static initializer that fails: ExceptionInInitializerError,
    // an Error, not an Exception)
    static final Object SINGLETON = make();
    private static Object make() { if (Boolean.parseBoolean("true")) throw new IllegalStateException("no IActivityTaskManager singleton"); return null; }
    public static IActivityTaskManager getService() { return null; }
}
