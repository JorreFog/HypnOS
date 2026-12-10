package android.window;

public final class TaskSnapshotManager {
    public static TaskSnapshotManager getInstance() { return new TaskSnapshotManager(); }
    public TaskSnapshot getTaskSnapshot(int t, int r) { throw new SecurityException("READ_FRAME_BUFFER"); }
}
