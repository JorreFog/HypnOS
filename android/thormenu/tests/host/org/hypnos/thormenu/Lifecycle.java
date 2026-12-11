package org.hypnos.thormenu;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Round 5's lifecycle on the host (docs/gaming-lineage/thormenu.md, "Surviving the lifecycle"); the view's own part
 * (a state saved and a fresh view made from it, a configuration change in place) is tests/preview Lifecycle.
 *   - every receiver, listener, observer, callback and thread ThorMenu registers or starts is undone: in each source
 *     file each kind of register has as many unregisters, each thread a stop (counted per file); Subs undoes each
 *     one once, the last first, one that throws not stopping the rest
 *   - displays turning off or going missing: the menu shown on a display that goes or goes dark closes, the next
 *     open finds a lit display, and when the display returns it is used again (Options.menuDisplay, menuLost, over a
 *     changing display list); the hub's Screens page follows the list down to none and back, nothing thrown
 *   - process death: HubModel's saved state (a few ints) brings the same page and Help tab back on a new model
 */
public final class Lifecycle {
    static { HostStr.init(); }
    static int run, failed;

    static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    // ---- registrations ------------------------------------------------------------------------------------------------
    /** a kind of registration: its register call, what undoes it */
    static final String[][] KINDS = {
        { "(?<!un)registerReceiver\\(", "unregisterReceiver\\(" },
        { "(?<!un)registerDisplayListener\\(", "unregisterDisplayListener\\(" },
        { "(?<!un)registerContentObserver\\(|Lang\\.watch\\(", "unregisterContentObserver\\(" },
        { "(?<!un)registerComponentCallbacks\\(", "unregisterComponentCallbacks\\(" },
        { "(?<!un)registerTaskStackListener\\(", "unregisterTaskStackListener\\(" },
        { "\\.registerCallback\\(", "\\.unregisterCallback\\(" },
        { "\"registerTaskFpsCallback\"", "\"unregisterTaskFpsCallback\"" },
        { "new HandlerThread\\(", "quitSafely|\\.quit\\(\\)" },
        { "new Thread\\(", "\\.interrupt\\(\\)" },
    };
    /** registrations meant to last as long as their process, with the reason */
    static final Map<String, String> FOREVER = new LinkedHashMap<>();
    static {
        // (KeyHandler runs inside system_server, loaded once as LineageOS's device key handler: its thread is
        // system_server's for its life, which has no end to stop it at)
        FOREVER.put("KeyHandler.java new HandlerThread\\(", "system_server's device key handler: lives as long as system_server");
        // (App.worker's spare thread: made only when the menu couldn't start, for HypnOS settings, for the process's life)
        FOREVER.put("App.java new HandlerThread\\(", "the spare worker when ThorMenu couldn't start: lives as long as the process");
        // (Lang.watch is the helper itself: its callers unregister what it returns)
        FOREVER.put("Lang.java (?<!un)registerContentObserver\\(|Lang\\.watch\\(", "the helper: each caller unregisters the observer it returns");
    }

    static String name(String regex) { return regex.replace("(?<!un)", "").replace("\\", ""); }

