package android.os;

public final class SystemClock {
    public static long uptimeMillis() { return hypnos.fake.Fake.now; }
    public static long elapsedRealtime() { return hypnos.fake.Fake.now; }
}
