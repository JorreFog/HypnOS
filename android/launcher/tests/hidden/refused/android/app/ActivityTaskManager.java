package android.app;

public final class ActivityTaskManager {
    public static IActivityTaskManager getService() {
        return new IActivityTaskManager() {
            public int startActivityFromRecents(int t, android.os.Bundle o) { throw new SecurityException("START_TASKS_FROM_RECENTS"); }
            public boolean removeTask(int t) { throw new SecurityException("REMOVE_TASKS"); }
            public void registerTaskStackListener(ITaskStackListener l) { throw new SecurityException("MANAGE_ACTIVITY_TASKS"); }
            public void unregisterTaskStackListener(ITaskStackListener l) { throw new SecurityException("MANAGE_ACTIVITY_TASKS"); }
            public void moveRootTaskToDisplay(int t, int d) { throw new SecurityException("INTERNAL_SYSTEM_WINDOW"); }
            public Object getFocusedRootTaskInfo() { throw new SecurityException("MANAGE_ACTIVITY_TASKS"); }
        };
    }
}
