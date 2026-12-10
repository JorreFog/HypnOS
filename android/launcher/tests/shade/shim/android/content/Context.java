package android.content;

import fake.Fake;

public class Context {
    public static final int MODE_PRIVATE = 0;
    public Context getApplicationContext() { return this; }
    public String getPackageName() { return "org.hypnos.launcher"; }
    @SuppressWarnings("unchecked")
    public <T> T getSystemService(Class<T> k) { return (T) Fake.services.get(k); }
    public android.content.pm.PackageManager getPackageManager() { return new android.content.pm.PackageManager(); }
    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
    public SharedPreferences getSharedPreferences(String name, int mode) { return Fake.prefs; }
    public void startActivity(Intent i, android.os.Bundle o) { Fake.log.add("start " + i.getAction()); }
}
