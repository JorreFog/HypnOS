package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Thor menu's rows and the words in them (Menu applies them; tests/preview draws the same rows): every label,
 * help line and value from the string resources (Str), made when the menu's model is built or a value changes, and
 * made again when the configuration's language changes. Pure Java: the host tests read them in every locale.
 */
final class MenuRows {
    private MenuRows() { }

    // The tabs, by what a player comes for (docs/gaming-lineage/structure.md): Quick (TAB_MODE) is what changes in
    // the middle of a game, Apps (TAB_TASK) is what is running, Device (TAB_SETTINGS) is everything set once, in
    // groups. Stock's names were Mode, Task and Settings.
    static final int TAB_MODE = 0, TAB_TASK = 1, TAB_SETTINGS = 2;
    static final int[] TABS = { R.string.menu_tab_quick, R.string.menu_tab_apps, R.string.menu_tab_device };

    static String[] tabs() { return Str.all(TABS); }

    private static Row help(Row r, int help) { r.help = Str.t(help); return r; }
    private static Row sec(int name, Row r) { r.section = Str.t(name); return r; }

    /**
     * The rows, in the order of how often they are wanted (structure.md, "Thor menu"). Quick: the performance mode
     * first (it has the focus when the menu opens: one press changes it), then both brightnesses, the fan, the
     * volume (the Thor has volume keys, so its row is the least needed) and the screens; six fit without scrolling,
     * the recording is the seventh. Device: grouped under headings. Values unknown until Menu.bind reads them.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static List<Row>[] build(boolean deepSleep, int hudMode) {
        final List<Row>[] rows = new List[] { new ArrayList<Row>(), new ArrayList<Row>(), new ArrayList<Row>() };
        final List<Row> m = rows[TAB_MODE];
        m.add(help(Row.choice("perf", Str.t(R.string.menu_perf), Options.labels(Options.PERF), -1), R.string.menu_perf_help));
        m.add(Row.slider("top", Str.t(R.string.menu_top_brightness), -1, 0.05f));
        m.add(Row.slider("bottom", Str.t(R.string.menu_bottom_brightness), -1, 0.05f));
        m.add(help(Row.choice("fan", Str.t(R.string.menu_fan), Options.labels(Options.FAN), -1), R.string.menu_fan_help));
        m.add(Row.slider("volume", Str.t(R.string.menu_volume), -1, 0.1f));
        m.add(help(Row.choice("screen", Str.t(R.string.menu_screens), Options.screenChoices(false), 0), R.string.menu_screens_help));
        m.add(help(Row.action("record", Str.t(R.string.menu_record), Str.t(R.string.menu_record_start)), R.string.menu_record_help));
        m.add(help(Row.choice("hud", Str.t(R.string.menu_hud), Str.all(HudModel.LABELS), hudMode), R.string.menu_hud_help));
        // (round 10: Do not disturb while playing, Off / On / Auto: Dnd)
        m.add(help(Row.choice("dnd", Str.t(R.string.menu_dnd), Str.all(ExtraDim.LABELS), -1), R.string.menu_dnd_help));
        // (Android's Extra dim, and HypnOS's Auto for it: the panels' flicker at low brightness, ExtraDim)
        final Row dim = Row.choice("extradim", Str.t(R.string.menu_extra_dim), Str.all(ExtraDim.LABELS), -1);
        dim.help = Str.f(R.string.menu_extra_dim_help, Str.f(R.string.value_percent, Str.num(Options.pct(ExtraDim.AUTO_BELOW))));
        m.add(dim);
        m.add(help(Row.slider("dimlevel", Str.t(R.string.menu_extra_dim_level), -1, 0.05f), R.string.menu_extra_dim_level_help));
        // (round 10: the rows above, kept for the game in front: GameProfile, Profiles)
        m.add(help(Row.action(SAVE, Str.t(R.string.menu_save_profile), ""), R.string.menu_save_profile_help));

        final List<Row> s = rows[TAB_SETTINGS];
        s.add(sec(R.string.menu_sec_controller, help(Row.choice("pad", Str.t(R.string.menu_pad), layouts(), -1), R.string.menu_pad_help)));
        s.add(help(Row.choice("triggers", Str.t(R.string.menu_triggers), Options.labels(Options.TRIGGERS), -1), R.string.menu_triggers_help));
        s.add(help(Row.choice("autolock", Str.t(R.string.menu_autolock), Options.labels(Options.AUTO_LOCK), 0), R.string.menu_autolock_help));
        s.add(Row.choice("leds", Str.t(R.string.menu_leds), Options.labels(Options.LEDS), -1));
        s.add(Row.choice("ledlevel", Str.t(R.string.menu_led_level), Str.all(LED_LEVELS), -1));
        s.add(Row.toggle("haptics", Str.t(R.string.menu_haptics), null));
        s.add(help(Row.toggle("padlock", Str.t(R.string.menu_padlock), null), R.string.menu_padlock_help));
        // (the rest of the pad's settings are made once: HypnOS settings' Controller page, structure.md R3)
        s.add(help(Row.action("hub:controller", Str.t(R.string.menu_more_controller), Str.t(R.string.value_open)), R.string.menu_more_controller_help));
        s.add(sec(R.string.menu_sec_display, help(Row.choice("rate", Str.t(R.string.menu_rate), new String[0], -1), R.string.menu_rate_help)));
        s.add(help(Row.toggle("landscape", Str.t(R.string.menu_landscape), null), R.string.menu_landscape_help));
        s.add(sec(R.string.menu_sec_power, help(Row.toggle("bypass", Str.t(R.string.menu_bypass), null), R.string.menu_bypass_help)));
        final Row deep = help(Row.toggle("deepsleep", Str.t(R.string.menu_deep_sleep), deepSleep), R.string.menu_deep_sleep_help);
        deep.hint = Str.t(R.string.menu_deep_sleep_hint);
        s.add(deep);
        s.add(sec(R.string.menu_sec_connections, Row.toggle("wifi", Str.t(R.string.menu_wifi), null)));
        s.add(Row.toggle("bt", Str.t(R.string.menu_bluetooth), null));
        s.add(Row.choice("usb", Str.t(R.string.menu_usb), new String[] { Str.t(R.string.usb_charging), Str.t(R.string.usb_files) }, -1));
        s.add(sec(R.string.menu_sec_system, help(Row.action("clean", Str.t(R.string.menu_clean), ""), R.string.menu_clean_help)));
        s.add(help(Row.action("hub", Str.t(R.string.hub_title), Str.t(R.string.value_open)), R.string.menu_hub_help));
        s.add(help(Row.action("settings", Str.t(R.string.menu_all_settings), Str.t(R.string.value_open)), R.string.menu_all_settings_help));
        return rows;
    }

    /** the Quick tab's "Save for this game" row */
    static final String SAVE = "save";

