package org.hypnos.launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * Host tests (a plain JVM, no Android) for what the bottom screen's notifications, quick settings and player decide
 * (Shade; docs/gaming-lineage/launcher.md, "Notifications, quick settings and the player"): the list's order and what
 * it leaves out, the status row's count, quiet while playing, Do Not Disturb asked for and given back without ever
 * touching a person's own, the quick settings' rows and the pad's moves through them, a slider's steps, when the
 * player shows. sh tests/java/run.sh
 */
public final class ShadeTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        notices();
        counts();
        dnd();
        layout();
        sliders();
        player();
        backup();
        System.out.println("ShadeTest: " + run + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static Shade.Notice n(String key, String pkg, String title, String text, long when) {
        Shade.Notice x = new Shade.Notice(key, pkg);
        x.title = title; x.text = text; x.when = when; x.clearable = true;
        return x;
    }

    static void notices() {
        List<Shade.Notice> all = new ArrayList<>();
        all.add(n("a", "org.example.mail", "Weekly digest", "Five new posts", 100));
        all.add(n("b", "org.example.chat", "Mia", "Raid tonight?", 300));
        all.add(n("c", "org.example.store", "Update ready", null, 200));
        all.add(n("empty", "org.example.service", null, " ", 400));
        Shade.Notice s = n("sum", "org.example.chat", "2 messages", "Mia, Sam", 350);
        s.summary = true; s.group = "g";
        all.get(1).group = "g";
        all.add(s);
        Shade.Notice lone = n("lone", "org.example.news", "Headlines", "3 stories", 50);
        lone.summary = true; lone.group = "news";
        all.add(lone);
        List<Shade.Notice> l = Shade.shown(all);
        check(l.size() == 4, "shown: the empty one and the summary of a group that is there left out (" + l + ")");
        check(l.get(0).key.equals("b") && l.get(1).key.equals("c") && l.get(2).key.equals("a") && l.get(3).key.equals("lone"), "newest first (" + l + ")");
        check(l.contains(lone), "a summary whose group isn't there is shown (it is all there is)");
        check(!l.contains(s), "a summary whose group is there: left out (the same said twice)");
        all.get(1).clearable = false;
        check(Shade.clearable(l) == 3, "Clear all takes the ones the app lets go (" + Shade.clearable(l) + ")");
        check(Shade.shown(new ArrayList<>()).isEmpty(), "none: an empty list");
        // (the list is a new one: the system's own is never sorted in place)
        check(all.get(0).key.equals("a"), "the list given is left as it was");
        TimeZone z = TimeZone.getTimeZone("UTC");
        long day = 86_400_000L, noon = 20_000 * day + day / 2;
        check(Shade.today(noon - 3_600_000L, noon, z), "an hour ago: today (a time)");
        check(!Shade.today(noon - day, noon, z), "yesterday: a date");
        check(!Shade.today(noon - 365 * day, noon, z), "a year ago on the same day number: a date");
    }

    static void counts() {
        java.util.function.LongFunction<String> num = Long::toString;
        check(Shade.badge(0, num) == null, "no notifications: no count");
        check("3".equals(Shade.badge(3, num)), "three: 3");
        check("9".equals(Shade.badge(9, num)) && "9+".equals(Shade.badge(10, num)) && "9+".equals(Shade.badge(250, num)), "past nine: 9+");
        check("٩+".equals(Shade.badge(12, x -> "٩")), "the count in the language's own digits");
        check(Shade.quiet(true, true), "quiet while playing, a game in front: quiet");
        check(!Shade.quiet(true, false) && !Shade.quiet(false, true), "no game in front, or the setting off: announced");
    }

    static void dnd() {
        int ALL = Shade.FILTER_ALL, PRI = Shade.FILTER_PRIORITY, NONE = Shade.FILTER_NONE, ALARMS = Shade.FILTER_ALARMS;
        check(Shade.dnd(true, true, ALL, false) == Shade.DND_ON, "a game comes to the front: priority only asked for");
        check(Shade.dnd(true, true, PRI, true) == Shade.DND_KEEP, "while it plays: asked once");
        check(Shade.dnd(true, false, PRI, true) == Shade.DND_OFF, "the game goes: all again (it was ours)");
        check(Shade.dnd(true, true, NONE, false) == Shade.DND_KEEP && Shade.dnd(true, true, PRI, false) == Shade.DND_KEEP,
                "a person's own Do Not Disturb (or the Thor menu's rule) on: nothing added");
        check(Shade.dnd(true, false, PRI, false) == Shade.DND_KEEP, "a person's own priority only: never taken off");
        // (round 11: the launcher's request is its own mode on Android 15+, so giving it back never touches theirs)
        check(Shade.dnd(true, false, NONE, true) == Shade.DND_OFF && Shade.dnd(true, false, ALARMS, true) == Shade.DND_OFF,
                "the person's own on top of ours: ours still given back (theirs stays: a mode of its own)");
        check(Shade.dnd(false, true, ALL, false) == Shade.DND_KEEP, "the setting off: nothing asked");
        check(Shade.dnd(false, true, PRI, true) == Shade.DND_OFF, "the setting turned off while playing: ours given back");
        check(Shade.dnd(true, true, Shade.FILTER_UNKNOWN, false) == Shade.DND_KEEP, "the filter unknown (no access): nothing asked");

        // the looks over time (ShadeLink's: a game check every 3 s, a list, the setting, the filter changed)
        List<Integer> asked = new ArrayList<>();
        // (the rule turned on is logged as PRI, off as ALL: what it puts in force)
        java.util.function.Predicate<Boolean> yes = on -> { asked.add(on ? PRI : ALL); return true; }, no = on -> { asked.add(on ? PRI : ALL); return false; };
        Shade.Dnd d = new Shade.Dnd();
        d.look(true, false, ALL, yes);
        check(asked.isEmpty() && d.looked == 0 && !d.ours, "the first look, no game: nothing asked, settled");
        d.look(true, true, ALL, no);
        check(asked.equals(List.of(PRI)) && !d.ours && d.looked == 0, "a game came, the ask refused (the listener just went): not settled");
        d.look(true, true, ALL, yes);
        check(asked.equals(List.of(PRI, PRI)) && d.ours && d.looked == 1, "the next look asks again, and it is ours");
        d.look(true, true, ALARMS, yes);
        check(asked.size() == 2, "while it plays (the person's alarms only on top): nothing asked again");
        d.look(true, false, ALARMS, no);
        check(asked.equals(List.of(PRI, PRI, ALL)) && d.ours && d.looked == 1, "the game went, giving back refused: still ours, not settled");
        d.look(true, false, ALARMS, yes);
        check(asked.equals(List.of(PRI, PRI, ALL, ALL)) && !d.ours && d.looked == 0,
                "the next look gives ours back, with the person's alarms only on top (round 10 kept ours on forever)");

        // the Thor menu's rule (its own mode, AutomaticZenRule) and this one, on together and off in either order
        asked.clear();
        Shade.Dnd e = new Shade.Dnd();
        e.look(true, true, PRI, yes);
        check(asked.isEmpty() && !e.ours, "the Thor menu's rule on first: nothing added, not ours");
        e.look(true, false, ALL, yes);
        check(asked.isEmpty() && !e.ours, "the game went (and the Thor menu's rule with it): nothing to give back");
        e.look(true, true, ALL, yes);
        check(asked.equals(List.of(PRI)) && e.ours, "this one first: ours");
        e.look(true, false, PRI, yes);
        check(asked.equals(List.of(PRI, ALL)) && !e.ours, "the game went, the Thor menu's rule still on: ours given back, its own left to it");

        Shade.Dnd f = new Shade.Dnd();
        f.ours = true;
        asked.clear();
        f.look(true, false, PRI, yes);
        check(asked.equals(List.of(ALL)) && !f.ours, "a process's first look, ours left by one that ended mid-game: given back");
    }

    static void layout() {
        int[][] l = Shade.layout(false, true, true, false);
        check(l.length == 4 && l[0].length == 4 && l[0][3] == Shade.Q_ROTATE, "a screen that turns: four switches, Auto-rotate last");
        check(l[1][0] == Shade.Q_BRIGHT && l[2][0] == Shade.Q_VOLUME && l[3][0] == Shade.Q_QUIET && l[3][1] == Shade.Q_NOTICES, "then brightness, volume, quiet and the list");
        int[][] f = Shade.layout(false, false, true, false);
        check(f[0].length == 3 && Shade.find(f, Shade.Q_ROTATE) == null, "a fixed screen: no Auto-rotate");
        int[][] s = Shade.layout(true, true, false, false);
        check(s[0].length == 1 && s[0][0] == Shade.Q_SAFE, "safe mode: Restart normally first");
        check(Shade.find(s, Shade.Q_NOTICES) == null && Shade.find(s, Shade.Q_QUIET) == null, "safe mode: no notifications, no quiet (the listener is off)");
        int[] at = Shade.find(l, Shade.Q_NOTICES);
        check(at != null && at[0] == 3 && at[1] == 1, "find: Notifications at row 3, column 1");
        check(Shade.column(l, 0, 3, 3) == 1 && Shade.column(l, 0, 0, 3) == 0 && Shade.column(l, 0, 1, 3) == 0 && Shade.column(l, 0, 2, 3) == 1,
                "from four tiles to two: the one under the same place");
        check(Shade.column(l, 3, 1, 0) == 2 || Shade.column(l, 3, 1, 0) == 3, "from two to four: under the same place");
        check(Shade.column(l, 1, 0, 3) == 0 && Shade.column(l, 2, 0, 0) == 0, "from a slider: the row's first");
        check(Shade.column(l, 1, 0, 2) == 0, "slider to slider: itself");
        for (int q = 0; q < Shade.Q_COUNT; q++) check(!(Shade.toggle(q) && Shade.slider(q)), "a setting is a switch or a slider, not both (" + q + ")");
        check(Shade.toggle(Shade.Q_QUIET) && !Shade.toggle(Shade.Q_NOTICES) && !Shade.toggle(Shade.Q_SAFE), "Quiet is a switch; the list and Restart are buttons");
        // (narrow: a large font or a long language, the switches two to a row)
        int[][] n = Shade.layout(false, true, true, true);
        check(n.length == 5 && n[0].length == 2 && n[1].length == 2 && n[1][1] == Shade.Q_ROTATE && n[2][0] == Shade.Q_BRIGHT, "narrow: the four switches two to a row");
        int[][] n3 = Shade.layout(true, false, true, true);
        check(n3[0][0] == Shade.Q_SAFE && n3[1].length == 2 && n3[2].length == 1 && n3[2][0] == Shade.Q_AIRPLANE, "narrow, three switches: two, then Airplane mode alone");
        check(Shade.column(n, 0, 1, 1) == 1 && Shade.column(n, 1, 1, 2) == 0, "narrow: down keeps the column, then to the slider");
    }

    static void sliders() {
        check(Shade.step(8, 15, 1) == 9 && Shade.step(8, 15, -1) == 7, "volume of 15: a step is one");
        check(Shade.step(128, 255, 1) == 144 && Shade.step(128, 255, -1) == 112, "brightness of 255: a sixteenth");
        check(Shade.step(250, 255, 1) == 255 && Shade.step(3, 255, -1) == 0, "never past its ends");
        check(Shade.step(5, 0, 1) == 0, "no range: 0");
        int v = 0, n = 0;
        while (v < 255 && n < 100) { v = Shade.step(v, 255, 1); n++; }
        check(n <= 17, "the whole brightness in at most 17 presses (" + n + ")");
    }

    static void backup() {
        check(Shade.backedUp("bottom.quiet") && Shade.backedUp("autostart"), "the backup keeps quiet while playing and Open at startup's choice");
        check(!Shade.backedUp("bottom.dndOurs") && !Shade.backedUp(Shade.KEY_DND_RULE) && !Shade.backedUp("autostart.boot") && !Shade.backedUp("backdrop") && !Shade.backedUp("pins"),
                "but not this boot's (Do Not Disturb ours, the boot's number) nor the top screen's");
    }

    static void player() {
        long now = 1_000_000_000L;
        check(Shade.playerShown("Song", true, 0, now), "playing: shown");
        check(Shade.playerShown("Song", false, now - 60_000L, now), "paused a minute ago: still shown");
        check(!Shade.playerShown("Song", false, now - Shade.MEDIA_KEEP_MS - 1, now), "paused long ago: gone from the row");
        check(!Shade.playerShown(null, true, 0, now) && !Shade.playerShown("  ", true, 0, now), "nothing to name: not shown");
        check(!Shade.playerShown("Song", false, 0, now), "never played: not shown");
        // (the row's timer counts from the pause: a look at minute 5 still lets it go at minute 10, not 16)
        long paused = now - 5 * 60_000L, left = Shade.playerLeaves(paused, now);
        check(Shade.playerShown("Song", false, paused, now + left - 1) && !Shade.playerShown("Song", false, paused, now + left),
                "the player leaves the row the moment its pause is long (" + left + " ms after a look 5 minutes in)");
        check(Shade.playerLeaves(now - Shade.MEDIA_KEEP_MS - 5, now) == 0, "a pause already long: at once");
    }
}