    static int count(String text, String regex) {
        final Matcher m = Pattern.compile(regex).matcher(text);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /** a file's text without its comments (a register named in a comment is no call) */
    static String code(File f) throws Exception {
        String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        s = s.replaceAll("(?s)/\\*.*?\\*/", "");
        s = s.replaceAll("(?m)//.*$", "");
        return s;
    }

    static int registrations(File src, boolean report) throws Exception {
        int total = 0, forever = 0;
        final File[] files = src.listFiles((d, n) -> n.endsWith(".java"));
        java.util.Arrays.sort(files);
        for (File f : files) {
            final String s = code(f);
            for (String[] k : KINDS) {
                // (the registers: not the unregisters, "(?<!un)")
                final int regs = count(s, k[0]), unreg = count(s, k[1]);
                if (regs == 0) continue;
                final String why = FOREVER.get(f.getName() + " " + k[0]);
                if (why != null) { forever += regs; if (report) System.out.println("  " + f.getName() + ": " + regs + " x " + name(k[0]) + " kept: " + why); continue; }
                total += regs;
                check(unreg >= regs, f.getName() + ": each " + name(k[0]) + " undone (" + regs + " registered, " + unreg + " undone)");
            }
        }
        if (report) System.out.println("lifecycle: " + total + " registrations and threads in " + src.getName() + "/ (each needs its undo); " + forever + " kept for their process's life");
        return total;
    }

    /** the body of a method (from its declaration to the closing brace at its indent) in a file's code */
    static String method(String code, String declaration) {
        final int at = code.indexOf(declaration);
        if (at < 0) return "";
        final int line = code.lastIndexOf('\n', at) + 1;
        final String indent = code.substring(line, at).replaceAll("\\S.*", "");
        final int end = code.indexOf("\n" + indent + "}", at);
        return end < 0 ? code.substring(at) : code.substring(at, end);
    }

    /**
     * Round 7's rules for what ThorMenu does while the menu is closed and the game plays (docs/gaming-lineage/thormenu.md,
     * "Performance"), on the sources: the Apps tab's icons go when the menu closes; tab changes queue one backend read
     * at most; the statistics are read once a second by the tick only (not by every backend read too); Extra dim's
     * framework limits are read once; the strip lets the battery and the frame rate go with the screen off; the menu's
     * drawing is warmed up once after the start.
     */
    static void performance(File src) throws Exception {
        final String menu = code(new File(src, "Menu.java")), controls = code(new File(src, "Controls.java")),
            hud = code(new File(src, "Hud.java"));
        final String dismiss = method(menu, "void dismiss(boolean toGame)") + method(menu, "private void closed()");
        check(dismiss.contains("iconCache::clear") || dismiss.contains("iconCache.clear()"),
            "performance: the menu closing lets the Apps tab's icons go (Menu.dismiss)");
        check(menu.contains("iconCache.trim(level, up)"), "performance: onTrimMemory trims the icons knowing whether the menu is up");
        final String refresh = method(menu, "private void refresh(int tab)");
        check(refresh.contains("removeCallbacksAndMessages(LOAD)") && !refresh.contains("worker.post(() ->"),
            "performance: a tab change replaces a backend read still waiting, never queues another (Menu.refresh)");
        check(method(menu, "private void loadTasks()").contains("removeCallbacksAndMessages(TASKS)"),
            "performance: the Apps tab's list read once at most in the queue (Menu.loadTasks)");
        check(!method(controls, "private Snapshot read()").contains("stats()"),
            "performance: a backend read doesn't ask hwd for STATS (the tick's, once a second: no second STATS at open)");
        check(method(controls, "static int[] extraDimConfig()").contains("if (c == null)"),
            "performance: Extra dim's framework limits looked up once, not at each slider step");
        final String off = method(hud, "private void received(Intent i)");
        check(off.contains("ACTION_SCREEN_OFF") && off.contains("listen()") && hud.contains("HudModel.listening("),
            "performance: the strip's battery and frame-rate listeners follow the screen (HudModel.listening)");
        check(menu.contains("MenuView.warm(") && menu.contains("ui.postDelayed(warm, WARM_MS)"),
            "performance: the menu's drawing warmed up once after the start (MenuView.warm)");
    }

    /**
     * Round 8's audit, on the sources (the Android side, which the host can't run): the menu's activity going by itself
     * closes it as dismiss does; the strip and Extra dim's Auto follow the screens and the colors; a configuration
     * change that keeps the language keeps the words.
     */
    static void round8(File src) throws Exception {
        final String menu = code(new File(src, "Menu.java")), hud = code(new File(src, "Hud.java")), lang = code(new File(src, "Lang.java"));
        final String closed = method(menu, "private void closed()");
        check(closed.contains("disarm.run()") && closed.contains("removeCallbacks(tick)"),
            "round 8: the menu gone (closed()) withdraws Close game's question and stops the tick");
        check(method(menu, "void detached(MenuActivity a)").contains("closed()") && method(menu, "void dismiss(boolean toGame)").contains("closed()"),
            "round 8: the menu's activity stopped by itself (Home, an app over it) closes the menu as dismiss does: no question left armed");
        check(count(menu, "hud\\.restyle\\(\\)") >= 2, "round 8: the strip takes new colors and \"High contrast text\" while shown");
        check(menu.contains("hud.displaysChanged()") && method(hud, "void displaysChanged()").contains("if (armed)"),
            "round 8: the strip looks again when the screens change (and nothing is looked up while it is Off)");
        check(hud.contains("onTaskDisplayChanged"), "round 8: the strip follows a game moved to the other screen");
        check(method(menu, "private void refreshScreen()").contains("controls.extraDimAuto()"),
            "round 8: Extra dim's Auto looks again when the screen it follows changes (the top one dark: the bottom's)");
        check(lang.contains("Str.change(") && !lang.contains("Str.use("),
            "round 8: a configuration change keeps the words unless the language or its direction changed (Str.change)");
        check(menu.contains("Str.generation() != rowsWords"), "round 8: the rows are made again when their words are older than Str's");
    }

    static void subs() {
        final Subs s = new Subs();
        final List<String> order = new ArrayList<>();
        s.add("a", () -> order.add("a"));
        s.add("b", () -> { order.add("b"); throw new IllegalStateException("gone already"); });
        s.add("c", () -> order.add("c"));
        check(s.open() == 3 && s.names().equals(java.util.Arrays.asList("a", "b", "c")), "Subs: three registered");
        s.close();
        check(order.equals(java.util.Arrays.asList("c", "b", "a")), "Subs: undone the last first, one that throws doesn't stop the rest " + order);
        check(s.open() == 0 && s.undone() == 3, "Subs: nothing left registered, three undone");
        s.close();
        check(order.size() == 3 && s.undone() == 3, "Subs: closed again, nothing undone twice");
    }

    // ---- displays -----------------------------------------------------------------------------------------------------
    static void displays() {
        final int T = Options.SCREEN_TOP, B = Options.SCREEN_BOTTOM, X = Options.SCREEN_EXTERNAL;
        // the menu on the bottom panel (dual screens); the bottom goes dark, then leaves the list, then comes back
        int[] ids = { 0, 2 }, kinds = { T, B };
        int on = Options.menuDisplay(Options.STATE_DUAL, -1, ids, kinds, new boolean[] { true, true });
        check(on == 2, "displays: the menu on the bottom panel (" + on + ")");
        check(Options.menuLost(on, 2, true, false), "displays: the bottom panel dark: the menu shown there closes");
        check(Options.menuLost(on, 2, false, false), "displays: the bottom panel gone from the list: the menu shown there closes");
        check(!Options.menuLost(on, 0, false, false), "displays: another display gone: the menu stays");
        check(!Options.menuLost(on, 2, true, true), "displays: its own display changed but lit (a refresh rate): the menu stays");
        check(!Options.menuLost(-1, 2, false, false), "displays: no menu shown: nothing to close");
        int next = Options.menuDisplay(Options.STATE_DUAL, -1, new int[] { 0 }, new int[] { T }, new boolean[] { true });
        check(next == 0, "displays: the bottom gone, the next open on the top panel (" + next + ")");
        next = Options.menuDisplay(Options.STATE_DUAL, -1, new int[0], new int[0], new boolean[0]);
        check(next == 0, "displays: none in the list at all (a moment mid-change): the default display, never a crash (" + next + ")");
        next = Options.menuDisplay(Options.STATE_DUAL, -1, ids, kinds, new boolean[] { true, true });
        check(next == 2, "displays: the bottom back: the menu on it again (" + next + ")");
        // docked: the TV unplugged mid-menu, then plugged in again
        final int dock = 5;
        on = Options.menuDisplay(dock, dock, new int[] { 0, 2, 7 }, new int[] { T, B, X }, new boolean[] { false, false, true });
        check(on == 7, "displays: docked, the menu on the TV (" + on + ")");
        check(Options.menuLost(on, 7, false, false), "displays: the TV unplugged: the menu shown there closes");
        next = Options.menuDisplay(dock, dock, new int[] { 0, 2 }, new int[] { T, B }, new boolean[] { false, false });
        check(next == 0, "displays: docked, no TV, both panels dark: the top (the key wakes it) (" + next + ")");
        next = Options.menuDisplay(dock, dock, new int[] { 0, 2, 9 }, new int[] { T, B, X }, new boolean[] { false, false, true });
        check(next == 9, "displays: the TV back (a new id): the menu on it (" + next + ")");

        // the hub's Screens page over a changing list: two, one, none, two
        final FakeHub hub = new FakeHub();
        final HubTests.Screen screen = new HubTests.Screen();
        final HubModel m = new HubModel(hub);
        m.attach(screen, HubModel.SCREENS);
        final String[][] lists = { { "Top screen", "Bottom screen" }, { "Top screen" }, { }, { "Top screen", "Bottom screen" } };
        for (String[] l : lists) {
            hub.display = l;
            hub.displayInfo = new String[l.length];
            for (int i = 0; i < l.length; i++) hub.displayInfo[i] = "1240 x 1080 · 60 Hz";
            try {
                m.reload();
                int shown = 0;
                for (Row r : m.rows()) if (r.key.equals("display")) shown++;
                check(shown == l.length, "displays: Screens shows the " + l.length + " displays there are (" + shown + ")");
            } catch (RuntimeException e) {
                check(false, "displays: Screens with " + l.length + " displays throws " + e);
            }
        }
    }

    // ---- process death ------------------------------------------------------------------------------------------------
    static void processDeath() {
        for (int page : new int[] { HubModel.HUB, HubModel.CONTROLLER, HubModel.HELP, HubModel.ABOUT }) {
            final FakeHub hub = new FakeHub();
            final HubTests.Screen a = new HubTests.Screen();
            final HubModel m = new HubModel(hub);
            m.attach(a, HubModel.HUB);
            if (page != HubModel.HUB) { a.sel = 2; m.open(page); }
            if (page == HubModel.HELP) { m.tab(2); a.tab = 2; }
            final int[] saved = m.saveState();
            check(saved.length <= 8, "process death: the hub's state is a few ints (" + saved.length + ")");
            // (the process died: a new model, as HubActivity.onCreate makes it, then the saved state)
            final HubTests.Screen b = new HubTests.Screen();
            final HubModel n = new HubModel(new FakeHub());
            n.attach(b, HubModel.HUB);
            n.restoreState(saved);
            check(n.page() == m.page(), "process death: page " + page + " comes back (" + n.page() + ")");
            check(b.title.equals(a.title), "process death: page " + page + "'s title (" + b.title + ")");
            check(b.rows.size() == a.rows.size(), "process death: page " + page + "'s rows (" + b.rows.size() + " of " + a.rows.size() + ")");
            if (page == HubModel.HELP) check(b.tab == 2 && b.chip.equals(a.chip), "process death: Help's third tab comes back (" + b.tab + ")");
            if (page != HubModel.HUB) {
                n.back();
                check(n.page() == HubModel.HUB && b.sel == 2, "process death: back from page " + page + " is the list of pages, where it was (" + b.sel + ")");
            }
        }
        // a remap half done when the process dies is not brought back: the pad is as hypnos-hwd has it
        check(new HubModel(new FakeHub()).saveState().length == 3, "process death: no remap step in the state");
    }

    public static void main(String[] a) throws Exception {
        subs();
        final File src = new File(System.getProperty("src.dir", "android/thormenu/src/org/hypnos/thormenu"));
        check(src.isDirectory(), "the sources at " + src);
        if (src.isDirectory()) {
            final int n = registrations(src, true);
            check(n >= 10, "lifecycle: the registrations are found (" + n + ")");
        }
        if (src.isDirectory()) performance(src);
        if (src.isDirectory()) round8(src);
        displays();
        processDeath();
        System.out.println("Lifecycle: " + run + " checks, " + failed + " failed");
        if (failed != 0) System.exit(1);
    }
}
