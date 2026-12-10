package android.app;

public class PendingIntent {
    public static class CanceledException extends Exception { }
    public void send(android.content.Context c, int code, android.content.Intent i, Object onFinished, android.os.Handler h, String perm, android.os.Bundle o) throws CanceledException { }
}
