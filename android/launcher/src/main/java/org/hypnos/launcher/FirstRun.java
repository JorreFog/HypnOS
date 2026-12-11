package org.hypnos.launcher;

/**
 * The first run's pages as a state machine (docs/gaming-lineage/firstrun.md): language, Wi-Fi, time zone, games
 * storage, then "You're set". Plain Java, no Android: FirstRunView draws it, FirstRunActivity is its Host (the real
 * settings), tests/java/FirstRunTest drives it on a PC.
 *
 * Rules: every page can be skipped (skip(): the next page, nothing changed); B goes back a page (back(); on the first
 * page it does nothing: there is nowhere to go back to, and the launcher under it is reached by finishing). A on a row
 * does what the row says. Erasing a card asks once more on the row itself and B takes the question back. The last
 * page's rows and skip() all end it: Host.finish() is called exactly once, whatever the path.
 *
 * A page is a list of rows (rows(), row(i)); the list is rebuilt when the page or what the Host reported changes
 * (version goes up), never while drawing.
 *
 * Words: every one comes from res/values/strings_firstrun.xml through Host.word (the activity's getString; the checks'
 * stand-in reads the same XML), so the pages speak the person's language; names inside a sentence (a card's) are
 * isolated so a Latin name keeps its direction in Arabic. relabel() makes them again after a language change.
 */
public final class FirstRun {
    public static final int LANGUAGE = 0, WIFI = 1, TIMEZONE = 2, STORAGE = 3, DONE = 4, PAGES = 5;
    /** each page's title and words (strings_firstrun.xml; the storage page's words depend on the card: storageBody) */
    private static final int[] TITLES = { R.string.firstrun_title_language, R.string.firstrun_title_wifi, R.string.firstrun_title_timezone,
        R.string.firstrun_title_storage, R.string.firstrun_title_done };
    private static final int[] BODY = { R.string.firstrun_body_language, R.string.firstrun_body_wifi, R.string.firstrun_body_timezone, 0,
        R.string.firstrun_body_done };

    /** a row's kind: what the view draws at its right and what A does */
    public static final int PICK = 0, TOGGLE = 1, ACTION = 2, DANGER = 3, INFO = 4;
    /** the card, as the Host reports it */
    public static final int CARD_NONE = 0, CARD_READY = 1, CARD_PLAIN = 2, CARD_UNREADABLE = 3, CARD_FORMATTING = 4, CARD_CHECKING = 5;
    public static final int MAX_NETWORKS = 12;
    /** an open network not joined this long after A is taken as failed (the system gives no word back for some failures) */
    public static final long JOIN_TIMEOUT_MS = 20_000;

    /** what the pages change, all asynchronous: the Host answers through the setters below */
    public interface Host {
        void setLocale(String tag);
        void localeSettings();
        void setWifi(boolean on);
        /** an open network joined directly */
        void connect(String ssid);
        /** the system's own Wi-Fi panel: networks with a password, hidden and enterprise ones */
        void wifiPanel();
        void setTimeZone(String id);
        /** Settings' date and time screen (where the zones could not be listed) */
        void dateSettings();
        void setAutoTime(boolean on);
        /** the games folder made on the card (roms/) */
        void useCard();
        void formatCard();
        void guide();
        /** the first run is over (finished or skipped to the end): persist it, close the pages */
        void finish();
        /** a page came to the front (what to listen to: FirstRunWatch) */
        void page(int page);
        /** Open at startup chosen on the last page: an app's choice (AutoRules.app), or null: none (AutoLaunch) */
        default void autoLaunch(String choice) { }
        /** a word of the pages (an R.string of strings_firstrun.xml or strings.xml), its placeholders filled */
        String word(int id, Object... args);
    }

    public static final class Row {
        public int kind;
        public String label = "", value = "";
        public boolean checked, enabled = true, busy;
        /** the row's last attempt failed (a network that could not be joined): its value says so, drawn as an error */
        public boolean failed;
        /** Wi-Fi rows: the signal, 0 to 4; -1 none */
        public int level = -1;
        int id;
        String arg;
    }

    private static final int ID_LOCALE = 1, ID_LOCALE_SETTINGS = 2, ID_WIFI = 3, ID_NET = 4, ID_PANEL = 5, ID_ZONE = 6,
        ID_AUTOTIME = 7, ID_USE_CARD = 8, ID_FORMAT = 9, ID_INTERNAL = 10, ID_GUIDE = 11, ID_START = 12, ID_INFO = 13, ID_NEXT = 14, ID_DATE_SETTINGS = 15,
        ID_AUTO = 16, ID_AUTO_PICK = 17;

