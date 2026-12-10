package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ThorMenu's logic without a Thor or an emulator: the key's tap/hold machine with both sources, the backend name
 * tables, hwd's reply parsing, the rows' stepping, the per-game profile events, the PROFILE FOREGROUND line and the
 * statistics line. Run by tests/build.sh on the host JVM (android.jar on the classpath only so the classes resolve;
 * nothing here calls into it). No test framework: a failed check prints and exits 1.
 */
public final class HostTests {
    static { HostStr.init(); }
    private static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL: " + what); }
    }

    static void eq(Object want, Object got, String what) {
        check(want == null ? got == null : want.equals(got), what + ": want <" + want + "> got <" + got + ">");
    }

    /** a clock and a timer list that the test moves by hand */
    static final class FakeTime implements ThorKey.Scheduler {
        long now;
        final List<long[]> due = new ArrayList<>();
        final List<Runnable> runs = new ArrayList<>();
        @Override public void schedule(Runnable r, long ms) { runs.add(r); due.add(new long[] { now + ms }); }
        @Override public void cancel(Runnable r) {
            for (int i = runs.size() - 1; i >= 0; i--) if (runs.get(i) == r) { runs.remove(i); due.remove(i); }
        }
        void advance(long ms) {
            now += ms;
            for (int i = 0; i < runs.size();) {
                if (due.get(i)[0] <= now) { Runnable r = runs.remove(i); due.remove(i); r.run(); } else i++;
            }
        }
    }

    static final class Log implements ThorKey.Listener {
        final List<String> got = new ArrayList<>();
        @Override public void onTap() { got.add("tap"); }
        @Override public void onHold() { got.add("hold"); }
    }

    static void thorKey() {
        // a tap from the key handler
        FakeTime t = new FakeTime(); Log l = new Log();
        ThorKey k = new ThorKey(t, l, 2000);
        k.edge(true, ThorKey.KEY_HANDLER); t.advance(150); k.edge(false, ThorKey.KEY_HANDLER);
        eq(Arrays.asList("tap"), l.got, "key handler tap");

        // a hold fires at 2 s while still down; the release afterwards is nothing
        l.got.clear();
        k.edge(true, ThorKey.KEY_HANDLER); t.advance(1999);
        eq(0, l.got.size(), "nothing before the hold time");
        t.advance(1);
        eq(Arrays.asList("hold"), l.got, "hold at 2 s, held");
        t.advance(3000); k.edge(false, ThorKey.KEY_HANDLER);
        eq(Arrays.asList("hold"), l.got, "release after a hold is not a tap");

        // both sources for one press before the key handler has spoken: one tap
        t = new FakeTime(); l = new Log(); k = new ThorKey(t, l, 2000);
        check(k.hwdLine("EVENT home down"), "hwd down taken");
        check(!k.edge(true, ThorKey.KEY_HANDLER), "key handler's down is the same press");
        t.advance(100);
        check(k.edge(false, ThorKey.KEY_HANDLER), "key handler's up ends it");
        check(!k.hwdLine("EVENT home tap"), "hwd's tap is the echo");
        eq(Arrays.asList("tap"), l.got, "two sources, one tap");

        // once the key handler has spoken, hwd is ignored: a late hwd pair after a short press is no second tap
        l.got.clear();
        k.edge(true, ThorKey.KEY_HANDLER); t.advance(40); k.edge(false, ThorKey.KEY_HANDLER);
        check(!k.hwdLine("EVENT home down"), "late hwd down ignored");
        check(!k.hwdLine("EVENT home tap"), "late hwd tap ignored");
        eq(Arrays.asList("tap"), l.got, "short press with late echoes: one tap");

        // hwd alone (no key handler in the ROM): tap and hold; hwd's own 3 s "hold" line is not ours
        t = new FakeTime(); l = new Log(); k = new ThorKey(t, l, 2000);
        k.hwdLine("EVENT home down"); t.advance(300); k.hwdLine("EVENT home tap");
        k.hwdLine("EVENT home down"); t.advance(2500);
        check(!k.hwdLine("EVENT home hold"), "hwd's hold line ignored");
        t.advance(600); k.hwdLine("EVENT home release");
        eq(Arrays.asList("tap", "hold"), l.got, "hwd only: tap then hold");
        check(!k.hwdLine("EVENT leds whatever"), "other events aren't the key's");
        check(!k.keyHandlerSeen(), "no key handler seen");

        // hwd alone, and the daemon restarts mid-press: no hold for a key that may be up, and the next press counts
        l.got.clear();
        k.hwdLine("EVENT home down"); t.advance(500); k.forget(); t.advance(3000);
        eq(0, l.got.size(), "a press cut off by the daemon's restart: no hold");
        check(!k.isDown(), "forgotten");
        check(k.hwdLine("EVENT home down"), "the next press is taken");
        t.advance(100); k.hwdLine("EVENT home tap");
        eq(Arrays.asList("tap"), l.got, "and taps");

        // hwd alone, the screen off: the press that wakes the Thor is not a press of the menu's
        l.got.clear();
        check(!k.hwdLine("EVENT home down", false), "a press with the screen off is not taken");
        t.advance(200);
        check(!k.hwdLine("EVENT home tap", true), "nor its release, though the screen is on by then");
        eq(0, l.got.size(), "waking opens no menu");
        check(!k.hwdLine("EVENT home down", false), "held with the screen off");
        t.advance(3000);
        k.hwdLine("EVENT home release", true);
        eq(0, l.got.size(), "and no hold either (the bottom screen stays as it is)");
        check(k.hwdLine("EVENT home down", true), "the next press, screen on, is taken");
        t.advance(100); k.hwdLine("EVENT home tap", true);
        eq(Arrays.asList("tap"), l.got, "and opens the menu");

        // with the key handler, its own press is not touched
        t = new FakeTime(); l = new Log(); k = new ThorKey(t, l, 2000);
        k.edge(true, ThorKey.KEY_HANDLER); k.forget(); t.advance(2000);
        eq(Arrays.asList("hold"), l.got, "the key handler's press holds through hwd's restart");
    }

    /** where a too-long text is cut before its ellipsis (Fit.safeEnd) */
    static void fit() {
        eq(5, Fit.safeEnd("Hello", 9), "fit: room for it all, all of it");
        eq(0, Fit.safeEnd("Hello", 0), "fit: no room, nothing");
        // never inside a character: an emoji is two chars, a letter with its accent mark two
        final String emoji = "Score \uD83C\uDFAE high";
        eq(5, Fit.safeEnd(emoji, 7), "fit: not between an emoji's halves (nor the space before it left hanging)");
        final String mark = "Cafe\u0301 au lait";
        eq(3, Fit.safeEnd(mark, 4), "fit: not between a letter and its accent mark");
        // a German word with no space to break at is cut at a letter, inside it
        final String de = "Bildschirmhelligkeitseinstellung";
        eq(20, Fit.safeEnd(de, 20), "fit: a word with no space cut at a letter");
        // at the last space when it keeps enough of the cut, without the space hanging before the ellipsis
        eq(11, Fit.safeEnd("Stick light brightness", 18), "fit: at the last space, the word kept whole");
        eq(15, Fit.safeEnd("A Bildschirmhelligkeit", 15), "fit: not at a space that keeps too little");
        eq(6, Fit.safeEnd("Volume \u00b7 50%", 8), "fit: no separator left hanging");
        for (int e = 1; e < emoji.length(); e++) {
            final int k = Fit.safeEnd(emoji, e);
            check(k <= e && !(k > 0 && Character.isHighSurrogate(emoji.charAt(k - 1))), "fit: emoji cut at " + e + " whole");
        }
    }

    /** the switcher's icon cache: bounded by bytes, least recently used out first, emptied on a memory call */
    static void byteCache() {
        final int icon = 72 * 72 * 4; // (a 36 dp icon at the Thor's density 2, ARGB)
        ByteCache<String, int[]> c = new ByteCache<>(Menu.ICON_BYTES, a -> a[0]);
        for (int i = 0; i < 60; i++) c.put("app" + i, new int[] { icon });
        check(c.bytes() <= Menu.ICON_BYTES, "icons: sixty apps stay in the budget (" + c.bytes() + " bytes)");
        check(c.size() == (int) (Menu.ICON_BYTES / icon) && c.get("app59") != null && c.get("app0") == null,
            "icons: the newest kept, the oldest out (" + c.size() + " kept)");
        check(Menu.ICON_BYTES <= 512 * 1024 && Menu.ICON_BYTES / icon >= 20, "icons: half a megabyte, room for twenty and more");
        c.get("app40"); // (used: it is the newest now)
        for (int i = 60; i < 80; i++) c.put("app" + i, new int[] { icon });
        check(c.get("app40") != null && c.get("app41") == null, "icons: one shown lately stays, the least recent go");
        c.put("app40", new int[] { 2 * icon });
        long sum = 0;
        for (int i = 0; i < 80; i++) { int[] a = c.get("app" + i); if (a != null) sum += a[0]; }
        check(c.bytes() == sum && sum <= Menu.ICON_BYTES, "icons: put again, counted once at its new size");
        c.put("huge", new int[] { (int) Menu.ICON_BYTES + 1 });
        check(c.get("huge") == null && c.get("app40") != null, "icons: one bigger than the budget isn't kept, nor empties it");
        // onTrimMemory at every level (round 7): what goes, the menu up or closed
        final int[] levels = { ByteCache.TRIM_RUNNING_MODERATE, ByteCache.TRIM_RUNNING_LOW, ByteCache.TRIM_RUNNING_CRITICAL,
            ByteCache.TRIM_UI_HIDDEN, ByteCache.TRIM_BACKGROUND, 60, 80 };
        for (int level : levels) {
            for (int up = 0; up < 2; up++) {
                final ByteCache<String, int[]> t = new ByteCache<>(Menu.ICON_BYTES, a -> a[0]);
                for (int i = 0; i < 10; i++) t.put("app" + i, new int[] { icon });
                final long before = t.bytes();
                final boolean went = t.trim(level, up == 1);
                // closed: everything at any level (a persistent process is only sent the RUNNING ones: before, those
                // kept 10 icons, 207 KB, for good); up: from UI_HIDDEN (they are on screen, the view holds them anyway)
                final boolean want = up == 0 || level >= ByteCache.TRIM_UI_HIDDEN;
                check(went == want && t.bytes() == (want ? 0 : before) && t.size() == (want ? 0 : 10),
                    "icons: trim at level " + level + (up == 1 ? " with the menu up" : " with the menu closed") + ": "
                    + before + " -> " + t.bytes() + " bytes");
                check(!t.trim(level, up == 1) || !want, "icons: trimmed twice at " + level + ": nothing more to give");
            }
        }
        // nothing is made again until it is needed: an emptied cache stays empty until the Apps tab puts icons in
        c.clear();
        check(c.size() == 0 && c.bytes() == 0 && c.get("app40") == null, "icons: emptied, nothing kept nor made again");
    }

    static void options() {
        eq(1, Options.stateAfterHold(Options.STATE_DUAL), "hold from dual: top only");
        eq(0, Options.stateAfterHold(Options.STATE_TOP_ONLY), "hold from top only: dual");
        eq(0, Options.stateAfterHold(Options.STATE_BOTTOM_ONLY), "hold from bottom only: dual");
        eq(0, Options.stateAfterHold(3), "hold from docked: dual");
        check(Options.menuOnBottom(Options.STATE_DUAL) && Options.menuOnBottom(Options.STATE_BOTTOM_ONLY), "menu on the bottom");
        check(!Options.menuOnBottom(Options.STATE_TOP_ONLY), "menu on top when the bottom is off");
        eq(3, Options.screenChoices(false).length, "three screen modes");
        eq(4, Options.screenChoices(true).length, "four with dock");
        eq(3, Options.screenIndex(7, 7), "docked state as index 3");
        eq(-1, Options.screenIndex(7, -1), "unknown state");
        eq("[true, true]", Arrays.toString(Options.touchFor(0, -1)), "dual: both touch");
        eq("[true, false]", Arrays.toString(Options.touchFor(1, -1)), "top only: bottom touch off");
        eq("[false, true]", Arrays.toString(Options.touchFor(2, -1)), "bottom only: top touch off");
        eq("[false, false]", Arrays.toString(Options.touchFor(3, 3)), "docked: both off");
        eq("[true, true]", Arrays.toString(Options.touchFor(3, -1)), "an unknown state never darkens touch");
        eq(2, Options.padStyleIndex(Options.kv("layout=xbox ignore=fffff remap=off")), "hwd's PAD reply: ignore=");

        Map<String, String> m = Options.kv("profile=balanced gpu_boost=0 policy0=walt:2016/2016 junk = =x y=");
        eq("balanced", m.get("profile"), "kv profile");
        eq("walt:2016/2016", m.get("policy0"), "kv value with colon and slash");
        check(!m.containsKey("y") && !m.containsKey(""), "kv: empty keys/values left out");
        eq(0, Options.kv(null).size(), "kv of null");
        eq(1, Options.perfIndex(Options.kv("profile=ui")), "hwd's ui profile shows as Standard");
        eq(3, Options.perfIndex(Options.kv("profile=superdrastic")), "superdrastic is High");
        check(Options.PERF[3].extra && !Options.PERF[1].extra, "High raises the GPU");
        eq(1, Options.perfIndex(Options.kv("profile=steady")), "steady (a per-game profile's word) shows as Balanced, like ui");
        eq(-1, Options.perfIndex(Options.kv("profile=whatever")), "a profile nobody names");
        // the lights: "Follow the screen" is a choice, so a state left on screen shows as chosen
        eq("screen", Options.LEDS[Options.indexOf(Options.LEDS, "screen")].value, "LEDS MODE screen has a row choice");
        eq("LEDS FOLLOW 0", Options.ledsFollow(0f), "LEDS FOLLOW at the dimmest");
        eq("LEDS FOLLOW 128", Options.ledsFollow(0.5f), "LEDS FOLLOW at half");
        eq("LEDS FOLLOW 255", Options.ledsFollow(1.4f), "LEDS FOLLOW never over 255");
        // the fan row: the profiled game's own fan when its profile sets one, else the system's
        eq("FAN MODE quiet", Options.fanLine("quiet", null, false), "no game: the global fan");
        eq("FAN MODE quiet", Options.fanLine("quiet", "org.dolphinemu", false), "a profile that leaves the fan alone: global");
        eq("PROFILE SET org.dolphinemu fan=max", Options.fanLine("max", "org.dolphinemu", true), "a profile that sets the fan: edited");
        eq("FAN MODE max", Options.fanLine("max", null, true), "no active game: never a PROFILE SET");
        // hypnos-hwd's event connection: again at once after one that was up, every 10 s otherwise
        eq(Options.HWD_RETRY_NOW_MS, Options.hwdRetryMs(true, 60_000), "the daemon restarted: reconnect at once");
        eq(Options.HWD_RETRY_MS, Options.hwdRetryMs(false, 0), "no daemon: back off");
        eq(Options.HWD_RETRY_MS, Options.hwdRetryMs(true, 50), "accepted and closed at once (the 17th client): back off");
        check(Options.HWD_RETRY_NOW_MS < 1000, "at once is under a second");
        eq(1, Options.indexOf(Options.FAN, "stock"), "Smart is the kernel's own curve");
        eq(2, Options.padStyleIndex(Options.kv("layout=xbox ignore_mask=fffff")), "everything ignored is Ban on use");
        eq(1, Options.padStyleIndex(Options.kv("layout=nintendo ignore_mask=0")), "nintendo is Standard layout");
        // the lock is a switch of its own: the layout row never holds it, and a locked pad still shows its layout
        eq(2, Options.PAD_LAYOUTS, "two layouts to pick between");
        eq(0, Options.padLayoutIndex(Options.kv("layout=xbox ignore=fffff")), "a locked pad's layout is still its layout");
        eq(1, Options.padLayoutIndex(Options.kv("layout=nintendo ignore=0")), "nintendo layout");
        eq(-1, Options.padLayoutIndex(Options.kv("ignore=0")), "no layout: unknown");
        check(Options.padLocked(Options.kv("layout=xbox ignore=fffff")), "everything ignored: locked");
        check(!Options.padLocked(Options.kv("layout=xbox ignore=0")), "nothing ignored: not locked");
        // a row's group heading and help are data (drawn by MenuView); stepping a two-choice row never reaches a third
        Row faces = Row.choice("pad", "Face buttons", new String[] { Options.PAD_STYLE[0].label(), Options.PAD_STYLE[1].label() }, 0);
        faces.nudge(-1);
        eq(1, faces.index, "left from the first layout is the second, not the lock");
        eq("", faces.section, "no heading unless given");
        // a dimmed row says why at the foot (T11): the daemon missing, or the part; enabled rows keep their help
        eq(Str.t(Options.OFF_HWD), Options.offReason("perf", ""), "perf dimmed with no daemon: the daemon");
        eq(Str.t(Options.OFF_DEVICE), Options.offReason("leds", "fan perf"), "lights dimmed with a daemon: the device");
        eq(Str.t(Options.OFF_RATE), Options.offReason("rate", "fan"), "one refresh rate");
        eq(Str.t(Options.OFF_SYSTEM), Options.offReason("wifi", ""), "a system setting");
        Row dim = Row.toggle("bypass", "Charge bypass", null);
        dim.help = "what it does";
        dim.off = Options.offReason(dim.key, "");
        eq(Str.t(Options.OFF_HWD), dim.footLine(), "a dimmed row's foot line is its reason");
        // ...and in short, on the line under its label, always (not only while focused)
        dim.offShort = Options.offShort(dim.key, "");
        eq(Str.t(Options.SHORT_HWD), dim.subLine(), "a dimmed row's line under the label: the daemon, short");
        eq(Str.t(Options.SHORT_DEVICE), Options.offShort("leds", "fan perf"), "short: the device");
        eq(Str.t(Options.SHORT_SCREEN), Options.offShort("top", "fan"), "short: a screen off");
        eq(Str.t(Options.SHORT_RATE), Options.offShort("rate", "fan"), "short: one refresh rate");
        eq(Str.t(Options.SHORT_SYSTEM), Options.offShort("wifi", ""), "short: a system setting");
        for (String k : new String[] { "perf", "fan", "pad", "triggers", "padlock", "leds", "ledlevel", "bypass", "top",
                "bottom", "rate", "wifi", "bt", "usb", "haptics", "landscape", "autolock" })
            for (String caps : new String[] { "", "fan perf" })
                check(Options.offShort(k, caps).length() <= 32, "short reason fits under a label: " + k);
        dim.enabled = true;
        eq("what it does", dim.footLine(), "an enabled row's foot line is its help");
        eq("", dim.subLine(), "an enabled row has no line under its label");
        // a row asking (X on an app's row): its question is the foot line, whatever else
        Row app = Row.action("task", "RetroArch", "Top screen");
        app.help = "Go to this app";
        app.asking = "Press X again";
        app.askingHelp = "Press X once more to close RetroArch";
        eq("Press X once more to close RetroArch", app.footLine(), "the asking row's foot line is its question");
        app.asking = "";
        eq("Go to this app", app.footLine(), "the question withdrawn: its help again");
        // asked once: a second press on the same thing within the window does it; anything else asks anew
        Confirm q = new Confirm();
        check(!q.press("game", 1000), "first press asks");
        check(q.asking("game", 1500), "it is asking");
        check(q.press("game", 1000 + Confirm.WINDOW_MS), "second press within the window: do it");
        check(!q.asking("game", 5000), "done: no longer asking");
        check(!q.press(7, 10_000), "another subject asks");
        check(!q.press(8, 10_100), "a third one replaces it, asks");
        check(!q.press(7, 10_200), "the first is no longer asked: asks again");
        check(q.press(7, 10_300), "...then does it");
        check(!q.press(9, 20_000) && !q.press(9, 20_001 + Confirm.WINDOW_MS), "too late: asks again");
        q.clear();
        check(!q.press(9, 20_002 + Confirm.WINDOW_MS), "cleared: asks again");
        check(Options.hasCap("fan fan_trips leds perf home", "leds") && !Options.hasCap("fan_trips", "fan") && !Options.hasCap(null, "x"), "caps");
        eq(0, Options.step(-1, 1, 4), "unknown, right: first");
        eq(3, Options.step(-1, -1, 4), "unknown, left: last");
        eq(0, Options.step(3, 1, 4), "wraps right");
        eq(3, Options.step(0, -1, 4), "wraps left");
        eq(-1, Options.step(0, 1, 0), "no choices");
        eq(50, Options.pct(0.5f), "pct");
        eq(100, Options.pct(1.7f), "pct clamps");
    }

    static void rows() {
        Row s = Row.slider("v", "Volume", 0.5f, 0.1f);
        check(s.nudge(1), "slider up");
        eq("60%", s.valueText, "slider text");
        for (int i = 0; i < 10; i++) s.nudge(1);
        eq(1.0f, s.value, "slider stops at 100%");
        check(!s.nudge(1), "no change past the top");
        check(s.setFraction(0.04f) || s.value == 0f, "touch near 0");
        eq("0%", s.valueText, "slider bottom");
        Row u = Row.slider("b", "Bottom", -1, 0.05f);
        check(!u.enabled && !u.nudge(1), "unknown slider is unavailable");
        eq("—", u.valueText, "unavailable shows a dash");

        Row c = Row.choice("fan", "Fan", new String[] { "Quiet", "Smart", "Sports" }, -1);
        eq("—", c.valueText, "unknown choice");
        check(c.press(), "A moves a choice on");
        eq("Quiet", c.valueText, "first");
        c.nudge(-1);
        eq("Sports", c.valueText, "left wraps");

        Row t = Row.toggle("wifi", "Wi-Fi", Boolean.FALSE);
        check(t.press(), "A flips a switch");
        eq("On", t.valueText, "on");
        Row na = Row.toggle("bt", "Bluetooth", null);
        check(!na.enabled && !na.press(), "no adapter: unavailable");
        Row a = Row.action("clean", "Clean memory", "");
        check(!a.press() && !a.nudge(1), "an action has no value");
    }

    static void profiles() {
        Profiles.Event e = Profiles.parse("EVENT profile com.retroarch.aarch64 perf=performance fps=60 dnd=on");
        check(e != null, "profile event parsed");
        eq("com.retroarch.aarch64", e.pkg, "its package");
        eq(60, Profiles.fps(e.keys), "fps");
        eq("on", e.keys.get("dnd"), "dnd");
        Profiles.Event n = Profiles.parse("EVENT profile none");
        check(n != null && n.pkg == null && n.keys.isEmpty(), "none");
        check(Profiles.parse("EVENT home down") == null, "not a profile event");
        check(Profiles.parse("EVENT profile ") == null, "empty profile event");
        // the owner's own rates: a setting never set is recorded as unset and put back by clearing it, never as 0
        eq(Profiles.UNSET, Profiles.recorded(null), "never set: recorded as unset");
        eq("90.0", Profiles.recorded("90.0"), "a set rate recorded as it is");
        eq(null, Profiles.restored(Profiles.recorded(null)), "unset goes back as a cleared setting");
        eq("90.0", Profiles.restored(Profiles.recorded("90.0")), "a set rate goes back as it was");
        eq("0", Profiles.restored(Profiles.recorded("0")), "a real 0 that was set goes back as 0");
        eq(Profiles.UNSET, Profiles.legacy(0f), "an older record's 0 is taken as unset");
        eq("120.0", Profiles.legacy(120f), "an older record's rate is kept");
        Map<String, String> bad = new HashMap<>();
        bad.put("fps", "500");
        eq(-1, Profiles.fps(bad), "fps out of range");
        bad.put("fps", "x");
        eq(-1, Profiles.fps(bad), "fps not a number");
        eq(-1, Profiles.fps(new HashMap<>()), "no fps");

        eq("PROFILE FOREGROUND", Foreground.line(new ArrayList<>()), "nothing resumed");
        eq("PROFILE FOREGROUND org.dolphinemu.dolphinemu com.example.launcher",
            Foreground.line(Arrays.asList("org.dolphinemu.dolphinemu", "com.example.launcher")), "top screen first");
    }

    static void stats() {
        Map<String, String> m = Options.kv("cpu=34 cpu_mhz=2016 cpu_c=52 gpu=20 mem_used_mb=3174 mem_total_mb=11873 fan_pct=30 power_mw=-6200 battery=82");
        eq("CPU 34% 52°C · GPU 20% · RAM 3.1/12 GB · Fan 30% · -6.2 W · Battery 82%", Menu.statsLine(m), "stats line");
        eq("", Menu.statsLine(new HashMap<>()), "no stats");
        eq("Battery 82%", Menu.statsLine(Options.kv("battery=82")), "battery only");
        eq("Fan 3%", Menu.statsLine(Options.kv("mem_used_mb=lots power_mw=? fan_pct=3")), "garbage numbers left out");
        // (round 8) Android's "no such property" for the battery (Integer.MIN_VALUE) is no charge: left out
        eq("Fan 3%", Menu.statsLine(Options.kv("battery=-2147483648 fan_pct=3")), "a battery charge out of 0-100 left out");
        // (round 8) a configuration change that leaves the language as it was (a font size, new colors) leaves the
        // words as they are: nothing made from them is made again; another language or direction moves them on
        {
            final Str.Source en = HostSource.of(java.util.Locale.ENGLISH, false), de = HostSource.of(java.util.Locale.GERMAN, false),
                ar = HostSource.of(new java.util.Locale("ar"), true);
            Str.use(en);
            final int g0 = Str.generation();
            check(!Str.change(HostSource.of(java.util.Locale.ENGLISH, false)) && Str.generation() == g0, "the same language again: the words kept");
            check(Str.change(de) && Str.generation() != g0, "another language: the words again");
            final int g1 = Str.generation();
            check(Str.change(ar) && Str.generation() != g1 && Str.rtl(), "Arabic: the words again, right to left");
            HostStr.en();
        }
    }

    /** where the menu opens: never on a dark panel (top 0, bottom 2, external 5; dock state 3) */
    static void displays() {
        final int T = Options.SCREEN_TOP, B = Options.SCREEN_BOTTOM, E = Options.SCREEN_EXTERNAL;
        int[] ids = { 0, 2 }, kinds = { T, B };
        eq(2, Options.menuDisplay(Options.STATE_DUAL, -1, ids, kinds, new boolean[] { true, true }), "dual: the bottom (stock)");
        eq(0, Options.menuDisplay(Options.STATE_TOP_ONLY, -1, ids, kinds, new boolean[] { true, false }), "top only: the top");
        eq(0, Options.menuDisplay(Options.STATE_TOP_ONLY, -1, new int[] { 0 }, new int[] { T }, new boolean[] { true }), "top only, the bottom display gone from the list: the top");
        eq(0, Options.menuDisplay(Options.STATE_TOP_ONLY, -1, ids, kinds, new boolean[] { true, true }), "top only while the bottom still powers down: the top");
        eq(2, Options.menuDisplay(Options.STATE_BOTTOM_ONLY, -1, ids, kinds, new boolean[] { false, true }), "bottom only: the bottom");
        eq(0, Options.menuDisplay(Options.STATE_DUAL, -1, ids, kinds, new boolean[] { true, false }), "dual, the bottom panel dark anyway: the top");
        eq(2, Options.menuDisplay(Options.STATE_BOTTOM_ONLY, -1, ids, kinds, new boolean[] { false, true }), "bottom only, top dark: the bottom");
        int[] ids3 = { 0, 2, 5 }, kinds3 = { T, B, E };
        eq(5, Options.menuDisplay(3, 3, ids3, kinds3, new boolean[] { false, false, true }), "docked: the external display");
        eq(5, Options.menuDisplay(3, 3, new int[] { 5 }, new int[] { E }, new boolean[] { true }), "docked, panels gone from the list: the external display");
        eq(0, Options.menuDisplay(3, 3, ids3, kinds3, new boolean[] { true, false, false }), "docked but no external lit (unplugged): a lit panel");
        eq(2, Options.menuDisplay(Options.STATE_DUAL, -1, ids3, kinds3, new boolean[] { true, true, true }), "not docked, a monitor attached: still the bottom");
        eq(5, Options.menuDisplay(Options.STATE_DUAL, -1, ids3, kinds3, new boolean[] { false, false, true }), "both panels dark, a monitor lit: the monitor");
        eq(0, Options.menuDisplay(Options.STATE_DUAL, -1, ids3, kinds3, new boolean[] { false, false, false }), "nothing lit: the default display");
        eq(0, Options.menuDisplay(9, -1, ids, kinds, new boolean[] { true, false }), "unknown state, bottom dark: the top");
        eq(T, Options.panelKind("local:4630946441858561667"), "the top panel by its physical address");
        eq(B, Options.panelKind("local:4630946482288158084"), "the bottom panel by its physical address (display 0 in bottom-only)");
        eq(-1, Options.panelKind("local:1234"), "another display");
        eq(-1, Options.panelKind(null), "no unique id");
        check(Options.dockOffered(3, true, 0), "dock offered: the state and a TV");
        check(!Options.dockOffered(3, false, 0), "no TV: no dock");
        check(Options.dockOffered(3, false, 3), "docked, the TV gone a moment: still shown (to leave)");
        check(!Options.dockOffered(-1, true, 0), "no DOCKED state in the ROM: no dock");
        eq("[1080, 1920]", Arrays.toString(Options.recordSize(1080, 1920, 1920)), "record: the top panel as it is");
        eq("[1920, 1080]", Arrays.toString(Options.recordSize(3840, 2160, 1920)), "record: a 4K TV scaled to 1080p");
        eq("[1240, 1080]", Arrays.toString(Options.recordSize(1240, 1080, 1920)), "record: the bottom panel");
        int[] odd = Options.recordSize(1921, 1083, 960);
        check(odd[0] % 2 == 0 && odd[1] % 2 == 0, "record: sizes stay even (" + Arrays.toString(odd) + ")");
        eq(14929920, Options.recordBitrate(1920, 1080), "record: 1080p60 about 15 Mbit/s");
        eq(20000000, Options.recordBitrate(3840, 2160), "record: capped at 20 Mbit/s");
    }

    /** the motion tokens' rules (Theme17) and the shape library (Shapes) */
    static void motion() {
        // effects springs never overshoot; spatial ones may, a little; the standard spatial set barely
        Theme17.Spring[] effects = { Theme17.EFFECTS_FAST, Theme17.EFFECTS_DEFAULT, Theme17.EFFECTS_SLOW };
        Theme17.Spring[] spatial = { Theme17.SPATIAL_FAST, Theme17.SPATIAL_DEFAULT, Theme17.SPATIAL_SLOW };
        Theme17.Spring[] standard = { Theme17.STANDARD_SPATIAL_FAST, Theme17.STANDARD_SPATIAL_DEFAULT, Theme17.STANDARD_SPATIAL_SLOW };
        for (Theme17.Spring sp : effects) check(peak(sp) <= 1f, "effects spring (" + sp.damping + ", " + sp.stiffness + ") never overshoots: " + peak(sp));
        for (Theme17.Spring sp : spatial) check(peak(sp) > 1f && peak(sp) < 1.2f, "spatial spring (" + sp.damping + ", " + sp.stiffness + ") overshoots a little: " + peak(sp));
        for (Theme17.Spring sp : standard) check(peak(sp) < 1.005f, "standard spatial spring (" + sp.damping + ", " + sp.stiffness + ") has no visible overshoot: " + peak(sp));
        check(peak(Theme17.MORPH) > 1.05f, "the morph spring's progress passes 1: " + peak(Theme17.MORPH));
        eq(0.6f, Theme17.MORPH.damping, "morph spring damping (LoadingIndicator)");
        eq(200f, Theme17.MORPH.stiffness, "morph spring stiffness");
        eq(650L, Theme17.MORPH_MS, "a morph every 650 ms");
        eq(4666L, Theme17.TURN_MS, "a global turn every 4666 ms");
        long exit = Theme17.EFFECTS_DEFAULT.settleMs;
        check(exit >= 200 && exit <= 250, "the exit's spring (effects default) rests in 200 to 250 ms: " + exit);
        check(Theme17.STANDARD_SPATIAL_FAST.settleMs <= exit, "the exit's movement rests before its fade: " + Theme17.STANDARD_SPATIAL_FAST.settleMs);

        // a speed carried into a new target: kick starts at 0 rising at 1 a second and dies out; speed is the
        // derivative of p1 + (p0 - p1)(1 - value) + v0 kick (numerically), and the speed at the start is v0
        for (Theme17.Spring sp : new Theme17.Spring[] { Theme17.SPATIAL_FAST, Theme17.STANDARD_SPATIAL_DEFAULT, Theme17.EFFECTS_FAST }) {
            final String n = "(" + sp.damping + ", " + sp.stiffness + ")";
            check(sp.kick(0) == 0 && Math.abs(sp.kick(0.2f) / 0.0002f - 1) < 0.02f, n + " kick: 0 at the start, rising at 1/s");
            check(Math.abs(sp.kick(sp.settleMs - 1)) * 5000 < 1.5f, n + " kick: under 1.5 px by the end at 5000 px/s");
            check(Math.abs(sp.speed(0, 0, 100, 700) - 700) < 1, n + " speed: v0 at the start");
            float worst = 0;
            for (float t = 5; t < sp.settleMs - 5; t += 7) {
                final float x0 = 100 * (1 - (1 - sp.value(t - 0.5f))) + 700 * sp.kick(t - 0.5f);
                final float x1 = 100 * (1 - (1 - sp.value(t + 0.5f))) + 700 * sp.kick(t + 0.5f);
                worst = Math.max(worst, Math.abs((x1 - x0) * 1000 - sp.speed(t, 0, 100, 700)));
            }
            check(worst < 20, n + " speed: the derivative of the motion (worst " + worst + " px/s off)");
        }

        // shapes: the largest radius 1, nothing inside out, the cookie the logo's, the morph's ends its shapes
        for (int sh = 0; sh < Shapes.NAMES.length; sh++) {
            float max = 0, min = 2;
            for (int i = 0; i < Shapes.N; i++) { max = Math.max(max, Shapes.radius(sh, i)); min = Math.min(min, Shapes.radius(sh, i)); }
            check(Math.abs(max - 1) < 1e-4, Shapes.NAMES[sh] + ": largest radius 1 (" + max + ")");
            check(min > 0.45f, Shapes.NAMES[sh] + ": smallest radius " + min);
        }
        int up = Shapes.N * 3 / 4; // (-90 degrees, screen y down: straight up)
        check(Math.abs(Shapes.radius(Shapes.COOKIE9, up) - 1) < 1e-4, "cookie9: a tip points up (make-logo.py COOKIE_ROT)");
        int valley = up + Shapes.N / 18; // (20 degrees on: between two of nine tips)
        float want = (float) (1 - 0.11 * (1 - Math.sqrt(0.06 / 1.06)));
        check(Math.abs(Shapes.radius(Shapes.COOKIE9, valley) - want) < 1e-3, "cookie9: valleys at 1 - 0.11 (rounded by 0.06): " + Shapes.radius(Shapes.COOKIE9, valley));
        float rmin = 2, rmax = 0;
        for (int i = 0; i < Shapes.N; i++) { rmin = Math.min(rmin, Shapes.radius(Shapes.CIRCLE, i)); rmax = Math.max(rmax, Shapes.radius(Shapes.CIRCLE, i)); }
        check(rmin == 1 && rmax == 1, "circle: radius 1 all round");
        check(Shapes.radius(Shapes.PENTAGON, up) > 0.95f && Shapes.radius(Shapes.PENTAGON, up + Shapes.N / 10) < 0.9f, "pentagon: a corner up, an edge 36 degrees on");
        boolean ends = true, over = false;
        for (int i = 0; i < Shapes.N; i++) {
            ends &= Shapes.mix(Shapes.COOKIE9, Shapes.SOFTBURST, 0, i) == Shapes.radius(Shapes.COOKIE9, i);
            ends &= Math.abs(Shapes.mix(Shapes.COOKIE9, Shapes.SOFTBURST, 1, i) - Shapes.radius(Shapes.SOFTBURST, i)) < 1e-6;
            float b = Shapes.radius(Shapes.SOFTBURST, i), a0 = Shapes.radius(Shapes.COOKIE9, i);
            if (b != a0) over |= Math.abs(Shapes.mix(Shapes.COOKIE9, Shapes.SOFTBURST, 1.1f, i) - (b + 0.1f * (b - a0))) < 1e-5;
        }
        check(ends, "morph: progress 0 is the first shape, 1 the second");
        check(over, "morph: progress past 1 goes on past the second shape (overshoot)");
        eq(7, Shapes.LOADING.length, "the loading indicator's seven shapes");
        eq(Shapes.SOFTBURST, Shapes.LOADING[0], "loading: soft burst first");
        eq(Shapes.COOKIE9, Shapes.LOADING[1], "loading: then the 9-sided cookie");
        eq(Shapes.OVAL, Shapes.LOADING[6], "loading: oval last");
    }

    /** a spring's highest value, ms by ms */
    static float peak(Theme17.Spring s) {
        float p = 0;
        for (int t = 0; t <= 3000; t++) p = Math.max(p, s.value(t));
        return p;
    }

    /**
     * The menu's open path (Front, Menu.open): the game in front and the display the menu goes on were two binder
     * calls on the main thread at each tap of the Thor key (round 3: ActivityManager's running tasks, DisplayManager's
     * displays). Measured with a stand-in that costs what such a call does on a busy Thor (3 ms each): the old open
     * path against Front's, over 40 opens with a task change between each (the worker looks it up again in the
     * meantime), then a tap right in the middle of a launch (the change not yet looked up: looked up on the spot, never
     * a stale game).
     */
    static void front() {
        final Thread main = Thread.currentThread();
        final int[] onMain = { 0 }, lookups = { 0 };
        final int[] game = { 1 };
        final Front.Look<Integer> look = () -> {
            synchronized (lookups) { lookups[0]++; if (Thread.currentThread() == main) onMain[0]++; }
            try { Thread.sleep(3); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return game[0];
        };
        // round 3: both looked up on the main thread at every open
        long t0 = System.nanoTime();
        for (int i = 0; i < 40; i++) { look.look(); look.look(); }
        final double before = (System.nanoTime() - t0) / 1e6 / 40;
        final int beforeCalls = onMain[0];
        onMain[0] = 0;
        // Front: the callbacks invalidate, the worker refreshes; open() takes the value
        final Front<Integer> g = new Front<>(look), d = new Front<>(look);
        final java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        double after = 0;
        int wrong = 0;
        try {
            for (int i = 0; i < 40; i++) {
                game[0] = 100 + i;                     // a task change (Foreground's callback) and a display change
                g.invalidate(); d.invalidate();
                worker.submit(() -> { g.refresh(); d.refresh(); }).get(); // (the worker, 150 ms later on the device)
                long t = System.nanoTime();
                int now = g.now();
                d.now();
                after += (System.nanoTime() - t) / 1e6;
                if (now != game[0]) wrong++;
            }
            after /= 40;
            check(onMain[0] == 0 && wrong == 0, "open: no lookup on the main thread once the worker has it (" + onMain[0] + "), never a stale game (" + wrong + ")");
            check(g.hits() == 40 && g.misses() == 0, "open: every open served from the kept value (" + g.hits() + " hits)");
            // a tap in the middle of a launch: the change is not looked up yet, so open looks it up itself
            game[0] = 7;
            g.invalidate();
            int got = g.now();
            check(got == 7 && onMain[0] == 1 && g.misses() == 1, "a tap before the worker looked again: looked up on the spot, the new game (" + got + ")");
            // a change while the worker looks: its answer (older) is not kept as fresh
            game[0] = 8;
            g.invalidate();
            final java.util.concurrent.Future<?> f = worker.submit(g::refresh);
            g.invalidate();
            game[0] = 9;
            f.get();
            check(!g.fresh() || g.now() == 9, "a change during the worker's lookup: the value is looked up again");
        } catch (Exception e) {
            check(false, "front: " + e);
        } finally { worker.shutdown(); }
        System.out.println(String.format("open path on the main thread: round 3 %d lookups for 40 opens, %.1f ms an open; "
            + "Front 0 lookups, %.3f ms an open (a lookup stand-in costs 3 ms)", beforeCalls, before, after));
        check(after < before / 20, "open: the main thread's part is a small fraction of round 3's");
        // and Menu.open takes them from Front: no running tasks or displays asked for there
        try {
            String src = new String(java.nio.file.Files.readAllBytes(new java.io.File(HostStr.resDir().getParentFile(),
                "src/org/hypnos/thormenu/Menu.java").toPath()), java.nio.charset.StandardCharsets.UTF_8);
            int at = src.indexOf("    void open(int firstTab) {"), end = src.indexOf("\n    }\n", at);
            String open = src.substring(at, end);
            check(open.contains("front.now()") && open.contains("screen.now()") && !open.contains("tasks.game()")
                && !open.contains("menuDisplay()"), "Menu.open takes the game and the display from Front");
        } catch (java.io.IOException e) { check(false, "Menu.java: " + e); }
    }

    // ---- round 6: every kind of input (Inputs) and Extra dim (ExtraDim) ------------------------------------------------
    /** Inputs' copied numbers are Android's own (android.jar's constants, read by reflection) */
    static void androidNumbers() {
        try {
            final Class<?> d = Class.forName("android.view.InputDevice"), m = Class.forName("android.view.MotionEvent"),
                k = Class.forName("android.view.KeyEvent"), kcm = Class.forName("android.view.KeyCharacterMap");
            eq(d.getField("SOURCE_KEYBOARD").getInt(null), Inputs.SOURCE_KEYBOARD, "SOURCE_KEYBOARD");
            eq(d.getField("SOURCE_DPAD").getInt(null), Inputs.SOURCE_DPAD, "SOURCE_DPAD");
            eq(d.getField("SOURCE_GAMEPAD").getInt(null), Inputs.SOURCE_GAMEPAD, "SOURCE_GAMEPAD");
            eq(d.getField("SOURCE_TOUCHSCREEN").getInt(null), Inputs.SOURCE_TOUCHSCREEN, "SOURCE_TOUCHSCREEN");
            eq(d.getField("SOURCE_MOUSE").getInt(null), Inputs.SOURCE_MOUSE, "SOURCE_MOUSE");
            eq(d.getField("SOURCE_STYLUS").getInt(null), Inputs.SOURCE_STYLUS, "SOURCE_STYLUS");
            eq(d.getField("SOURCE_TOUCHPAD").getInt(null), Inputs.SOURCE_TOUCHPAD, "SOURCE_TOUCHPAD");
            eq(d.getField("SOURCE_MOUSE_RELATIVE").getInt(null), Inputs.SOURCE_MOUSE_RELATIVE, "SOURCE_MOUSE_RELATIVE");
            eq(d.getField("SOURCE_JOYSTICK").getInt(null), Inputs.SOURCE_JOYSTICK, "SOURCE_JOYSTICK");
            eq(d.getField("SOURCE_CLASS_POINTER").getInt(null), Inputs.SOURCE_POINTER, "SOURCE_CLASS_POINTER");
            eq(m.getField("TOOL_TYPE_FINGER").getInt(null), Inputs.TOOL_FINGER, "TOOL_TYPE_FINGER");
            eq(m.getField("TOOL_TYPE_STYLUS").getInt(null), Inputs.TOOL_STYLUS, "TOOL_TYPE_STYLUS");
            eq(m.getField("TOOL_TYPE_MOUSE").getInt(null), Inputs.TOOL_MOUSE, "TOOL_TYPE_MOUSE");
            eq(m.getField("CLASSIFICATION_TWO_FINGER_SWIPE").getInt(null), MenuView.CLASSIFICATION_TWO_FINGER_SWIPE, "CLASSIFICATION_TWO_FINGER_SWIPE");
            eq(k.getField("KEYCODE_BUTTON_MODE").getInt(null), Inputs.KEYCODE_BUTTON_MODE, "KEYCODE_BUTTON_MODE");
            eq(k.getField("KEYCODE_DPAD_UP").getInt(null), Inputs.UP, "KEYCODE_DPAD_UP");
            eq(k.getField("KEYCODE_DPAD_DOWN").getInt(null), Inputs.DOWN, "KEYCODE_DPAD_DOWN");
            eq(k.getField("KEYCODE_DPAD_LEFT").getInt(null), Inputs.LEFT, "KEYCODE_DPAD_LEFT");
            eq(k.getField("KEYCODE_DPAD_RIGHT").getInt(null), Inputs.RIGHT, "KEYCODE_DPAD_RIGHT");
            eq(kcm.getField("VIRTUAL_KEYBOARD").getInt(null), Inputs.VIRTUAL, "KeyCharacterMap.VIRTUAL_KEYBOARD");
            // KeyEvent.isGamepadButton's range, as Inputs.gamepadButton has it
            for (String n : new String[] { "KEYCODE_BUTTON_A", "KEYCODE_BUTTON_B", "KEYCODE_BUTTON_X", "KEYCODE_BUTTON_Y",
                    "KEYCODE_BUTTON_L1", "KEYCODE_BUTTON_R1", "KEYCODE_BUTTON_L2", "KEYCODE_BUTTON_R2", "KEYCODE_BUTTON_START",
                    "KEYCODE_BUTTON_SELECT", "KEYCODE_BUTTON_THUMBL", "KEYCODE_BUTTON_MODE", "KEYCODE_BUTTON_1", "KEYCODE_BUTTON_16" })
                check(Inputs.gamepadButton(k.getField(n).getInt(null)), n + " is a gamepad button");
            for (String n : new String[] { "KEYCODE_ENTER", "KEYCODE_TAB", "KEYCODE_DPAD_UP", "KEYCODE_ESCAPE", "KEYCODE_SPACE" })
                check(!Inputs.gamepadButton(k.getField(n).getInt(null)), n + " is not a gamepad button");
        } catch (ReflectiveOperationException e) {
            check(false, "android.jar's constants: " + e);
        }
    }

    static void inputs() {
        // which kind of input a key came from: the Thor's pad (keyboard | gamepad), another controller's d-pad
        // (keyboard | dpad | gamepad), a USB keyboard's arrows (keyboard | dpad), a keyboard's letter, no device
        eq(Inputs.PAD, Inputs.ofKey(Inputs.DOWN, 0x501, 3), "the Thor pad's d-pad is the pad");
        eq(Inputs.PAD, Inputs.ofKey(Inputs.DOWN, 0x701, 7), "a controller's d-pad is the pad");
        eq(Inputs.PAD, Inputs.ofKey(96, 0x101, 7), "BUTTON_A from any source is the pad");
        eq(Inputs.KEYS, Inputs.ofKey(Inputs.DOWN, 0x301, 9), "a keyboard's arrow is the keyboard");
        eq(Inputs.KEYS, Inputs.ofKey(66, 0x101, 9), "Enter is the keyboard");
        eq(-1, Inputs.ofKey(4, 0x101, Inputs.VIRTUAL), "the back gesture's key changes nothing");
        // a pointer: a finger on a touch screen, a mouse, a touchpad, a pen
        eq(Inputs.TOUCH, Inputs.ofPointer(Inputs.SOURCE_TOUCHSCREEN, Inputs.TOOL_FINGER), "a finger");
        eq(Inputs.POINTER, Inputs.ofPointer(Inputs.SOURCE_MOUSE, Inputs.TOOL_MOUSE), "a mouse");
        eq(Inputs.POINTER, Inputs.ofPointer(Inputs.SOURCE_MOUSE, Inputs.TOOL_FINGER), "a touchpad's two fingers (mouse source)");
        eq(Inputs.POINTER, Inputs.ofPointer(Inputs.SOURCE_TOUCHPAD, Inputs.TOOL_FINGER), "a touchpad captured");
        eq(Inputs.POINTER, Inputs.ofPointer(Inputs.SOURCE_STYLUS, Inputs.TOOL_STYLUS), "a pen");

        // a stick held: one press past half way, Android's key repeat while held (400 ms, then every 50 ms), let go
        // under 0.35 (no chatter at the edge), a turn taking a full push
        FakeTime t = new FakeTime();
        final List<String> steps = new ArrayList<>();
        final Inputs.Timer timer = new Inputs.Timer() {
            @Override public void schedule(Runnable r, long ms) { t.schedule(r, ms); }
            @Override public void cancel(Runnable r) { t.cancel(r); }
        };
        Inputs.Stick s = new Inputs.Stick(timer, (code, rep) -> steps.add(code + ":" + rep));
        s.move(0.3f, 0.2f);
        eq(0, steps.size(), "a stick resting near the middle does nothing");
        s.move(0.1f, 0.8f);
        eq(Arrays.asList(Inputs.DOWN + ":0"), steps, "pushed down: DOWN once");
        s.move(0.1f, 0.9f);
        eq(1, steps.size(), "still down: no second press (only the repeat)");
        t.advance(399);
        eq(1, steps.size(), "no repeat before 400 ms");
        t.advance(1);
        eq(Inputs.DOWN + ":1", steps.get(1), "the first repeat at 400 ms");
        for (int i = 0; i < 3; i++) t.advance(50); // (the fake clock runs what is due once per step)
        eq(5, steps.size(), "then every 50 ms");
        s.move(0.1f, 0.4f);
        t.advance(50);
        eq(6, steps.size(), "between 0.35 and 0.5: still held, still repeating");
        s.move(0.45f, 0.1f);
        eq(Inputs.DOWN, s.held(), "turned right but not past half way: still DOWN");
        s.move(0.9f, 0.1f);
        eq(Inputs.RIGHT + ":0", steps.get(steps.size() - 1), "pushed right: RIGHT, a press of its own");
        final int n = steps.size();
        s.move(0.2f, 0.1f);
        for (int i = 0; i < 20; i++) t.advance(50);
        eq(n, steps.size(), "let go under 0.35: no more repeats");
        s.move(-0.7f, 0f); s.move(0f, -0.7f);
        eq(Inputs.UP + ":0", steps.get(steps.size() - 1), "left, then up");
        eq(Inputs.LEFT + ":0", steps.get(steps.size() - 2), "left first");
        s.reset();
        t.advance(1000);
        eq(0, s.held(), "reset: nothing held, nothing repeats");

        // an analog trigger: a press past 0.5, released under 0.3, nothing in between
        Inputs.Trigger tr = new Inputs.Trigger();
        eq(0, tr.move(0.45f), "trigger 0.45: nothing");
        eq(1, tr.move(0.6f), "trigger 0.6: pressed");
        eq(0, tr.move(1f), "held: no second press");
        eq(0, tr.move(0.35f), "0.35: still held");
        eq(-1, tr.move(0.2f), "0.2: released");
        eq(1, tr.move(0.55f), "pressed again");

        // a controller's Guide (Home, PS) button opens the menu, not the Thor's own pad's (its own Home is KEY_HOME)
        check(Inputs.isGuide(110, 0x501, true, "abc"), "an external controller's Guide");
        check(Inputs.isGuide(110, Inputs.SOURCE_JOYSTICK, true, "abc"), "a joystick's Guide");
        check(!Inputs.isGuide(110, 0x501, false, "abc"), "a built-in device's BUTTON_MODE is not");
        check(!Inputs.isGuide(110, 0x501, true, Inputs.THOR_PAD), "the Thor's own pad's is not");
        check(!Inputs.isGuide(110, 0x101, true, "abc"), "a keyboard's is not");
        check(!Inputs.isGuide(96, 0x501, true, "abc"), "BUTTON_A is not");
        eq(Controls.PAD_DESCRIPTOR, Inputs.THOR_PAD, "one descriptor for the Thor's pad");
    }

    static void extraDim() {
        // the strength slider and Android's level, within the framework's range
        eq(0, ExtraDim.level(0f, 0, 100), "level at 0");
        eq(100, ExtraDim.level(1f, 0, 100), "level at 1");
        eq(55, ExtraDim.level(0.5f, 10, 100), "level within 10..100");
        eq(100, ExtraDim.level(2f, 0, 100), "level clamped");
        eq(0.5f, ExtraDim.fraction(55, 10, 100), "fraction back");
        eq(0f, ExtraDim.fraction(5, 10, 100), "fraction clamped");
        eq(0f, ExtraDim.fraction(50, 100, 100), "an empty range: 0");
        for (int l = 0; l <= 100; l++) eq(l, ExtraDim.level(ExtraDim.fraction(l, 0, 100), 0, 100), "level " + l + " round trip");
        // the row's choice
        eq(ExtraDim.OFF, ExtraDim.mode(false, false), "off");
        eq(ExtraDim.ON, ExtraDim.mode(false, true), "on");
        eq(ExtraDim.AUTO, ExtraDim.mode(true, false), "auto, off now");
        eq(ExtraDim.AUTO, ExtraDim.mode(true, true), "auto, on now");
        // Auto: on under 20%, off from 25%; between them it stays as it is (a slider dragged across is calm)
        check(ExtraDim.autoOn(0.10f, false), "10%: on");
        check(!ExtraDim.autoOn(0.21f, false), "21%, off: stays off");
        check(ExtraDim.autoOn(0.21f, true), "21%, on: stays on");
        check(!ExtraDim.autoOn(0.25f, true), "25%: off");
        check(ExtraDim.autoOn(-1f, true) && !ExtraDim.autoOn(-1f, false), "unknown brightness: as it is");
        boolean on = false;
        int flips = 0;
        for (int i = 0; i < 200; i++) { // (a slider dragged up and down across 20% and 25%, jittering by 1%)
            final float b = 0.18f + 0.09f * (float) Math.abs(Math.sin(i / 7.0)) + (i % 2) * 0.01f;
            final boolean was = on;
            on = ExtraDim.autoOn(b, on);
            if (on != was) flips++;
        }
        check(flips < 20, "Auto doesn't chatter at its edge (" + flips + " changes in 200 steps)");
        // the brightness Auto follows: the top screen's, the bottom's with the top off
        eq(0.4f, ExtraDim.watched(0.4f, 0.1f), "the top's brightness");
        eq(0.1f, ExtraDim.watched(-1f, 0.1f), "the top off: the bottom's");
        // what each choice writes: { activated, persist across reboots }
        check(Arrays.equals(new int[] { 0, 0 }, ExtraDim.write(ExtraDim.OFF, 0.1f, true)), "Off: off, Android's own boot rule");
        check(Arrays.equals(new int[] { 1, 1 }, ExtraDim.write(ExtraDim.ON, 0.9f, false)), "On: on, kept through a reboot");
        check(Arrays.equals(new int[] { 1, 1 }, ExtraDim.write(ExtraDim.AUTO, 0.1f, false)), "Auto at 10%: on, kept");
        check(Arrays.equals(new int[] { 0, 1 }, ExtraDim.write(ExtraDim.AUTO, 0.6f, true)), "Auto at 60%: off");
        // the rows: Quick has Extra dim (Off, On, Auto) and its strength
        final List<Row>[] rows = MenuRows.build(false, HudModel.OFF);
        Row dim = null, lvl = null;
        for (Row r : rows[MenuRows.TAB_MODE]) { if (r.key.equals("extradim")) dim = r; if (r.key.equals("dimlevel")) lvl = r; }
        check(dim != null && dim.kind == Row.CHOICE && dim.choices.length == 3, "the Extra dim row: three choices");
        check(lvl != null && lvl.kind == Row.SLIDER && !lvl.enabled, "its strength: a slider, dimmed until read");
        check(dim != null && dim.help.contains("20"), "its help names Auto's 20%: " + (dim == null ? "" : dim.help));
        // Android's names for the settings (frameworks/base Settings.Secure; a typo would be a row that does nothing)
        eq("reduce_bright_colors_activated", ExtraDim.ACTIVATED, "activated's name");
        eq("reduce_bright_colors_level", ExtraDim.LEVEL, "level's name");
        eq("reduce_bright_colors_persist_across_reboots", ExtraDim.PERSIST, "persist's name");
    }

    /** round 10: a game's profile (GameProfile), the time the battery lasts (BatteryLeft), Do not disturb's rule,
     *  the charge limit's choices and the new rows */
    static void round10() {
        // ---- "Save for this game": the line to hwd
        eq("PROFILE SET com.x perf=superdrastic gpuboost=on fan=max fps=120", GameProfile.saveLine("com.x", 3, 3, 120), "save: all known");
        eq("PROFILE SET com.x perf=balanced gpuboost=off", GameProfile.saveLine("com.x", 1, -1, -1), "save: unknown values left out");
        eq("PROFILE SET com.x fan=stock fps=60", GameProfile.saveLine("com.x", -1, 1, 60), "save: no perf read");
        eq(null, GameProfile.saveLine("com.x", -1, -1, 0), "save: nothing known, nothing sent");
        eq("PROFILE SET com.x perf=powersave gpuboost=off", GameProfile.saveLine("com.x", 0, 9, 200), "save: out-of-range left out");
        eq("perf=default gpuboost=default", GameProfile.perfWords(-1), "perf not set: hwd's word that clears");
        eq("perf=performance gpuboost=off", GameProfile.perfWords(2), "perf High");
        // ---- hwd's words back to the rows
        eq(3, GameProfile.perf(Options.kv("perf=performance gpuboost=on")), "performance + GPU boost is Max");
        eq(2, GameProfile.perf(Options.kv("perf=performance gpuboost=off")), "performance alone is High");
        eq(1, GameProfile.perf(Options.kv("perf=steady")), "a word with no row reads as Standard");
        eq(-1, GameProfile.perf(Options.kv("fan=max")), "perf not set");
        eq(1, GameProfile.fan(Options.kv("fan=moderate")), "a fan word with no row reads as Smart");
        eq(3, GameProfile.fan(Options.kv("fan=max")), "fan Max");
        eq(-1, GameProfile.fps(Options.kv("fps=999")), "fps out of range");
        eq(90, GameProfile.fps(Options.kv("fps=90")), "fps");
        eq(-1, GameProfile.fps(Options.kv("fps=fast")), "fps not a number");
        eq(Options.kv("perf=balanced fan=max"), GameProfile.hwdKeys(Options.kv("active=com.x perf=balanced fan=max junk=1")), "hwd keys only");
        // ---- ThorMenu's half: kept as sorted words, read back, damaged text no crash
        final Map<String, String> pad = Options.kv("remap=304:305,305:304 abxy=1 dpad=none");
        final Map<String, String> mk = GameProfile.menuKeys(ExtraDim.AUTO, HudModel.FULL, pad);
        eq("abxy=1 dim=auto dpad=none hud=full remap=304:305,305:304", GameProfile.format(mk), "the store's text, sorted");
        eq(mk, GameProfile.parse(GameProfile.format(mk)), "read back as kept");
        eq(ExtraDim.AUTO, GameProfile.dim(mk), "dim");
        eq(HudModel.FULL, GameProfile.hud(mk), "hud");
        check(GameProfile.hasButtons(mk), "has buttons");
        eq(3, GameProfile.buttonChanges(mk), "two remaps and the swap");
        eq("PAD REMAP SET remap=304:305,305:304 abxy=1 dpad=none", GameProfile.buttonsLine(mk), "the buttons line");
        eq("PAD REMAP SET remap=none abxy=0 dpad=none", GameProfile.buttonsLine(new HashMap<>()), "no remaps: the nothing words (undoes a game's)");
        final Map<String, String> partial = GameProfile.menuKeys(-1, -1, null);
        check(partial.isEmpty(), "nothing known: nothing kept");
        check(!GameProfile.hasButtons(partial), "no buttons");
        eq(-1, GameProfile.dim(GameProfile.parse("dim=bright hud= =x garbage")), "a damaged entry reads as not set");
        eq(-1, GameProfile.hud(GameProfile.parse("")), "empty");
        // ---- hwd says which profile holds
        Profiles.Event a = Profiles.active("active=com.x perf=balanced fps=60");
        eq("com.x", a.pkg, "PROFILE ACTIVE: the package");
        eq(60, Profiles.fps(a.keys), "its fps");
        check(!a.keys.containsKey("active"), "the active word isn't a key");
        eq(null, Profiles.active("active=none").pkg, "none active");
        eq(null, Profiles.active(null), "no answer");
        eq(Profiles.HOLD, Profiles.step(true, false), "the game sets it: held");
        eq(Profiles.HOLD, Profiles.step(true, true), "the next game sets it too: held");
        eq(Profiles.GIVE_BACK, Profiles.step(false, true), "no game sets it, the owner's was kept: given back");
        eq(Profiles.KEEP, Profiles.step(false, false), "nothing kept: nothing done");

        // ---- the battery's time left
        BatteryLeft b = new BatteryLeft();
        eq(240, b.update(4_000_000, -1_000_000, false), "4000 mAh at 1 A: 4 h");
        eq(240, new BatteryLeft().update(4_000_000, 1_000_000, false), "a kernel that gives draining as +: the same");
        // (round 11) the sign is learnt from the session's first reading: one against it is power coming in (a charger
        // plugged between status updates, a balance on bypass), so nothing rather than the time at its size
        eq(-1, b.update(4_000_000, 300_000, false), "the other sign: nothing (before: 4000 mAh / 0.3 A read as 9 h)");
        eq(240, b.update(4_000_000, 1_000_000, false), "that sign again: a fresh start");
        int m = b.update(4_000_000, 2_000_000, false);
        check(m > 120 && m < 240, "one busy reading moves it a quarter of the way, not to 2 h: " + m);
        eq(-1, b.update(4_000_000, 1_000_000, true), "charging: nothing");
        eq(240, b.update(4_000_000, 1_000_000, false), "back off the charger: a fresh start");
        b.reset();
        eq(120, b.update(4000, 2000, false), "mAh and mA read as such");
        // (round 11) the units come from the charge counter: a few mA in µA (on power, held) aren't amps
        eq(-1, new BatteryLeft().update(4_000_000, -3_000, false), "3 mA in µA: past 99 h, nothing (before: read as 3 A, 1 h 20 min)");
        eq(80, new BatteryLeft().update(4_000_000, -3_000_000, false), "3 A in µA: 1 h 20 min");
        eq(-1, new BatteryLeft().update(4000, -3_000_000, false), "mAh with a current in µA (mixed scales): nothing, never a guess");
        check(BatteryLeft.onPower(android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING, false),
            "plugged but held (the charge limit, Charge bypass): on power, no estimate");
        check(BatteryLeft.onPower(android.os.BatteryManager.BATTERY_STATUS_FULL, false) && BatteryLeft.onPower(android.os.BatteryManager.BATTERY_STATUS_CHARGING, false), "full, charging");
        check(!BatteryLeft.onPower(android.os.BatteryManager.BATTERY_STATUS_DISCHARGING, false), "discharging: an estimate");
        check(BatteryLeft.onPower(android.os.BatteryManager.BATTERY_STATUS_UNKNOWN, true), "Android says charging: on power");
        eq(-1, new BatteryLeft().update(BatteryLeft.UNKNOWN, 1_000_000, false), "no charge counter");
        eq(-1, new BatteryLeft().update(4_000_000, 0, false), "no draw");
        eq(-1, new BatteryLeft().update(4_000_000_000L, 6_000, false), "past 99 h: nothing");
        eq(BatteryLeft.UNKNOWN, BatteryLeft.property(Integer.MIN_VALUE), "BatteryManager's not-there");
        eq("3 h 5 min left", BatteryLeft.words(185), "the menu's words");
        eq("45 min left", BatteryLeft.words(45), "under an hour");
        eq("", BatteryLeft.words(-1), "unknown");
        eq("Battery 82% · 45 min left", Menu.statsLine(Options.kv("battery=82 left_min=45")), "stats line: the time left after the battery");
        eq("Battery 82%", Menu.statsLine(Options.kv("battery=82 left_min=-1")), "stats line: unknown left out");
        eq("Battery 82% · 3 h 5 min left · Fan 40% · -6.8 W", Menu.statsLine(Options.kv("fan_pct=40 power_mw=-6800 battery=82 left_min=185")), "known, the battery and the time left lead the line");
        eq("Fan 40% · -6.8 W · Battery 82%", Menu.statsLine(Options.kv("fan_pct=40 power_mw=-6800 battery=82 left_min=-1")), "not known: the line as it was");
        eq("45 min left · Fan 40%", Menu.statsLine(Options.kv("fan_pct=40 left_min=45")), "no charge read: the time left alone");

        // ---- Do not disturb
        check(!Dnd.want(Dnd.OFF, true, false), "Off: never, a game in front or not");
        // (round 11) Foreground looks at the resumed packages first and tells hwd; hwd's "EVENT profile" for them comes
        // after. Each half is kept on its own: before, Foreground's half folded in Profiles.active(), still the last
        // front's, so leaving a profiled app that isn't a CATEGORY_GAME one kept Do not disturb on at Home, and coming
        // to one didn't turn it on
        Dnd.Wants w = new Dnd.Wants();
        w.front(false);                                // an emulator with a profile, not CATEGORY_GAME, resumed
        check(!w.want(Dnd.AUTO), "Auto: not yet (hwd hasn't said)");
        check(w.profile("org.ppsspp.ppsspp", false), "hwd: its profile holds");
        check(w.want(Dnd.AUTO), "Auto: on for a profiled package");
        check(!w.want(Dnd.OFF), "Off: a profile that doesn't ask leaves it off");
        check(!w.front(false), "Home resumed: no game app (no change of that half)");
        check(w.want(Dnd.AUTO), "still on until hwd says no profile holds");
        check(w.profile(null, false), "hwd: none");
        check(!w.want(Dnd.AUTO), "Auto at Home after a profiled app: off");
        w.profile("com.x", true);
        check(w.want(Dnd.OFF), "a profile that asks: on whatever the row");
        w.profile(null, true);
        check(!w.asks && !w.want(Dnd.OFF), "none holds: its ask goes with it");
        w.front(true);
        check(w.want(Dnd.AUTO) && !w.want(Dnd.OFF), "a game app: Auto on, Off off");
        // the rule's id found again when it wasn't kept (a ThorMenu that ended before writing it): never a second rule
        final Map<String, String> rules = new HashMap<>();
        rules.put("b", "condition://other/x");
        eq(null, Dnd.ours(rules), "another rule of ours isn't it");
        rules.put("a", Dnd.CONDITION);
        eq("a", Dnd.ours(rules), "the one with our condition");
        check(Dnd.want(Dnd.OFF, false, true), "a profile that asks: on, whatever the row");
        check(Dnd.want(Dnd.ON, false, false), "On: always");
        check(Dnd.want(Dnd.AUTO, true, false), "Auto with a game in front: on");
        check(!Dnd.want(Dnd.AUTO, false, false), "Auto with no game: off");
        eq(Dnd.OFF, Dnd.clamp(7), "another version's value: Off");
        eq(Dnd.AUTO, Dnd.clamp(Dnd.AUTO), "kept");

        // ---- the charge limit
        eq(0, Options.chargeLimitIndex(Options.kv("limit=0 held=0")), "no limit: Off");
        eq(1, Options.chargeLimitIndex(Options.kv("limit=80")), "80%");
        eq(3, Options.chargeLimitIndex(Options.kv("limit=95")), "a limit set elsewhere: the nearest");
        eq(2, Options.chargeLimitIndex(Options.kv("limit=84")), "84: 85");
        eq(-1, Options.chargeLimitIndex(Options.kv("held=1")), "no answer: unknown");
        eq("80%", Options.chargeLimitLabels()[1], "a limit");
        Row cl = MenuRows.chargeLimit();
        check(cl.kind == Row.CHOICE && cl.choices.length == Options.CHARGE_LIMITS.length, "the Charge limit row");

        // ---- the rows: Quick has Do not disturb and Save for this game; Device's Charge limit is Menu's to add
        final List<Row>[] rows = MenuRows.build(false, HudModel.OFF);
        Row dnd = null, save = null, charge = null;
        for (Row r : rows[MenuRows.TAB_MODE]) { if (r.key.equals("dnd")) dnd = r; if (r.key.equals(MenuRows.SAVE)) save = r; }
        for (Row r : rows[MenuRows.TAB_SETTINGS]) if (r.key.equals("chargelimit")) charge = r;
        check(dnd != null && dnd.kind == Row.CHOICE && dnd.choices.length == 3, "the Do not disturb row: Off, On, Auto");
        check(save != null && save.kind == Row.ACTION, "the Save for this game row");
        check(charge == null, "no Charge limit row until hwd says it has one");
    }

    /** round 10: the Thor menu's area of HypnOS's backup file (ThorBackup, the shared BackupFormat and Json) */
    static void backup() {
        final Map<String, Object> prefs = new HashMap<>();
        prefs.put("hud", 2);
        prefs.put("dnd_mode", 2);
        prefs.put("profile.com.x", "dim=on hud=full");
        prefs.put("own_dim", 1);              // the moment's: never in the file
        prefs.put("dnd_rule", "rule-id-123"); // the device's: never in the file
        prefs.put("profile.bad pkg", "dim=on");
        final Map<String, String> hwd = new HashMap<>();
        hwd.put("com.x", "perf=performance gpuboost=off fan=max fps=120");
        hwd.put("com.y", "active=com.y junk=1");  // nothing of a profile's: left out
        final Map<String, Object> area = ThorBackup.save(prefs, hwd, 80);
        final String text;
        try {
            text = Json.write(area);
        } catch (RuntimeException e) { check(false, "the area as JSON: " + e); return; }
        Map<String, Object> back = null;
        try { back = BackupFormat.object(Json.parse(text)); } catch (Json.Bad e) { check(false, "read back: " + e); return; }
        final Map<String, Object> bp = BackupFormat.object(back.get(ThorBackup.K_PREFS));
        eq(new java.util.TreeSet<>(Arrays.asList("dnd_mode", "hud", "profile.com.x")), new java.util.TreeSet<>(bp.keySet()), "the player's settings only");
        check(text.contains("{\n") && text.contains("\"int\": 2"), "the shared format's typed ints, indented: " + text.replace('\n', ' '));
        eq(Arrays.asList("PROFILE SET com.x fan=max fps=120 gpuboost=off perf=performance", "CHARGE LIMIT 80"),
            ThorBackup.lines(back, false, null), "restored: hwd's half and the charge limit");
        eq(Arrays.asList("PROFILE CLEAR com.old", "PROFILE SET com.x fan=max fps=120 gpuboost=off perf=performance", "CHARGE LIMIT 80"),
            ThorBackup.lines(back, true, Arrays.asList("com.old", "com.x")), "replace: a profile the file doesn't name cleared");
        // an edited file can't put a second command on hwd's line, nor a key that isn't a profile's
        final Map<String, Object> evil = new HashMap<>();
        final Map<String, Object> ep = new HashMap<>();
        ep.put("com.a\nBYPASS on", "perf=balanced");
        ep.put("com.b", "perf=balanced\nCHARGE LIMIT off");
        ep.put("com.c", "perf=balanced;reboot fan=quiet");
        ep.put("com.d", 42L);
        evil.put(ThorBackup.K_PROFILES, ep);
        evil.put(ThorBackup.K_CHARGE, 20L);
        eq(Arrays.asList("PROFILE SET com.b perf=balanced", "PROFILE SET com.c fan=quiet"), ThorBackup.lines(evil, false, null), "a damaged or hostile file: only whole words");
        final Map<String, Object> off = new HashMap<>();
        off.put(ThorBackup.K_CHARGE, 0L);
        eq(Arrays.asList("CHARGE LIMIT off"), ThorBackup.lines(off, false, null), "no limit in the file: off");
        check(ThorBackup.KEEP.test("profile.com.x") && !ThorBackup.KEEP.test("own_peak_rate") && !ThorBackup.KEEP.test("dnd_rule"), "what travels");
        final Map<String, Object> newer = new HashMap<>();
        newer.put(ThorBackup.K_VERSION, 2L);
        check(!ThorBackup.readable(newer) && ThorBackup.readable(back), "a newer area is refused, calmly");
        final Map<String, Object> noHwd = ThorBackup.save(prefs, null, -1);
        check(!noHwd.containsKey(ThorBackup.K_PROFILES) && !noHwd.containsKey(ThorBackup.K_CHARGE), "hwd didn't answer: its parts left out, the rest saved");
    }

    public static void main(String[] args) {
        androidNumbers();
        inputs();
        extraDim();
        thorKey();
        options();
        fit();
        byteCache();
        displays();
        rows();
        profiles();
        stats();
        motion();
        front();
        round10();
        backup();
        System.out.println(checks + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** a Source that only says its language (Str.change's check) and gives the English words */
    static final class HostSource implements Str.Source {
        final java.util.Locale l; final boolean rtl;
        private HostSource(java.util.Locale l, boolean rtl) { this.l = l; this.rtl = rtl; }
        static HostSource of(java.util.Locale l, boolean rtl) { return new HostSource(l, rtl); }
        @Override public String text(int id) { return "?"; }
        @Override public String plural(int id, int n) { return "?"; }
        @Override public java.util.Locale locale() { return l; }
        @Override public boolean rtl() { return rtl; }
    }
}
