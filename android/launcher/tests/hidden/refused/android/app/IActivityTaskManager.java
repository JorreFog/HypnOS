package android.app;

public interface IActivityTaskManager {
    int startActivityFromRecents(int taskId, android.os.Bundle o);
    boolean removeTask(int taskId);
    void registerTaskStackListener(ITaskStackListener l);
    void unregisterTaskStackListener(ITaskStackListener l);
    void moveRootTaskToDisplay(int taskId, int displayId);
    Object getFocusedRootTaskInfo();
}