    private final Host host;
    private int page;
    private boolean finished;
    private final int[] focus = new int[PAGES];
    private final boolean[] focusSet = new boolean[PAGES];
    // (each page's focused row by what it is, kept when the page is left: the rows in hand are the last page built's)
    private final int[] focusId = new int[PAGES];
    private final String[] focusArg = new String[PAGES];
    private int builtPage = -1;
    private Row[] rows = new Row[0];
    private int count;
    /** goes up whenever the rows or the page changed: the view lays its text out again */
    public int version;
    /** the direction of the last page change (+1 on, -1 back): the view's slide */
    public int direction = 1;

    // what the Host reported
    private String[] localeTags = new String[0], localeNames = new String[0];
    private String locale = "";
    private boolean wifiKnown, wifiOn;
    private String ssid = "";
    private String[] netSsid = new String[0], netSecurity = new String[0];
    private int[] netLevel = new int[0];
    private String connecting = "", failed = "";
    private long connectingSince = -1;
    private String[] zoneIds = new String[0], zoneLabels = new String[0];
    private String zone = "";
    private boolean autoTime = true, autoTimeKnown;
    private int card = CARD_CHECKING;
    private String cardName = "", cardSize = "", gamesPath = "";
    private boolean confirmErase, canFormat, guide;
    // Open at startup (parity row apps.auto_launch), on the last page: what can open (AutoRules' strings, their names),
    // the choice now ("": none, the default), and whether its list is open in place of the page's rows
    private String[] autoChoices = new String[0], autoNames = new String[0];
    private String autoChoice = "";
    private boolean choosingAuto;

    public FirstRun(Host host) { this(host, 0); }

    /** from a saved page (the activity made again) */
    public FirstRun(Host host, int page) {
        this.host = host;
        this.page = Math.max(0, Math.min(DONE, page));
        build();
        host.page(this.page);
    }

    // ---- what is shown --------------------------------------------------------------------------------------------
    public int page() { return page; }
    public boolean finished() { return finished; }
    public String title() { return choosingAuto ? host.word(R.string.firstrun_autostart) : host.word(TITLES[page]); }
    public String body() {
        if (choosingAuto) return host.word(R.string.firstrun_autostart_body);
        return page == STORAGE ? storageBody() : page == DONE ? host.word(BODY[page], host.word(R.string.product_name)) : host.word(BODY[page]);
    }

    /** a new language: the rows' words made again (the pages' own words are asked for each time) */
    public void relabel() { build(); }

    /** a name inside a sentence: between Unicode's first-strong isolate and its pop (as Lang.isolate) */
    private static String iso(String s) { return s == null || s.isEmpty() ? "" : "\u2068" + s + "\u2069"; }
    public int rows() { return count; }
    public Row row(int i) { return rows[i]; }
    public int focus() { return count == 0 ? -1 : Math.min(focus[page], count - 1); }

    /** the page's own thing is done (connected, the games folder there): Skip reads "Next" */
    public boolean done() {
        switch (page) {
            case WIFI: return wifiOn && !ssid.isEmpty();
            case STORAGE: return card == CARD_READY;
            default: return false;
        }
    }

    /** the erase question is asked on its row, or Open at startup's list is open (B takes either back: the foot says "Cancel") */
    public boolean asking() { return confirmErase || choosingAuto; }

    /** the word on the skip button: every page has it */
    public String skipLabel() { return host.word(page == DONE ? R.string.firstrun_finish : done() ? R.string.firstrun_next : R.string.firstrun_skip); }

    private String storageBody() {
        switch (card) {
            case CARD_READY: return host.word(R.string.firstrun_body_card_ready, iso(gamesPath));
            case CARD_PLAIN: return host.word(R.string.firstrun_body_card_plain);
            case CARD_UNREADABLE: return host.word(R.string.firstrun_body_card_unreadable);
            case CARD_FORMATTING: return host.word(R.string.firstrun_body_card_formatting);
            case CARD_CHECKING: return host.word(R.string.firstrun_body_card_checking);
            default: return host.word(R.string.firstrun_body_card_none);
        }
    }

