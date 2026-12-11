package org.hypnos.thormenu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * HypnOS settings (docs/gaming-lineage/settings.md; structure.md's roadmap R2, R3 and R5): the one place for HypnOS's
 * own options, on the bottom screen, drawn by MenuView. Two levels and never three: the hub is a list of pages, each
 * with a value at its right; A opens a page, which is the same kind of list; B goes back, and from the hub closes.
 *
 * This class is the model: the pages' rows from a State, where the focus is, and what each change sends. It is pure
 * Java (no android.* types): the device's side is behind Port (HubActivity) and the view behind Screen (MenuView), so
 * the host tests drive the whole thing: the protocol lines sent, the remap flow, the navigation.
 *
 * Every row is backed by something that exists: hypnos-hwd's PAD commands (PROTOCOL.md), the launcher's library and
 * launch table (its HubBridge provider), persist.hypnos.navbar, the build's properties. A value with no backend has
 * no row (the tabs' order, hidden systems, what the TV shows: structure.md R2 lists them; none has a setting yet).
 */
final class HubModel {
    static final int TITLE = R.string.hub_title;
    static final int HUB = -1, LIBRARY = 0, EMULATORS = 1, CONTROLLER = 2, PROFILES = 3, SCREENS = 4, UPDATES = 5, HELP = 6, ABOUT = 7;
    static final int[] PAGES = { R.string.hub_library, R.string.hub_emulators, R.string.hub_controller, R.string.hub_profiles,
        R.string.hub_screens, R.string.hub_updates, R.string.hub_help, R.string.hub_about };
    /** the pages' keys: a hub row's key, and what the intent's "page" extra names */
    static final String[] KEYS = { "library", "emulators", "controller", "profiles", "screens", "updates", "help", "about" };
    private static final int[] PAGE_HELP = {
        R.string.hub_library_help, R.string.hub_emulators_help, R.string.hub_controller_help, R.string.hub_profiles_help,
        R.string.hub_screens_help, R.string.hub_updates_help, R.string.hub_help_help, R.string.hub_about_help,
    };
    private static final int[] PAGE_CHIP = {
        R.string.hub_library_chip, R.string.hub_emulators_chip, R.string.hub_controller_chip, R.string.hub_profiles_chip,
        R.string.hub_screens_chip, 0, 0, 0,
    };

    // the bar
    static final int[] FOOTER = { R.string.hub_back, R.string.hub_android_settings };
    static final int[] FOOTER_KEY = { R.string.btn_b, 0 };
    static final int[] FOOTER_HELP = { R.string.hub_back_help, R.string.hub_android_settings_help };
    static final int BACK = 0, ANDROID_SETTINGS = 1;

    static final int OFF_LAUNCHER = R.string.hub_off_launcher, SHORT_LAUNCHER = R.string.hub_short_launcher;
    /** the launcher's bridge's backup calls (its HubBridge: "backup", "restore merge"; docs/gaming-lineage/backup.md) */
    static final String BACKUP = "backup", RESTORE = "restore", RESTORE_MERGE = "merge";	// (not shown: a provider's method names)
    static final int ASK_RESET = R.string.hub_ask_reset, ASK_RESET_HELP = R.string.hub_ask_reset_help;
    static final int ASK_DELETE = R.string.prof_ask_delete;

    /** the bar's words, keys and sentences in the configuration's language (MenuView.setHub) */
    static String[] footer() { return Str.all(FOOTER); }
    static String[] footerKeys() { return new String[] { Str.t(FOOTER_KEY[0]), "" }; }
    static String[] footerHelp() { return Str.all(FOOTER_HELP); }
    static String page(int i) { return Str.t(PAGES[i]); }

    private static Options.Choice c(int label, String value) { return new Options.Choice(label, value, false); }

    /** what the back buttons can be, in words, and hypnos-hwd's word for each (PAD M1|M2 <function>) */
    static final Options.Choice[] BACK_FN = {
        c(R.string.back_nothing, "none"), c(R.string.btn_a, "a"), c(R.string.btn_b, "b"),
        c(R.string.btn_x, "x"), c(R.string.btn_y, "y"), c(R.string.btn_l1, "l1"), c(R.string.btn_r1, "r1"),
        c(R.string.btn_l2, "l2"), c(R.string.btn_r2, "r2"), c(R.string.btn_l3, "l3"), c(R.string.btn_r3, "r3"),
        c(R.string.btn_start, "start"), c(R.string.btn_select, "select"), c(R.string.btn_home, "home"),
        c(R.string.back_screenshot, "screenshot"), c(R.string.back_volume_up, "volume_up"),
        c(R.string.back_volume_down, "volume_down"), c(R.string.back_brightness_up, "brightness_up"),
        c(R.string.back_brightness_down, "brightness_down"),
    };
    static final Options.Choice[] DPAD = {
        c(R.string.dpad_normal, "none"), c(R.string.dpad_swapped, "swap"),
        c(R.string.dpad_to_stick, "to_stick"), c(R.string.dpad_from_stick, "from_stick"),
    };
    /** PAD THRESHOLD's names and the values the driver holds for them (AynParts' 63, 127, 189, 230) */
    static final Options.Choice[] THRESHOLD = {
        c(R.string.threshold_quarter, "quarter"), c(R.string.threshold_half, "half"),
        c(R.string.threshold_three_quarters, "three_quarters"), c(R.string.threshold_full, "full"),
    };
    private static final int[] THRESHOLD_AT = { 63, 127, 189, 230 };
    /** mouse mode's shortcut: the buttons held together (Linux codes, mouse_combo=) */
    static final Options.Choice[] COMBO = {
        c(R.string.combo_select_r3, "314,318"), c(R.string.combo_l3_r3, "317,318"),
        c(R.string.combo_select_l3, "314,317"),
    };
    static final int HOME_GUARD_MS = 300;
    // the sliders' ranges, in hypnos-hwd's units
    static final int DEADZONE_MAX = 50, CURVE_MIN = 50, CURVE_MAX = 300, SPEED_MIN = 400, SPEED_MAX = 2400;

    /** everything the pages show, read in one go on the worker (HubActivity.load); a host test fills it by hand */
    static final class State {
        /** hypnos-hwd: CAPS' words ("" when it didn't answer), PAD's and PAD REMAP's key=value words */
        String caps = "";
        Map<String, String> pad = Collections.emptyMap(), remap = Collections.emptyMap();
        /** the launcher's bridge answered */
        boolean launcher;
        String roms = "";
        int games = -1, systems, noCover = -1;
        boolean backdrop = true;
        /** a system that has an entry in the launch table: its name, its emulator's name, and EMU_* */
        String[] emuSystem = new String[0], emuApp = new String[0];
        int[] emuState = new int[0];
        /** persist.hypnos.navbar: shown or hidden, or null when it can't be read */
        Boolean navbar;
        /** the screens now: their names ("Top screen") and what they are ("1920 x 1080 · 120 Hz"), in words already */
        String[] display = new String[0], displayInfo = new String[0];
        String version = "", edition = "", android = "", device = "", padFirmware = "";
        /** LineageOS's Updater is in the image (the build set HYPNOS_OTA_URI) */
        boolean updater;
        String storage = "", card = "", memory = "";
        /** the per-game profiles (round 10: the Game profiles page), by the games' names; null: hwd didn't answer */
        List<Prof> profiles;
        /** the top screen's refresh rates (Hz), for a profile's Frame rate row */
        int[] rates = new int[0];
    }

    /** one game's profile: its package, its name, hwd's half (PROFILE GET's keys) and ThorMenu's (GameProfile) */
    static final class Prof {
        final String pkg, label;
        final Map<String, String> hwd, menu;
        Prof(String pkg, String label, Map<String, String> hwd, Map<String, String> menu) {
            this.pkg = pkg; this.label = label; this.hwd = hwd; this.menu = menu;
        }
    }
    static final int EMU_NONE = 0, EMU_MISSING = 1, EMU_INSTALLED = 2;

    /** the device's side (HubActivity; the tests' fake) */
    interface Port {
        /** (worker) one line to hypnos-hwd: its payload, or null when it failed */
        String hwd(String line);
        /** (worker) the launcher's bridge: "rescan", "backdrop" on|off */
        boolean launcher(String method, String arg);
        /** (worker) persist.hypnos.navbar */
        boolean navbar(boolean shown);
        /** (worker) everything read again */
        State load();
        /** run job on the worker thread after delay ms; a job with a token replaces a waiting one with the same token */
        void worker(Object token, Runnable job, long delayMs);
        /** run job on a thread of its own: a call that waits on another app (the launcher's Back up and Restore, up to
         *  30 s, which call back into this process), never on the worker the Thor menu's profiles and keys run on */
        void slow(Runnable job);
        void ui(Runnable r);
        /** UI-thread timers */
        void later(Runnable r, long ms);
        void cancel(Runnable r);
        long now();
        /** Android's Settings ("settings") or the updater ("updater"), on this screen */
        void open(String what);
        /** close HypnOS settings */
        void leave();
        /** (worker) a profile's keys of ThorMenu's half changed (a null value: taken out), applied if it is in front */
        default boolean profileKeys(String pkg, Map<String, String> changes) { return false; }
        /** (worker) a profile deleted, both halves */
        default boolean deleteProfile(String pkg) { return false; }
    }

    /** the view (MenuView) */
    interface Screen {
        void page(String[] tabs, List<Row>[] rows, int tab, int sel, int dir);
        void title(String s);
        void chip(String s);
        void art(int mode, Guide.Label[] labels);
        void lit(int mask);
        void redraw();
        int sel();
        /** the Help page's labels have their room round the drawing at this font scale (PadArt.guideScale) */
        default boolean guideFits(Guide.Label[] labels) { return true; }
    }

    private final Port port;
    private Screen screen;
    private State st = new State();
    private int page = HUB, hubSel, helpTab;
    private List<Row> rows = new ArrayList<>();
    private final Remap remap = new Remap();
    private final Confirm confirm = new Confirm();
    private Row remapRow, resetRow;
    private final Runnable remapTimeout = this::remapTick, resetTimeout = this::resetTick;
    private static final String[] NO_TABS = new String[0];

    HubModel(Port port) { this.port = port; }

    int page() { return page; }
    List<Row> rows() { return rows; }
    State state() { return st; }
    Remap remap() { return remap; }

    /** the view is there: the hub, or the page an intent asked for, with what is known so far; then everything read */
    void attach(Screen s, int first) {
        screen = s;
        page = first >= 0 && first < PAGES.length ? first : HUB;
        show(0, 0);
        reload();
    }

    /** the page went away (the activity stopped): a remap half done is put back */
    void stop() { cancelRemap(); port.cancel(resetTimeout); clearDelete(); }

    /** everything read again on the worker, then the page shown made again in place */
    void reload() {
        port.worker(null, () -> {
            final State s = safeLoad();
            port.ui(() -> { st = s == null ? new State() : s; loaded = true; if (remap.state() == Remap.IDLE) show(0, screen.sel()); });
        }, 0);
    }

    /**
     * (worker) port.load, or null when it throws (a service gone, a permission refused, a provider's bad answer):
     * then every page shows what it shows with nothing read (each missing thing dimmed and saying why), instead of
     * the first read never arriving and the pages waiting for it for ever
     */
    private State safeLoad() {
        try {
            return port.load();
        } catch (RuntimeException e) {
            Crash.caught("HypnOS settings' read", e);
            return null;
        }
    }
    /** the first read is in: until then nothing is said to be missing */
    private boolean loaded;

    /** a state as given (tests, the preview) */
    void set(State s) { st = s; loaded = true; show(0, screen == null ? 0 : screen.sel()); }

    // ---- navigation ---------------------------------------------------------------------------------------------------
    void open(int p) {
        if (page == HUB) hubSel = screen.sel();
        page = p;
        show(1, 0);
    }

    /** B, or the bar's first button: back to the hub; from the hub, close */
    void back() {
        if (remap.state() != Remap.IDLE) { cancelRemap(); return; }
        if (page == HUB) { port.leave(); return; }
        clearReset();
        clearDelete();
        page = HUB;
        show(-1, hubSel);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void show(int dir, int sel) {
        if (screen == null) return;
        rows = page == HUB ? hub() : page == LIBRARY ? library() : page == EMULATORS ? emulators() : page == CONTROLLER ? controller()
            : page == PROFILES ? profiles() : page == SCREENS ? screens() : page == UPDATES ? updates() : page == ABOUT ? about() : new ArrayList<>();
        if (page == HELP) {
            // the drawing with its labels round it; where they can't have their room (a large font), the labels as rows
            // beside the drawing, the focused one's button lit: the words at the full font scale either way
            final Guide.Label[][] g = Guide.pages();
            helpRows = false;
            for (Guide.Label[] one : g) helpRows |= !screen.guideFits(one);
            List[] three = new List[] { rows, rows, rows };
            if (helpRows) for (int i = 0; i < 3; i++) three[i] = guideRows(g[i]);
            if (helpRows) rows = three[helpTab];
            screen.art(helpRows ? MenuView.ART_SIDE : MenuView.ART_FULL, helpRows ? null : g[helpTab]);
            screen.page(Guide.tabs(), (List<Row>[]) three, helpTab, 0, dir);
            screen.title(page(HELP));
            screen.chip(Guide.note(helpTab));
            return;
        }
        screen.art(page == CONTROLLER ? MenuView.ART_SIDE : MenuView.ART_NONE, null);
        screen.page(NO_TABS, (List<Row>[]) new List[] { rows }, 0, sel, dir);
        screen.title(Str.t(page == HUB ? TITLE : PAGES[page]));
        screen.chip(page == HUB || PAGE_CHIP[page] == 0 ? hubChip() : Str.t(PAGE_CHIP[page]));
    }

    /** Help is shown as rows (guideRows), not as labels round the drawing */
    private boolean helpRows;
    boolean helpRows() { return helpRows; }

    /** Help's labels as rows: "Home: Back to the game" and its second line as the value, the button lit while focused */
    private static List<Row> guideRows(Guide.Label[] labels) {
        final List<Row> l = new ArrayList<>();
        for (Guide.Label g : labels) {
            final Row r = Row.action("guide", Str.f(R.string.a11y_guide_label, g.key, g.title), g.sub);
            r.info = true;
            r.lit = g.control;
            r.help = g.sub.isEmpty() ? r.label : Str.f(R.string.list_join, r.label, g.sub);
            l.add(r);
        }
        return l;
    }

    private String hubChip() {
        final String v = st.version.isEmpty() ? Str.t(R.string.hypnos) : Str.f(R.string.hub_chip_version, Str.iso(st.version));
        return st.edition.isEmpty() ? v : Str.f(R.string.hub_chip_edition, v, Str.iso(st.edition));
    }

    /** the screen's size changed: Help laid out again for its room (labels round the drawing, or rows) */
    void relayout() { if (page == HELP && screen != null) show(0, screen.sel()); }

    /** the language, the font scale or the density changed in place: the page made again in its words, where it was */
    void reconfigure() {
        if (screen == null) return;
        if (remap.state() != Remap.IDLE) cancelRemap(); // (its prompt's words are the old language's: asked again)
        show(0, screen.sel());
    }

    /** what a process death mustn't lose (HubActivity.onSaveInstanceState; with the view's MenuView.saveState): the
     *  page, the list of pages' focus to come back to, Help's tab. A remap half done is not kept: it is put back. */
    int[] saveState() { return new int[] { page, hubSel, helpTab }; }

    /** the hub made again after a process death: the page saveState had, its words and rows read again */
    void restoreState(int[] s) {
        if (s == null || s.length < 3 || screen == null) return;
        page = s[0] >= 0 && s[0] < PAGES.length ? s[0] : HUB;
        hubSel = Math.max(0, s[1]);
        helpTab = Math.max(0, Math.min(s[2], Guide.TABS.length - 1));
        show(0, 0);
    }

    /** Help's tab changed (L1, R1, a tap) */
    void tab(int i) {
        if (page != HELP) return;
        helpTab = i;
        screen.art(helpRows ? MenuView.ART_SIDE : MenuView.ART_FULL, helpRows ? null : Guide.pages()[i]);
        screen.chip(Guide.note(i));
    }

    void footer(int i) {
        if (i == BACK) back();
        else if (i == ANDROID_SETTINGS) { cancelRemap(); port.open("settings"); }
    }

    // ---- rows --------------------------------------------------------------------------------------------------------
    private static Row help(Row r, int help) { r.help = Str.t(help); return r; }
    private static Row sec(int name, Row r) { r.section = Str.t(name); return r; }

    /** a row that shows a fact: nothing to press */
    private static Row info(String key, String label, String value, String help) {
        Row r = Row.action(key, label, value);
        r.info = true;
        r.help = help;
        return r;
    }
    private static Row info(String key, int label, String value, int help) { return info(key, Str.t(label), value, help == 0 ? "" : Str.t(help)); }

    private static Row off(Row r, int why, int shortly) {
        r.enabled = false;
        r.off = Str.t(why);
        r.offShort = Str.t(shortly);
        if (r.kind != Row.ACTION) { r.index = -1; r.value = -1; r.text(); }
        return r;
    }

    private static String[] labels(Options.Choice[] cs) { return Options.labels(cs); }

    private static int num(Map<String, String> m, String key, int otherwise) {
        try { return Integer.parseInt(m.get(key)); } catch (RuntimeException e) { return otherwise; }
    }

    private List<Row> hub() {
        List<Row> l = new ArrayList<>();
        int installed = 0;
        for (int s : st.emuState) if (s == EMU_INSTALLED) installed++;
        final int remaps = Remap.count(st.remap.get("remap"));
        final String[] value = {
            st.games < 0 ? "" : Str.q(R.plurals.games, st.games, Str.num(st.games)),
            st.emuState.length == 0 ? "" : Str.q(R.plurals.hub_installed, st.emuState.length, Str.num(installed), Str.num(st.emuState.length)),
            st.caps.isEmpty() ? "" : remaps > 0 ? Str.q(R.plurals.hub_remapped, remaps, Str.num(remaps))
                : Str.t("on".equals(first(st.remap)) ? R.string.hub_changed : R.string.hub_standard),
            st.profiles == null ? "" : Str.q(R.plurals.games, st.profiles.size(), Str.num(st.profiles.size())),
            st.navbar == null ? "" : Str.t(st.navbar ? R.string.hub_navbar_shown : R.string.hub_navbar_hidden),
            st.updater ? Str.t(R.string.hub_updater) : st.version,
            Str.t(R.string.hub_button_guide),
            st.edition.isEmpty() ? "" : Str.f(R.string.hub_edition, Str.iso(st.edition)),
        };
        for (int i = 0; i < PAGES.length; i++) {
            Row r = help(Row.action(KEYS[i], Str.t(PAGES[i]), value[i]), PAGE_HELP[i]);
            if ((i == LIBRARY || i == EMULATORS) && !st.launcher && loaded) off(r, OFF_LAUNCHER, SHORT_LAUNCHER);
            l.add(r);
        }
        return l;
    }

    /** "PAD REMAP"'s first word (on, off): Options.kv keeps only key=value words, so HubActivity stores it as "state" */
    private static String first(Map<String, String> remap) { return remap.get("state"); }

    private List<Row> library() {
        List<Row> l = new ArrayList<>();
        if (!st.launcher) return l;
        l.add(info("folder", R.string.lib_folder, st.roms, R.string.lib_folder_help));
        Row scan = help(Row.action("rescan", Str.t(R.string.lib_rescan), st.games < 0 ? ""
            : Str.f(R.string.lib_games_in_systems, Str.q(R.plurals.games, st.games, Str.num(st.games)),
                Str.q(R.plurals.systems, st.systems, Str.num(st.systems)))), R.string.lib_rescan_help);
        l.add(scan);
        Row back = help(Row.toggle("backdrop", Str.t(R.string.lib_backdrops), st.backdrop), R.string.lib_backdrops_help);
        back.apply = r -> port.launcher("backdrop", r.on ? "on" : "off");
        l.add(back);
        if (st.noCover >= 0)
            l.add(info("covers", R.string.lib_box_art, st.noCover == 0 ? Str.t(R.string.lib_every_cover)
                : Str.q(R.plurals.lib_no_cover, st.noCover, Str.num(st.noCover)), R.string.lib_box_art_help));
        return l;
    }

    private List<Row> emulators() {
        List<Row> l = new ArrayList<>();
        for (int i = 0; i < st.emuSystem.length; i++) {
            final int s = st.emuState[i];
            final String app = i < st.emuApp.length ? st.emuApp[i] : "";
            Row r = info("emu", st.emuSystem[i], s == EMU_NONE ? Str.t(R.string.emu_none) : s == EMU_INSTALLED ? app
                : Str.f(R.string.emu_not_installed, Str.iso(app)),
                Str.t(s == EMU_NONE ? R.string.emu_none_help : s == EMU_INSTALLED ? R.string.emu_installed_help : R.string.emu_missing_help));
            l.add(r);
        }
        return l;
    }

    private List<Row> controller() {
        List<Row> l = new ArrayList<>();
        final boolean daemon = !st.caps.isEmpty(), layer = Options.hasCap(st.caps, "remap");
        final Map<String, String> pad = st.pad, rm = st.remap;
        final int why = daemon ? Options.OFF_DEVICE : Options.OFF_HWD, shortly = daemon ? Options.SHORT_DEVICE : Options.SHORT_HWD;

        // the back buttons: the driver's own function map (not the remap layer)
        Row m1 = sec(R.string.pad_sec_back, help(Row.choice("m1", Str.t(R.string.pad_m1), labels(BACK_FN), Options.indexOf(BACK_FN, pad.get("m1"))),
            R.string.pad_m1_help));
        m1.lit = PadArt.M1;
        m1.apply = r -> send("PAD M1 " + BACK_FN[r.index].value);
        l.add(Options.hasCap(st.caps, "pad_m1") ? m1 : off(m1, why, shortly));
        Row m2 = help(Row.choice("m2", Str.t(R.string.pad_m2), labels(BACK_FN), Options.indexOf(BACK_FN, pad.get("m2"))),
            R.string.pad_m2_help);
        m2.lit = PadArt.M2;
        m2.apply = r -> send("PAD M2 " + BACK_FN[r.index].value);
        l.add(Options.hasCap(st.caps, "pad_m2") ? m2 : off(m2, why, shortly));

        Row abxy = sec(R.string.pad_sec_buttons, help(Row.toggle("abxy", Str.t(R.string.pad_abxy), layer ? "1".equals(rm.get("abxy")) : null),
            R.string.pad_abxy_help));
        abxy.lit = PadArt.FACE;
        abxy.apply = r -> send("PAD REMAP SET abxy=" + (r.on ? 1 : 0));
        l.add(layer ? abxy : off(abxy, why, shortly));
        Row dpad = help(Row.choice("dpad", Str.t(R.string.pad_dpad), labels(DPAD), layer ? Math.max(0, Options.indexOf(DPAD, rm.get("dpad"))) : -1),
            R.string.pad_dpad_help);
        dpad.lit = PadArt.DPAD | PadArt.LSTICK;
        dpad.apply = r -> send("PAD REMAP SET dpad=" + DPAD[r.index].value);
        l.add(layer ? dpad : off(dpad, why, shortly));
        Row re = help(Row.action("remap", Str.t(R.string.pad_remap), layer ? Remap.describe(rm.get("remap")) : ""),
            R.string.pad_remap_help);
        remapRow = re;
        l.add(layer ? re : off(re, why, shortly));

        Row dz = sec(R.string.pad_sec_sticks, help(Row.slider("deadzone", Str.t(R.string.pad_deadzone), layer ? num(rm, "deadzone", 0) / (float) DEADZONE_MAX : -1, 1f / 25),
            R.string.pad_deadzone_help));
        dz.textMax = DEADZONE_MAX;
        dz.text();
        dz.lit = PadArt.STICKS;
        dz.apply = r -> send("PAD REMAP SET deadzone=" + Math.round(r.value * DEADZONE_MAX));
        l.add(layer ? dz : off(dz, why, shortly));
        Row curve = help(Row.slider("curve", Str.t(R.string.pad_curve), layer ? (num(rm, "curve", 100) - CURVE_MIN) / (float) (CURVE_MAX - CURVE_MIN) : -1, 1f / 25),
            R.string.pad_curve_help);
        curve.textMin = CURVE_MIN; curve.textMax = CURVE_MAX;
        curve.text();
        curve.lit = PadArt.STICKS;
        curve.apply = r -> send("PAD REMAP SET curve=" + Math.round(CURVE_MIN + r.value * (CURVE_MAX - CURVE_MIN)));
        l.add(layer ? curve : off(curve, why, shortly));
        final String inv = "," + (rm.get("invert") == null ? "" : rm.get("invert")) + ",";
        final String[][] axes = { { "lx", Str.t(R.string.pad_invert_lx) }, { "ly", Str.t(R.string.pad_invert_ly) },
            { "rx", Str.t(R.string.pad_invert_rx) }, { "ry", Str.t(R.string.pad_invert_ry) } };
        final Row[] invert = new Row[axes.length];
        for (int i = 0; i < axes.length; i++) {
            Row r = Row.toggle("invert_" + axes[i][0], axes[i][1], layer ? inv.contains("," + axes[i][0] + ",") : null);
            r.lit = i < 2 ? PadArt.LSTICK : PadArt.RSTICK;
            // (the four are one word for hypnos-hwd: every switch sends them all)
            r.apply = x -> {
                StringBuilder b = new StringBuilder();
                for (int j = 0; j < invert.length; j++) if (invert[j].on) b.append(b.length() > 0 ? "," : "").append(axes[j][0]);
                return send("PAD REMAP SET invert=" + (b.length() == 0 ? "none" : b.toString()));
            };
            invert[i] = r;
            l.add(layer ? r : off(r, why, shortly));
        }

        Row th = sec(R.string.pad_sec_triggers, help(Row.choice("threshold", Str.t(R.string.pad_threshold), labels(THRESHOLD), thresholdIndex(pad.get("threshold"))),
            R.string.pad_threshold_help));
        th.lit = PadArt.TRIGGERS;
        th.apply = r -> send("PAD THRESHOLD " + THRESHOLD[r.index].value);
        l.add(Options.hasCap(st.caps, "pad") ? th : off(th, why, shortly));

        Row guard = sec(R.string.pad_sec_home_mouse, help(Row.toggle("homeguard", Str.t(R.string.pad_home_guard), layer ? num(rm, "home_guard", 0) > 0 : null),
            R.string.pad_home_guard_help));
        guard.lit = PadArt.HOME;
        guard.apply = r -> send("PAD REMAP SET home_guard=" + (r.on ? HOME_GUARD_MS : 0));
        l.add(layer ? guard : off(guard, why, shortly));
        final boolean mouseOn = "1".equals(rm.get("mouse"));
        Row mouse = help(Row.toggle("mouse", Str.t(R.string.pad_mouse), layer ? mouseOn : null),
            R.string.pad_mouse_help);
        mouse.lit = PadArt.RSTICK | PadArt.L1 | PadArt.R1;
        mouse.apply = r -> send("PAD REMAP SET mouse=" + (r.on ? 1 : 0));
        l.add(layer ? mouse : off(mouse, why, shortly));
        Row combo = help(Row.choice("combo", Str.t(R.string.pad_combo), labels(COMBO), layer ? Options.indexOf(COMBO, rm.get("mouse_combo")) : -1),
            R.string.pad_combo_help);
        combo.apply = r -> send("PAD REMAP SET mouse_combo=" + COMBO[r.index].value);
        combo.lit = comboLit(combo.index);
        l.add(layer ? combo : off(combo, why, shortly));
        Row speed = help(Row.slider("speed", Str.t(R.string.pad_speed), layer ? Math.max(0f, Math.min(1f, (num(rm, "mouse_speed", 1200) - SPEED_MIN) / (float) (SPEED_MAX - SPEED_MIN))) : -1, 1f / 20),
            R.string.pad_speed_help);
        speed.textMin = SPEED_MIN; speed.textMax = SPEED_MAX; speed.unit = R.string.value_speed;
        speed.text();
        speed.lit = PadArt.RSTICK;
        speed.apply = r -> send("PAD REMAP SET mouse_speed=" + Math.round(SPEED_MIN + r.value * (SPEED_MAX - SPEED_MIN)));
        l.add(layer ? speed : off(speed, why, shortly));

        Row reset = sec(R.string.pad_sec_reset, help(Row.action("reset", Str.t(R.string.pad_reset), ""), R.string.pad_reset_help));
        resetRow = reset;
        l.add(layer ? reset : off(reset, why, shortly));
        return l;
    }

    // ---- the Game profiles page (round 10) ------------------------------------------------------------------------------
    /** the rows' "not set" choice first, then the choices: a profile that leaves a key out leaves the owner's in force */
    private static String[] notSet(String[] choices) {
        final String[] l = new String[choices.length + 1];
        l[0] = Str.t(R.string.value_not_set);
        System.arraycopy(choices, 0, l, 1, choices.length);
        return l;
    }

    /**
     * Each saved game under its name: Performance, Fan, Frame rate, Extra dim, In-game display and Button remaps,
     * each "Not set" or the game's own (a change is kept at once, and felt at once if the game is in front), then
     * Delete profile (asked once). Two levels, as every page: the games are headings, not pages of their own.
     */
    private List<Row> profiles() {
        final List<Row> l = new ArrayList<>();
        if (st.profiles == null) {
            if (loaded) l.add(off(info("noprofiles", R.string.hub_profiles, "", 0), Options.OFF_HWD, Options.SHORT_HWD));
            return l;
        }
        if (st.profiles.isEmpty()) {
            l.add(info("noprofiles", R.string.prof_none, "", R.string.prof_none_help));
            return l;
        }
        for (Prof p : st.profiles) {
            final String forGame = Str.f(R.string.prof_row_help, Str.iso(p.label));
            final Row perf = Row.choice("p_perf", Str.t(R.string.menu_perf), notSet(Options.labels(Options.PERF)), GameProfile.perf(p.hwd) + 1);
            perf.section = p.label;
            perf.help = forGame;
            perf.tag = p;
            perf.apply = r -> send("PROFILE SET " + p.pkg + " " + GameProfile.perfWords(r.index - 1));
            l.add(perf);
            final Row fan = Row.choice("p_fan", Str.t(R.string.menu_fan), notSet(Options.labels(Options.FAN)), GameProfile.fan(p.hwd) + 1);
            fan.help = forGame;
            fan.tag = p;
            fan.apply = r -> send("PROFILE SET " + p.pkg + " fan=" + (r.index == 0 ? "default" : Options.FAN[r.index - 1].value));
            l.add(fan);
            final int[] hz = rates(GameProfile.fps(p.hwd));
            final Row rate = Row.choice("p_rate", Str.t(R.string.prof_rate), notSet(MenuRows.rates(hz)), indexOf(hz, GameProfile.fps(p.hwd)) + 1);
            rate.help = forGame;
            rate.tag = p;
            rate.apply = r -> send("PROFILE SET " + p.pkg + " fps=" + (r.index == 0 ? "default" : Integer.toString(hz[r.index - 1])));
            l.add(rate);
            final Row dim = Row.choice("p_dim", Str.t(R.string.menu_extra_dim), notSet(Str.all(ExtraDim.LABELS)), GameProfile.dim(p.menu) + 1);
            dim.help = forGame;
            dim.tag = p;
            dim.apply = r -> menu(p.pkg, GameProfile.DIM, r.index == 0 ? null : GameProfile.DIM_WORDS[r.index - 1]);
            l.add(dim);
            final Row hud = Row.choice("p_hud", Str.t(R.string.menu_hud), notSet(Str.all(HudModel.LABELS)), GameProfile.hud(p.menu) + 1);
            hud.help = forGame;
            hud.tag = p;
            hud.apply = r -> menu(p.pkg, GameProfile.HUD, r.index == 0 ? null : GameProfile.HUD_WORDS[r.index - 1]);
            l.add(hud);
            final boolean has = GameProfile.hasButtons(p.menu);
            final int n = has ? GameProfile.buttonChanges(p.menu) : 0;
            final String own = !has ? Str.t(R.string.prof_buttons_take) : n > 0 ? Str.q(R.plurals.hub_remapped, n, Str.num(n)) : Str.t(R.string.hub_standard);
            final Row buttons = Row.choice("p_buttons", Str.t(R.string.prof_buttons), new String[] { Str.t(R.string.value_not_set), own }, has ? 1 : 0);
            buttons.help = Str.f(R.string.prof_buttons_help, Str.iso(p.label));
            buttons.tag = p;
            buttons.lit = PadArt.FACE | PadArt.DPAD;
            buttons.apply = r -> {
                if (r.index == 0) {
                    final Map<String, String> m = new java.util.HashMap<>();
                    m.put(GameProfile.REMAP, null); m.put(GameProfile.ABXY, null); m.put(GameProfile.DPAD, null);
                    return port.profileKeys(p.pkg, m);
                }
                final String now = port.hwd("PAD REMAP");
                return now != null && port.profileKeys(p.pkg, GameProfile.buttons(Options.kv(now)));
            };
            final boolean layer = Options.hasCap(st.caps, "remap");
            l.add(layer || has ? buttons : off(buttons, st.caps.isEmpty() ? Options.OFF_HWD : Options.OFF_DEVICE,
                st.caps.isEmpty() ? Options.SHORT_HWD : Options.SHORT_DEVICE));
            final Row del = Row.action("p_delete", Str.t(R.string.prof_delete), "");
            del.help = Str.f(R.string.prof_delete_help, Str.iso(p.label));
            del.tag = p;
            l.add(del);
        }
        return l;
    }

    /** the rates a profile's Frame rate row offers: the top screen's, and the profile's own if the screen hasn't it */
    private int[] rates(int own) {
        final int[] r = st.rates.length > 0 ? st.rates : new int[] { 60, 120 };
        if (own < 0 || indexOf(r, own) >= 0) return r;
        final int[] w = java.util.Arrays.copyOf(r, r.length + 1);
        w[r.length] = own;
        java.util.Arrays.sort(w);
        return w;
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    /** (worker) one key of ThorMenu's half */
    private boolean menu(String pkg, String key, String value) {
        final Map<String, String> m = new java.util.HashMap<>();
        m.put(key, value);
        return port.profileKeys(pkg, m);
    }

    /** the delete row's question is withdrawn (3 s, another row) */
    private final Runnable deleteTimeout = this::deleteTick;
    private Row deleteRow;
    private void deleteTick() { clearDelete(); if (screen != null) screen.redraw(); }
    private void clearDelete() {
        port.cancel(deleteTimeout);
        if (deleteRow != null) { deleteRow.asking = ""; deleteRow.askingHelp = ""; }
        deleteRow = null;
    }

    /** an update step's line: its number as the locale writes it, then the words */
    private static String step(int n, int words) { return Str.f(R.string.upd_step, Str.num(n), Str.t(words)); }

    private static int comboLit(int i) {
        return i == 0 ? PadArt.SELECT | PadArt.RSTICK : i == 1 ? PadArt.STICKS : i == 2 ? PadArt.SELECT | PadArt.LSTICK : 0;
    }

    /** the driver's threshold (0-255) as one of the four names: the nearest */
    static int thresholdIndex(String value) {
        if (value == null) return -1;
        int v;
        try { v = Integer.parseInt(value.trim()); } catch (NumberFormatException e) { return Options.indexOf(THRESHOLD, value); }
        int best = 0;
        for (int i = 1; i < THRESHOLD_AT.length; i++) if (Math.abs(THRESHOLD_AT[i] - v) < Math.abs(THRESHOLD_AT[best] - v)) best = i;
        return best;
    }

    private List<Row> screens() {
        List<Row> l = new ArrayList<>();
        if (st.navbar != null) {
            Row nav = help(Row.toggle("navbar", Str.t(R.string.scr_navbar), st.navbar), R.string.scr_navbar_help);
            nav.apply = r -> port.navbar(r.on);
            l.add(nav);
        }
        for (int i = 0; i < st.display.length; i++) {
            Row r = info("display", st.display[i], st.displayInfo[i], Str.t(R.string.scr_display_help));
            if (i == 0) r.section = Str.t(R.string.scr_sec_now);
            l.add(r);
        }
        return l;
    }

    private List<Row> updates() {
        List<Row> l = new ArrayList<>();
        l.add(info("version", R.string.upd_this_build, st.version, R.string.upd_version_help));
        if (st.updater) {
            l.add(help(Row.action("updater", Str.t(R.string.upd_check), Str.t(R.string.value_open)), R.string.upd_check_help));
        } else {
            // (no over-the-air feed in this build: docs/gaming-lineage/RELEASE.md, "Updating")
            l.add(sec(R.string.upd_sec_how, info("how1", step(1, R.string.upd_step1), "", Str.t(R.string.upd_step1_help))));
            l.add(info("how2", step(2, R.string.upd_step2), "", Str.t(R.string.upd_step2_help)));
            l.add(info("how3", step(3, R.string.upd_step3), "", Str.t(R.string.upd_step3_help)));
            l.add(info("how4", step(4, R.string.upd_step4), "", Str.t(R.string.upd_step4_help)));
        }
        // (round 10) HypnOS's backup: the launcher makes and reads the file (docs/gaming-lineage/backup.md); its
        // options sheet is on the top screen, so the same two rows are here too, asked of it through its bridge
        final Row backup = sec(R.string.hub_sec_backup, help(Row.action("backup", Str.t(R.string.hub_backup), ""), R.string.hub_backup_help));
        final Row restore = help(Row.action("restore", Str.t(R.string.hub_restore), ""), R.string.hub_restore_help);
        l.add(st.launcher || !loaded ? backup : off(backup, OFF_LAUNCHER, SHORT_LAUNCHER));
        l.add(st.launcher || !loaded ? restore : off(restore, OFF_LAUNCHER, SHORT_LAUNCHER));
        // (how the last one went, kept over the read-again a restore makes: the rows are made anew then)
        if (backupSaid != null) for (Row r : l) if (r.key.equals(backupSaid) && r.enabled) said(r, backupOk);
        return l;
    }

    /** the row Back up or Restore last answered on (null: none while the hub is open), and whether it worked */
    private String backupSaid;
    private boolean backupOk;

    /** (the slow thread) the launcher asked to back up or restore; the row says how it went */
    private void backupDone(Row r, boolean ok) {
        port.ui(() -> {
            r.idleAt = port.now();
            backupSaid = r.key;
            backupOk = ok;
            said(r, ok);
            if (screen != null) screen.redraw();
        });
    }

    private static void said(Row r, boolean ok) {
        r.valueText = Str.t(ok ? R.string.menu_done : R.string.hub_backup_failed);
        r.help = Str.t(ok ? (r.key.equals("backup") ? R.string.hub_backup_help : R.string.hub_restore_help) : R.string.hub_backup_failed_help);
    }

    private List<Row> about() {
        List<Row> l = new ArrayList<>();
        l.add(info("version", R.string.hypnos, st.version, R.string.upd_version_help));
        if (!st.edition.isEmpty()) l.add(info("edition", R.string.about_edition, st.edition, R.string.about_edition_help));
        if (!st.android.isEmpty()) l.add(info("android", R.string.about_android, st.android, R.string.about_android_help));
        if (!st.device.isEmpty()) l.add(info("device", R.string.about_device, st.device, 0));
        if (!st.padFirmware.isEmpty()) l.add(info("padfw", R.string.about_pad_firmware, st.padFirmware, R.string.about_pad_firmware_help));
        if (!st.memory.isEmpty()) l.add(sec(R.string.about_sec_storage, info("memory", R.string.about_memory, st.memory, 0)));
        if (!st.storage.isEmpty()) {
            Row r = info("storage", R.string.about_storage, st.storage, R.string.about_storage_help);
            if (st.memory.isEmpty()) r.section = Str.t(R.string.about_sec_storage);
            l.add(r);
        }
        if (!st.card.isEmpty()) l.add(info("card", R.string.about_card, st.card, R.string.about_card_help));
        return l;
    }

    // ---- what HubActivity reads, in words (pure: the host tests check them) --------------------------------------------
    /** a display's name on the Screens page: the top or bottom panel, a TV; null: not one to list (a virtual display) */
    static String screenName(int kind, boolean external) {
        return kind == Options.SCREEN_TOP ? Str.t(R.string.autolock_top) : kind == Options.SCREEN_BOTTOM ? Str.t(R.string.autolock_bottom)
            : external ? Str.t(R.string.scr_tv) : null;
    }

    /** "1920 x 1080 · 120 Hz", and " · off" when the panel is dark: the numbers as the locale writes them */
    static String screenInfo(int w, int h, float hz, boolean lit) {
        final String m = Str.f(R.string.scr_mode, Str.num(w), Str.num(h), Str.num(Math.round(hz)));
        return lit ? m : Str.f(R.string.scr_mode_off, m);
    }

    /** "91 GB free of 235 GB" */
    static String freeOf(long free, long total) { return Str.f(R.string.about_free_of, gb(free), gb(total)); }

    /** a size in GB: whole from 10 GB, one decimal below */
    static String gb(long bytes) {
        final double g = bytes / 1e9;
        return Str.f(R.string.about_gb, g >= 10 ? Str.num(Math.round(g)) : Str.num(Math.round(g * 10) / 10.0, 0, 1));
    }

    // ---- changes ------------------------------------------------------------------------------------------------------
    /** (worker) a line to hypnos-hwd; false when it didn't take */
    private boolean send(String line) { return port.hwd(line) != null; }

    /** a row's value changed: applied on the worker (a slider's last value only); what doesn't take is read again */
    void changed(Row r) {
        if (r.apply == null) return;
        if (r.key.equals("combo")) { r.lit = comboLit(r.index); screen.lit(0); }
        final boolean wait = r.kind != Row.SLIDER;
        if (wait) r.busyAt = port.now();
        port.worker(r, () -> {
            boolean ok;
            try { ok = r.apply.apply(r); } catch (RuntimeException e) { ok = false; }
            final boolean took = ok;
            port.ui(() -> {
                if (wait) r.idleAt = port.now();
                if (!took) reload(); else note(r);
                screen.redraw();
            });
        }, wait ? 0 : 200);
    }

    /** what a change that took means for the state kept here (the hub's values, the next page built) */
    private void note(Row r) {
        if (r.key.equals("backdrop")) st.backdrop = r.on;
        else if (r.key.equals("navbar")) st.navbar = r.on;
        else if (r.key.equals("p_buttons")) reload(); // (its words say what was taken)
    }

    void action(Row r) {
        if (page == HUB) {
            for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(r.key)) { open(i); return; }
            return;
        }
        switch (r.key) {
            case "rescan":
                r.valueText = Str.t(R.string.lib_reading);
                r.busyAt = port.now();
                screen.redraw();
                port.worker(null, () -> {
                    port.launcher("rescan", null);
                    final State s = safeLoad();
                    port.ui(() -> { st = s == null ? new State() : s; show(0, screen.sel()); });
                }, 0);
                break;
            case "updater":
                port.open("updater");
                break;
            case "p_delete": {
                if (!(r.tag instanceof Prof)) break;
                final Prof p = (Prof) r.tag;
                if (deleteRow == r && confirm.press(r, port.now())) {
                    clearDelete();
                    r.busyAt = port.now();
                    port.worker(null, () -> {
                        boolean ok;
                        try { ok = port.deleteProfile(p.pkg); } catch (RuntimeException e) { ok = false; }
                        final boolean took = ok;
                        port.ui(() -> { r.idleAt = port.now(); if (!took) r.valueText = Str.t(R.string.menu_profile_didnt_save); reload(); });
                    }, 0);
                } else {
                    clearDelete();
                    confirm.clear();
                    confirm.press(r, port.now());
                    deleteRow = r;
                    r.asking = Str.t(ASK_DELETE);
                    r.askingHelp = Str.f(R.string.prof_ask_delete_help, Str.iso(p.label));
                    port.later(deleteTimeout, Confirm.WINDOW_MS);
                }
                screen.redraw();
                break;
            }
            case "backup":
                clearDelete();
                r.busyAt = port.now();
                r.valueText = "";
                port.slow(() -> {
                    boolean ok;
                    try { ok = port.launcher(BACKUP, null); } catch (RuntimeException e) { ok = false; }
                    backupDone(r, ok);
                });
                screen.redraw();
                break;
            case "restore":
                // (asked once: a restore changes settings everywhere; the same one-question-at-a-time as Delete profile)
                if (deleteRow == r && confirm.press(r, port.now())) {
                    clearDelete();
                    r.busyAt = port.now();
                    r.valueText = "";
                    port.slow(() -> {
                        boolean ok;
                        try { ok = port.launcher(RESTORE, RESTORE_MERGE); } catch (RuntimeException e) { ok = false; }
                        backupDone(r, ok);
                        // (what came back shows: the profiles, the charge limit, the launcher's settings read again)
                        if (ok) reload();
                    });
                } else {
                    clearDelete();
                    confirm.clear();
                    confirm.press(r, port.now());
                    deleteRow = r;
                    r.asking = Str.t(R.string.menu_confirm);
                    r.askingHelp = Str.t(R.string.hub_restore_ask_help);
                    port.later(deleteTimeout, Confirm.WINDOW_MS);
                }
                screen.redraw();
                break;
            case "remap":
                startRemap();
                break;
            case "reset":
                if (confirm.press(r, port.now())) {
                    clearReset();
                    r.busyAt = port.now();
                    port.worker(null, () -> { send("PAD REMAP RESET"); reload(); }, 0);
                } else {
                    r.asking = Str.t(ASK_RESET);
                    r.askingHelp = Str.t(ASK_RESET_HELP);
                    port.cancel(resetTimeout);
                    port.later(resetTimeout, Confirm.WINDOW_MS);
                }
                screen.redraw();
                break;
            default:
                break;
        }
    }

    private void resetTick() { clearReset(); if (screen != null) screen.redraw(); }

    private void clearReset() {
        confirm.clear();
        port.cancel(resetTimeout);
        if (resetRow != null) resetRow.asking = "";
    }

    // ---- remapping a button -------------------------------------------------------------------------------------------
    private void startRemap() {
        clearReset();
        final String lift = remap.start(st.remap.get("remap"), port.now());
        if (lift != null) port.worker(null, () -> send(lift), 0);
        remapShown();
        port.cancel(remapTimeout);
        port.later(remapTimeout, Remap.TIMEOUT_MS);
    }

    /** the row and the drawing as the flow stands */
    private void remapShown() {
        if (remapRow == null) return;
        remapRow.prompt = true;
        remapRow.asking = remap.asking();
        remapRow.askingHelp = remap.help();
        if (remap.state() == Remap.IDLE) remapRow.valueText = Remap.describe(remap.list());
        screen.lit(remap.state() == Remap.PICK_TO ? Remap.art(remap.from()) : 0);
        screen.redraw();
    }

    private void remapTick() {
        if (remap.state() == Remap.IDLE) return;
        if (remap.expired(port.now())) cancelRemap();
        else port.later(remapTimeout, 250);
    }

    void cancelRemap() {
        port.cancel(remapTimeout);
        if (remap.state() == Remap.IDLE) return;
        final String back = remap.cancel();
        if (back != null) port.worker(null, () -> { if (!send(back)) reload(); }, 0);
        remapShown();
    }

    /**
     * A key, before the view has it (HubActivity.dispatchKeyEvent). While a button is being remapped every key of the
     * pad is the flow's: true, the view must not see it. Home and the Thor button never come this way as buttons to
     * take (Remap.button gives 0 for them), and Back ends the flow.
     */
    boolean key(int keyCode, int scanCode, boolean down, int repeat) {
        if (remap.state() == Remap.IDLE) return false;
        if (keyCode == 3 /* HOME */) return false;
        if (!down || repeat > 0) return true;
        if (keyCode == 4 /* BACK */ || keyCode == 111 /* ESCAPE */) { cancelRemap(); return true; }
        final int code = Remap.button(keyCode, scanCode);
        if (code == 0) return true;
        final String done = remap.press(code, port.now());
        if (done != null) {
            port.cancel(remapTimeout);
            port.worker(null, () -> { send(done); reload(); }, 0);
            // (the page as it will be, at once: the list is known here)
            java.util.HashMap<String, String> m = new java.util.HashMap<>(st.remap);
            m.put("remap", remap.list());
            st.remap = m;
        } else {
            port.cancel(remapTimeout);
            port.later(remapTimeout, Remap.TIMEOUT_MS);
        }
        remapShown();
        return true;
    }
}
