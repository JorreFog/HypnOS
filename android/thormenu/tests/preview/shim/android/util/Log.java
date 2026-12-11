package android.util;

/** Host stand-in: Crash's default output on the host goes to stderr. */
public final class Log {
    private Log() {}

    public static int e(String tag, String msg, Throwable t) { return print("E", tag, msg, t); }

    public static int w(String tag, String msg, Throwable t) { return print("W", tag, msg, t); }

    private static int print(String level, String tag, String msg, Throwable t) {
        System.err.println(level + "/" + tag + ": " + msg + (t == null ? "" : " (" + t + ")"));
        return 0;
    }
}