    // ---- the pad and touch ------------------------------------------------------------------------------------------
    /** up (negative) or down (positive) by that many rows (a screenful with L1/R1); true: the focus moved */
    public boolean move(int by) {
        if (finished || count == 0 || by == 0) return false;
        int f = focus(), n = Math.max(0, Math.min(count - 1, f + by));
        // (a row that only informs is stepped over where there is another beyond it)
        while (n > 0 && n < count - 1 && rows[n].kind == INFO) n += by > 0 ? 1 : -1;
        if (rows[n].kind == INFO && count > 1) n = f;
        if (n == f) return false;
        if (confirmErase) { confirmErase = false; build(); }
        focus[page] = n;
        focusSet[page] = true;
        pendingId[page] = 0;
        return true;
    }

    /** a row touched: the focus goes there and it acts */
    public boolean tap(int i) {
        if (finished || i < 0 || i >= count) return false;
        if (i != focus() && confirmErase) { confirmErase = false; build(); }
        focus[page] = i;
        focusSet[page] = true;
        pendingId[page] = 0;
        return press();
    }

    /** A on the focused row; true: something happened */
    public boolean press() {
        if (finished || count == 0) return false;
        Row r = rows[focus()];
        if (!r.enabled || r.busy) return false;
        switch (r.id) {
            case ID_LOCALE:
                locale = r.arg;
                host.setLocale(r.arg);
                go(1);
                return true;
            case ID_LOCALE_SETTINGS: host.localeSettings(); return true;
            case ID_DATE_SETTINGS: host.dateSettings(); return true;
            case ID_WIFI:
                wifiOn = !wifiOn;
                if (!wifiOn) { ssid = ""; connecting = ""; failed = ""; }
                focusSet[page] = true;	// (the focus stays on the switch as the networks come or go)
                host.setWifi(wifiOn);
                build();
                return true;
            case ID_NET:
                if (r.arg.equals(ssid)) { go(1); return true; }
                if ("open".equals(netSecurityOf(r.arg))) {
                    // (one that failed is tried again the same way: the row is never left stuck)
                    connecting = r.arg; failed = ""; connectingSince = -1; // (counted from the next tick)
                    host.connect(r.arg);
                    build();
                }
                else host.wifiPanel();
                return true;
            case ID_PANEL: host.wifiPanel(); return true;
            case ID_AUTOTIME:
                autoTime = !autoTime;
                host.setAutoTime(autoTime);
                build();
                return true;
            case ID_ZONE:
                zone = r.arg;
                host.setTimeZone(r.arg);
                go(1);
                return true;
            case ID_USE_CARD: host.useCard(); return true;
            case ID_FORMAT:
                if (!confirmErase) { confirmErase = true; build(); return true; }
                confirmErase = false;
                card = CARD_FORMATTING;
                host.formatCard();
                build();
                return true;
            case ID_INTERNAL: case ID_NEXT: go(1); return true;
            case ID_GUIDE: end(); host.guide(); return true;
            case ID_AUTO:
                // (the list in place of the page's rows, the focus on what is chosen now)
                choosingAuto = true;
                focusSet[page] = false;
                build();
                return true;
            case ID_AUTO_PICK:
                autoChoice = r.arg;
                host.autoLaunch(r.arg.isEmpty() ? null : r.arg);
                autoBack();
                return true;
            case ID_START: end(); return true;
            default: return false;
        }
    }

    /** B: the erase question taken back, else the page before; true: something changed */
    public boolean back() {
        if (finished) return false;
        if (confirmErase) { confirmErase = false; build(); return true; }
        if (choosingAuto) { autoBack(); return true; }
        if (page == 0) return false;
        go(-1);
        return true;
    }

    /** Skip (Y, Start, the button on screen): the next page with nothing changed; on the last page, the end */
    public void skip() {
        if (finished) return;
        if (page == DONE) end(); else go(1);
    }

    /** Open at startup's list closed: the page's rows again, the focus on its row */
    private void autoBack() {
        choosingAuto = false;
        build();
        for (int i = 0; i < count; i++) if (rows[i].id == ID_AUTO) { focus[page] = i; focusSet[page] = true; }
    }

    private void go(int by) {
        confirmErase = false;
        choosingAuto = false;
        page = Math.max(0, Math.min(DONE, page + by));
        direction = by;
        build();
        host.page(page);
    }

    private void end() {
        if (finished) return;
        finished = true;
        host.finish();
    }

