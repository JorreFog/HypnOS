package org.hypnos.launcher;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the bottom screen's and the first run's activities register, counted in their sources, each with what lets it
 * go (docs/gaming-lineage/launcher.md, "Languages and the lifecycle"): a listener, a receiver, a callback, a watch or a thread started
 * has its unregister, unlisten, stop or quit in the same file, in a method the activity's end runs (onPause, onStop,
 * onDestroy, or a switch's off branch that those reach: FirstRunWatch, checked at run time by FirstRunTest); a
 * repeating post has its removeCallbacks. Threads started for one job (new Thread(...).start()) end by themselves and
 * are listed. A control: a made-up activity that forgets one fails. The activities can't run on a PC; their
 * registrations can be read.
 *   java org.hypnos.launcher.Registrations <file.java>...
 */
public final class Registrations {
    /** (what registers, what lets the same thing go): $1 in the second is the first's captured name */
    static final String[][] PAIRS = {
        { "\\.register(\\w+)\\(\\s*(\\w+)\\s*[,)]", "\\.unregister$1\\(\\s*$2\\s*[,)]" },
        { "\\bregisterReceiver\\(\\s*(\\w+)\\s*,", "\\bunregisterReceiver\\(\\s*$1\\s*\\)" },
        { "\\bregisterNetworkCallback\\([^;]*?,\\s*(\\w+)\\s*,", "\\bunregisterNetworkCallback\\(\\s*$1\\s*\\)" },
        { "\\bregisterStorageVolumeCallback\\([^;]*?,\\s*(\\w+)\\s*\\)", "\\bunregisterStorageVolumeCallback\\(\\s*$1\\s*\\)" },
        { "\\bStatus\\.listen\\(\\s*this\\s*,\\s*(\\w+)\\s*\\)", "\\bStatus\\.unlisten\\(\\s*this\\s*,\\s*$1\\s*\\)" },
        { "\\bCore\\.listen\\(\\s*(\\w+)\\s*\\)", "\\bCore\\.unlisten\\(\\s*$1\\s*\\)" },
        { "\\b(watch|thread)\\.start\\(\\)", "\\b$1\\.(stop|quitSafely|quit)\\(\\)" },
        { "\\bpostDelayed\\(\\s*(\\w+)\\s*,", "\\b(removeCallbacks\\(\\s*$1\\s*\\)|removeCallbacksAndMessages\\(\\s*null\\s*\\))" },
    };
    static final Pattern ONE_JOB = Pattern.compile("new Thread\\(");

    /** a file's registrations: each one's text and whether what lets it go is there; null when all are */
    static List<String> missing(String src, Map<String, Integer> counts) {
        String code = src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
        List<String> out = new ArrayList<>();
        int reg = 0, released = 0;
        for (String[] p : PAIRS) {
            Matcher m = Pattern.compile(p[0]).matcher(code);
            while (m.find()) {
                // (a register of a kind with no unregister of its own, or a this::method, is not one of these)
                if (p[0].startsWith("\\.register(") && (m.group(1).startsWith("Receiver") || m.group(1).equals("NetworkCallback") || m.group(1).equals("StorageVolumeCallback"))) continue;
                if (p[0].startsWith("\\bpostDelayed") && (m.group(1).equals("this") || code.substring(m.start()).startsWith("postDelayed(()"))) continue;
                reg++;
                String release = p[1];
                for (int g = m.groupCount(); g >= 1; g--) release = release.replace("$" + g, Pattern.quote(m.group(g)));
                if (Pattern.compile(release).matcher(code).find()) released++;
                else out.add(m.group());
            }
        }
        int jobs = 0;
        Matcher j = ONE_JOB.matcher(code);
        while (j.find()) jobs++;
        counts.put("registered", reg);
        counts.put("released", released);
        counts.put("one-job threads", jobs);
        return out;
    }

    /** a source that makes its view again (remake) and binds a method of the view of the moment (view::) */
    static boolean stale(String src) {
        String code = src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
        return code.contains(".remake(view") && code.contains("view::");
    }

    public static void main(String[] a) throws Exception {
        int failed = 0;
        for (String f : a) {
            Map<String, Integer> c = new LinkedHashMap<>();
            List<String> m = missing(new String(Files.readAllBytes(Paths.get(f)), "UTF-8"), c);
            String name = Paths.get(f).getFileName().toString();
            System.out.println("Registrations: " + name + ": " + c.get("registered") + " registered or started, " + c.get("released")
                    + " let go in the same file; " + c.get("one-job threads") + " threads for one job (they end by themselves)");
            for (String s : m) { System.out.println("FAIL " + name + ": nothing lets go of " + s); failed++; }
        }
        // the control: a made-up activity that registers a receiver and a display listener and lets go of one
        String control = "class X { void onStart() { registerReceiver(r, f); dm.registerDisplayListener(d, h); Core.listen(lib); }"
                + " void onStop() { unregisterReceiver(r); Core.unlisten(lib); } }";
        List<String> cm = missing(control, new LinkedHashMap<>());
        boolean seen = cm.size() == 1 && cm.get(0).contains("registerDisplayListener");
        System.out.println("Registrations: control (a display listener never let go) seen: " + seen);
        if (!seen) failed++;
        // a view made again (BottomActivity.makeView on a new density): what comes later (a picture decoded on a worker)
        // redraws the view shown then, never one bound when it was asked for (view::invalidate kept the old one)
        for (String f : a) {
            String src = new String(Files.readAllBytes(Paths.get(f)), "UTF-8");
            if (!stale(src)) continue;
            System.out.println("FAIL " + Paths.get(f).getFileName() + ": makes its view again but binds a later callback to the view of the moment (view::)");
            failed++;
        }
        boolean staleSeen = stale("class Y { void a() { BottomView.remake(view, 2, 1); Art.icon(t, e, 64, view::invalidate); } }");
        System.out.println("Registrations: control (a picture's callback bound to a view made again) seen: " + staleSeen);
        if (!staleSeen) failed++;
        if (failed > 0) System.exit(1);
    }
}
