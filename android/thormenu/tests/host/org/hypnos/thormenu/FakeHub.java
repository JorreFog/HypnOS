package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The device's side of HypnOS settings on the host (HubModel.Port), for HubTests and the preview: a made-up Thor
 * that keeps what hypnos-hwd would keep. Every line sent is recorded (sent) and applied to the made-up state the way
 * PROTOCOL.md says the daemon does (PAD REMAP SET merges its words, RESET clears them), so a page read again shows
 * what was set. The worker and the UI thread are this thread: a job runs when given (a delayed one too, unless
 * `hold` is set: then it waits for runWorker()), a timer when advance() reaches its time.
 */
final class FakeHub implements HubModel.Port {
    final List<String> sent = new ArrayList<>(), opened = new ArrayList<>(), launcherCalls = new ArrayList<>();
    final Map<String, String> pad = new HashMap<>(), remap = new HashMap<>();
    String caps = "fan perf pad pad_m1 pad_m2 remap bypass";
    boolean launcher = true, backdrop = true, updater, left, failNext, hold;
    /** (the preview's robustness renders) the launcher reports very long names */
    static boolean longNames;
    Boolean navbar = Boolean.FALSE;
    int games = 412, loads;
    /** the displays the next load() finds (null: both panels): a test's changing display list */
    String[] display, displayInfo;
    long now = 1_000_000;
    /** (round 10) the saved game profiles: hwd's half (PROFILE SET's keys) and ThorMenu's (GameProfile's), by package;
     *  made-up games and names */
    final Map<String, Map<String, String>> profHwd = new java.util.LinkedHashMap<>(), profMenu = new HashMap<>();
    final Map<String, String> profLabel = new HashMap<>();
    private final List<Runnable> timers = new ArrayList<>(), held = new ArrayList<>();
    private final List<Long> timerAt = new ArrayList<>();
    private final List<Object> heldToken = new ArrayList<>();

    FakeHub() {
        pad.put("layout", "xbox"); pad.put("triggers", "both"); pad.put("threshold", "127");
        pad.put("m1", "none"); pad.put("m2", "none"); pad.put("firmware", "1.07");
        defaults();
        profile("com.example.starcourier", "Star Courier", "perf=superdrastic gpuboost=on fan=max fps=120", "hud=full dim=off");
        profile("com.example.mosskart", "Moss Kart", "perf=balanced gpuboost=off", "remap=304:305,305:304 abxy=0 dpad=none");
    }

    void profile(String pkg, String label, String hwd, String menu) {
        profHwd.put(pkg, Options.kv(hwd)); profMenu.put(pkg, Options.kv(menu)); profLabel.put(pkg, label);
    }

    @Override public boolean profileKeys(String pkg, Map<String, String> changes) {
        sent.add("(menu) " + pkg + " " + new java.util.TreeMap<>(changes));
        final Map<String, String> m = profMenu.computeIfAbsent(pkg, k -> new HashMap<>());
        for (Map.Entry<String, String> e : changes.entrySet()) if (e.getValue() == null) m.remove(e.getKey()); else m.put(e.getKey(), e.getValue());
        return true;
    }

    @Override public boolean deleteProfile(String pkg) {
        sent.add("PROFILE CLEAR " + pkg);
        profHwd.remove(pkg); profMenu.remove(pkg);
        return true;
    }

    private void defaults() {
        remap.clear();
        remap.put("state", "off");
        remap.put("deadzone", "0"); remap.put("outer", "100"); remap.put("curve", "100"); remap.put("invert", "none");
        remap.put("dpad", "none"); remap.put("abxy", "0"); remap.put("remap", "none"); remap.put("home_guard", "0");
        remap.put("mouse", "0"); remap.put("mouse_combo", "314,318"); remap.put("mouse_speed", "1200");
    }

    /** the lines sent that start with prefix */
    List<String> sent(String prefix) {
        List<String> l = new ArrayList<>();
        for (String s : sent) if (s.startsWith(prefix)) l.add(s);
        return l;
    }
    String last() { return sent.isEmpty() ? null : sent.get(sent.size() - 1); }