    // ---- what the Host found -----------------------------------------------------------------------------------------
    /** the languages the system offers (tags and their own names, in the order to show) and the current one */
    public void locales(String[] tags, String[] names, String current) {
        localeTags = tags; localeNames = names; locale = current == null ? "" : current;
        localesKnown = true;
        focusSet[LANGUAGE] = false;
        if (page == LANGUAGE) build();
    }

    /** Wi-Fi on, as the Host last said (what is listened to follows it: FirstRunWatch) */
    public boolean wifiOn() { return wifiOn; }

    public void wifi(boolean on, String connected) {
        String c = connected == null ? "" : connected;
        if (wifiKnown && on == wifiOn && c.equals(ssid)) return;
        wifiKnown = true; wifiOn = on; ssid = c;
        if (!c.isEmpty() || !on) { connecting = ""; connectingSince = -1; }
        if (!on || c.equals(failed)) failed = "";
        if (page == WIFI) build();
    }

    /**
     * An open network could not be joined (the Host's call failed, or JOIN_TIMEOUT_MS passed without it): the row stops
     * working, reads "Couldn't connect", and A on it tries again.
     */
    public void joinFailed(String network) {
        if (network == null || network.isEmpty() || !network.equals(connecting)) return;
        connecting = "";
        connectingSince = -1;
        failed = network;
        if (page == WIFI) build();
    }

    /** the network being joined, "" when none */
    public String connecting() { return connecting; }

    /** the Host's clock (ms, any origin), given as a join starts and once more when it is due: a join that takes JOIN_TIMEOUT_MS has failed */
    public void tick(long nowMs) {
        if (connecting.isEmpty()) return;
        if (connectingSince < 0) connectingSince = nowMs;
        else if (nowMs - connectingSince >= JOIN_TIMEOUT_MS) joinFailed(connecting);
    }

    /** the networks in reach, in the order to show; security: open, psk, sae, eap, wep; level 0 to 4 */
    public void networks(String[] ssids, String[] security, int[] level) {
        if (java.util.Arrays.equals(ssids, netSsid) && java.util.Arrays.equals(security, netSecurity)
            && java.util.Arrays.equals(level, netLevel)) return;
        netSsid = ssids; netSecurity = security; netLevel = level;
        if (page == WIFI) build();
    }

    public void zones(String[] ids, String[] labels, String current) {
        zoneIds = ids; zoneLabels = labels; zone = current == null ? "" : current;
        zonesKnown = true;
        focusSet[TIMEZONE] = false;
        if (page == TIMEZONE) build();
    }

    public void autoTime(boolean on) {
        autoTime = on; autoTimeKnown = true;
        if (page == TIMEZONE) build();
    }

    /** the card: its state, what to call it ("SanDisk SD card"), its size ("128 GB"), where the games are read from */
    public void card(int state, String name, String size, String games, boolean formatPossible) {
        if (state == card && name.equals(cardName) && size.equals(cardSize) && games.equals(gamesPath) && formatPossible == canFormat) return;
        card = state; cardName = name; cardSize = size; gamesPath = games; canFormat = formatPossible;
        cardKnown = true;
        if (state != CARD_UNREADABLE) confirmErase = false;
        focusSet[STORAGE] = false;
        if (page == STORAGE) build();
    }

    /**
     * What can open at startup (AutoRules' strings: the apps, as the Host lists them) and their names, and the choice now
     * (null or "": none). The last page's row shows only when there is something to choose.
     */
    public void startups(String[] choices, String[] names, String current) {
        autoChoices = choices; autoNames = names; autoChoice = current == null ? "" : current;
        if (page == DONE) build();
    }

    /** Open at startup's choice as the pages have it ("": none) */
    public String autoChoice() { return autoChoice; }

    /** whether something answers the button guide's intent (the Thor menu's Help): its row shows only then */
    public void guideAvailable(boolean yes) {
        if (guide == yes) return;
        guide = yes;
        focusSet[DONE] = false;
        if (page == DONE) build();
    }

    private String netSecurityOf(String s) {
        for (int i = 0; i < netSsid.length; i++) if (netSsid[i].equals(s)) return netSecurity[i];
        return "psk";	// (not shown: a security kind)
    }

