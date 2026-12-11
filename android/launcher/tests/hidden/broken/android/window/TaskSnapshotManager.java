package android.window;

public final class TaskSnapshotManager {
    static final Object SINGLETON = make();
    private static Object make() { if (Boolean.parseBoolean("true")) throw new IllegalStateException("no snapshot service"); return null; }
    public static TaskSnapshotManager getInstance() { return null; }
    public TaskSnapshot getTaskSnapshot(int t, int r) { return null; }
}
