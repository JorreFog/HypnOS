package org.hypnos.launcher;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The top screen's activity and its helpers let go of what they take (docs/gaming-lineage/launcher.md, Surviving the
 * lifecycle), on a PC:
 *   - the other screen (Screens.other) as the display list changes: the bottom panel there, turned off, gone, an
 *     external display (presentation) or a virtual one (private) plugged in, the panel back: Select only while a
 *     screen is on to go to;
 *   - every receiver, callback, listener and posted runnable registered in the files named is unregistered too, the
 *     registrations and unregistrations counted per kind (registerReceiver / unregisterReceiver, a display listener,
 *     a network callback, Core.listen / unlisten, Status.listen / unlisten, postDelayed(x) / removeCallbacks(x)), and
 *     the activity's own in its lifecycle's pairs (onStart's in onStop, onCreate's in onDestroy).
 *
 *   java org.hypnos.launcher.LifecycleTest <file.java>...
 */
public final class LifecycleTest {
    static int checks, fails;
    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL lifecycle: " + what); }
    }

    // Display's constants (android.view.Display), as Core passes them
    static final int DEFAULT = 0, PRIVATE = 1 << 2, PRESENTATION = 1 << 3, STATE_OFF = 1, STATE_ON = 2, EXCLUDED = PRIVATE | PRESENTATION;

    static int other(int[][] displays) {
        int[] ids = new int[displays.length], flags = new int[displays.length], states = new int[displays.length];
        for (int i = 0; i < displays.length; i++) { ids[i] = displays[i][0]; flags[i] = displays[i][1]; states[i] = displays[i][2]; }
        int i = Screens.other(ids, flags, states, DEFAULT, EXCLUDED, STATE_OFF, true);
        return i < 0 ? -1 : ids[i];
    }

    static void screens() {
        int[] top = { 0, 0, STATE_ON }, bottom = { 1, 0, STATE_ON }, bottomOff = { 1, 0, STATE_OFF }, hdmi = { 2, PRESENTATION, STATE_ON },
                virtual = { 3, PRIVATE, STATE_ON }, bottomBack = { 4, 0, STATE_ON };
        Object[][] steps = {
            { "the Thor at start: top and bottom", new int[][] { top, bottom }, 1 },
            { "the bottom panel turned off", new int[][] { top, bottomOff }, -1 },
            { "turned on again", new int[][] { top, bottom }, 1 },
            { "the bottom panel gone (disabled)", new int[][] { top }, -1 },
            { "an external display plugged in, no bottom panel", new int[][] { top, hdmi }, -1 },
            { "a virtual display (screen recording) too", new int[][] { top, hdmi, virtual }, -1 },
            { "the bottom panel back under a new id", new int[][] { top, hdmi, virtual, bottomBack }, 4 },
            { "the external one unplugged", new int[][] { top, virtual, bottomBack }, 4 },
            { "only the top screen", new int[][] { top }, -1 },
            { "nothing listed at all (a display service in trouble)", new int[][] { }, -1 },
        };
        for (Object[] s : steps) {
            int got = other((int[][]) s[1]);
            check(got == (Integer) s[2], "the other screen, " + s[0] + ": " + s[2] + " (got " + got + ")");
        }
        // (there but off is still the bottom screen's display for its activity: only Select and its hint want it on)
        int[] ids = { 0, 1 }, flags = { 0, 0 }, states = { STATE_ON, STATE_OFF };
        check(Screens.other(ids, flags, states, DEFAULT, EXCLUDED, STATE_OFF, false) == 1, "off: still the bottom screen's display, for its activity");
    }

    static int count(String src, String regex) {
        Matcher m = Pattern.compile(regex).matcher(src);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /** a method's body (from its declaration to its closing brace at the same indent), "" if none */
    static String body(String src, String decl) {
        int i = src.indexOf(decl);
        if (i < 0) return "";
        int open = src.indexOf('{', i), depth = 0;
        for (int k = open; k < src.length(); k++) {
            if (src.charAt(k) == '{') depth++;
            else if (src.charAt(k) == '}' && --depth == 0) return src.substring(open, k + 1);
        }
        return "";
    }

    static void pairs(String[] files) throws Exception {
        String[][] kinds = {
            { "a broadcast receiver", "registerReceiver\\(", "unregisterReceiver\\(" },
            { "a display listener", "registerDisplayListener\\(", "unregisterDisplayListener\\(" },
            { "a network callback", "register\\w*NetworkCallback\\(", "unregisterNetworkCallback\\(" },
            { "the library's listener", "Core\\.listen\\(", "Core\\.unlisten\\(" },
            { "the status's listener", "Status\\.listen\\(", "Status\\.unlisten\\(" },
            { "the notifications' listener", "Notices\\.listen\\(", "Notices\\.unlisten\\(" },
            { "the media sessions' listener", "addOnActiveSessionsChangedListener\\(", "removeOnActiveSessionsChangedListener\\(" },
            { "a media controller's callback", "\\.registerCallback\\(", "\\.unregisterCallback\\(" },
        };
        int registered = 0;
        for (String f : files) {
            String src = Files.readString(Path.of(f)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
            String name = Path.of(f).getFileName().toString();
            for (String[] k : kinds) {
                int on = count(src, "(?<!un)" + k[1].replace("\\w*", "\\w*")), off = count(src, k[2]);
                registered += on;
                check(on == 0 || off >= 1, name + ": " + k[0] + " registered " + on + " times and unregistered too (" + off + ")");
            }
            // a runnable posted for later is taken back somewhere (it would hold its activity or view until it runs)
            Matcher m = Pattern.compile("postDelayed\\((\\w+)").matcher(src);
            while (m.find()) {
                String r = m.group(1);
                if (r.equals("this")) continue;	// (a runnable re-posting itself: bounded where it is, checked by its own test)
                registered++;
                check(src.contains("removeCallbacks(" + r + ")"), name + ": " + r + " posted for later and removed too");
            }
            // the activity's: what onStart takes, onStop gives back; what onCreate takes, onDestroy
            if (name.equals("HomeActivity.java")) {
                String start = body(src, "void onStart()"), stop = body(src, "void onStop()"), create = body(src, "void onCreate("), destroy = body(src, "void onDestroy()");
                check(start.contains("Status.listen(") && stop.contains("Status.unlisten("), name + ": the status listened to from onStart to onStop");
                check(start.contains("registerDisplayListener(") && stop.contains("unregisterDisplayListener("), name + ": the displays listened to from onStart to onStop");
                check(create.contains("Core.listen(") && destroy.contains("Core.unlisten("), name + ": the library listened to from onCreate to onDestroy");
                check(destroy.contains("listener.gone()"), name + ": the view's listener let go in onDestroy (its posted backdrop and lights taken back)");
                check(stop.contains("removeCallbacks(emptyTick)"), name + ": the empty library's poll stopped in onStop");
                check(src.contains("void onSaveInstanceState(") && create.contains("restore("), name + ": the state saved and given back");
                String boot = body(src, "long bootAt(");
                check(boot.contains("BOOT_COUNT") && !boot.contains("currentTimeMillis"), name + ": the state kept for a boot is told by the boot's"
                        + " number, not the wall clock less the uptime (the network setting the clock after a boot lost it)");
            }
            if (name.equals("GamePage.java"))
                check(src.contains("HWD_RETRY_MS") && !Pattern.compile("noHwd\\s*=\\s*true").matcher(src).find(), name
                        + ": an unanswered PROFILE request hides the Performance pill for a while, not until the next reboot");
            if (name.equals("TopView.java")) {
                String detach = body(src, "void onDetachedFromWindow()");
                check(detach.contains("removeCallbacks(errorEnd)"), name + ": the error chip's end taken back when the view leaves its window");
            }
        }
        check(registered > 0, "the files register something (the check isn't blind): " + registered);
    }

    public static void main(String[] a) throws Exception {
        screens();
        pairs(a);
        System.out.println("LifecycleTest: " + checks + " checks" + (fails > 0 ? ", " + fails + " failed" : ", all passed")
                + " (the other screen through 10 display lists; receivers, listeners, callbacks and posted runnables paired in " + a.length + " files)");
        if (fails > 0) System.exit(1);
    }
}