    /** the Charge limit row (Device, Power): Menu takes it out where hwd has no charge limit (CAPS charge_limit) */
    static Row chargeLimit() {
        return help(Row.choice("chargelimit", Str.t(R.string.menu_charge_limit), Options.chargeLimitLabels(), -1), R.string.menu_charge_limit_help);
    }

    /** the Save row's value: "Saved" once the game in front has a profile, "Didn't save" after one that failed */
    static String saveValue(boolean profiled) { return profiled ? Str.t(R.string.menu_profile_saved) : ""; }
    static String saveFailed() { return Str.t(R.string.menu_profile_didnt_save); }
    /** the Save row's foot while it can save: what it keeps, for this game (its name isolated) */
    static String saveHelp(String game) { return Str.f(R.string.menu_save_profile_help_game, Str.iso(game)); }
    /** the tag beside the statistics while a game's profile holds */
    static String profileTag() { return Str.t(R.string.menu_profile_tag); }

    // ---- fail soft (Crash, Menu.start; thormenu.md "Fail soft") ---------------------------------------------------------
    /** the notice row's keys: on the Quick tab's top while ThorMenu runs in safe mode, or with a part that didn't start */
    static final String SAFE = "safe", PARTIAL = "partial";

    /**
     * The notice on top of the Quick tab, or null: safe mode (two crashes in a minute), else the start-up parts that
     * failed (Menu.part's names), by the names the player knows them by. A fact, not a control: it takes the focus
     * when the menu opens, so its sentence is at the foot, and A does nothing on it.
     */
    static Row notice(boolean safe, List<String> failed) {
        if (!safe && (failed == null || failed.isEmpty())) return null;
        final Row r = Row.action(safe ? SAFE : PARTIAL, Str.t(safe ? R.string.notice_safe : R.string.notice_partial), "");
        r.info = true;
        r.note = Str.t(safe ? R.string.notice_safe_note : R.string.notice_partial_note);
        r.help = safe ? Str.t(R.string.notice_safe_help) : Str.f(R.string.notice_partial_help, parts(failed));
        return r;
    }

