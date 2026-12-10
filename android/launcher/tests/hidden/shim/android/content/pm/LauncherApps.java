package android.content.pm;

public class LauncherApps {
    public abstract static class Callback {
        public abstract void onPackageRemoved(String p, android.os.UserHandle u);
        public abstract void onPackageAdded(String p, android.os.UserHandle u);
        public abstract void onPackageChanged(String p, android.os.UserHandle u);
        public abstract void onPackagesAvailable(String[] p, android.os.UserHandle u, boolean r);
        public abstract void onPackagesUnavailable(String[] p, android.os.UserHandle u, boolean r);
        public void onPackagesSuspended(String[] p, android.os.UserHandle u) { }
        public void onPackagesUnsuspended(String[] p, android.os.UserHandle u) { }
    }
    public void registerCallback(Callback c, android.os.Handler h) { }
    public java.util.List<android.os.UserHandle> getProfiles() {
        if (hypnos.fake.Fake.profilesThrows != null) throw hypnos.fake.Fake.profilesThrows;
        return java.util.List.of(new android.os.UserHandle());
    }
    public java.util.List<LauncherActivityInfo> getActivityList(String p, android.os.UserHandle u) {
        if (hypnos.fake.Fake.activityListThrows != null) throw hypnos.fake.Fake.activityListThrows;
        java.util.List<LauncherActivityInfo> l = new java.util.ArrayList<>();
        for (Object o : hypnos.fake.Fake.activities) l.add((LauncherActivityInfo) o);
        return l;
    }
    public void startMainActivity(android.content.ComponentName c, android.os.UserHandle u, android.graphics.Rect r, android.os.Bundle o) { }
}
