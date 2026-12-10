package hypnos.fake;

/** what the stand-ins do: set by HiddenApiTest before each step */
public final class Fake {
    public static RuntimeException recentThrows, runningThrows, resolveThrows, activityListThrows, profilesThrows, moveToFrontThrows, startThrows;
    public static boolean realGetTasks = true, noLauncherApps, noActivityManager;
    public static long now = 100_000;
    public static java.util.List<Object> recent = new java.util.ArrayList<>(), running = new java.util.ArrayList<>(), activities = new java.util.ArrayList<>();
    public static java.util.List<String> log = new java.util.ArrayList<>();
    public static int started;
    public static void reset() {
        recentThrows = runningThrows = resolveThrows = activityListThrows = profilesThrows = moveToFrontThrows = startThrows = null;
        realGetTasks = true; noLauncherApps = noActivityManager = false; recent.clear(); running.clear(); activities.clear(); log.clear(); started = 0;
    }
    private Fake() {}
}