    // ---- the state kept when the system kills the process in the background (FirstRunActivity.onSaveInstanceState) ----
    // The page, and each page's focused row by what it is (its kind and its argument: a language's tag, a network's
    // name, a zone's id), as the rows are found again after a scan. Only that: the rows' contents are asked of the
    // system again, and the erase question is never brought back (erasing stays two presses away).
    private final int[] pendingId = new int[PAGES];
    private final String[] pendingArg = new String[PAGES];
    /** what the Host has reported since the model was made: a restored row is looked for once its page's rows are real */
    private boolean localesKnown, zonesKnown, cardKnown;

    private boolean reported(int p) {
        switch (p) {
            case LANGUAGE: return localesKnown;
            case WIFI: return wifiKnown;
            case TIMEZONE: return zonesKnown;
            case STORAGE: return cardKnown;
            default: return true;
        }
    }

    /** each page's focused row by what it is: its id (0: none yet) and its argument */
    public int[] focusIds() {
        remember();
        int[] out = new int[PAGES];
        for (int p = 0; p < PAGES; p++) out[p] = pendingId[p] > 0 ? pendingId[p] : focusId[p];
        return out;
    }
    public String[] focusArgs() {
        remember();
        String[] out = new String[PAGES];
        for (int p = 0; p < PAGES; p++) out[p] = pendingId[p] > 0 ? pendingArg[p] : focusArg[p];
        return out;
    }

    /**
     * A saved state's rows (focusIds, focusArgs), on a model just made with its page: each page's focus goes to the row
     * it was on once that row is there (the languages, the networks and the zones come from the Host later).
     */
    public void restoreFocus(int[] ids, String[] args) {
        if (ids == null || args == null) return;
        for (int p = 0; p < PAGES && p < ids.length && p < args.length; p++)
            if (ids[p] > 0) { pendingId[p] = ids[p]; pendingArg[p] = args[p]; }
        build();
    }

    // ---- the rows -----------------------------------------------------------------------------------------------------
    /** the focused row of the page whose rows are in hand, by what it is (before rows are made for another page) */
    private void remember() {
        if (builtPage < 0 || count == 0) return;
        int at = Math.min(focus[builtPage], count - 1);
        focusId[builtPage] = rows[at].id;
        focusArg[builtPage] = rows[at].arg;
    }

