package android.app;

public class ActivityManager {
    public static final int RECENT_IGNORE_UNAVAILABLE = 2;
    public static class TaskDescription { String label; public TaskDescription(String l) { label = l; } public String getLabel() { return label; } }
    public static class TaskInfo {
        public int taskId, displayId, topActivityType = 1; public boolean isRunning = true; public long lastActiveTime;
        public android.content.Intent baseIntent; public android.content.ComponentName baseActivity; public TaskDescription taskDescription;
    }
    public static class RecentTaskInfo extends TaskInfo { }
    public static class RunningTaskInfo extends TaskInfo { }
    public java.util.List<RecentTaskInfo> getRecentTasks(int max, int flags) {
        if (hypnos.fake.Fake.recentThrows != null) throw hypnos.fake.Fake.recentThrows;
        java.util.List<RecentTaskInfo> l = new java.util.ArrayList<>();
        for (Object o : hypnos.fake.Fake.recent) l.add((RecentTaskInfo) o);
        return l;
    }
    public java.util.List<RunningTaskInfo> getRunningTasks(int max) {
        if (hypnos.fake.Fake.runningThrows != null) throw hypnos.fake.Fake.runningThrows;
        java.util.List<RunningTaskInfo> l = new java.util.ArrayList<>();
        for (Object o : hypnos.fake.Fake.running) l.add((RunningTaskInfo) o);
        return l;
    }
    public void moveTaskToFront(int id, int flags, android.os.Bundle o) { if (hypnos.fake.Fake.moveToFrontThrows != null) throw hypnos.fake.Fake.moveToFrontThrows; }
}