    @Override public String hwd(String line) {
        sent.add(line);
        if (failNext) { failNext = false; return null; }
        if (caps.isEmpty()) return null;
        final String[] w = line.trim().split("\\s+");
        if (w.length == 2 && w[0].equals("PAD") && w[1].equals("REMAP")) {
            final StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : new java.util.TreeMap<>(remap).entrySet()) b.append(b.length() > 0 ? " " : "").append(e.getKey()).append('=').append(e.getValue());
            return b.toString();
        }
        if (w[0].equals("PAD") && w.length >= 3 && w[1].equals("REMAP")) {
            if (w[2].equals("RESET") || w[2].equals("OFF")) defaults();
            else if (w[2].equals("SET")) {
                for (int i = 3; i < w.length; i++) {
                    final int e = w[i].indexOf('=');
                    if (e <= 0) return null;
                    remap.put(w[i].substring(0, e), w[i].substring(e + 1));
                }
                remap.put("state", "on");
            }
        } else if (w[0].equals("PROFILE") && w.length >= 3 && w[1].equals("SET")) {
            final Map<String, String> h = profHwd.computeIfAbsent(w[2], k -> new HashMap<>());
            for (int i = 3; i < w.length; i++) {
                final int e = w[i].indexOf('=');
                if (e <= 0) return null;
                if (w[i].substring(e + 1).equals("default")) h.remove(w[i].substring(0, e)); else h.put(w[i].substring(0, e), w[i].substring(e + 1));
            }
        } else if (w[0].equals("PAD") && w.length == 3) {
            if (w[1].equals("M1")) pad.put("m1", w[2]);
            else if (w[1].equals("M2")) pad.put("m2", w[2]);
            else if (w[1].equals("THRESHOLD")) pad.put("threshold", w[2].equals("quarter") ? "63" : w[2].equals("half") ? "127" : w[2].equals("three_quarters") ? "189" : w[2].equals("full") ? "230" : w[2]);
        }
        return "";
    }

    @Override public boolean launcher(String method, String arg) {
        launcherCalls.add(arg == null ? method : method + " " + arg);
        if (!launcher) return false;
        if (method.equals("backdrop")) backdrop = "on".equals(arg);
        if (method.equals("rescan")) games += 3;
        return true;
    }

    @Override public boolean navbar(boolean shown) { navbar = shown; return true; }

    /** the next reads throw (a permission refused, a service gone: FailSoft) */
    boolean loadThrows;

    @Override public HubModel.State load() {
        loads++;
        if (loadThrows) throw new SecurityException("made up: the launcher's bridge refused");
        HubModel.State s = new HubModel.State();
        s.caps = caps;
        if (!caps.isEmpty()) { s.pad = new HashMap<>(pad); s.remap = new HashMap<>(remap); }
        s.padFirmware = caps.isEmpty() ? "" : "1.07";
        s.launcher = launcher;
        if (launcher) {
            s.roms = "SD card/roms";
            s.games = games; s.systems = 14; s.noCover = 37; s.backdrop = backdrop;
            s.emuSystem = new String[] { "Game Boy Advance", "Super Nintendo", "Nintendo 64", "GameCube", "PlayStation", "PlayStation 2",
                "PSP", "Dreamcast", "Nintendo 3DS", "Nintendo Switch" };
            s.emuApp = new String[] { "RetroArch (mGBA)", "RetroArch (Snes9x)", "RetroArch (Mupen64Plus)", "Dolphin", "RetroArch (SwanStation)",
                "NetherSX2", "PPSSPP", "Flycast", "Azahar", "" };
            s.emuState = new int[] { 2, 2, 2, 2, 2, 1, 2, 2, 2, 0 };
            if (longNames) {
                // (the robustness renders: long system and emulator names, a long folder)
                s.emuSystem[0] = "Nintendo Entertainment System / Famicom Disk System (Japan)";
                s.emuApp[0] = "RetroArch (Mesen, FCEUmm, Nestopia UE) nightly build 2026";
                s.emuSystem[1] = "Spielautomatenemulationsplattformverwaltung";
                s.roms = "SD card/Emulation/Roms/Collections/Every Console Ever Made Including The Obscure Ones";
            }
        }
        if (!caps.isEmpty()) {
            s.profiles = new ArrayList<>();
            for (String pkg : profHwd.keySet())
                s.profiles.add(new HubModel.Prof(pkg, profLabel.getOrDefault(pkg, pkg), new HashMap<>(profHwd.get(pkg)),
                    new HashMap<>(profMenu.getOrDefault(pkg, new HashMap<>()))));
        }
        s.rates = new int[] { 60, 90, 120 };
        s.navbar = navbar;
        s.display = display != null ? display.clone() : new String[] { "Top screen", "Bottom screen" };
        s.displayInfo = displayInfo != null ? displayInfo.clone() : new String[] { "1920 x 1080 · 120 Hz", "1240 x 1080 · 60 Hz" };
        s.version = "24.0-20261208-thor"; s.edition = "lite"; s.android = "17"; s.device = "AYN Thor";
        s.updater = updater;
        s.storage = "182 GB free of 235 GB"; s.card = "301 GB free of 512 GB"; s.memory = "9.4 GB free of 16 GB";
        return s;
    }

    @Override public void worker(Object token, Runnable job, long delayMs) {
        if (hold) {
            if (token != null) for (int i = held.size() - 1; i >= 0; i--) if (heldToken.get(i) == token) { held.remove(i); heldToken.remove(i); }
            held.add(job); heldToken.add(token);
            return;
        }
        job.run();
    }

    /** the jobs given to the slow thread (the launcher's Back up and Restore), by count; run when given */
    int slowJobs;
    @Override public void slow(Runnable job) { slowJobs++; job.run(); }

    /** the jobs held back (hold), run in order */
    void runWorker() {
        while (!held.isEmpty()) { heldToken.remove(0); held.remove(0).run(); }
    }
    int heldJobs() { return held.size(); }

    @Override public void ui(Runnable r) { r.run(); }
    @Override public void later(Runnable r, long ms) { timers.add(r); timerAt.add(now + ms); }
    @Override public void cancel(Runnable r) {
        for (int i = timers.size() - 1; i >= 0; i--) if (timers.get(i) == r) { timers.remove(i); timerAt.remove(i); }
    }
    @Override public long now() { return now; }
    @Override public void open(String what) { opened.add(what); }
    @Override public void leave() { left = true; }

    /** time passes: the timers due by then run (each may set another) */
    void advance(long ms) {
        final long end = now + ms;
        for (;;) {
            int next = -1;
            for (int i = 0; i < timers.size(); i++) if (timerAt.get(i) <= end && (next < 0 || timerAt.get(i) < timerAt.get(next))) next = i;
            if (next < 0) break;
            now = Math.max(now, timerAt.get(next));
            timerAt.remove(next);
            timers.remove(next).run();
        }
        now = end;
    }
}