    private void build() {
        // the row the focus was on: from the rows in hand when they are this page's, else as it was when the page was left
        int at, was;
        String wasArg;
        if (builtPage == page) {
            at = count == 0 ? -1 : Math.min(focus[page], count - 1);
            was = at < 0 ? -1 : rows[at].id;
            wasArg = at < 0 ? null : rows[at].arg;
        } else {
            remember();
            at = focus[page];
            was = focusId[page] > 0 ? focusId[page] : -1;
            wasArg = focusArg[page];
        }
        builtPage = page;
        count = 0;
        int first = 0;
        switch (page) {
            case LANGUAGE:
                if (localeTags.length == 0) add(ACTION, ID_LOCALE_SETTINGS, host.word(R.string.firstrun_language_settings), host.word(R.string.action_open), null);
                for (int i = 0; i < localeTags.length; i++) {
                    Row r = add(PICK, ID_LOCALE, localeNames[i], "", localeTags[i]);
                    r.checked = sameLanguage(localeTags[i], locale);
                    if (r.checked) first = count - 1;
                }
                break;
            case WIFI: {
                Row w = add(TOGGLE, ID_WIFI, host.word(R.string.firstrun_wifi), host.word(wifiOn ? R.string.state_on : R.string.state_off), null);
                w.checked = wifiOn;
                w.enabled = wifiKnown;
                if (wifiOn) {
                    // the joined network first (also one the scan did not see), then the others as scanned
                    boolean scanned = false;
                    for (String n : netSsid) scanned |= n.equals(ssid);
                    if (!ssid.isEmpty() && !scanned) {
                        Row r = add(PICK, ID_NET, ssid, host.word(R.string.firstrun_connected), ssid);
                        r.checked = true;
                    }
                    for (int pass = 0; pass < 2; pass++) {
                        for (int i = 0; i < netSsid.length && count <= MAX_NETWORKS; i++) {
                            boolean joined = netSsid[i].equals(ssid);
                            if (joined != (pass == 0)) continue;
                            boolean busy = !joined && netSsid[i].equals(connecting);
                            boolean bad = !joined && !busy && netSsid[i].equals(failed);
                            Row r = add(PICK, ID_NET, netSsid[i], host.word(joined ? R.string.firstrun_connected : busy ? R.string.firstrun_connecting
                                : bad ? R.string.firstrun_couldnt_connect : "open".equals(netSecurity[i]) ? R.string.firstrun_open_network : R.string.firstrun_password), netSsid[i]);
                            r.checked = joined;
                            r.busy = busy;
                            r.failed = bad;
                            r.level = netLevel[i];
                        }
                    }
                    add(ACTION, ID_PANEL, host.word(R.string.firstrun_other_network), host.word(R.string.action_open), null);
                    first = 1;
                }
                break;
            }
            case TIMEZONE: {
                if (zoneIds.length == 0) { add(ACTION, ID_DATE_SETTINGS, host.word(R.string.firstrun_date_settings), host.word(R.string.action_open), null); break; }
                Row a = add(TOGGLE, ID_AUTOTIME, host.word(R.string.firstrun_auto_time), host.word(autoTime ? R.string.state_on : R.string.state_off), null);
                a.checked = autoTime;
                a.enabled = autoTimeKnown;
                for (int i = 0; i < zoneIds.length; i++) {
                    Row r = add(PICK, ID_ZONE, zoneLabels[i], "", zoneIds[i]);
                    r.checked = zoneIds[i].equals(zone);
                    if (r.checked) first = count - 1;
                }
                break;
            }
            case STORAGE:
                switch (card) {
                    case CARD_READY: {
                        Row c = add(INFO, ID_INFO, cardName, cardSize, null);
                        c.checked = true;
                        add(ACTION, ID_NEXT, host.word(R.string.firstrun_continue), "", null);
                        first = 1;
                        break;
                    }
                    case CARD_PLAIN:
                        add(ACTION, ID_USE_CARD, host.word(R.string.firstrun_use_card, iso(cardName)), cardSize, null);
                        add(ACTION, ID_INTERNAL, host.word(R.string.firstrun_keep_internal), "", null);
                        break;
                    case CARD_UNREADABLE: {
                        Row f = add(DANGER, ID_FORMAT, confirmErase ? host.word(R.string.firstrun_erase_again) : host.word(R.string.firstrun_erase, iso(cardName)),
                            confirmErase ? host.word(R.string.firstrun_erase_warning) : cardSize, null);
                        f.enabled = canFormat;
                        if (!canFormat) f.value = host.word(R.string.firstrun_erase_elsewhere);
                        add(ACTION, ID_INTERNAL, host.word(R.string.firstrun_keep_internal), "", null);
                        // (the safe row has the focus: erasing is never one press away)
                        first = 1;
                        break;
                    }
                    case CARD_FORMATTING: case CARD_CHECKING: {
                        Row b = add(INFO, ID_INFO, card == CARD_FORMATTING ? host.word(R.string.firstrun_formatting, iso(cardName)) : host.word(R.string.firstrun_checking), "", null);
                        b.busy = true;
                        add(ACTION, ID_INTERNAL, host.word(R.string.firstrun_continue_waiting), "", null);
                        first = 1;
                        break;
                    }
                    default:
                        add(ACTION, ID_INTERNAL, host.word(R.string.firstrun_continue_no_card), "", null);
                        break;
                }
                break;
            default:
                if (choosingAuto) {
                    // Open at startup's list: nothing (the default), then each app; the one chosen now ticked
                    Row none = add(PICK, ID_AUTO_PICK, host.word(R.string.firstrun_autostart_none), "", "");
                    none.checked = autoChoice.isEmpty();
                    for (int i = 0; i < autoChoices.length; i++) {
                        Row r = add(PICK, ID_AUTO_PICK, autoNames[i], "", autoChoices[i]);
                        r.checked = autoChoices[i].equals(autoChoice);
                        if (r.checked) first = count - 1;
                    }
                    break;
                }
                // (optional, off unless chosen: what opens by itself at each start)
                if (autoChoices.length > 0) add(ACTION, ID_AUTO, host.word(R.string.firstrun_autostart), autoName(), null);
                if (guide) add(ACTION, ID_GUIDE, host.word(R.string.firstrun_guide), "", null);
                add(ACTION, ID_START, host.word(R.string.firstrun_start), "", null);
                first = count - 1;	// (the focus on Start playing: A ends the first run, the guide a step up, Open at startup above it)
                break;
        }
        // the focus: where it was by what the row is (a scan reorders the networks), else the page's first choice; a
        // restored one first, once its row is there
        int f = -1;
        if (pendingId[page] > 0 && reported(page)) {
            for (int i = 0; i < count && f < 0; i++)
                if (rows[i].id == pendingId[page] && java.util.Objects.equals(pendingArg[page], rows[i].arg)) f = i;
            if (f >= 0) { pendingId[page] = 0; focusSet[page] = true; }
        }
        if (f < 0 && focusSet[page] && was >= 0) {
            for (int i = 0; i < count && f < 0; i++)
                if (rows[i].id == was && (wasArg == null ? rows[i].arg == null : wasArg.equals(rows[i].arg))) f = i;
            if (f < 0) f = Math.min(at, count - 1);
        }
        focus[page] = f >= 0 ? f : Math.min(first, count - 1);
        version++;
    }

