package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.List;

/**
 * Host tests (a plain JVM, no Android, no JUnit) of the first run's state machine (FirstRun): the order of the pages,
 * Skip on every page, B back a page, what A does on each kind of row, the card's erase asked twice, the end reached
 * exactly once, and the helpers that make the lists. sh tests/firstrun-test.sh
 */
public final class FirstRunTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    /** a Host that writes down what it was asked */
    static final class Log implements FirstRun.Host {
        final List<String> calls = new ArrayList<>();
        int finishes;
        @Override public void setLocale(String tag) { calls.add("locale " + tag); }
        @Override public void localeSettings() { calls.add("localeSettings"); }
        @Override public void setWifi(boolean on) { calls.add("wifi " + on); }
        @Override public void connect(String ssid) { calls.add("connect " + ssid); }
        @Override public void wifiPanel() { calls.add("panel"); }
        @Override public void setTimeZone(String id) { calls.add("zone " + id); }
        @Override public void dateSettings() { calls.add("dateSettings"); }
        @Override public void setAutoTime(boolean on) { calls.add("autotime " + on); }
        @Override public void useCard() { calls.add("useCard"); }
        @Override public void formatCard() { calls.add("format"); }
        @Override public void guide() { calls.add("guide"); }
        @Override public void finish() { finishes++; calls.add("finish"); }
        @Override public void page(int page) { calls.add("page " + page); }
        @Override public void autoLaunch(String choice) { calls.add("autostart " + choice); }
        // (the words from the real XML, through the host stand-in: res/values, in the host's locale)
        @Override public String word(int id, Object... args) { return android.content.res.Resources.HOST.getString(id, args); }
        String last() { return calls.get(calls.size() - 1); }
        boolean has(String s) { return calls.contains(s); }
    }

    static FirstRun filled(Log h) {
        FirstRun m = new FirstRun(h);
        m.locales(new String[] { "de-DE", "en-US", "fr-FR" }, new String[] { "Deutsch (Deutschland)", "English (United States)", "Français (France)" }, "en-US");
        m.zones(new String[] { "America/New_York", "Europe/London", "Europe/Berlin" },
            new String[] { "New York  ·  GMT-5", "London  ·  GMT+0", "Berlin  ·  GMT+1" }, "Europe/London");
        m.autoTime(true);
        return m;
    }

    public static void main(String[] a) {
        order();
        skipAndBack();
        language();
        wifi();
        zone();
        storage();
        done();
        autostart();
        helpers();
        restored();
        watched();
        System.out.println("FirstRun: " + run + " checks, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void order() {
        Log h = new Log();
        FirstRun m = filled(h);
        check(m.page() == FirstRun.LANGUAGE && m.title().equals("Language"), "starts on the language page");
        check(h.has("page 0"), "the host is told the first page");
        String[] want = { "Language", "Wi-Fi", "Time zone", "Games storage", "You're set" };
        for (int i = 0; i < want.length; i++) {
            check(m.title().equals(want[i]), "page " + i + " is " + want[i]);
            check(!m.skipLabel().isEmpty(), "page " + i + " has Skip");
            check(m.rows() > 0 && m.focus() >= 0 && m.focus() < m.rows(), "page " + i + " has rows and a focus");
            check(!m.body().isEmpty(), "page " + i + " says what it is for");
            if (i < want.length - 1) m.skip();
        }
        check(h.finishes == 0, "skipping to the last page does not end it");
        check(m.skipLabel().equals("Finish"), "the last page's Skip reads Finish");
        m.skip();
        check(h.finishes == 1 && m.finished(), "Skip on the last page ends it");
        m.skip(); m.press(); m.back(); m.move(1); m.tap(0);
        check(h.finishes == 1, "ended once, and nothing acts after the end");
        check(!h.has("locale en-US") && !h.calls.toString().contains("zone ") && !h.has("format") && !h.has("useCard"),
            "skipping every page changes nothing");
        FirstRun late = new FirstRun(new Log(), 3);
        check(late.page() == FirstRun.STORAGE, "made again on the page it was on");
        check(new FirstRun(new Log(), 99).page() == FirstRun.DONE && new FirstRun(new Log(), -4).page() == 0, "a page out of range is clamped");
    }

    static void skipAndBack() {
        Log h = new Log();
        FirstRun m = filled(h);
        check(!m.back() && m.page() == 0, "B on the first page does nothing");
        m.skip(); m.skip();
        check(m.page() == FirstRun.TIMEZONE && m.direction == 1, "two skips: the third page, moving on");
        check(m.back() && m.page() == FirstRun.WIFI && m.direction == -1, "B goes back a page");
        check(h.last().equals("page 1"), "the host is told the page");
        check(m.back() && m.page() == FirstRun.LANGUAGE && !m.back(), "back to the first page and no further");
        int v = m.version;
        m.skip();
        check(m.version > v, "a page change raises the version");
    }

    static void language() {
        Log h = new Log();
        FirstRun m = filled(h);
        check(m.rows() == 3 && m.focus() == 1 && m.row(1).checked && !m.row(0).checked, "the current language is ticked and has the focus");
        check(m.move(-1) && m.focus() == 0 && !m.move(-1), "up to the first row and no further");
        check(m.press() && h.has("locale de-DE") && m.page() == FirstRun.WIFI, "A sets the language and goes on");
        m.back();
        check(m.row(0).checked && !m.row(1).checked && m.focus() == 0, "back on the page the new language is ticked");
        check(m.move(99) && m.focus() == 2 && !m.move(1), "a screenful down stops at the last row");
        // without the helper: no list, a row that opens Settings
        Log h2 = new Log();
        FirstRun n = new FirstRun(h2);
        check(n.rows() == 1 && n.row(0).kind == FirstRun.ACTION, "no languages listed: one row");
        check(n.press() && h2.has("localeSettings") && n.page() == FirstRun.LANGUAGE, "it opens Settings' language screen and stays");
        n.locales(new String[] { "en-US" }, new String[] { "English" }, "en-GB,de-DE");
        check(n.rows() == 1 && n.row(0).kind == FirstRun.PICK && !n.row(0).checked, "en-US is not en-GB");
        n.locales(new String[] { "en-GB", "de" }, new String[] { "English", "Deutsch" }, "en-GB,de-DE");
        check(n.row(0).checked && !n.row(1).checked && n.focus() == 0, "the first of the system's languages is the current one");
    }

    static void wifi() {
        Log h = new Log();
        FirstRun m = filled(h);
        m.skip();
        check(m.rows() == 1 && m.row(0).kind == FirstRun.TOGGLE && !m.row(0).enabled, "Wi-Fi not known yet: the switch is dimmed");
        check(!m.press(), "a dimmed row does nothing");
        m.wifi(false, "");
        check(m.row(0).enabled && !m.row(0).checked && m.row(0).value.equals("Off") && m.rows() == 1, "off: only the switch");
        check(m.press() && h.has("wifi true") && m.row(0).checked, "A turns Wi-Fi on");
        check(m.focus() == 0, "the focus stays on the switch");
        check(m.rows() == 2 && m.row(1).label.equals("Other network"), "on with nothing scanned: the switch and Other network");
        m.networks(new String[] { "Banana", "Cafe", "Office" }, new String[] { "psk", "open", "eap" }, new int[] { 4, 3, 1 });
        check(m.rows() == 5 && m.row(1).label.equals("Banana") && m.row(1).value.equals("Password") && m.row(2).value.equals("Open")
            && m.row(1).level == 4, "the networks as scanned, with what each needs");
        check(!m.done() && m.skipLabel().equals("Skip"), "not connected: Skip");
        m.tap(1);
        check(h.last().equals("panel") && m.page() == FirstRun.WIFI, "a network with a password opens the system's panel");
        m.tap(2);
        check(h.has("connect Cafe") && m.row(2).busy && m.row(2).value.equals("Connecting"), "an open network is joined directly");
        check(!m.press(), "a busy row does nothing more");
        // a join that fails: the Host says so, the row says it and A tries again
        m.wifi(true, "");
        check(m.row(2).busy, "on, nothing joined yet: still joining");
        m.joinFailed("Cafe");
        check(!m.row(2).busy && m.row(2).failed && m.row(2).value.equals("Couldn't connect") && m.connecting().isEmpty(),
            "a failed join: the row stops working and says it could not connect");
        check(m.focus() == 2, "the focus stays on the failed network");
        h.calls.clear();
        check(m.press() && h.has("connect Cafe") && m.row(2).busy && !m.row(2).failed, "A on a failed network tries again");
        // a join that never answers: failed after JOIN_TIMEOUT_MS of the Host's clock
        m.tick(1_000);
        m.tick(1_000 + FirstRun.JOIN_TIMEOUT_MS - 1);
        check(m.row(2).busy, "joining, before the time is up");
        m.tick(1_000 + FirstRun.JOIN_TIMEOUT_MS);
        check(!m.row(2).busy && m.row(2).failed && m.press(), "no answer in time: failed, and A tries again");
        check(m.row(2).busy, "tried again");
        m.joinFailed("Elsewhere");
        check(m.row(2).busy, "a failure for another network changes nothing");
        m.wifi(true, "Cafe");
        check(m.row(1).label.equals("Cafe") && m.row(1).checked && m.row(1).value.equals("Connected") && !m.row(1).busy, "connected: first, ticked");
        check(m.focus() == 1, "the focus follows the network it was on");
        check(m.done() && m.skipLabel().equals("Next"), "connected: Skip reads Next");
        int v = m.version;
        m.wifi(true, "Cafe");
        m.networks(new String[] { "Banana", "Cafe", "Office" }, new String[] { "psk", "open", "eap" }, new int[] { 4, 3, 1 });
        check(m.version == v, "the same report again rebuilds nothing");
        check(m.press() && m.page() == FirstRun.TIMEZONE, "A on the connected network goes on");
        m.back();
        m.wifi(true, "Hidden");
        check(m.row(1).label.equals("Hidden") && m.row(1).checked, "a joined network that was not scanned is still shown");
        String[] many = new String[40], sec = new String[40];
        int[] lv = new int[40];
        for (int i = 0; i < 40; i++) { many[i] = "n" + i; sec[i] = "psk"; lv[i] = 2; }
        m.networks(many, sec, lv);
        check(m.rows() <= FirstRun.MAX_NETWORKS + 4 && m.row(m.rows() - 1).label.equals("Other network"), "a long scan is cut; Other network stays last");
        m.tap(0);
        check(h.last().startsWith("page") || h.has("wifi false"), "the switch turns Wi-Fi off");
        check(m.rows() == 1 && !m.done(), "off again: the list goes, and so does Next");
    }

    /**
     * The process killed in the background and started again (FirstRunActivity.onSaveInstanceState): the page and each
     * page's focused row come back by what the row is, even when its rows come later and in another order; the erase
     * question does not come back.
     */
    static void restored() {
        Log h = new Log();
        FirstRun m = filled(h);
        m.move(2);	// (the language page: Français)
        m.skip();
        m.wifi(true, "");
        m.networks(new String[] { "Banana", "Cafe", "Office" }, new String[] { "psk", "open", "eap" }, new int[] { 4, 3, 1 });
        m.move(2 - m.focus());	// (Cafe: the switch, Banana, Cafe)
        check(m.row(m.focus()).label.equals("Cafe"), "restore: the focus on Cafe before");
        int page = m.page();
        int[] ids = m.focusIds();
        String[] args = m.focusArgs();
        // a fresh model from the bundle, its rows not come yet
        Log h2 = new Log();
        FirstRun r = new FirstRun(h2, page);
        r.restoreFocus(ids, args);
        check(r.page() == FirstRun.WIFI && h2.has("page " + FirstRun.WIFI), "restore: the Wi-Fi page again, the Host told");
        r.wifi(true, "");
        // the scan comes back in another order: the focus finds Cafe by its name
        r.networks(new String[] { "Office", "Banana", "Cafe" }, new String[] { "eap", "psk", "open" }, new int[] { 3, 3, 2 });
        check(r.row(r.focus()).label.equals("Cafe"), "restore: the focus back on Cafe after a scan in another order");
        r.locales(new String[] { "de-DE", "en-US", "fr-FR" }, new String[] { "Deutsch (Deutschland)", "English (United States)", "Français (France)" }, "en-US");
        r.back();
        check(r.page() == FirstRun.LANGUAGE && r.row(r.focus()).label.startsWith("Fran"), "restore: the language page's focus kept too (Français)");
        // the storage page with the erase asked: the question is not brought back
        Log h3 = new Log();
        FirstRun s = filled(h3);
        s.skip(); s.skip(); s.skip();
        s.card(FirstRun.CARD_UNREADABLE, "Card", "64 GB", "", true);
        for (int i = 0; i < s.rows(); i++) if (s.row(i).kind == FirstRun.DANGER) { s.tap(i); break; }
        check(s.asking(), "restore: the erase asked before");
        FirstRun s2 = new FirstRun(new Log(), s.page());
        s2.restoreFocus(s.focusIds(), s.focusArgs());
        s2.card(FirstRun.CARD_UNREADABLE, "Card", "64 GB", "", true);
        check(s2.page() == FirstRun.STORAGE && !s2.asking(), "restore: the storage page, the erase not asked (two presses away again)");
        check(s2.row(s2.focus()).kind == FirstRun.DANGER, "restore: the focus back on the erase row itself");
        // a saved state's size: a few numbers and words
        check(ids.length == args.length && ids.length <= 8, "restore: the saved rows are one per page");
    }

    /** what the pages listen to (FirstRunWatch): only their page's, only while in front, all let go at the end */
    static void watched() {
        final int[] held = new int[3];
        final int[] turns = new int[1];
        final boolean[] twice = new boolean[1];
        FirstRunWatch w = new FirstRunWatch(new FirstRunWatch.Sink() {
            void one(int i, boolean on) { turns[0]++; if ((held[i] == 1) == on) twice[0] = true; held[i] = on ? 1 : 0; }
            @Override public void wifi(boolean on) { one(0, on); }
            @Override public void storage(boolean on) { one(1, on); }
            @Override public void scans(boolean on) { one(2, on); }
        });
        w.set(FirstRun.LANGUAGE, true, false, false);
        check(w.held() == 0 && turns[0] == 0, "watch: the language page listens to nothing");
        w.set(FirstRun.WIFI, true, false, false);
        check(held[0] == 1 && held[2] == 0, "watch: the Wi-Fi page hears Wi-Fi; off: no scans");
        w.set(FirstRun.WIFI, true, false, true);
        check(held[2] == 1, "watch: Wi-Fi on: the networks asked for every " + FirstRunWatch.SCAN_MS + " ms");
        w.set(FirstRun.WIFI, false, false, true);
        check(w.held() == 0 && held[0] + held[1] + held[2] == 0, "watch: paused (another screen in front): everything let go");
        w.set(FirstRun.WIFI, true, false, true);
        w.set(FirstRun.STORAGE, true, false, true);
        check(held[0] == 0 && held[2] == 0 && held[1] == 1, "watch: the storage page hears the volumes only (no timer at all)");
        w.set(FirstRun.TIMEZONE, true, false, true);
        check(w.held() == 0, "watch: the time zone page listens to nothing");
        w.set(FirstRun.STORAGE, true, false, false);
        w.set(FirstRun.STORAGE, true, true, false);
        check(w.held() == 0, "watch: finished: everything let go");
        w.set(FirstRun.WIFI, true, false, true);
        w.stop();
        check(w.held() == 0 && held[0] + held[1] + held[2] == 0, "watch: destroyed: nothing left registered");
        check(!twice[0], "watch: nothing registered twice or let go twice");
        // a long walk back and forth, paused and resumed: always balanced
        java.util.Random rnd = new java.util.Random(5);
        for (int i = 0; i < 2000; i++) w.set(rnd.nextInt(5), rnd.nextBoolean(), rnd.nextInt(8) == 0, rnd.nextBoolean());
        w.stop();
        check(!twice[0] && held[0] + held[1] + held[2] == 0, "watch: 2000 random changes, then destroyed: balanced, nothing left (" + turns[0] + " turns)");
    }

    static void zone() {
        Log h = new Log();
        FirstRun m = filled(h);
        m.skip(); m.skip();
        check(m.rows() == 4 && m.row(0).kind == FirstRun.TOGGLE && m.row(0).checked, "network time first, on");
        check(m.focus() == 2 && m.row(2).checked && m.row(2).label.startsWith("London"), "the current zone is ticked and has the focus");
        m.tap(0);
        check(h.has("autotime false") && !m.row(0).checked && m.page() == FirstRun.TIMEZONE, "the switch flips and the page stays");
        m.tap(3);
        check(h.has("zone Europe/Berlin") && m.page() == FirstRun.STORAGE, "A sets the zone and goes on");
        // back and on again: the focus is where it was, by what the row is (not by the other page's rows)
        m.back();
        m.move(-1);
        check(m.page() == FirstRun.TIMEZONE && m.row(m.focus()).label.startsWith("London"), "back: the zone page, moved up to London");
        m.skip();
        m.back();
        check(m.row(m.focus()).label.startsWith("London"), "on a page and back: the focus is still on London");
        m.back();
        m.skip();
        check(m.page() == FirstRun.TIMEZONE && m.row(m.focus()).label.startsWith("London"), "back a page and Next: still London");
        Log h2 = new Log();
        FirstRun n = new FirstRun(h2, FirstRun.TIMEZONE);
        check(n.rows() == 1 && n.press() && h2.has("dateSettings"), "no zones listed: a row that opens Settings' date screen");
    }

    static void storage() {
        Log h = new Log();
        FirstRun m = filled(h);
        m.skip(); m.skip(); m.skip();
        check(m.page() == FirstRun.STORAGE && m.row(0).busy && m.focus() == 1, "checking: an indicator, the focus on the way on");
        m.card(FirstRun.CARD_NONE, "the card", "", "", false);
        check(m.rows() == 1 && m.body().startsWith("No card") && !m.done(), "no card: said so, one row");
        m.card(FirstRun.CARD_PLAIN, "SanDisk SD card", "128 GB", "", false);
        check(m.rows() == 2 && plain(m.row(0).label).equals("Use SanDisk SD card for games") && m.row(0).value.equals("128 GB") && m.focus() == 0,
            "a card without a games folder: offered, with its name and size");
        check(m.press() && h.has("useCard") && m.page() == FirstRun.STORAGE, "A makes the folder; the page waits for it");
        m.card(FirstRun.CARD_READY, "SanDisk SD card", "128 GB", "SanDisk SD card > roms", false);
        check(m.done() && m.skipLabel().equals("Next") && m.body().contains("SanDisk SD card > roms"), "ready: where the games go is said");
        check(m.row(0).kind == FirstRun.INFO && m.focus() == 1 && !m.move(-1), "the card's own row only informs: the focus stays off it");
        // an unreadable card: erase asks twice
        m.card(FirstRun.CARD_UNREADABLE, "SD card", "64 GB", "", true);
        check(m.row(0).kind == FirstRun.DANGER && m.focus() == 1, "unreadable: erase is offered, the focus on the safe row");
        m.move(-1);
        check(m.press() && !h.has("format") && m.row(0).label.startsWith("Press A again"), "the first A only asks");
        check(m.back() && m.page() == FirstRun.STORAGE && m.row(0).label.startsWith("Erase and format"), "B takes the question back, not the page");
        m.press();
        m.move(1);
        check(m.row(0).label.startsWith("Erase and format"), "moving off the row takes the question back");
        m.move(-1);
        m.press();
        m.skip();
        m.back();
        check(m.row(0).label.startsWith("Erase and format") && !h.has("format"), "leaving the page takes the question back");
        m.tap(0); m.tap(0);
        check(h.has("format") && m.row(0).busy, "the second A erases; the page shows it working");
        int n = 0;
        for (String c : h.calls) if (c.equals("format")) n++;
        m.press();
        check(n == 1, "erased once");
        m.card(FirstRun.CARD_UNREADABLE, "SD card", "64 GB", "", false);
        check(!m.row(0).enabled && m.focus() == 1 && !m.tap(0), "where formatting is not possible the row is dimmed and says where to go");
        m.tap(1);
        check(m.page() == FirstRun.DONE, "the internal storage is always a way on");
    }

    static void done() {
        Log h = new Log();
        FirstRun m = new FirstRun(h, FirstRun.DONE);
        check(m.rows() == 1 && m.row(0).label.equals("Start playing"), "no guide installed: only Start playing");
        m.guideAvailable(true);
        check(m.rows() == 2 && m.row(0).label.equals("Show the button guide") && m.focus() == 1,
            "with a guide: its row first, the focus on Start playing");
        m.move(-1);
        m.press();
        check(h.finishes == 1 && h.has("guide") && h.calls.indexOf("finish") < h.calls.indexOf("guide"), "the guide: the first run ends, then the guide opens");
        Log h2 = new Log();
        FirstRun n = new FirstRun(h2, FirstRun.DONE);
        n.press();
        check(h2.finishes == 1 && !h2.has("guide"), "Start playing ends it");
        Log h3 = new Log();
        FirstRun b = new FirstRun(h3, FirstRun.DONE);
        check(b.back() && b.page() == FirstRun.STORAGE && h3.finishes == 0, "B on the last page goes back, it does not end");
    }

    /**
     * Open at startup on the last page (parity row apps.auto_launch): optional, off by default, a row that opens a list
     * (Nothing, then the apps), A picks one and the row says it, B takes the list back with nothing changed, Skip and
     * Start playing end the pages as ever, never choosing anything by themselves.
     */
    static void autostart() {
        String player = "app:org.example.player/org.example.player.Main", emu = "app:org.example.emu/org.example.emu.Main";
        Log h = new Log();
        FirstRun m = new FirstRun(h, FirstRun.DONE);
        m.guideAvailable(true);
        check(m.rows() == 2, "nothing to open listed: no Open at startup row");
        m.startups(new String[] { player, emu }, new String[] { "Player", "Emu Station" }, null);
        check(m.rows() == 3 && m.row(0).label.equals("Open at startup") && m.row(0).value.equals("Off") && m.row(0).kind == FirstRun.ACTION,
            "the apps listed: Open at startup first, Off (" + m.row(0).value + ")");
        check(m.row(m.focus()).label.equals("Start playing"), "the focus still on Start playing (the row is optional)");
        m.move(-2);
        check(m.press() && m.asking() && m.title().equals("Open at startup") && m.body().contains("Hold B"),
            "A on it: its list, its own title and what it does (" + m.body() + ")");
        check(m.rows() == 3 && m.row(0).label.equals("Nothing: stay on Home") && m.row(0).checked && m.row(1).label.equals("Player")
            && m.row(2).label.equals("Emu Station") && m.focus() == 0, "the list: Nothing (ticked, the focus on it), then the apps");
        check(!h.calls.toString().contains("autostart"), "opening the list changes nothing");
        m.move(2);
        m.press();
        check(h.last().equals("autostart " + emu) && !m.asking() && m.autoChoice().equals(emu), "A on an app: chosen, the list closed");
        check(m.rows() == 3 && m.row(0).value.equals("Emu Station") && m.focus() == 0, "the row says it, the focus back on it");
        m.press();
        check(m.row(2).checked && m.focus() == 2, "the list again: the one chosen ticked, the focus on it");
        int n = h.calls.size();
        check(m.back() && !m.asking() && m.page() == FirstRun.DONE && h.calls.size() == n && m.row(0).value.equals("Emu Station") && m.focus() == 0,
            "B takes the list back: nothing changed, still the last page");
        m.press();
        m.move(-5);
        m.press();
        check(h.last().equals("autostart null") && m.row(0).value.equals("Off"), "Nothing picked: none opens at startup (null), the row Off");
        m.press();
        m.skip();
        check(h.finishes == 1 && !h.calls.toString().contains("autostart " + player), "Skip with the list open ends the pages, choosing nothing");
        Log h2 = new Log();
        FirstRun k = new FirstRun(h2, FirstRun.STORAGE);
        k.startups(new String[] { player }, new String[] { "Player" }, player);
        k.skip();
        check(k.page() == FirstRun.DONE && k.row(0).value.equals("Player") && !k.asking(), "a choice made before: the row says it");
        k.move(-1); k.move(-1);
        k.press();
        check(k.back() && k.page() == FirstRun.DONE && !k.asking() && k.back() && k.page() == FirstRun.STORAGE, "B on the page (the list closed): the page before");
        check(!h2.calls.toString().contains("autostart"), "nothing chosen by moving through");
    }

    static final String GMT = "GMT%1$s";

    /** a label without the isolates around the names in it (they are invisible: a card's name keeps its direction) */
    static String plain(String s) { return s.replace("\u2068", "").replace("\u2069", ""); }

    static void helpers() {
        check(FirstRun.zoneLabel("Europe/Berlin", 60, GMT).equals("Berlin  ·  GMT+1"), "zone label");
        check(FirstRun.zoneLabel("America/Argentina/Buenos_Aires", -180, GMT).equals("Buenos Aires  ·  GMT-3"), "zone label: nested, underscores");
        check(FirstRun.zoneLabel("Asia/Kolkata", 330, GMT).equals("Kolkata  ·  GMT+5:30"), "zone label: half hours");
        check(FirstRun.zoneLabel("Asia/Kathmandu", 345, GMT).equals("Kathmandu  ·  GMT+5:45") && FirstRun.zoneLabel("Europe/London", 0, GMT).equals("London  ·  GMT+0"), "zone label: quarter hours, zero");
        check(FirstRun.zoneLabel("Pacific/Marquesas", -570, GMT).equals("Marquesas  ·  GMT-9:30"), "zone label: negative half hours");
        check(FirstRun.zoneListed("Europe/Berlin") && FirstRun.zoneListed("Pacific/Auckland"), "places are listed");
        check(!FirstRun.zoneListed("UTC") && !FirstRun.zoneListed("Etc/GMT+5") && !FirstRun.zoneListed("US/Pacific") && !FirstRun.zoneListed("SystemV/EST5"), "aliases and bare offsets are not");
        check(FirstRun.sameLanguage("de-DE", "de-DE") && FirstRun.sameLanguage("de", "de-DE") && FirstRun.sameLanguage("sr-Latn-RS", "sr-RS"), "same language");
        check(!FirstRun.sameLanguage("en-US", "en-GB") && !FirstRun.sameLanguage("de-DE", "fr-FR") && !FirstRun.sameLanguage("", "de") && !FirstRun.sameLanguage(null, "de"), "different languages");
        check(FirstRun.size(128_000_000_000L, "%1$s GB", "%1$s MB").equals("128 GB") && FirstRun.size(512_000_000L, "%1$s GB", "%1$s MB").equals("512 MB")
            && FirstRun.size(0, "%1$s GB", "%1$s MB").isEmpty(), "sizes");
        check(FirstRun.shouldOffer(false, 0) && FirstRun.shouldOffer(false, FirstRun.MAX_OFFERS - 1), "offered until finished");
        check(!FirstRun.shouldOffer(true, 0) && !FirstRun.shouldOffer(false, FirstRun.MAX_OFFERS), "never after it was finished, nor a fourth time unfinished");
    }
}
