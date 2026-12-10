package android.util;

public final class Log {
    public static int i(String t, String m) { return out("I", t, m, null); }
    public static int w(String t, String m) { return out("W", t, m, null); }
    public static int w(String t, String m, Throwable e) { return out("W", t, m, e); }
    public static int e(String t, String m) { return out("E", t, m, null); }
    public static int e(String t, String m, Throwable e) { return out("E", t, m, e); }
    private static int out(String l, String t, String m, Throwable e) { hypnos.fake.Fake.log.add(l + "/" + t + ": " + m + (e != null ? " " + e : "")); return 0; }
}