    /** the parts that didn't start, by their rows' names where they have one, each named once ("Extra dim · Thor button") */
    static String parts(List<String> failed) {
        final List<String> names = new ArrayList<>();
        for (String p : failed) {
            final String n = Str.t(part(p));
            if (!names.contains(n)) names.add(n);
        }
        String line = "";
        for (String n : names) line = line.isEmpty() ? n : Str.f(R.string.list_dot, line, n);
        return line;
    }

    /** a start-up part's name (Menu.start) as a string id */
    static int part(String p) {
        switch (p) {
            case "key": case "hwd-key": return R.string.notice_part_key;
            case "hud": return R.string.menu_hud;
            case "extra-dim": return R.string.menu_extra_dim;
            case "foreground": case "profiles": return R.string.notice_part_profiles;
            case "start-settings": return R.string.notice_part_startup;
            case "hwd-events": return R.string.notice_part_hwd;
            case "screen-power": return R.string.menu_screens;
            default: return R.string.notice_part_other;
        }
    }

    /** a row safe mode leaves off (the in-game strip): dimmed, saying why */
    static void offInSafeMode(Row r) {
        r.enabled = false;
        r.off = Str.t(R.string.off_safe);
        r.offShort = Str.t(R.string.short_safe);
    }

    /** the Screen recording row's value when it can't start (Options.recordBlocked's string id) */
    static String recordBlocked(int why) { return Str.t(why); }

    /** the stick lights' brightness (Controls.setLedLevel's index) */
    static final int[] LED_LEVELS = { R.string.led_low, R.string.led_medium, R.string.led_high };

    /** the refresh rates the top panel has, as the row offers them ("120 Hz") */
    static String[] rates(int[] hz) {
        final String[] s = new String[hz.length];
        for (int i = 0; i < hz.length; i++) s[i] = Str.f(R.string.value_hz, Str.num(hz[i]));
        return s;
    }

    /** the Face buttons row's choices: the pad's layouts, without the lock (its own switch) */
    static String[] layouts() {
        final String[] s = new String[Options.PAD_LAYOUTS];
        for (int i = 0; i < s.length; i++) s[i] = Options.PAD_STYLE[i].label();
        return s;
    }

    /** the performance row's note while a profiled game is in front: the row edits that game's own profile */
    static String profiled() { return Str.t(R.string.menu_this_game_only); }

    // ---- the Apps tab --------------------------------------------------------------------------------------------------
    /** which screen a task is on, for the switcher: Options.SCREEN_* (-1: not known) */
    static String where(int kind) {
        return kind == Options.SCREEN_TOP ? Str.t(R.string.autolock_top) : kind == Options.SCREEN_BOTTOM ? Str.t(R.string.autolock_bottom)
            : kind == Options.SCREEN_EXTERNAL ? Str.t(R.string.menu_external) : "";
    }

    /** an app's row: its name, where it is (and that it is the game), X closes it (asked once) unless it is the game */
    static Row task(String label, String where, boolean playing, boolean first) {
        final String w = !playing ? where : where.isEmpty() ? Str.t(R.string.menu_playing) : Str.f(R.string.list_dot, Str.t(R.string.menu_playing), where);
        final Row r = help(Row.action("task", label, w), R.string.menu_task_help);
        r.closable = !playing;
        r.app = true;
        if (first) r.section = Str.t(R.string.menu_sec_running);
        return r;
    }

    /** the Apps tab's last row: every other app closed */
    static Row cleanAll(boolean game, boolean apps) {
        final Row r = help(Row.action("clean", Str.t(R.string.menu_clean_all), ""), game ? R.string.menu_clean_help : R.string.menu_clean_all_help);
        if (apps) r.section = Str.t(R.string.menu_sec_memory);
        return r;
    }