    /** the choice's name for its row ("Off": none, or a choice the Host did not list) */
    private String autoName() {
        for (int i = 0; i < autoChoices.length; i++) if (autoChoices[i].equals(autoChoice)) return autoNames[i];
        return host.word(R.string.state_off);
    }

    private Row add(int kind, int id, String label, String value, String arg) {
        if (count == rows.length) {
            Row[] n = new Row[Math.max(8, rows.length * 2)];
            System.arraycopy(rows, 0, n, 0, rows.length);
            rows = n;
        }
        Row r = rows[count];
        if (r == null) rows[count] = r = new Row();
        r.kind = kind; r.id = id; r.label = label; r.value = value; r.arg = arg;
        r.checked = false; r.enabled = true; r.busy = false; r.failed = false; r.level = -1;
        count++;
        return r;
    }

    // ---- helpers the Host uses to make its lists (tested on the host) -------------------------------------------------
    /** "de-DE", "de-Latn-DE" and "de" name one language for the list's tick: the language agrees, and the region where both have one */
    public static boolean sameLanguage(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        java.util.Locale x = java.util.Locale.forLanguageTag(first(a)), y = java.util.Locale.forLanguageTag(first(b));
        if (x.getLanguage().isEmpty() || !x.getLanguage().equals(y.getLanguage())) return false;
        return x.getCountry().isEmpty() || y.getCountry().isEmpty() || x.getCountry().equals(y.getCountry());
    }

    private static String first(String tags) { int c = tags.indexOf(','); return c < 0 ? tags : tags.substring(0, c); }

    /**
     * a time zone's row: its city and its offset now, "Berlin  ·  GMT+1"; the id's last part with spaces. gmt: the
     * offset's words with %1$s for "+1" (firstrun_gmt), the digits the locale's
     */
    public static String zoneLabel(String id, int offsetMinutes, String gmt) {
        String city = id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
        int a = Math.abs(offsetMinutes);
        java.text.NumberFormat n = java.text.NumberFormat.getIntegerInstance(), mm = java.text.NumberFormat.getIntegerInstance();
        mm.setMinimumIntegerDigits(2);
        String off = (offsetMinutes < 0 ? "-" : "+") + n.format(a / 60) + (a % 60 != 0 ? ":" + mm.format(a % 60) : "");
        return city + "  ·  " + String.format(gmt, off);
    }

    /** whether a time zone id belongs in the list: a place ("Europe/Berlin"), not an alias or a bare offset */
    public static boolean zoneListed(String id) {
        int s = id.indexOf('/');
        if (s <= 0) return false;
        String area = id.substring(0, s);
        return area.equals("Africa") || area.equals("America") || area.equals("Antarctica") || area.equals("Asia")
            || area.equals("Atlantic") || area.equals("Australia") || area.equals("Europe") || area.equals("Indian")
            || area.equals("Pacific");
    }

    /** a size for people: "128 GB", "512 MB" (decimal, as cards are sold); gb and mb: their words (firstrun_size_gb, _mb) */
    public static String size(long bytes, String gb, String mb) {
        if (bytes <= 0) return "";
        java.text.NumberFormat n = java.text.NumberFormat.getIntegerInstance();
        if (bytes >= 1_000_000_000L) return String.format(gb, n.format(Math.round(bytes / 1e9)));
        return String.format(mb, n.format(Math.max(1, Math.round(bytes / 1e6))));
    }

    /**
     * Whether the first run is offered: not once it was finished, and not after it was offered MAX_OFFERS times
     * without being finished (pages that fail every time must not come back at every start for ever).
     */
    public static final int MAX_OFFERS = 3;
    public static boolean shouldOffer(boolean done, int offers) { return !done && offers < MAX_OFFERS; }
}
