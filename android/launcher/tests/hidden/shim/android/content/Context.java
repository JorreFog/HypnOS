package android.content;

public class Context {
    public Context getApplicationContext() { return this; }
    public <T> T getSystemService(Class<T> k) {
        if (k == android.app.ActivityManager.class && hypnos.fake.Fake.noActivityManager) return null;
        if (k == android.content.pm.LauncherApps.class && hypnos.fake.Fake.noLauncherApps) return null;
        try { return k.getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    public android.content.pm.PackageManager getPackageManager() { return new android.content.pm.PackageManager(); }
    public int checkSelfPermission(String p) {
        return p.endsWith("REAL_GET_TASKS") && !hypnos.fake.Fake.realGetTasks ? android.content.pm.PackageManager.PERMISSION_DENIED : 0;
    }
    public void startActivity(Intent i, android.os.Bundle o) { if (hypnos.fake.Fake.startThrows != null) throw hypnos.fake.Fake.startThrows; hypnos.fake.Fake.started++; }
    public static final int RECEIVER_EXPORTED = 2, RECEIVER_NOT_EXPORTED = 4;
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String p, android.os.Handler h) { return null; }
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String p, android.os.Handler h, int flags) { return null; }
}