    /** X's question on an app's row, and the foot's sentence while it asks */
    static String askRow() { return Str.t(R.string.menu_ask_row); }
    static String askRowHelp(String app) { return Str.f(R.string.menu_ask_row_help, Str.iso(app)); }

    static String closing() { return Str.t(R.string.menu_closing); }
    static String didntClose() { return Str.t(R.string.menu_didnt_close); }
    /** Close background apps done: what it freed */
    static String freed(long mb) { return mb > 0 ? Str.f(R.string.menu_freed, Str.num(mb)) : Str.t(R.string.menu_done); }

    /** the menu's title with no game behind it */
    static String noGame() { return Str.t(R.string.menu_no_game_title); }

    /** the Screen recording row's value: Start, or the time so far and Stop ("1:05 · Stop") */
    static String record(long seconds) {
        if (seconds < 0) return Str.t(R.string.menu_record_start);
        return Str.f(R.string.menu_record_stop, Str.num(seconds / 60), Str.num2(seconds % 60));
    }

    // ---- the statistics chip ---------------------------------------------------------------------------------------
    /**
     * hypnos-hwd's STATS as the chip's line ("CPU 23% 48°C · GPU 61% · RAM 5.2/16 GB · Fan 40% · -6.8 W · Battery
     * 82%"): each number as the locale writes it, each part's words from the resources; a part the daemon didn't give
     * (or gave as no number) is left out.
     */
    static String statsLine(Map<String, String> m) {
        String line = "";
        double v;
        String cpu = null;
        if (!Double.isNaN(v = num(m.get("cpu")))) cpu = Str.f(R.string.stats_cpu, Str.num(v, 0, 1));
        if (!Double.isNaN(v = num(m.get("cpu_c")))) {
            final String t = Str.f(R.string.stats_temp, Str.num(v, 0, 1));
            cpu = cpu == null ? t : Str.f(R.string.stats_cpu_temp, cpu, t);
        }
        if (cpu != null) line = join(line, cpu);
        if (!Double.isNaN(v = num(m.get("gpu")))) line = join(line, Str.f(R.string.stats_gpu, Str.num(v, 0, 1)));
        final double used = num(m.get("mem_used_mb")), total = num(m.get("mem_total_mb")), mw = num(m.get("power_mw"));
        if (!Double.isNaN(used)) {
            final String u = Str.num(used / 1024.0, 1, 1);
            line = join(line, Double.isNaN(total) ? Str.f(R.string.stats_ram, u) : Str.f(R.string.stats_ram_of, u, Str.num(total / 1024.0, 0, 0)));
        }
        if (!Double.isNaN(v = num(m.get("fan_pct")))) line = join(line, Str.f(R.string.stats_fan, Str.num(v, 0, 1)));
        if (!Double.isNaN(mw)) line = join(line, Str.f(R.string.stats_power, signed(mw / 1000.0)));
        // (a charge outside 0-100 is no charge: Android's "not there" is Integer.MIN_VALUE)
        final String battery = !Double.isNaN(v = num(m.get("battery"))) && v >= 0 && v <= 100 ? Str.f(R.string.stats_battery, Str.num(v, 0, 1)) : "";
        // (round 10: how long the battery lasts at the current draw, BatteryLeft; Menu puts it in as left_min. Known,
        // the battery and it lead the line: how long the game can go on is what a player looks for, and a long line
        // is cut at its end)
        final double left = num(m.get("left_min"));
        if (!Double.isNaN(left) && left >= 0) return join(join(battery, BatteryLeft.words((int) left)), line);
        line = join(line, battery);
        return line;
    }

    /** a power with its sign always shown (+1.2, -6.8), one decimal, as the locale writes it */
    private static String signed(double w) {
        final java.text.DecimalFormat f = (java.text.DecimalFormat) java.text.NumberFormat.getNumberInstance(Str.locale());
        f.setMinimumFractionDigits(1);
        f.setMaximumFractionDigits(1);
        f.setPositivePrefix("+");
        return f.format(w);
    }

    private static String join(String line, String part) { return part.isEmpty() ? line : line.isEmpty() ? part : Str.f(R.string.list_dot, line, part); }

    /** a number from the daemon, or NaN (missing or not a number: left out, never a crash) */
    private static double num(String s) {
        if (s == null) return Double.NaN;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }
}
