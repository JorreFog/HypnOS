package org.hypnos.launcher;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * The top screen (display 0, 1920x1080 at 120 Hz; also the TV when docked): the spotlight carousel. The focused
 * game's picture is the whole scene, under scrims that keep the words readable. Over it:
 *   the bar     the HypnOS mark, a strip of tabs (Jump back in, Favourites when there are some, one tab per system
 *               with games, the dock's pinned apps; L1 and R1 move between them), the clock, Wi-Fi, the battery and
 *               the player;
 *   the hero    the focused game's system and name, what A does, its place in the row, its play time;
 *   the row     the shown tab's games as one row of box art, the focused tile much bigger, ringed and glowing;
 *   the foot    what the buttons do here.
 * X opens the focused game's details and Start the options, both as a sheet at the right; Y marks a favourite.
 *
 * One custom View, drawn in onDraw: no child views to measure or lay out. Everything that moves is a spring
 * (Tokens: Material 3 Expressive), never a duration and a curve. The row is laid out from one spring, the focus's
 * place along it: as it goes from one tile to the next, the tile left gives its size to the next one, so the row's
 * length never changes and the row scrolls with it; the focused tile itself grows on a second, bouncier spring, so
 * it pops. The scene crossfades, the hero's words fade and rise, a tab's pill opens as the one before closes and
 * its row slides in. A pressed tile squeezes and springs back; while what it starts is coming up, Material 3's
 * loading indicator morphs on it. In the dock's tab an icon morphs from a circle into the 9-sided cookie (the
 * HypnOS mark) when focused. The first appearance after the process starts is an entrance: the scene out of
 * black, the hero, the tiles one by one, then the bar and the hints (Entrance). A frame is asked for only while
 * something moves; a settled screen draws nothing, and no frame allocates.
 */
public class TopView extends View {
    public interface Listener {
        /** A on a tile; row: the tab's index, -1 for an app of the dock */
        void open(Tile t, int row);
        /** the focused tile changed (the scene's picture; the stick lights' colour in mode "screen") */
        void focused(Tile t);
        /** Y on a game: it becomes a favourite, or stops being one (the listener flips Tile.favourite and keeps it) */
        default void favourite(Tile t) { }
        /** the view is let go (made again for a new font size, or its activity ended): stop what is posted for it */
        default void gone() { }
        /** A on a row of the options sheet (setOptions); true: the sheet stays open (the row changed its label) */
        default boolean option(int index) { return false; }
        /**
         * Cards first..last of a row are on screen or about to be (the focus or the tab moved, the data changed): the
         * pictures to have ready. Cards far from the view are not reported, so a library of thousands of games never
         * has thousands of covers decoded. Not called from onDraw.
         */
        default void showing(Row row, int first, int last) { }
        /** A on the empty panel's "Rescan" (no games yet): the library read again */
        default void rescan() { }
        /** A on "Set up" after a failed start (failed(chip, true)): the way to set the emulator up */
        default void setup() { }
        /** the game page's facts for a game (X on it); null: no page, the view makes do with the tile's own */
        default Page page(Tile t) { return null; }
        /**
         * A on a pill of the game page: PILL_PERF and PILL_EMU change the value (the listener gives the new Page with
         * setPage), PILL_HIDE hides the game (the listener stores it and gives the rows again without it)
         */
        default void pageAction(Tile t, int pill) { }
        /**
         * The game page opened on t: its cover is drawn w x h px (larger than a card): the listener decodes it for that
         * size and gives it with setPageCover, or not (the card's picture is drawn instead, scaled up)
         */
        default void pageCover(Tile t, int w, int h) { }
        /**
         * The sheet is about to open (SHEET_OPTIONS: START or a long press; SHEET_SORT: L3 on a shelf of games;
         * row: the tab it is for): the listener gives its rows with setSheet, or leaves what it gave last
         */
        default void sheetOpening(int which, Row row) { }
        /** B in the sheet: true, the listener went up a level (gave the rows before with setSheet); false: it closes */
        default boolean sheetBack() { return false; }
        /** R3 (anywhere on Home): true, the listener took it (the game running brought back); false, the view starts the last one */
        default boolean resumeRunning() { return false; }
    }

    /** what the sheet opens for (Listener.sheetOpening) */
    public static final int SHEET_OPTIONS = 0, SHEET_SORT = 1;
    /** a sheet row's mark (setSheet's marks): none, a switch (its state in its words), a radio button, a check box */
    public static final int MARK_NONE = -1, MARK_OFF = 0, MARK_ON = 1, RADIO_OFF = 2, RADIO_ON = 3, CHECK_OFF = 4, CHECK_ON = 5;

    /** the game page's pills, in their order; Play and Favourite are the view's own */
    public static final int PILL_PLAY = 0, PILL_FAV = 1, PILL_PERF = 2, PILL_EMU = 3, PILL_HIDE = 4, PILL_COLL = 5;

    /**
     * What the game page shows besides the tile: when it was played last, the per-game performance profile's value
     * (null: hypnos-hwd isn't there, the pill is left out) and the emulator it starts with (null: its system has one
     * way to start, the pill is left out). Made by the listener when the page opens or a value changes.
     */
    public static final class Page {
        public String last = "", perf, emulator;
        /** the Collections pill (off in safe mode: the player's collections are an extra) */
        public boolean collections = true;
    }

    /** a tab: its name and its tiles. big: a tab of games from several systems (each tile says which) */
    public static final class Row {
        /** what the tab is, whatever the language (Systems.RECENTS, a system's name): its focus is kept by it */
        public final String id;
        /** what the tab is called, in the person's language (res/values) */
        public final String title;
        public final boolean big;
        public final List<Tile> tiles;
        final int kind, accent;	// (its glyph and accent, from its id: Systems)
        boolean apps;	// (the dock's tab: round icons)
        /** its games in A to Z order (a system's, unless the player sorted it otherwise): up and down jump a letter */
        public boolean byName = true;
        /** a shelf the player can sort and filter (L3): a tab of games */
        public boolean sortable;
        /** the tile R3 starts (Jump back in: the game played last, wherever the shelf's order puts it); -1: none here */
        public int resume;
        float labelW = -1, aspect;
        String label;	// (the title cut to TAB_LABEL dp: a long system name never takes the whole strip)	// (the title's width, measured once; the covers' proportion, 0 until one has come)
        public Row(String id, String title, boolean big, List<Tile> tiles) {
            this.id = id; this.title = title; this.big = big; this.tiles = tiles;
            kind = Systems.kind(id);
            accent = Systems.accent(id);
        }
        /** a tab whose name is its id (a system's, from systems.conf) */
        public Row(String title, boolean big, List<Tile> tiles) { this(title, title, big, tiles); }
    }

    private final Draw d;
    // the bar and the foot: fixed 40 dp pills along the screen's edges, their words grown to CHROME_SCALE at most
    // (TalkBack reads them whole; the hero, the page and the sheets take the whole font scale)
    private final Draw dc;
    static final float CHROME_SCALE = 1.3f;
    private Listener listener;
    private final List<Row> rows = new ArrayList<>();
    private final HashMap<String, Integer> cols = new HashMap<>();	// each tab's last focused tile, by the tab's name
    private int tab, col;
    // the focus's place along the row (the layout and the scroll follow it) and the focused tile's own growth
    // (pos's unit is a tile's step, ~250 px, and grow's the focused tile's extra size: both settle under a pixel)
    private final Spring pos = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.002f),
            grow = new Spring(1, Tokens.SPATIAL_FAST).precision(0.003f), ringAlpha = new Spring(1, Tokens.EFFECTS_DEFAULT);
    // how the focus's growth is shared along the row while it travels: the shares as drawn when the move began
    // (shareK/shareV: at most SHARES tiles, summing to 1) give way to the new focused tile as pos goes from posFrom to
    // col. Only the tiles the focus leaves and the one it goes to grow or shrink: the tiles a jump passes stay at rest.
    // The row's length never changes (the shares sum to 1). jump: the move is longer than a tile, so the focused tile
    // grows with that progress rather than on its own (bouncier) spring, and never two tiles look focused at once.
    private static final int SHARES = 8;
    private final int[] shareK = new int[SHARES], tmpK = new int[SHARES + 1];
    private final float[] shareV = new float[SHARES], tmpV = new float[SHARES + 1];
    private int shareN, shareCol;
    private float posFrom, growFrom = 1f;
    private boolean jump;
    // the tile the focus left keeps what its pop had above its share, shrinking away on a spring (never a jump)
    private int leaveK = -1;
    private final Spring leave = new Spring(0, Tokens.SPATIAL_FAST).precision(0.003f);
    // a key's repeat (held left or right): the hero's words change at once, without fading (they would never settle)
    private boolean quick;
    // held left or right (a key's repeats): the row glides flat under a still ring. flat goes to 1 with the first
    // repeat: every tile at its rest size, none dimmed, the ring at a rest tile's size where the focus's place is
    // (the third slot: it stays still while the tiles stream under it), so no tile half grows on its way past. The
    // key let go (or no repeat for HELD_END_MS), the row glides on to the tile it stops on, and once it is there
    // (within HELD_LAND of a step) flat goes back to 0: that tile grows and the ring grows with it.
    private final Spring flat = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.003f);
    private boolean held;
    private long heldAt;
    private int heldCode;
    private static final long HELD_END_MS = 160;
    private static final float HELD_LAND = 0.35f;
    private Tile litTile;
    // a touch hid the ring: it stays hidden (a reload, a backdrop, a refill do not bring it back) until a key comes
    private boolean touchHid;
    // a press: the focused tile squeezes to Tokens.PRESS_SCALE and springs back (press goes to 1, then back to 0)
    private final Spring press = new Spring(0, Tokens.SPATIAL_FAST);
    // the tabs: the shown tab's pill opens (tabOn) as the one before closes; the strip scrolls when it is too long
    private final Spring tabOn = new Spring(1, Tokens.SPATIAL_FAST).precision(0.003f), strip = new Spring(0, Tokens.SPATIAL_DEFAULT);
    private int tabBefore = -1;
    // changing tabs: the new row fades in (effects) and slides in from its side (standard spatial), the one before fades out
    private final Spring rowIn = new Spring(1, Tokens.EFFECTS_DEFAULT), rowSlide = new Spring(0, Tokens.STANDARD_DEFAULT).precision(0.002f);
    private Row rowOut;
    private float rowOutPos;
    // rowSwap: the row going out is the same tab's before its games changed (it stays whole under the new one as that
    // fades in); emptyOut: "No games yet" fading out as the first games come in; fadeHero: a data change fades the hero
    private boolean rowSwap, emptyOut, fadeHero;
    // the hero's words fade in (effects) and rise into place (standard spatial); the name they replace fades out
    private final Spring heroIn = new Spring(1, Tokens.EFFECTS_DEFAULT), heroRise = new Spring(0, Tokens.STANDARD_DEFAULT).precision(0.005f),
            tint = new Spring(1, Tokens.EFFECTS_SLOW);
    private Tile heroTile, heroPrev;
    // the words replaced fade out (and lift away) first, by HERO_OUT of heroIn, and only then do the new ones fade in:
    // never one name over another. heroPrevAlpha: how visible they were when they started going. The system line
    // stays (steady) when the next game is of the same system; it moves up (sysLift) over a name of two lines
    private float heroPrevAlpha;
    private boolean heroSteady, heroApps, heroPrevApps;
    private final Spring sysLift = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.005f);
    static final float HERO_OUT = 0.3f;
    // the dock's hero art, at the right where a game's screenshot shows: the focused app's icon on a large expressive
    // shape in a quiet tone of its colour, a fainter larger one turned behind. A move: the shape morphs from the last
    // app's to this one's and turns a little the way the focus went (spatial; a turn interrupted carries on, see
    // Spring.retarget), its colour follows (effects), the icon before fades out first, then the new one fades in and
    // grows (spatial). The art fades in and out with the dock's tab.
    private static final float[][] ART = { Shapes.SOFTBURST, Shapes.COOKIE4, Shapes.SUNNY, Shapes.PENTAGON };
    private static final float ART_R = 116, ART_TURN = 36;
    private final float[] artFrom = ART[0].clone(), artTo = ART[0].clone();
    private final Spring artMorph = new Spring(1, Tokens.SPATIAL_DEFAULT), artTurn = new Spring(0, Tokens.SPATIAL_SLOW).precision(0.05f),
            artSwap = new Spring(1, Tokens.EFFECTS_DEFAULT), artShow = new Spring(0, Tokens.EFFECTS_DEFAULT),
            artPop = new Spring(1, Tokens.SPATIAL_FAST).precision(0.002f);
    private Tile artNow, artWas;
    private int artCol = -1, artColFrom, artColTo;
    // the action pill: its word crossfades (the old one out first) and its width glides (spatial) when what A does
    // changes ("Play", "Resume", "Set up")
    private String actionNow, actionWas;
    private final Spring actionIn = new Spring(1, Tokens.EFFECTS_DEFAULT), actionW = new Spring(0, Tokens.SPATIAL_FAST);
    private int tintFrom, tintTo;
    private float actionRight;	// (the action pill's right edge, for a tap)
    private String place = "", action = "";	// ("3 / 12", "Play": made when the focus moves, not per frame)
    // the scene: the focused game's picture and the one it replaces, crossfading (never more than two). own: a
    // screenshot given to the view, recycled when it is out; soft: a cover stretched (a game without a screenshot)
    private Bitmap backNow, backPrev;
    private boolean ownNow, ownPrev, softNow, softPrev;
    private final Spring backIn = new Spring(1, Tokens.EFFECTS_SLOW);
    private final Paint scrimLeft, scrimTop, scrimFoot;
    // the loading indicator on the tile being started, from the press until the launcher is hidden (or LOAD_TIMEOUT)
    private Tile loadTile;
    private long loadStart;
    private final Spring loadIn = new Spring(0, Tokens.EFFECTS_DEFAULT), loadPop = new Spring(0, Tokens.SPATIAL_DEFAULT);
    /** how long the indicator waits for what it starts before it gives up and fades out */
    static final long LOAD_TIMEOUT_MS = 10_000;
    private final Entrance in = new Entrance();
    private boolean other;	// (there is a bottom screen: Select goes to it, and the foot says so)
    private long lastFrame;
    // the sheet at the right: a game's details (X) or the options (Start); its rows, the one chosen, its words
    private static final int NONE = 0, OPTIONS = 2;
    private int sheet = NONE, sheetShown = NONE, sheetSel, sheetCount;
    private final Spring sheetIn = new Spring(0, Tokens.EFFECTS_DEFAULT), sheetSlide = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.0005f),
            sheetSelY = new Spring(0, Tokens.SPATIAL_FAST).precision(0.003f);
    private static final int SHEET_MAX = 16;
    private final String[] sheetRows = new String[SHEET_MAX];
    private String[] options = new String[0], optionName = new String[0];
    private int[] optionSwitch = new int[0];
    // what the sheet shows (setSheet): which menu of the listener's, its heading, the line under it (null: the date)
    // and a note of a few lines under that (a result, a question). A change of menu while it shows crossfades its
    // words (the old ones out first: sheetSwap, effects) and glides its height (sheetH, spatial)
    private int sheetMenu, sheetOldMenu = -1;
    /** what the sheet last opened for (SHEET_OPTIONS, SHEET_SORT): a process death brings that sheet back, not the options */
    private int sheetFor = SHEET_OPTIONS;
    private String sheetTitle, sheetSub, sheetNote;
    private final String[] sheetNoteLines = new String[4], sheetOldNote = new String[4], sheetOldRows = new String[SHEET_MAX];
    private int sheetNoteN, sheetOldNoteN, sheetOldCount;
    private final int[] sheetMarks = new int[SHEET_MAX], sheetOldMarks = new int[SHEET_MAX];
    private String sheetOldTitle, sheetOldSub;
    private float sheetNoteFor = -1, sheetOldTop;
    private final Spring sheetSwap = new Spring(1, Tokens.EFFECTS_DEFAULT), sheetH = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.5f);
    /** of sheetSwap, how far the old words have gone before the new ones come (as the hero's: never one over the other) */
    static final float SHEET_OUT = 0.3f;
    // the game page (X on a game): the details sheet grown to the whole screen. Its cover flies from the tile to its
    // place and back on a spatial spring (pageIn, which may overshoot a little; it runs from 0 to PAGE_SPAN, so the
    // spring settles on the cover's pixels rather than snapping at a hundredth of the way), the panel fades in
    // (effects) and rises (standard spatial); the chosen pill's plate glides between pills (spatial fast). B: back to
    // the row, the focus where it was
    private boolean page;
    private Tile pageTile;
    private Page pageFacts;
    private final Spring pageIn = new Spring(0, Tokens.SPATIAL_DEFAULT), pageFade = new Spring(0, Tokens.EFFECTS_DEFAULT),
            pageRise = new Spring(0, Tokens.STANDARD_DEFAULT).precision(0.002f), pillSel = new Spring(0, Tokens.SPATIAL_FAST).precision(0.003f);
    private final int[] pills = new int[6];
    private final String[] pillLabel = new String[6], pageName = new String[2];
    private final float[] pillX = new float[6], pillW = new float[6];
    private int pillCount, pill;
    private float pillPad = 24;	// (dp each side of a pill's words: less when the pills need the room)
    private float pageNameSize;
    private String pageFacts1 = "";
    // the focused tile's rectangle as last drawn (where the page's cover flies from and back to)
    private float focL, focT, focR, focB;
    // a failed start (failed()): one error chip in the hero for ERROR_MS instead of its chips, "Set up" on the action
    // pill where there is a way; it fades in and out (effects), and goes when the focus moves
    private String error;
    private boolean errorSetup;
    private final Spring errorIn = new Spring(0, Tokens.EFFECTS_DEFAULT);
    private final int errorInk;
    private final Runnable errorEnd = () -> clearError();
    /** how long the hero says why a game did not start */
    static final long ERROR_MS = 5000;
    // no games yet: the games folder really used ("Games folder: SD card/roms"; "" not known)
    private String folder = "";
    /**
     * why the panel is empty (setEmpty): no games found (EMPTY_GAMES), the storage not readable for want of all-files
     * access (EMPTY_NO_ACCESS: its pill asks for it), or the games' read failed (EMPTY_UNREAD: its pill tries again).
     * Each says so in calm words, and A does what its pill says (the listener's rescan, which knows the reason)
     */
    public static final int EMPTY_GAMES = 0, EMPTY_NO_ACCESS = 1, EMPTY_UNREAD = 2;
    private int emptyWhy = EMPTY_GAMES;
    // a notice that stays (setNotice: safe mode, the storage full): its words, laid out once for its room
    private String noticeTitle, noticeBody;
    private final String[] noticeLines = new String[4];	// (four at font scale 2 in the longest languages)
    private float noticeFor = -1, noticePx, noticeW, noticeH, noticeL, noticeT, noticeR;
    private final Spring noticeIn = new Spring(0, Tokens.EFFECTS_DEFAULT);
    private float rescanL, rescanT, rescanR, rescanB;	// (the empty panel's Rescan pill, for a tap)
    // the foot: what the buttons do here, as pairs of a button and a word (made when the focus moves)
    private final String[] hintButton = new String[6], hintWord = new String[6];
    private int hintCount;

    // status, set by the activity (once a minute, and on battery or Wi-Fi changes)
    private String time = "", day = "", date = "", player = "";
    private int battery = -1, wifi = -1;
    private boolean charging;
    private String pct = "";	// (made when the status changes, not per frame)

    /**
     * The words the top screen says, in the person's language (res/values: strings.xml, strings_top.xml): resolved
     * when the view is made and again on a configuration change (a language picked), never while drawing. The
     * button names are the hardware's (translatable="false").
     */
    static final class Words {
        final String a, b, x, y, l1, r1, l2, r2, l3, r3, select_, start;
        // (the same, as a keyboard's keys: the foot shows these while a keyboard is in use, Input.keyFor)
        final String ka, kb, kx, ky, kl1, kr1, kl2, kr2, kl3, kr3, kselect, kstart;
        final String sort, last, collections;
        final String play, resume, open, back, select, setUp, favourite, unfavourite, favState, details, detailsTitle, options,
                system, letter, page, apps, rescan, pinned, badgeApp, tabs, performance, emulator, hide, emptyTitle, emptyBody,
                emptySpoken, sep, updown, rowGames, rowDock, noWifi, charging;
        /** the empty panel's words for each EMPTY_ reason: its title, its sentence, what TalkBack says, its pill */
        final String[] whyTitle = new String[3], whyBody = new String[3], whySpoken = new String[3], whyAction = new String[3];
        Words(Context c) {
            a = c.getString(R.string.button_a); b = c.getString(R.string.button_b); x = c.getString(R.string.button_x);
            y = c.getString(R.string.button_y); l1 = c.getString(R.string.button_l1); r1 = c.getString(R.string.button_r1);
            l2 = c.getString(R.string.button_l2); r2 = c.getString(R.string.button_r2);
            select_ = c.getString(R.string.button_select); start = c.getString(R.string.button_start);
            l3 = c.getString(R.string.button_l3); r3 = c.getString(R.string.button_r3);
            kl3 = c.getString(R.string.key_ctrl_s); kr3 = c.getString(R.string.key_ctrl_r);
            sort = c.getString(R.string.top_hint_sort); last = c.getString(R.string.top_hint_last);
            collections = c.getString(R.string.top_collections);
            ka = c.getString(R.string.key_enter); kb = c.getString(R.string.key_esc); kx = c.getString(R.string.key_shift_f10);
            ky = c.getString(R.string.key_ctrl_d); kl1 = c.getString(R.string.key_ctrl_shift_tab); kr1 = c.getString(R.string.key_ctrl_tab);
            kl2 = c.getString(R.string.key_page_up); kr2 = c.getString(R.string.key_page_down);
            kselect = c.getString(R.string.key_f6); kstart = c.getString(R.string.key_menu);
            play = c.getString(R.string.action_play); resume = c.getString(R.string.action_resume); open = c.getString(R.string.action_open);
            back = c.getString(R.string.action_back); select = c.getString(R.string.action_select); page = c.getString(R.string.action_page);
            apps = c.getString(R.string.apps);
            setUp = c.getString(R.string.top_action_setup); favourite = c.getString(R.string.top_favourite);
            unfavourite = c.getString(R.string.top_unfavourite); favState = c.getString(R.string.top_state_favourite);
            details = c.getString(R.string.top_hint_details); detailsTitle = c.getString(R.string.top_details);
            options = c.getString(R.string.top_options); system = c.getString(R.string.top_hint_system);
            letter = c.getString(R.string.top_hint_letter); rescan = c.getString(R.string.top_rescan);
            pinned = c.getString(R.string.top_pinned); badgeApp = c.getString(R.string.top_badge_app); tabs = c.getString(R.string.top_tabs);
            performance = c.getString(R.string.top_performance); emulator = c.getString(R.string.top_emulator); hide = c.getString(R.string.top_hide);
            emptyTitle = c.getString(R.string.top_empty_title); emptyBody = c.getString(R.string.top_empty_body);
            emptySpoken = c.getString(R.string.top_empty_spoken, emptyTitle, emptyBody);
            whyTitle[EMPTY_GAMES] = emptyTitle; whyBody[EMPTY_GAMES] = emptyBody; whyAction[EMPTY_GAMES] = rescan;
            whyTitle[EMPTY_NO_ACCESS] = c.getString(R.string.top_empty_access_title); whyBody[EMPTY_NO_ACCESS] = c.getString(R.string.top_empty_access_body);
            whyAction[EMPTY_NO_ACCESS] = c.getString(R.string.top_empty_access_action);
            whyTitle[EMPTY_UNREAD] = c.getString(R.string.top_empty_failed_title); whyBody[EMPTY_UNREAD] = c.getString(R.string.top_empty_failed_body);
            whyAction[EMPTY_UNREAD] = c.getString(R.string.top_empty_failed_action);
            for (int i = 0; i < 3; i++) whySpoken[i] = c.getString(R.string.top_empty_spoken, whyTitle[i], whyBody[i]);
            sep = c.getString(R.string.top_list_separator); updown = c.getString(R.string.top_hint_updown);
            rowGames = c.getString(R.string.top_row_games); rowDock = c.getString(R.string.top_row_dock);
            noWifi = c.getString(R.string.top_status_no_wifi); charging = c.getString(R.string.top_status_charging);
        }
    }
    private Words w;
    /** right to left (Arabic, Hebrew, ar-XB, or the developer option): the screen is drawn mirrored, text and pictures not */
    private boolean rtl;

    /** the words and the direction again (made, or the language or the direction changed) */
    private void words() {
        w = new Words(getContext());
        rtl = Lang.rtl(getContext());
        d.mirrored = dc.mirrored = false;
        d.highContrast = dc.highContrast = Lang.highTextContrast(getContext());
    }

    /**
     * the system's "High contrast text" read again (Home's onResume: it is a setting, not a configuration change):
     * every word then pure black or white in an outline of the other (Draw.highContrast)
     */
    public void contrastCheck() {
        boolean on = Lang.highTextContrast(getContext());
        if (on == d.highContrast) return;
        d.highContrast = dc.highContrast = on;
        invalidate();
    }

    /**
     * The language or the direction changed (HomeActivity handles locale and layoutDirection itself, so the view
     * stays): the words are resolved again and everything made from them is made again; the activity gives the
     * tabs again with their new names (setData) and the options (setOptions).
     */
    @Override
    protected void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        Words before = w;
        boolean wasRtl = rtl;
        words();
        if (before != null && sameWords(before, w) && wasRtl == rtl) return;
        setFolder(folderRaw);
        emptyFor = -1;
        noticeFor = -1;
        sheetNoteFor = -1;
        sheetRows();
        pct = battery >= 0 ? Lang.percent(getContext(), battery) : "";
        actionNow = actionWas = null;
        for (Row r : rows) {
            r.label = dc.cut(r.title, TAB_LABEL * dc.dp);
            r.labelW = dc.width(r.label, Tokens.LABEL_LARGE, dc.medium);
        }
        focusChanged(false);
        // (the open page's facts are words too, "Last played ...": asked for again in the new language)
        if (page && pageTile != null && listener != null) pageFacts = listener.page(pageTile);
        if (page) pageRows();
        stripTarget(true);
        hints();
        a11y();
        invalidate();
    }

    private static boolean sameWords(Words a, Words b) { return a.play.equals(b.play) && a.emptyBody.equals(b.emptyBody) && a.sep.equals(b.sep); }

    /** what A does on a tab's tiles: Open (an app), Resume (the games played last), Play */
    private String actionFor(Row r) {
        return r == null ? "" : r.apps ? w.open : Systems.RECENTS.equals(r.id) ? w.resume : w.play;
    }

    public TopView(Context c, Tokens t, float density) { this(c, t, density, 1f); }

    /** fontScale: the system's font size (Settings, Display, Font size: 0.85 to 2); the words grow, the layout makes room */
    public TopView(Context c, Tokens t, float density, float fontScale) {
        super(c);
        d = new Draw(t, density, fontScale);
        dc = fontScale <= CHROME_SCALE ? d : new Draw(t, density, CHROME_SCALE);
        // (the bar's and the foot's button glyphs stay 24 dp: only their words grow, so the foot keeps its room)
        d.glyph = dc.glyph = density;
        words();
        nodes = new Nodes(this, nodeHost);
        a11yRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        a11yRing.setStyle(Paint.Style.STROKE);
        a11yRing.setStrokeWidth(Tokens.FOCUS_OUTLINE * density);
        a11yRing.setColor(t.onSurface);
        tintFrom = tintTo = t.surface;
        // the scene's scrims (Tokens.SCENE_*): the surface under the hero's words at the left, under the bar at the
        // top, and rising to solid at the foot, under the row and the hints
        int clear = Draw.withAlpha(t.surface, 0f), under = Draw.withAlpha(t.surface, Tokens.SCENE_SCRIM);
        scrimLeft = Draw.gradient(1, 0, new int[] { under, under, clear, clear }, new float[] { 0f, Tokens.SCENE_SCRIM_HOLD, Tokens.SCENE_SCRIM_END, 1f });
        scrimTop = Draw.gradient(0, 1, new int[] { Draw.withAlpha(t.surface, Tokens.SCENE_TOP), clear }, new float[] { 0f, 1f });
        scrimFoot = Draw.gradient(0, 1, new int[] { clear, Draw.withAlpha(t.surface, Tokens.SCENE_FOOT), t.surface }, new float[] { 0f, 0.62f, 1f });
        errorInk = errorInk(t);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    /** how opaque the scrim under the hero's words is at x, a part of the width (the contrast check asks) */
    static float scrimAt(float x) {
        if (x <= Tokens.SCENE_SCRIM_HOLD) return Tokens.SCENE_SCRIM;
        if (x >= Tokens.SCENE_SCRIM_END) return 0f;
        return Tokens.SCENE_SCRIM * (1f - (x - Tokens.SCENE_SCRIM_HOLD) / (Tokens.SCENE_SCRIM_END - Tokens.SCENE_SCRIM_HOLD));
    }

    public void setListener(Listener l) { listener = l; }

    /** is there another screen of the launcher (the bottom one, with the apps) for Select to go to */
    public void setOther(boolean has) { if (has != other) { other = has; hints(); invalidate(); } }

    /** the player's name: its first letter is in the bar's avatar; none (null or blank): the HypnOS glyph instead */
    public void setPlayer(String name) {
        String p = name == null || name.trim().isEmpty() ? "" : name.trim().substring(0, name.trim().offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
        if (p.equals(player)) return;
        player = p;
        stripTarget(true);
        invalidate();
    }

    /** the rows of the options sheet (Start); none: Start does nothing and the foot does not name it */
    public void setOptions(String[] labels) { setOptions(labels, null, null); }

    /**
     * the rows of the options sheet; switches[i]: row i is a switch, 1 on, 0 off (-1 or none: a button), named
     * names[i] for TalkBack (its label says its state as well, "Game backdrops: On")
     */
    public void setOptions(String[] labels, int[] switches, String[] names) { setSheet(SHEET_OPTIONS, null, null, null, labels, switches, names); }

    /**
     * What the sheet shows: menu (the listener's number for it: Listener.option's index is a row of it), its heading
     * (null: "Options"), the line under it (null: the date), a note of a few lines (null: none: a result, a question),
     * its rows, each row's mark (MARK_*, RADIO_*, CHECK_*; null: buttons) and its name for TalkBack (null: its words).
     * Given while the sheet shows another menu, the words crossfade and the panel's height glides to the new rows;
     * the same menu again (a value changed), only the rows' words and marks change.
     */
    public void setSheet(int menu, String title, String sub, String note, String[] labels, int[] marks, String[] names) {
        boolean swap = sheet != NONE && sheetIn.value > 0.01f && menu != sheetMenu;
        if (swap) {
            // (what is shown now, kept to fade out where it is)
            sheetOldMenu = sheetMenu;
            sheetOldTitle = sheetHeadShown();
            sheetOldSub = sheetLineShown();
            sheetOldHeadSize = sheetHeadSize;
            sheetOldCount = sheetCount;
            System.arraycopy(sheetRows, 0, sheetOldRows, 0, sheetCount);
            System.arraycopy(sheetMarks, 0, sheetOldMarks, 0, sheetCount);
            sheetOldNoteN = sheetNoteN;
            System.arraycopy(sheetNoteLines, 0, sheetOldNote, 0, sheetNoteN);
            sheetOldTop = sheetRowsTop();
            sheetSwap.snap(0);
            sheetSwap.to(1);
        }
        if (menu != sheetMenu) sheetSel = 0;
        sheetMenu = menu;
        sheetTitle = title;
        sheetSub = sub;
        sheetNote = note;
        sheetNoteFor = -1;
        optionSwitch = marks == null ? new int[0] : marks;
        optionName = names == null ? new String[0] : names;
        options = labels == null ? new String[0] : labels;
        sheetRows();
        if (swap) sheetSelY.snap(sheetSel);
        sheetH.to(sheetHeight());
        if (sheet == NONE || sheetIn.value <= 0.01f) sheetH.snap(sheetH.target);
        hints();
        a11y();
        invalidate();
    }

    /** the sheet's heading and the line under it, as shown */
    private String sheetHead() { return sheetTitle != null ? sheetTitle : w.options; }
    private String sheetLine() { return sheetSub != null ? sheetSub : date; }
    /** as drawn: a long heading in the title size, else cut to the panel (TalkBack reads it whole); the line cut too */
    String sheetHeadShown() { return sheetHeadFit != null ? sheetHeadFit : sheetHead(); }
    private String sheetLineShown() { return sheetLineFit != null ? sheetLineFit : sheetLine(); }
    private String sheetHeadFit, sheetLineFit;
    private float sheetHeadSize = Tokens.HEADLINE_SMALL, sheetOldHeadSize = Tokens.HEADLINE_SMALL;

    /**
     * The tabs: each row that has tiles, in order, then the dock's pinned apps as the last one. With no game at all
     * one empty tab is kept (Systems.LIBRARY): it is where "No games yet" is said. The shown tab and each tab's focused
     * tile are kept by the tab's name, so a refill (a favourite marked, a game's play time recorded) moves nothing.
     */
    public void setData(List<Row> newRows, List<Tile> newDock) {
        String shown = tab < rows.size() ? rows.get(tab).id : null;
        Tile was = focusedTile();
        Row before = row();
        int beforeCount = before == null ? 0 : before.tiles.size();
        float beforePos = pos.value;
        // (the tabs as they were: if the set changes on screen, the strip fades through to the new one)
        stripOld.clear();
        stripOld.addAll(rows);
        int oldTab = tab;
        float oldStrip = strip.value, oldR1 = r1At.value, oldRoom = stripRoom.value;
        rows.clear();
        for (Row r : newRows) if (!r.tiles.isEmpty()) rows.add(r);
        // (no games at all: one empty tab, "Games", where "No games yet" is said; not the first row's name, which
        // would be "Jump back in")
        if (rows.isEmpty() && !newRows.isEmpty()) rows.add(new Row(Systems.LIBRARY, w.rowGames, false, new ArrayList<>()));
        if (!newDock.isEmpty()) {
            Row dock = new Row(Systems.DOCK, w.rowDock, false, new ArrayList<>(newDock));
            dock.apps = true;
            rows.add(dock);
        }
        for (Row r : rows) {
            dc.width(r.title, Tokens.LABEL_LARGE, dc.medium);
            r.label = dc.cut(r.title, TAB_LABEL * dc.dp);
            r.labelW = dc.width(r.label, Tokens.LABEL_LARGE, dc.medium);
            // (each tile's system badge and glyph, worked out here and kept in the tile: never while drawing)
            for (Tile t : r.tiles) d.system(t);
        }
        for (int i = 0; shown != null && i < rows.size(); i++) if (rows.get(i).id.equals(shown)) tab = i;
        tab = Math.max(0, Math.min(tab, rows.size() - 1));
        Row r = row();
        Integer kept = r == null ? null : cols.get(r.id);
        if (kept != null) col = kept;
        if (was != null && r != null && (col >= r.tiles.size() || !same(r.tiles.get(col), was)))
            for (int i = 0; i < r.tiles.size(); i++) if (same(r.tiles.get(i), was)) { col = i; break; }
        tabBefore = -1;
        tabOn.snap(1);
        rowOut = null;
        rowSwap = false;
        clampFocus();
        // (the same game under the focus as before: its tile is a new object, but nothing on screen changes)
        Tile now = focusedTile();
        if (was != null && now != null && same(was, now)) {
            if (heroTile == was) heroTile = now;
            if (litTile == was) litTile = now;
            if (loadTile == was) loadTile = now;
        }
        // the shown row's games changed under the focus (a game hidden, the library read again): the row before stays
        // under the new one as it fades in, the hero's words change as on a move; the first games after "No games
        // yet": the panel fades out as the row and the hero come in. Never a cut
        boolean shownNow = getWidth() > 0 && !in.waiting() && r != null && !r.tiles.isEmpty() && before != null;
        if (shownNow && before.tiles.isEmpty()) {
            emptyOut = true;
            rowIn.snap(0);
            rowIn.to(1);
            rowSlide.snap(0);
            fadeHero = true;
        } else if (shownNow && before.id.equals(r.id) && (beforeCount != r.tiles.size() || was == null || now == null || !same(was, now))) {
            rowOut = before;
            rowOutPos = beforePos;
            rowSwap = true;
            rowIn.snap(0);
            rowIn.to(1);
            rowSlide.snap(0);
            fadeHero = true;
        }
        focusChanged(false);
        fadeHero = false;
        boolean tabsChanged = stripOld.size() != rows.size();
        for (int i = 0; !tabsChanged && i < rows.size(); i++) tabsChanged = !stripOld.get(i).title.equals(rows.get(i).title) || !stripOld.get(i).id.equals(rows.get(i).id);
        if (tabsChanged && barPlaced && getWidth() > 0 && !in.waiting() && !stripOld.isEmpty()) {
            // a tab came or went (the first games, a first favourite, an app pinned): the strip before fades out, then
            // the new one fades in, laid out where it will be (R1 never glides across the tabs)
            stripOldTab = oldTab;
            stripOldX = oldStrip;
            stripOldR1 = oldR1;
            stripOldRoom = oldRoom;
            stripIn.snap(0);
            stripIn.to(1);
            stripTarget(false);
        } else {
            stripOld.clear();
            stripTarget(true);
        }
        if (pageTile != null) {
            // the page's game after a refill (a favourite marked: a new tile, the same game); gone (hidden): closed
            Tile still = null;
            for (int i = 0; r != null && i < r.tiles.size(); i++) if (same(r.tiles.get(i), pageTile)) { still = r.tiles.get(i); break; }
            if (still != null) {
                if (still != pageTile && still.pageImage == null) { still.pageImage = pageTile.pageImage; pageTile.pageImage = null; }	// (its page's cover with it)
                pageTile = still;
                if (page) pageRows();
            }
            else if (page) { pageGone = true; closePage(); }
        }
        hints();
        a11y();
        invalidate();
        if (restoring != null && restoreNow(restoring)) restoring = null;
    }

    // ---- surviving the process (HomeActivity's onSaveInstanceState): what was on screen comes back as it was --------
    // A small Bundle (names and numbers, never a picture): the tab by its id, the focused game by its name and system,
    // each tab's focus, the game page and its pill, the options sheet and its row. Given back before the library is
    // read again, it waits for the tab it names (or for the games, if that tab is gone) and is applied at rest: the
    // screen is as it was, not moving to it.
    private Bundle restoring;

    /** the screen's state into b (onSaveInstanceState) */
    public void save(Bundle b) {
        Row r = row();
        if (r != null) b.putString(S_TAB, r.id);
        Tile f = focusedTile();
        if (f != null) { b.putString(S_TITLE, f.title); b.putString(S_SUB, f.subtitle); }
        b.putInt(S_COL, col);
        String[] ids = cols.keySet().toArray(new String[0]);
        int[] at = new int[ids.length];
        for (int i = 0; i < ids.length; i++) at[i] = cols.get(ids[i]);
        b.putStringArray(S_IDS, ids);
        b.putIntArray(S_COLS, at);
        b.putBoolean(S_PAGE, page && pageTile != null);
        b.putInt(S_PILL, pill);
        b.putInt(S_SHEET, sheet);
        b.putInt(S_SHEET_ROW, sheetSel);
        b.putInt(S_SHEET_FOR, sheetFor);
        b.putInt(S_SHEET_MENU, sheetMenu);
    }

    /** the state save made (onCreate's or onRestoreInstanceState's Bundle; null: nothing), applied once its tab is there */
    public void restore(Bundle b) {
        if (b == null || !b.containsKey(S_COL)) return;
        restoring = b;
        if (restoreNow(b)) restoring = null;
    }

    private static final String S_TAB = "top.tab", S_TITLE = "top.title", S_SUB = "top.sub", S_COL = "top.col";	// (not shown: a Bundle's keys)
    private static final String S_IDS = "top.ids", S_COLS = "top.cols", S_PAGE = "top.page", S_PILL = "top.pill";	// (not shown: a Bundle's keys)
    private static final String S_SHEET = "top.sheet", S_SHEET_ROW = "top.sheetRow", S_SHEET_FOR = "top.sheetFor", S_SHEET_MENU = "top.sheetMenu";	// (not shown: a Bundle's keys)

    /** b applied; false: its tab isn't there yet (the library still being read) */
    private boolean restoreNow(Bundle b) {
        String id = b.getString(S_TAB);
        int t = -1;
        boolean games = false;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).id.equals(id)) t = i;
            games |= !rows.get(i).apps && !rows.get(i).tiles.isEmpty();
        }
        if (t < 0) return games && !rows.isEmpty();	// (the library read and the tab gone: nothing to bring back)
        String[] ids = b.getStringArray(S_IDS);
        int[] at = b.getIntArray(S_COLS);
        for (int i = 0; ids != null && at != null && i < Math.min(ids.length, at.length); i++) cols.put(ids[i], at[i]);
        tab = t;
        Row r = row();
        col = b.getInt(S_COL);
        String title = b.getString(S_TITLE), sub = b.getString(S_SUB);
        for (int i = 0; title != null && i < r.tiles.size(); i++)
            if (title.equals(r.tiles.get(i).title) && (sub == null ? r.tiles.get(i).subtitle == null : sub.equals(r.tiles.get(i).subtitle))) { col = i; break; }
        tabBefore = -1;
        tabOn.snap(1);
        focusChanged(false);
        stripTarget(false);
        if (b.getBoolean(S_PAGE) && isGame(focusedTile())) {
            openPage();
            pill = Math.max(0, Math.min(b.getInt(S_PILL), pillCount - 1));
            pillSel.snap(pill);
            pageIn.snap(PAGE_SPAN);
            pageFade.snap(1);
            pageRise.snap(0);
        }
        int s = b.getInt(S_SHEET);
        if (s != NONE) {
            // (the sheet it opened for (L3's sort comes back as itself); its row only if the listener gave the same menu
            // again: a menu further down, which the listener doesn't keep, comes back as the options on their first row)
            openSheet(s, b.getInt(S_SHEET_FOR, SHEET_OPTIONS) == SHEET_SORT ? SHEET_SORT : SHEET_OPTIONS);
            sheetSel = b.getInt(S_SHEET_MENU, sheetMenu) != sheetMenu ? 0 : Math.max(0, Math.min(b.getInt(S_SHEET_ROW), sheetCount - 1));
            sheetSelY.snap(sheetSel);
            sheetIn.snap(1);
            sheetSlide.snap(1);
        }
        hints();
        a11y();
        invalidate();
        return true;
    }

    /** the games folder really used ("SD card/roms"), said on the empty panel */
    public void setFolder(String f) {
        folderRaw = f == null ? "" : f;
        String s = folderRaw.isEmpty() ? "" : getContext().getString(R.string.top_games_folder, Lang.isolate(folderRaw));
        if (s.equals(folder)) return;
        folder = s;
        invalidate();
    }
    private String folderRaw = "";

    /** why the panel is empty, when it is (EMPTY_GAMES, EMPTY_NO_ACCESS, EMPTY_UNREAD): its words and pill change */
    public void setEmpty(int why) {
        if (why < EMPTY_GAMES || why > EMPTY_UNREAD) why = EMPTY_GAMES;
        if (why == emptyWhy) return;
        emptyWhy = why;
        emptyFor = -1;
        hints();
        a11y();
        invalidate();
    }

    public int emptyWhy() { return emptyWhy; }

    /**
     * A notice that stays on the screen until it is taken away (null): safe mode after a crash, the storage full. Under
     * the status, at the right, clear of the hero's words: its title (a calm ring with an "i") and, below, what it means
     * on up to two lines; it fades in and out (effects), and TalkBack reads it after the status.
     */
    public void setNotice(String title, String body) {
        if (title != null && title.isEmpty()) title = null;
        if (java.util.Objects.equals(title, noticeTitle) && java.util.Objects.equals(body, noticeBody)) return;
        if (title != null) {
            noticeTitle = title; noticeBody = body; noticeFor = -1; noticeIn.to(1);
            // (its lines made here, not in the frame that first draws it: onDraw allocates nothing)
            if (getWidth() > 0) noticeLayout();
        }
        else noticeIn.to(0);
        a11y();
        invalidate();
    }

    /** the notice's words while it shows (tests) */
    String notice() { return noticeIn.target > 0 ? noticeTitle : null; }

    /** the notice's box as laid out, {left, top, right, bottom} (tests) */
    float[] noticeBox() { noticeLayout(); return new float[] { noticeL, noticeT, noticeR, noticeT + noticeH }; }

    /** the notice's words all drawn: the title not cut, the body whole on its lines (tests) */
    boolean noticeWhole() {
        noticeLayout();
        if (noticeTitle == null || !noticeTitle.equals(noticeTitleCut)) return false;
        if (noticeBody == null || noticeBody.isEmpty()) return true;
        if (noticeLines[noticeLines.length - 1] != null && noticeLines[noticeLines.length - 1].endsWith("\u2026")) return false;
        StringBuilder drawn = new StringBuilder();
        for (String l : noticeLines) if (l != null) drawn.append(l);
        return drawn.toString().replace("-", "").replaceAll("\\s+", "").equals(noticeBody.replace("-", "").replaceAll("\\s+", ""));	// (not shown: a pattern, for tests)
    }

    /** the error chip's ink: the error color darkened to an "on error" (the palette has no such role here) */
    static int errorInk(Tokens t) { return Draw.mix(t.error, 0xFF000000, 0.78f); }

    /**
     * A start failed: the hero's chips give way for ERROR_MS to one chip in the error color saying why in a few words
     * ("No emulator for Dreamcast"); setup: there is a way to set it up, and the action pill reads "Set up" meanwhile
     * (A then asks the listener's setup). Moving the focus takes it away.
     */
    public void failed(String chip, boolean setup) {
        if (chip == null || chip.isEmpty()) return;
        error = chip;
        errorSetup = setup;
        errorIn.to(1);	// (from where it is: a second failure while it shows does not blink it)
        removeCallbacks(errorEnd);
        postDelayed(errorEnd, ERROR_MS);
        hints();
        a11y();
        invalidate();
    }

    /** out of its window (Home ended, or the view made again for a new font size): nothing left posted for it */
    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(errorEnd);
        removeCallbacks(footSwap);
        removeCallbacks(longPress);
    }

    private void clearError() {
        if (error == null || errorIn.target == 0) return;
        errorIn.to(0);
        errorSetup = false;
        removeCallbacks(errorEnd);
        hints();
        a11y();
        invalidate();
    }

    /** the error chip shows (or is on its way in) */
    private boolean erring() { return error != null && errorIn.target > 0; }

    /** what the action pill says: what A does, or "Set up" after a failed start that can be set up */
    private String actionShown() { return erring() && errorSetup ? w.setUp : action; }

    // ---- the game page -----------------------------------------------------------------------------------------------

    private boolean pageGone;	// (its game was hidden: the cover fades where it is instead of flying back)

    private void openPage() {
        Tile f = focusedTile();
        if (!isGame(f)) return;
        clearError();
        // (X again while the page closes: it comes back from where it is, its motion carried on, no jump)
        boolean back = pageTile == f && !pageGone && (pageIn.moving() || pageFade.moving());
        page = true;
        pageGone = false;
        pageTile = f;
        pill = 0;
        pillSel.snap(0);
        pageFacts = listener != null ? listener.page(f) : null;
        if (listener != null && f.image != null && f.pageImage == null) {
            int ch = Math.round(PAGE_COVER_H * d.dp);
            listener.pageCover(f, Math.round(ch * coverAspect(f)), ch);
        }
        pageRows();
        pageIn.retarget(PAGE_SPAN);
        pageFade.retarget(1);
        if (!back) pageRise.snap(1);
        pageRise.retarget(0);
        hints();
        a11y();
        invalidate();
    }

    private void closePage() {
        if (!page) return;
        page = false;
        pageIn.to(0);
        pageFade.to(0);
        pageRise.to(1);
        hints();
        a11y();
        invalidate();
    }

    /** the game page's cover decoded for its size (Listener.pageCover); kept while the page shows t, let go after */
    public void setPageCover(Tile t, Bitmap b) {
        if (t == null || b == null || t != pageTile) return;
        t.pageImage = b;
        invalidate();
    }

    /** the game page's facts changed (a value chosen, an answer from hypnos-hwd): its pills again */
    public void setPage(Page p) {
        if (!page) return;
        pageFacts = p;
        pageRows();
        hints();
        a11y();
        invalidate();
    }

    // the page's geometry (dp): the panel above the foot, the cover standing out of its top, the pills along its foot
    private static final float PAGE_PANEL_H = 232, PAGE_PANEL_FOOT = 72, PAGE_COVER_H = 260, PAGE_COVER_OUT = 116,
            PAGE_PILL_H = 48, PAGE_PILL_GAP = 8, PAGE_ALPHA = 0.62f, PAGE_DIM = 0.9f, PAGE_SPAN = 100,
            PAGE_BAR_DIM = 0.6f;	// (how much the bar dims under the page)

    private float panelB() { return getHeight() - PAGE_PANEL_FOOT * d.dp; }
    private float panelT() { return panelB() - PAGE_PANEL_H * d.dp - pageTaller; }
    // the page's words' baselines from the panel's top (px), made with its rows: they move apart as the font scale
    // grows them, and the panel grows upwards (pageTaller, 56 dp at most) to keep them above the pills
    private String pageSys;
    private float pageSysY, pageName1Y, pageName2Y, pageFactsY, pageTaller;

    /** how much larger than at the default size a text size is drawn (px) */
    private float grown(float size) { return Math.max(0f, d.px(size) - size * d.dp); }
    private float coverAspect(Tile f) {
        Bitmap b = f == null ? null : f.image;
        return b == null ? 0.75f : Math.max(0.66f, Math.min(1.4f, b.getWidth() / (float) b.getHeight()));
    }
    private float pageTextX() { return (SIDE + 24) * d.dp + PAGE_COVER_H * d.dp * coverAspect(pageTile) + 32 * d.dp; }

    /** the page's words and pills, made when it opens or what it shows changes (never while drawing) */
    private void pageRows() {
        Tile f = pageTile;
        if (f == null) return;
        Page p = pageFacts;
        pillCount = 0;
        pills[pillCount++] = PILL_PLAY;
        pills[pillCount++] = PILL_FAV;
        if (p != null && p.perf != null) pills[pillCount++] = PILL_PERF;
        if (p != null && p.emulator != null) pills[pillCount++] = PILL_EMU;
        if (p == null || p.collections) pills[pillCount++] = PILL_COLL;
        pills[pillCount++] = PILL_HIDE;
        float x = 0, dp = d.dp;
        pillPad = 24;
        for (int i = 0; i < pillCount; i++) {
            int id = pills[i];
            pillLabel[i] = id == PILL_PLAY ? action : id == PILL_FAV ? (f.favourite ? w.unfavourite : w.favourite)
                    : id == PILL_PERF ? getContext().getString(R.string.top_performance_value, p.perf)
                    : id == PILL_EMU ? getContext().getString(R.string.top_emulator_value, Lang.isolate(p.emulator))
                    : id == PILL_COLL ? w.collections : w.hide;
            pillW[i] = pillWidth(i);
            pillX[i] = x;
            x += pillW[i] + PAGE_PILL_GAP * dp;
        }
        // the pills stay inside the panel: too long, they are made tighter, then Collections keeps its glyph alone,
        // then the values lose their names ("Emulator · " goes first), then Favourite keeps its star alone (icon
        // chips, their names still said by TalkBack and in the foot), and only then the emulator's value is cut
        float room = getWidth() - 2 * (SIDE + 24) * dp;
        if (getWidth() > 0 && x - PAGE_PILL_GAP * dp > room) {
            for (int pass = -1; pass < 5 && x - PAGE_PILL_GAP * dp > room; pass++) {
                for (int i = 0; i < pillCount; i++) {
                    int id = pills[i];
                    if (pass == -1) pillPad = 16;
                    if (pass == 0 && id == PILL_COLL) pillLabel[i] = "";
                    if (pass == 1 && id == PILL_EMU) pillLabel[i] = p.emulator;
                    if (pass == 2 && id == PILL_PERF) pillLabel[i] = p.perf;
                    if (pass == 3 && id == PILL_FAV) pillLabel[i] = "";
                    if (pass == 4 && id == PILL_EMU) {
                        d.text.setTypeface(d.medium);
                        d.text.setTextSize(d.px(Tokens.TITLE_MEDIUM));
                        float over = x - PAGE_PILL_GAP * dp - room;
                        pillLabel[i] = d.cut(p.emulator, Math.max(48 * dp, d.text.measureText(p.emulator) - over));
                    }
                }
                x = 0;
                for (int i = 0; i < pillCount; i++) {
                    pillW[i] = pillWidth(i);
                    pillX[i] = x;
                    x += pillW[i] + PAGE_PILL_GAP * dp;
                }
            }
        }
        pill = Math.max(0, Math.min(pill, pillCount - 1));
        // the name: one line in the display size, or two of the headline size
        float avail = getWidth() - (SIDE + 24) * dp - pageTextX();
        d.text.setTypeface(d.medium);
        d.text.setTextSize(d.px(Tokens.DISPLAY_SMALL));
        String s = f.title == null ? "" : f.title;
        if (d.text.measureText(s) <= avail) { pageName[0] = s; pageName[1] = null; pageNameSize = Tokens.DISPLAY_SMALL; }
        else {
            pageNameSize = Tokens.HEADLINE_SMALL;
            d.text.setTextSize(d.px(pageNameSize));
            d.split(s, avail, pageName);
        }
        pageSysY = 35 * dp + grown(Tokens.TITLE_MEDIUM);
        // (the system's name cut to the panel after its badge: a long one never runs past the panel's edge)
        d.system(f);
        float badgeW = f.code == null || f.code.isEmpty() ? 0f : d.width(f.code, Tokens.LABEL_MEDIUM, d.medium) + 24 * dp;
        d.text.setTypeface(d.medium);
        d.text.setTextSize(d.px(Tokens.TITLE_MEDIUM));
        pageSys = f.subtitle == null ? null : d.cut(f.subtitle, avail - badgeW);
        float np = d.px(pageNameSize);
        pageName1Y = Math.max(pageNameSize == Tokens.DISPLAY_SMALL ? 84 * dp : 70 * dp, pageSysY + 11 * dp + np);
        pageName2Y = pageName1Y + Math.max(30 * dp, 1.25f * np);
        pageFactsY = Math.max(128 * dp, (pageName[1] == null ? pageName1Y : pageName2Y) + 28 * dp + grown(Tokens.BODY_LARGE));
        // (the pills' top is (PAGE_PANEL_H - 72) dp below the panel's top: the facts' descent and 8 dp stay above it)
        pageTaller = Math.min(56 * dp, Math.max(0f, pageFactsY + 14 * dp - (PAGE_PANEL_H - 24 - PAGE_PILL_H) * dp));
        String last = p == null || p.last == null ? "" : p.last;
        pageFacts1 = f.meta == null ? last : last.isEmpty() ? f.meta : getContext().getString(R.string.top_facts, f.meta, last);
    }

    /** pill i's width: its words and padding, and Favourite's star (18 dp, and 8 dp before words when it has them) */
    private float pillWidth(int i) {
        // (Favourite: its star; Collections: its shelf glyph; alone, an icon chip)
        float dp = d.dp, star = pills[i] != PILL_FAV && pills[i] != PILL_COLL ? 0 : pillLabel[i].isEmpty() ? 18 * dp : 26 * dp;
        return (pillLabel[i].isEmpty() ? 0 : d.width(pillLabel[i], Tokens.TITLE_MEDIUM, d.medium)) + 2 * pillPad * dp + star;
    }

    /** what A does on the chosen pill (the foot; Favourite's word even when its pill shows the star alone) */
    private String pillWord() {
        int id = pillCount == 0 ? PILL_PLAY : pills[pill];
        return id == PILL_PLAY ? action : id == PILL_FAV ? (pageTile != null && pageTile.favourite ? w.unfavourite : w.favourite)
                : id == PILL_PERF ? w.performance : id == PILL_EMU ? w.emulator : id == PILL_COLL ? w.collections : w.hide;
    }

    private void pillMove(int to) {
        pill = to;
        pillSel.to(to);
        hints();
        a11y();
        invalidate();
    }

    private void pagePress() {
        Tile t = pageTile;
        if (t == null || pillCount == 0) return;
        int id = pills[pill];
        if (id == PILL_PLAY) { closePage(); open(); }
        else if (id == PILL_FAV) { if (listener != null) listener.favourite(t); if (page) { pageRows(); hints(); } }
        else if (id == PILL_HIDE) { pageGone = true; closePage(); if (listener != null) listener.pageAction(t, PILL_HIDE); }
        else if (listener != null) listener.pageAction(t, id);
        a11y();
        invalidate();
    }

    private static boolean same(Tile a, Tile b) {
        return a.title != null && a.title.equals(b.title) && (a.subtitle == null ? b.subtitle == null : a.subtitle.equals(b.subtitle));
    }

    /**
     * The scene's picture: the focused game's screenshot, decoded by the activity once the focus has rested (null:
     * it has none; its cover is then stretched over the scene instead, which costs no memory). It fades in over
     * the one before. The view owns the screenshots it is given and recycles each once it is out: at most two at a
     * time, each no larger than the view's width by BACKDROP_H dp.
     */
    public void setBackdrop(Bitmap b) {
        boolean own = b != null, soft = false;
        Row r = row();
        if (b == null && heroTile != null && heroTile.image != null && r != null && !r.apps) { b = heroTile.image; soft = true; }
        if (b == backNow) return;
        if (backPrev != null && ownPrev) backPrev.recycle();
        backPrev = backNow; ownPrev = ownNow; softPrev = softNow;
        backNow = b; ownNow = own; softNow = soft;
        backIn.snap(0);
        backIn.to(1);
        invalidate();
    }

    /** the screenshots let go at once (the system asks for memory while Home is hidden): none until setBackdrop */
    public void releaseBackdrop() {
        if (backPrev != null && ownPrev) backPrev.recycle();
        if (backNow != null && ownNow) backNow.recycle();
        backPrev = backNow = null;
        ownPrev = ownNow = softPrev = softNow = false;
        backIn.snap(1);
        invalidate();
    }

    /** the focus and the cards near the view told to the listener again (Home back after memory was given back) */
    public void reportAgain() {
        if (listener != null && heroTile != null) listener.focused(heroTile);
        showing();
    }

    /**
     * The entrance (the first appearance after the process starts): drawn black until enterPlay(), which the activity
     * calls once the boot animation is gone (or at once when there was none).
     */
    public void enterWait() { in.await(); invalidate(); }

    /** the scene out of black (effects), the hero (its words rising), the tiles one by one, then the bar and the hints */
    public void enterPlay() { in.play(ENTER_CHROME + ENTER_SETTLE); invalidate(); }

    /** the tile just opened is starting: the loading indicator morphs on it until loaded() */
    public void launching(Tile t) {
        loadTile = t;
        loadStart = 0;	// (the next frame's time)
        loadIn.to(1);
        loadPop.snap(0.5f);
        loadPop.to(1);
        invalidate();
    }

    /** what was starting is up (animate false: the launcher is hidden, gone at once) or failed (it fades out) */
    public void loaded(boolean animate) {
        if (loadTile == null) return;
        loadIn.to(0);
        loadPop.to(0.5f);
        if (!animate) { loadIn.snap(0); loadPop.snap(0.5f); loadTile = null; }
        invalidate();
    }

    /** day: the short date beside the clock ("Mon, Dec 7"; empty: none); date: the long one, in the options sheet */
    public void setStatus(String time, String day, String date, int battery, boolean charging, int wifi) {
        this.time = time; this.day = day == null ? "" : day; this.date = date; this.battery = battery; this.charging = charging; this.wifi = wifi;
        pct = battery >= 0 ? Lang.percent(getContext(), battery) : "";
        stripTarget(true);
        a11y();
        invalidate();
    }

    // ---- geometry (dp, on the 8dp grid) ----------------------------------------------------------------------------
    /**
     * The most a screenshot for the scene is decoded to, in dp of height (the view's width at most across): half
     * the panel's height, 2 bytes a pixel, so one is about 1 MB on the Thor (two while they crossfade). It is drawn
     * over the whole screen under scrims, where a soft picture is what is wanted.
     */
    public static final float BACKDROP_H = 270;
    /** the size the dock's icons are made at (dp): the focused icon's */
    public static final float DOCK_ICON = Tokens.APP_TILE_FOCUSED;
    // the entrance (s): when each group's springs are released, how far things rise (dp), and how long the last
    // springs take to settle (the effects and standard spatial springs are within a hundredth of a pixel by then)
    private static final float ENTER_HERO = 0.06f, ENTER_ROWS = 0.14f, ENTER_CARD_STEP = 0.04f, ENTER_CHROME = 0.42f,
            ENTER_SETTLE = 0.45f, ENTER_HERO_RISE = 16, ENTER_ROW_RISE = 32, ENTER_CHROME_RISE = 8;
    // the boot animation's mark on the top display (make-bootanimation.py: a 480 px canvas centred at its native
    // size, the mark's centre 39 px above the canvas's, its radius 126 px), where the entrance's mark starts; and
    // when it starts flying to the bar (s)
    private static final float BOOT_MARK_R = 126, BOOT_MARK_DY = -39, ENTER_MARK = 0.12f, ENTER_MARK_LEFT = 0.1f;
    private static final int ENTER_CARDS = 8;	// (tiles after the eighth come in with it)
    // the bar's centre line and its tabs; the hero's system line, name and action row; the row's base line above the
    // foot; the gaps between tiles (wider beside the focused one); the hint bar; the sheet
    private static final float SIDE = 48, BAR_CY = 36, TAB_TOP = 16, TAB_H = 40, TAB_GAP = 8, BADGE_TOP = 124, SYS_BASE = 139,
            TITLE_BASE = 206, ACTION_TOP = 226, ACTION_H = 40, CHIP_H = 32, ROW_FOOT = 56, GAP = 16, GAP_FOCUS = 12,
            HINT_H = 40, SHEET_W = 380, SHEET_ROW = 48, TAB_LABEL = 200;

    private Row row() { return tab < rows.size() ? rows.get(tab) : null; }

    /** the tab of that id, or null (gone since: a collection deleted, a system's last game hidden) */
    public Row tabById(String id) {
        for (Row r : rows) if (r.id.equals(id)) return r;
        return null;
    }
    private float small(Row r) { return (r.apps ? Tokens.APP_TILE : Tokens.TILE) * d.dp; }
    private float big(Row r) { return (r.apps ? Tokens.APP_TILE_FOCUSED : Tokens.TILE_FOCUSED) * d.dp; }
    private float rowBase() { return getHeight() - ROW_FOOT * d.dp; }

    /**
     * A row's tiles all have one proportion: a system's take its covers' (the first cover that has come: between
     * 3:4 and square), a tab of several systems' games and the dock's icons are square.
     */
    private float aspect(Row r) {
        if (r.apps || r.big) return 1f;
        if (r.aspect == 0) {
            for (int i = 0; i < r.tiles.size() && i < 8; i++) {
                Bitmap b = r.tiles.get(i).image;
                if (b == null) continue;
                r.aspect = Math.max(0.72f, Math.min(1f, b.getWidth() / (float) b.getHeight()));
                break;
            }
        }
        return r.aspect != 0 ? r.aspect : 0.75f;
    }

    /** from one tile's left edge to the next one's, at rest */
    private float step(Row r) { return small(r) * aspect(r) + GAP * d.dp; }

    /**
     * How far the row is scrolled with the focus at p: the focused tile is the third from the left once the row is
     * longer than the screen, until the row's end comes into view.
     */
    private float scroll(Row r, float p) {
        float st = step(r), view = getWidth() - 2 * SIDE * d.dp;
        float total = r.tiles.size() * st - GAP * d.dp + (big(r) - small(r)) * aspect(r) + 2 * GAP_FOCUS * d.dp;
        return Math.max(0f, Math.min(Math.max(0f, total - view), (p - 2) * st));
    }

    private void clampFocus() {
        tab = Math.max(0, Math.min(tab, rows.size() - 1));
        Row r = row();
        col = Math.max(0, Math.min(col, (r == null ? 0 : r.tiles.size()) - 1));
    }

    /** the focused tile's place in the shown row (the listener's showing(): its covers first) */
    public int focusIndex() { return col; }

    public Tile focusedTile() {
        Row r = row();
        return r != null && col >= 0 && col < r.tiles.size() ? r.tiles.get(col) : null;
    }

    private boolean isGame(Tile t) { Row r = row(); return t != null && r != null && !r.apps; }

    /** focus moved: its place along the row and the tile's growth on their springs, the hero's words, the foot */
    private void focusChanged(boolean animate) {
        clampFocus();
        Row r = row();
        if (animate) {
            if (col != shareCol) retarget();
            pos.retarget(col);	// (a key mid-move: the row carries its speed into the new target)
        } else {
            pos.snap(col);
            resetShares();
        }
        Tile now = focusedTile();
        if (now != litTile) {
            // the newly focused tile pops, from the size it has in the row at this moment
            if (animate) { grow.snap(growFrom); grow.to(1); } else grow.snap(1);
            press.snap(0);
            litTile = now;
        }
        ringAlpha.to(touchHid ? 0 : 1);
        if (r != null) cols.put(r.id, col);
        int count = r == null ? 0 : r.tiles.size();
        place = now == null || count < 2 ? "" : getContext().getString(R.string.top_place, Lang.number(getContext(), col + 1), Lang.number(getContext(), count));
        // (a long row in A to Z order: its letter too, where up and down jump from)
        if (now != null && lettered(r)) place = getContext().getString(R.string.top_place_letter, letter(now), place);
        action = actionFor(r);
        if (now != null && getWidth() > 0) heroLayout(now);
        boolean apps = r != null && r.apps;
        if (now != heroTile && now != null && heroTile != null && heroApps == apps && same(now, heroTile)) {
            // the same game (a tab change onto it in another row, a refill): nothing on screen changes
            if (heroPrev == heroTile) heroPrev = now;
            heroTile = now;
        } else if (now != heroTile) {
            clearError();	// (the error was about the game the focus left)
            // the hero: the words before fade out first, then the new ones fade in and rise; the scene's colour goes
            // from the one it shows to the new picture's. A key's repeat (held): at once, nothing fades
            boolean steady = now != null && heroTile != null && heroApps == apps && sameSystem(now, heroTile);
            float v = heroIn.value, newA = heroInAlpha(v), oldA = heroPrev != null ? heroPrevAlpha * heroOutAlpha(v) : 0f;
            if (!(animate || fadeHero) || quick) heroPrev = null;
            else if (newA >= oldA) { heroPrev = heroTile; heroPrevAlpha = newA; heroPrevApps = heroApps; }
            else heroPrevAlpha = oldA;	// (the new words had not shown yet: the old ones go on fading from where they are)
            // (the system line on screen is the one kept only if it is shown in full: steady, or the last words' in full)
            heroSteady = steady && (heroPrev == null || heroSteady || heroPrev == heroTile && newA > 0.99f);
            heroTile = now;
            heroApps = apps;
            tintFrom = Draw.mix(tintFrom, tintTo, tint.value);
            tintTo = now == null ? d.t.surface : Draw.tint(d.t.surface, now.average != 0 ? now.average : d.container(now));
            tint.snap(0);
            tint.to(1);
            boolean fade = (animate || fadeHero) && !quick;
            heroIn.snap(fade ? 0 : 1);
            heroIn.to(1);
            heroRise.snap(fade ? 1 : 0);
            heroRise.to(0);
        }
        float lift = sysLiftFor(now);
        if ((animate || fadeHero) && !quick) sysLift.to(lift); else sysLift.snap(lift);
        hints();
        art(now, r != null && r.apps, (animate || fadeHero) && !quick);
        if (listener != null && now != null) listener.focused(now);
        showing();
        a11y();
        invalidate();
    }

    /** the row at rest on the focus: the focused tile has all of the growth */
    private void resetShares() {
        shareN = 0;
        shareCol = col;
        posFrom = col;
        jump = false;
        leaveK = -1;
        leave.snap(0);
        growFrom = 1f;
    }

    /** how far the focus has come from posFrom to shareCol with pos at p: 0 to 1 */
    private float progress(float p) {
        float span = shareCol - posFrom;
        if (Math.abs(span) < 1e-4f) return 1f;
        return Math.max(0f, Math.min(1f, (p - posFrom) / span));
    }

    /** tile k's share of the focus's growth in the shown row with pos at p (its place in the row) */
    private float share(int k, float p) {
        float s = progress(p), g = k == shareCol ? s : 0f;
        for (int i = 0; i < shareN; i++) if (shareK[i] == k) g += (1f - s) * shareV[i];
        return g;
    }

    /** a tile's share in a row: the shown one's (share), or a row going out's (the two the focus is between) */
    private float share(boolean current, int k, float p) {
        if (current) return share(k, p);
        float d = Math.abs(p - k);
        return d < 1f ? 1f - d : 0f;
    }

    /** the focused tile's growth as drawn: its own spring, or (a jump) no more than its share */
    private float focusGrowth(float p) {
        float g = grow.value;
        return jump ? Math.min(g, share(shareCol, p)) : g;
    }

    /**
     * The focus moved on (to col) from shareCol: the shares as they are now (what the tile left had drawn above
     * its share shrinks away on leave) become where the new move starts from.
     */
    private void retarget() {
        float p = pos.value, s = progress(p);
        int n = 0;
        for (int i = 0; i < shareN; i++) n = addShare(n, shareK[i], (1f - s) * shareV[i]);
        n = addShare(n, shareCol, s);
        // (tiny shares dropped, then the largest SHARES kept)
        shareN = 0;
        for (int i = 0; i < n; i++) if (tmpV[i] > 0.004f) { tmpK[shareN] = tmpK[i]; tmpV[shareN++] = tmpV[i]; }
        while (shareN > SHARES) {
            int least = 0;
            for (int i = 1; i < shareN; i++) if (tmpV[i] < tmpV[least]) least = i;
            tmpK[least] = tmpK[shareN - 1]; tmpV[least] = tmpV[--shareN];
        }
        float sum = 0f;
        for (int i = 0; i < shareN; i++) sum += tmpV[i];
        for (int i = 0; i < shareN; i++) { shareK[i] = tmpK[i]; shareV[i] = sum > 0f ? tmpV[i] / sum : 0f; }
        // the tile left: drawn at its focused growth until now, at its share from now on, the difference shrinking away
        int was = shareCol;
        float drawnWas = focusGrowth(p), leftOver = leaveK >= 0 ? leave.value : 0f;
        int leftK = leaveK;
        posFrom = p;
        shareCol = col;
        jump = Math.abs(col - p) > 1.05f;
        float shareWas = share(was, p);
        leaveK = was;
        leave.snap(drawnWas - shareWas);
        leave.to(0);
        // the new focused tile starts from what it has now (and what it had left over, if it was the tile just left)
        growFrom = share(col, p) + (leftK == col ? leftOver : 0f);
    }

    private int addShare(int n, int k, float v) {
        for (int i = 0; i < n; i++) if (tmpK[i] == k) { tmpV[i] += v; return n; }
        tmpK[n] = k;
        tmpV[n] = v;
        return n + 1;
    }

    /** the tiles of the shown row in view around the focus, and a screen's width more on each side, told to the listener */
    private void showing() {
        Row r = row();
        if (listener == null || r == null || r.tiles.isEmpty() || getWidth() == 0) return;
        int per = (int) Math.ceil(getWidth() / step(r));
        listener.showing(r, Math.max(0, col - 2 * per), Math.min(r.tiles.size() - 1, col + 2 * per));
    }

    /**
     * The hero's name for a tile (kept in the tile): in the largest display size it fits in on one line, or, too
     * long for the smallest, on two lines of the headline size, balanced (the system line above moves up for them).
     */
    private void heroLayout(Tile f) {
        float avail = getWidth() * Tokens.SCENE_TEXT - SIDE * d.dp;
        if (f.heroFor == avail && f.hero != null) return;
        String s = f.title == null ? "" : f.title;
        f.heroFor = avail;
        f.hero2 = f.hero3 = null;
        d.text.setTypeface(d.medium);
        for (float size : HERO_SIZES) {
            d.text.setTextSize(d.px(size));
            if (d.text.measureText(s) > avail) continue;
            f.hero = s;
            f.heroSize = size;
            return;
        }
        // two lines: the headline sizes, largest first (the M3 way: a step down the type scale, not a squeeze), the
        // first that holds the whole name; at the smallest, broken as it must be
        boolean whole = false;
        for (float size : HERO_SIZES_TWO) {
            d.text.setTextSize(d.px(size));
            f.heroSize = size;
            if (whole = balance(s, avail, two)) break;
        }
        // (at the largest font scales the headline sizes come close together and two lines of the smallest may not
        // hold a long name: three lines then, of headline small or title large, the system line lifted further, before
        // any cut)
        if (!whole) for (float size : HERO_SIZES_THREE) {
            d.text.setTextSize(d.px(size));
            if (three(s, avail, f)) { f.heroSize = size; return; }
        }
        f.hero = two[0];
        f.hero2 = two[1];
    }

    /** a name on three lines of the current size, each inside avail, the longest as short as can be; false: none fits */
    private boolean three(String s, float avail, Tile f) {
        float score = Float.MAX_VALUE;
        int bi = -1, bj = -1;
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            float a = d.text.measureText(s, 0, i);
            if (a > avail) break;
            for (int j = s.indexOf(' ', i + 1); j > 0; j = s.indexOf(' ', j + 1)) {
                float b = d.text.measureText(s, i + 1, j), c = d.text.measureText(s, j + 1, s.length());
                if (b > avail) break;
                if (c > avail) continue;
                float sc = Math.max(a, Math.max(b, c));
                if (sc < score) { score = sc; bi = i; bj = j; }
            }
        }
        if (bi < 0) return false;
        f.hero = s.substring(0, bi);
        f.hero2 = s.substring(bi + 1, bj);
        f.hero3 = s.substring(bj + 1);
        return true;
    }

    /** the system line's lift over the hero's name, in 32 dp: two lines 1, three lines (56 dp: clear of the tabs) more */
    private static float sysLiftFor(Tile f) { return f == null || f.hero2 == null ? 0f : f.hero3 == null ? 1f : 56f / 32f; }

    private static final float[] HERO_SIZES_TWO = { Tokens.HEADLINE_LARGE, Tokens.HEADLINE_MEDIUM, Tokens.HEADLINE_SMALL };
    private static final float[] HERO_SIZES_THREE = { Tokens.HEADLINE_SMALL, Tokens.TITLE_LARGE };

    private final String[] two = new String[2];

    /**
     * A name on two lines of about the same length (d.text's size), broken between words, a break after a colon or
     * a dash preferred ("The Legend of Zelda: / The Minish Cap"); a name no break fits is split as Draw.split does.
     * Returns whether the name is whole (false: split as Draw.split does, cut or broken).
     */
    private boolean balance(String s, float avail, String[] out) {
        out[1] = null;
        if (d.text.measureText(s) <= avail) { out[0] = s; return true; }	// (one line of the headline size fits)
        int best = -1;
        float score = Float.MAX_VALUE;
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            float a = d.text.measureText(s.substring(0, i)), b = d.text.measureText(s.substring(i + 1));
            if (a > avail || b > avail) continue;
            char end = s.charAt(i - 1);
            float sc = Math.max(a, b) * (end == ':' || end == '-' ? 0.85f : 1f);
            if (sc < score) { score = sc; best = i; }
        }
        if (best < 0) { d.split(s, avail, out); return false; }
        out[0] = s.substring(0, best);
        out[1] = s.substring(best + 1);
        return true;
    }

    /** the dock's hero art follows the focus (see ART): a new app's shape, colour and icon; shown only in the dock */
    private void art(Tile now, boolean apps, boolean animate) {
        boolean show = apps && now != null;
        artShow.to(show ? 1 : 0);
        if (!show) return;
        if (now == artNow || artNow != null && same(now, artNow)) { artNow = now; artCol = col; return; }
        boolean fresh = artNow == null || artShow.value < 0.02f;
        float p = artMorph.value;
        float[] shape = ART[Math.floorMod(col, ART.length)];
        for (int i = 0; i < Shapes.N; i++) { artFrom[i] += (artTo[i] - artFrom[i]) * p; artTo[i] = shape[i]; }
        artColFrom = fresh ? artColour(now) : Draw.mix(artColFrom, artColTo, Math.max(0f, Math.min(1f, artSwap.value)));
        artColTo = artColour(now);
        if (fresh) {
            // (the dock's tab comes: the art fades in and grows into place, in its own shape)
            System.arraycopy(shape, 0, artFrom, 0, Shapes.N);
            artMorph.snap(1);
            artSwap.snap(1);
            artWas = null;
            if (animate) { artPop.snap(0.86f); artPop.to(1); } else artPop.snap(1);
        } else {
            artMorph.snap(0);
            artMorph.to(1);
            artTurn.retarget(artTurn.target + ART_TURN * (col >= artCol ? 1 : -1));
            if (animate) {
                artWas = artNow;
                artSwap.snap(0);
                artSwap.to(1);
                artPop.snap(0.86f);
                artPop.to(1);
            } else { artWas = null; artSwap.snap(1); }
        }
        artNow = now;
        artCol = col;
    }

    /** the art's shape colour for an app: a quiet tone of its icon's colour on the surface (never loud behind the words) */
    private int artColour(Tile f) {
        return Draw.mix(d.t.surfaceContainerHigh, f.average != 0 ? f.average : d.container(f), 0.42f);
    }

    /** the dock's hero art (see ART) */
    private void drawArt(Canvas c) {
        float show = artShow.value * in.alpha(ENTER_HERO);
        drawnArt = null;
        if (show < 0.004f || artNow == null) return;
        drawnArt = artNow;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), cx = W * 0.72f, cy = 230 * dp + in.rise(ENTER_HERO) * ENTER_HERO_RISE * dp;
        float rad = ART_R * dp * (0.92f + 0.08f * artPop.value), turn = artTurn.value, m = artMorph.value;
        int colour = Draw.mix(artColFrom, artColTo, Math.max(0f, Math.min(1f, artSwap.value)));
        d.fade = show;
        // behind: the same shape, larger and fainter, turned the other way
        d.shapeFill(c, artFrom, artTo, m, cx, cy, rad * 1.1f, -turn * 0.6f + 20f, Draw.withAlpha(t.primary, 0.08f));
        d.shapeFill(c, artFrom, artTo, m, cx, cy, rad, turn, colour);
        // the icon: the one before out first, then the new one in, growing (on its own spring)
        float v = artSwap.value, ir = rad * 0.5f;
        if (artWas != null && heroOutAlpha(v) > 0.004f) {
            d.fade = show * heroOutAlpha(v);
            d.shaped(c, artWas, cx, cy, ir * (0.9f + 0.1f * heroOutAlpha(v)), Shapes.CIRCLE, Shapes.CIRCLE, 0f, 0f);
        }
        float a = artWas != null ? heroInAlpha(v) : 1f;
        if (a > 0.004f) {
            d.fade = show * a;
            d.shaped(c, artNow, cx, cy, ir * artPop.value, Shapes.CIRCLE, Shapes.CIRCLE, 0f, 0f);
        }
        d.fade = 1f;
    }

    /** the hero's new words' opacity for heroIn at v: none until the old ones are gone (HERO_OUT), then in */
    static float heroInAlpha(float v) { return Math.max(0f, Math.min(1f, (v - HERO_OUT) / (1f - HERO_OUT))); }
    /** the old words' opacity for heroIn at v (times what they had when they started going) */
    static float heroOutAlpha(float v) { return Math.max(0f, Math.min(1f, 1f - v / HERO_OUT)); }

    private static boolean sameSystem(Tile a, Tile b) {
        return (a.subtitle == null ? b.subtitle == null : a.subtitle.equals(b.subtitle)) && (a.code == null ? b.code == null : a.code.equals(b.code));
    }
    private static final float[] HERO_SIZES = { Tokens.DISPLAY_LARGE, Tokens.DISPLAY_MEDIUM, Tokens.DISPLAY_SMALL };

    /** what the buttons do where the focus is, for the foot (and for the checks), fitted to the foot's width */
    private void hints() {
        hintsWanted();
        fitFoot();
    }

    // the foot fitted to its width (a longer language, a larger font): first the buttons at the right keep their glyphs
    // and lose their words (footBare), then the least important hints at the left go from the end (hintShown: the
    // first ones drawn). TalkBack still hears every hint (hintLine).
    private int hintShown;
    private boolean footBare;

    private void fitFoot() {
        hintShown = hintCount;
        footBare = false;
        if (getWidth() == 0) return;
        Draw d = dc;
        float dp = d.dp, gap = 28 * dp, room = getWidth() - 2 * SIDE * dp - 16 * dp, left = 0;
        for (int i = 0; i < hintCount; i++) left += d.hintWidth(hintButton[i], hintWord[i]) + gap;
        if (left + rightFootW(false) <= room) return;
        footBare = true;
        float right = rightFootW(true);
        while (hintShown > 1 && left + right > room) {
            hintShown--;
            left -= d.hintWidth(hintButton[hintShown], hintWord[hintShown]) + gap;
        }
    }

    /** the foot's buttons at the right, their width (bare: their glyphs without words) */
    private float rightFootW(boolean bare) {
        Draw d = dc;
        float dp = d.dp, gap = 28 * dp, sum = 0;
        if (!overlay() && rows.size() > 1) sum += l1Width() + d.hintWidth(key(w.r1), bare ? "" : w.system) + gap;
        if (!overlay() && other) sum += d.hintWidth(key(w.select_), bare ? "" : w.apps) + gap;
        if (pageHint) sum += d.hintWidth(key(w.l2), "") + 6 * dp + d.hintWidth(key(w.r2), bare ? "" : w.page) + gap;
        if (letterHint) sum += d.updownWidth(w.letter) + gap;
        return sum;
    }

    private void hintsWanted() {
        Draw d = dc;
        hintCount = 0;
        pageHint = letterHint = false;
        Tile f = focusedTile();
        if (sheet != NONE) { hint(w.a, w.select); hint(w.b, w.back); return; }
        if (page) { hint(w.a, pillWord()); hint(w.y, pageTile != null && pageTile.favourite ? w.unfavourite : w.favourite); hint(w.b, w.back); return; }
        Row er = row();
        if (f == null && er != null && er.tiles.isEmpty()) hint(w.a, w.whyAction[emptyWhy]);
        if (f != null) hint(w.a, actionShown());
        if (isGame(f)) { hint(w.x, w.details); hint(w.y, f.favourite ? w.unfavourite : w.favourite); }
        if (options.length > 0) hint(w.start, w.options);
        Row r = row();
        if (r == null || getWidth() == 0) return;
        // (the room fitFoot gives the foot: a Page hint admitted here always fits with every word; before, 16 dp more
        // here than there, and a hint that fit only bare made fitFoot take the right's words away to keep it)
        float dp = d.dp, gap = 28 * dp, room = getWidth() - 2 * SIDE * dp - 16 * dp;
        for (int i = 0; i < hintCount; i++) room -= d.hintWidth(hintButton[i], hintWord[i]) + gap;
        if (other) room -= d.hintWidth(key(w.select_), w.apps) + gap;
        if (rows.size() > 1) room -= l1Width() + d.hintWidth(key(w.r1), w.system) + gap;
        // a row longer than the screen: L2 and R2 page through it, and (A to Z) up and down jump a letter, when the
        // foot has room for them between what is at its left and at its right
        if (r.tiles.size() > perScreen(r)) {
            float page = d.hintWidth(key(w.l2), "") + 6 * dp + d.hintWidth(key(w.r2), w.page) + gap, letters = d.updownWidth(w.letter) + gap;
            pageHint = room >= page;
            letterHint = pageHint && lettered(r) && room >= page + letters;
            if (pageHint) room -= page;
            if (letterHint) room -= letters;
        }
        // L3: this shelf's sort and filter; R3: the game played last, from any other tab. The least needed: only in
        // the room left after everything else, never taking a word from another hint
        if (r.sortable && !r.tiles.isEmpty()) {
            float sort = d.hintWidth(key(w.l3), w.sort) + gap;
            if (room >= sort) { hint(w.l3, w.sort); room -= sort; }
        }
        if (lastGame() >= 0 && !Systems.RECENTS.equals(r.id) && room >= d.hintWidth(key(w.r3), w.last) + gap) hint(w.r3, w.last);
    }

    private boolean pageHint, letterHint;

    /** how many tiles at rest a screen holds (a page: what L2 and R2 move by) */
    private int perScreen(Row r) {
        return Math.max(1, (int) ((getWidth() - 2 * SIDE * d.dp) / step(r)));
    }

    /**
     * a system's row of more than two screens: in A to Z order (Library sorts it), so up and down jump by letter and
     * the place chip names the letter (a shorter row is quicker to page through)
     */
    private boolean lettered(Row r) { return r != null && !r.apps && !r.big && r.byName && getWidth() > 0 && r.tiles.size() > 2 * perScreen(r); }

    /** a tile's letter for the jump: its initial, or "#" for a name that starts with a digit or a sign */
    private static String letter(Tile t) { return Character.isLetter(t.initial.charAt(0)) ? t.initial : "#"; }

    /** the first tile of the next letter (dir 1); dir -1: the first of its own letter, or of the one before if there already */
    private static int letterJump(Row r, int from, int dir) {
        List<Tile> l = r.tiles;
        String at = letter(l.get(from));
        if (dir > 0) {
            for (int k = from + 1; k < l.size(); k++) if (!letter(l.get(k)).equals(at)) return k;
            return l.size() - 1;
        }
        int k = from;
        while (k > 0 && letter(l.get(k - 1)).equals(at)) k--;
        if (k < from || k == 0) return k;
        String prev = letter(l.get(k - 1));
        while (k > 0 && letter(l.get(k - 1)).equals(prev)) k--;
        return k;
    }

    /** the tiles a held left or right moves by: one, then two after about half a second of repeats, then four */
    private static int stride(KeyEvent e) {
        int n = e == null ? 0 : e.getRepeatCount();
        return n >= 24 ? 4 : n >= 8 ? 2 : 1;
    }

    /** the focus to tile to of the shown row (clamped), on the row's springs; false: it was there already */
    private boolean moveTo(int to) {
        Row r = row();
        if (r == null || r.tiles.isEmpty()) return false;
        to = Math.max(0, Math.min(r.tiles.size() - 1, to));
        if (to == col) return false;
        col = to;
        focusChanged(true);
        return true;
    }

    private void hint(String button, String word) { hintButton[hintCount] = key(button); hintWord[hintCount++] = word; }

    /**
     * a pad button's name as the foot shows it now: the pad's, or while a keyboard is in use the keyboard's key that
     * does the same (Input.keyFor; HomeActivity maps the keys: Input.pad)
     */
    private String key(String button) {
        if (footKind != Input.KEYS) return button;
        if (button == w.a) return w.ka;
        if (button == w.b) return w.kb;
        if (button == w.x) return w.kx;
        if (button == w.y) return w.ky;
        if (button == w.l1) return w.kl1;
        if (button == w.r1) return w.kr1;
        if (button == w.l2) return w.kl2;
        if (button == w.r2) return w.kr2;
        if (button == w.select_) return w.kselect;
        if (button == w.l3) return w.kl3;
        if (button == w.r3) return w.kr3;
        if (button == w.start) return w.kstart;
        return button;
    }

    /** the foot's L1 glyph and its gap before R1; none with a keyboard (Ctrl+Tab alone names the pair) */
    private float l1Width() { return footKind == Input.KEYS ? 0f : dc.hintWidth(w.l1, "") + 6 * dc.dp; }

    // ---- the tabs --------------------------------------------------------------------------------------------------

    /** a tab's pill, opened to its name */
    private float tabFull(Row r) { return (14 + 22 + 8 + 18) * dc.dp + r.labelW; }

    private float statusW() {
        Draw d = dc;
        float dp = d.dp;
        return (16 + 14 + 22 + 12 + 26 + 8 + 16) * dp + dayW() + d.width(time, Tokens.TITLE_MEDIUM, d.medium) + d.width(pct, Tokens.LABEL_LARGE, d.medium);
    }

    /** the short date before the clock, and its gap (0: none) */
    private float dayW() { return day.isEmpty() ? 0f : dc.width(day, Tokens.LABEL_LARGE, dc.medium) + 10 * dc.dp; }

    /** where the strip of tabs starts, and how wide it may be (to the status, less R1's place) */
    // (the room for L1 at one end of the strip and R1 at the other: the wider of the two, so the strip is laid out the
    // same whichever end each is at, left to right or right to left)
    private float shoulderW() { return Math.max(dc.width(w.l1, Tokens.LABEL_MEDIUM, dc.medium), dc.width(w.r1, Tokens.LABEL_MEDIUM, dc.medium)); }
    private float stripLeft() { return (SIDE + 48) * dc.dp + (rows.size() > 1 ? shoulderW() + 24 * dc.dp : 0); }
    private float stripAvail() {
        float r1 = rows.size() > 1 ? shoulderW() + 24 * dc.dp : 0;
        return getWidth() - (SIDE + 52 + 16) * dc.dp - statusW() - r1 - stripLeft();
    }

    /**
     * The strip scrolled so the shown tab, and a neighbour each side, are in it; its room (to the status pill, whose
     * width follows the clock and the battery's words) and R1's place after its last tab: all on springs, so a
     * status change or a tab change moves them, never jumps them (the first time, at once).
     */
    private void stripTarget(boolean animate) {
        Row r = row();
        if (r == null || getWidth() == 0) return;
        animate &= barPlaced;
        barPlaced = true;
        float dp = d.dp, one = (TAB_H + TAB_GAP) * dp, avail = stripAvail(), left = tab * one, w = tabFull(r);
        float content = (rows.size() - 1) * one + w, want = strip.target;
        if (left - one < want) want = left - one;
        if (left + w + one - avail > want) want = left + w + one - avail;
        want = Math.max(0f, Math.min(Math.max(0f, content - avail), want));
        float r1 = stripLeft() + Math.min(content - want + (TAB_GAP + 2) * dp, avail + 10 * dp);
        if (animate) { strip.to(want); stripRoom.to(avail); statusWidth.to(statusW()); r1At.to(r1); }
        else { strip.snap(want); stripRoom.snap(avail); statusWidth.snap(statusW()); r1At.snap(r1); }
    }

    private boolean barPlaced;
    // the strip before a change of the set of tabs, fading out before the new one fades in (stripIn, effects)
    private final List<Row> stripOld = new ArrayList<>();
    private int stripOldTab;
    private float stripOldX, stripOldR1, stripOldRoom;
    private final Spring stripIn = new Spring(1, Tokens.EFFECTS_DEFAULT);
    // (the strip's room, the status pill's width and R1's left edge, gliding: see stripTarget)
    private final Spring stripRoom = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.3f),
            statusWidth = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.3f), r1At = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.3f);
    /** how far (dp) a tab may stand past the strip's ends, fading out as it does: no hard cut, and none under L1 or R1 */
    private static final float STRIP_FADE = 12;

    /** another tab (dir: the side its row comes in from, 1 the right): its pill opens, its row slides in, the hero changes */
    private void setTab(int to, int dir) {
        if (to == tab || to < 0 || to >= rows.size()) return;
        rowOut = row();
        rowSwap = false;
        rowOutPos = pos.value;
        tabBefore = tab;
        tab = to;
        tabOn.snap(0);
        tabOn.to(1);
        rowIn.snap(0);
        rowIn.to(1);
        rowSlide.snap(dir);
        rowSlide.to(0);
        Integer kept = cols.get(rows.get(to).id);
        col = kept == null ? 0 : kept;
        clampFocus();
        pos.snap(col);
        resetShares();
        litTile = null;
        focusChanged(true);
        grow.snap(0.7f);	// (the row comes in with its focused tile still growing)
        grow.to(1);
        stripTarget(true);
        a11y();
        nodes.selected(nodeOf(N_TAB, tab));
    }

    // ---- the sheet -------------------------------------------------------------------------------------------------

    private void openSheet(int kind) { openSheet(kind, SHEET_OPTIONS); }

    /** the sheet opened: which (Listener.sheetOpening) asks the listener for its rows first */
    private void openSheet(int kind, int which) {
        if (which >= 0) sheetFor = which;
        if (listener != null) listener.sheetOpening(which, row());
        if (kind == OPTIONS && options.length == 0) return;
        // (opening, it is no change of menu: the words show at once, no crossfade from what it showed last time)
        sheetSwap.snap(1);
        sheet = sheetShown = kind;
        sheetSel = 0;
        sheetRows();
        sheetSelY.snap(0);
        sheetH.snap(sheetHeight());
        sheetIn.to(1);
        sheetSlide.to(1);
        hints();
        a11y();
        invalidate();
    }

    /** the sheet opened by the listener (a game page's Collections, a result): the rows it gave with setSheet */
    public void showSheet() { if (sheet == NONE) openSheet(OPTIONS, -1); }

    /** the sheet closed by the listener (a row that did what it says) */
    public void hideSheet() { closeSheet(); }

    private void closeSheet() {
        if (sheet == NONE) return;
        sheet = NONE;
        sheetIn.to(0);
        sheetSlide.to(0);
        hints();
        a11y();
        invalidate();
    }

    /** the sheet's rows and words, made when it opens or what it shows changes (never while drawing) */
    private void sheetRows() {
        sheetCount = Math.min(options.length, sheetRows.length);
        // (a row's words cut to the panel, its mark's room taken off: never past its edge in a long language)
        float room = (SHEET_W - 32 - 24) * d.dp;
        for (int i = 0; i < sheetCount; i++) {
            sheetMarks[i] = i < optionSwitch.length ? optionSwitch[i] : MARK_NONE;
            String s = options[i] == null ? "" : options[i];
            float r = sheetMarks[i] >= RADIO_OFF ? room - 40 * d.dp : room;
            sheetRows[i] = d.width(s, Tokens.TITLE_MEDIUM, d.medium) <= r ? s : d.cut(s, r);
        }
        sheetSel = Math.max(0, Math.min(sheetSel, sheetCount - 1));
        // the heading: its own size if it fits, else the title size, else cut; the line under it cut (never past the edge)
        float head = (SHEET_W - 48) * d.dp;
        String h = sheetHead();
        sheetHeadSize = Tokens.HEADLINE_SMALL;
        sheetHeadFit = null;
        if (d.width(h, Tokens.HEADLINE_SMALL, d.medium) > head) {
            sheetHeadSize = Tokens.TITLE_LARGE;
            if (d.width(h, Tokens.TITLE_LARGE, d.medium) > head) { d.text.setTypeface(d.medium); d.text.setTextSize(d.px(Tokens.TITLE_LARGE)); sheetHeadFit = d.cut(h, head); }
        }
        sheetLineFit = sheetSub != null && d.width(sheetSub, Tokens.BODY_MEDIUM, d.regular) > head ? d.cut(sheetSub, head) : null;
        sheetNoteLayout();
    }

    /** the note's lines for the panel's width (never while drawing; again when the width or the words change) */
    private void sheetNoteLayout() {
        float room = (SHEET_W - 48) * d.dp;
        if (sheetNoteFor == room) return;
        sheetNoteFor = room;
        d.text.setTypeface(d.regular);
        d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
        sheetNoteN = sheetNote == null || sheetNote.isEmpty() ? 0 : wrap(d, sheetNote, room, sheetNoteLines);
    }

    /** the note's line height (px) */
    private float sheetNoteLine() { return 1.45f * d.px(Tokens.BODY_MEDIUM); }

    /** the panel's height for the rows it shows now (px) */
    private float sheetHeight() { return sheetRowsTop() + sheetCount * sheetRowH() + 24 * d.dp; }

    private void sheetPress() {
        if (sheet == OPTIONS && (listener == null || !listener.option(sheetSel))) closeSheet();
        invalidate();
    }

    // the sheet's heading and date, and its rows, grow with the font scale (at 1: 64, 92 and 112 dp, rows of 48 dp)
    private float sheetHeadBase() { return (16 + 48) * d.dp + d.px(Tokens.HEADLINE_SMALL) - Tokens.HEADLINE_SMALL * d.dp; }
    // (the line under the heading kept clear of it in scripts with marks above and below the letters: Arabic's)
    private float sheetDateBase() {
        return sheetHeadBase() + 28 * d.dp + d.px(Tokens.BODY_MEDIUM) - Tokens.BODY_MEDIUM * d.dp + 0.25f * (d.px(Tokens.HEADLINE_SMALL) - Tokens.HEADLINE_SMALL * d.dp);
    }
    private float sheetRowsTop() { return sheetDateBase() + 20 * d.dp + (sheetNoteN > 0 ? sheetNoteN * sheetNoteLine() + 8 * d.dp : 0f); }
    private float sheetRowH() { return Math.max(SHEET_ROW * d.dp, 2.4f * d.px(Tokens.TITLE_MEDIUM)); }

    /**
     * the rows' scroll (px): none while they fit under the heading; more rows than the screen holds (six at a large
     * font size: Screen care and Show hidden games both there) scroll with the chosen row as it glides, in proportion,
     * so the chosen one is always whole in view (its top at s * (room - row) / (n - 1) of the room)
     */
    private float sheetScroll() {
        float rh = sheetRowH(), room = getHeight() - (16 + 24) * d.dp - sheetRowsTop(), over = sheetCount * rh - room;
        if (over <= 0 || sheetCount < 2 || room < rh) return Math.max(0f, Math.min(over, sheetSelY.value * rh));
        return over * Math.max(0f, Math.min(1f, sheetSelY.value / (sheetCount - 1)));
    }

    // ---- input -------------------------------------------------------------------------------------------------
    /** Start and the menu key (no constant for them in every SDK the sources build against) */
    private static final int KEY_START = 108, KEY_MENU = 82, KEY_L2 = 104, KEY_R2 = 105, KEY_L3 = 106, KEY_R3 = 107;

    /**
     * Right to left the screen is drawn mirrored, so a key that means a side of the screen means the other side of
     * the layout: left and right on the D-pad, L1 and R1, L2 and R2 keep meaning the screen's left and right (as
     * Android's focus search does), so right still goes to the card on the right, now the one before.
     */
    private int visual(int code) {
        if (!rtl) return code;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return KeyEvent.KEYCODE_DPAD_RIGHT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return KeyEvent.KEYCODE_DPAD_LEFT;
            case KeyEvent.KEYCODE_BUTTON_L1: return KeyEvent.KEYCODE_BUTTON_R1;
            case KeyEvent.KEYCODE_BUTTON_R1: return KeyEvent.KEYCODE_BUTTON_L1;
            case KEY_L2: return KEY_R2;
            case KEY_R2: return KEY_L2;
            default: return code;
        }
    }

    /** a touch's x in the layout (mirrored right to left, as the frame is drawn) */
    private float touchX(MotionEvent e) { return rtl ? getWidth() - e.getX() : e.getX(); }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        code = visual(code);
        // (a key: the ring a touch hid comes back)
        if (touchHid) { touchHid = false; ringAlpha.to(1); invalidate(); }
        // R3, anywhere on Home: the game played last, in one press
        if (code == KEY_R3) { resumeLast(); return true; }
        if (sheet != NONE) return sheetKey(code, e);
        if (page) {
            switch (code) {
                case Input.KEYCODE_MOVE_HOME: if (pillCount > 0) pillMove(0); return true;
                case Input.KEYCODE_MOVE_END: if (pillCount > 0) pillMove(pillCount - 1); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: if (pill > 0) pillMove(pill - 1); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (pill < pillCount - 1) pillMove(pill + 1); return true;
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: pagePress(); return true;
                case KeyEvent.KEYCODE_BUTTON_Y:
                    if (listener != null && pageTile != null) { listener.favourite(pageTile); if (page) { pageRows(); hints(); } a11y(); invalidate(); }
                    return true;
                case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_X:
                    closePage();
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_R1:
                case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_PAGE_DOWN: case KEY_L2: case KEY_R2: case KEY_START: case KEY_MENU:
                case KEY_L3:
                    return true;
            }
            return super.onKeyDown(code, e);
        }
        return carouselKey(code, e);
    }

    /** a key while the sheet shows (over the row, or over the game page) */
    private boolean sheetKey(int code, KeyEvent e) {
        {
            switch (code) {
                case Input.KEYCODE_MOVE_HOME: if (sheetCount > 0) sheetMove(0); return true;
                case Input.KEYCODE_MOVE_END: if (sheetCount > 0) sheetMove(sheetCount - 1); return true;
                case KeyEvent.KEYCODE_DPAD_UP: if (sheetSel > 0) sheetMove(sheetSel - 1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: if (sheetSel < sheetCount - 1) sheetMove(sheetSel + 1); return true;
                case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: sheetPress(); return true;
                case KeyEvent.KEYCODE_BUTTON_Y: return true;
                case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                    // (B: up a level where the sheet is one deep, else closed)
                    if (listener == null || !listener.sheetBack()) closeSheet();
                    return true;
                case KeyEvent.KEYCODE_BUTTON_X: case KEY_START: case KEY_MENU: case KEY_L3:
                    closeSheet();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_R1:
                case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_PAGE_DOWN: case KEY_L2: case KEY_R2:
                    return true;
            }
            return super.onKeyDown(code, e);
        }
    }

    /** a key on the carousel (no sheet, no page) */
    private boolean carouselKey(int code, KeyEvent e) {
        int n = rows.size();
        Row r = row();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                // (a repeat, the key held: the hero changes at once, see focusChanged; the row glides flat, see flat)
                quick = e != null && e.getRepeatCount() > 0;
                if (quick) {
                    if (!held) { held = true; flat.to(1); }
                    heldAt = SystemClock.elapsedRealtimeNanos();
                    heldCode = code;
                } else if (held) held = false;
                moveTo(col + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1) * stride(e));
                quick = false;
                invalidate();
                return true;
            // L2 and R2: a screen of tiles back or on (a system of hundreds of games is one long row)
            case KEY_L2: if (r != null) moveTo(col - perScreen(r)); return true;
            case KEY_R2: if (r != null) moveTo(col + perScreen(r)); return true;
            // up and down: in a long A to Z row, the letter before and the next one; elsewhere nowhere to go (one
            // row), and they must not leave the view
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                if (lettered(r) && col >= 0 && col < r.tiles.size()) moveTo(letterJump(r, col, code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1));
                return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: open(); return true;
            // L1 and R1: the tab before and the next one, round from the last to the first
            case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_PAGE_UP: if (n > 1) setTab((tab + n - 1) % n, -1); return true;
            case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_PAGE_DOWN: if (n > 1) setTab((tab + 1) % n, 1); return true;
            case KeyEvent.KEYCODE_BUTTON_X: openPage(); return true;
            case KeyEvent.KEYCODE_BUTTON_Y: favourite(); return true;
            case KEY_START: case KEY_MENU: openSheet(OPTIONS); return true;
            // L3: how this shelf is sorted and filtered
            case KEY_L3: sortSheet(); return true;
            // a keyboard's Home and End: the row's first and last
            case Input.KEYCODE_MOVE_HOME: if (r != null && !r.tiles.isEmpty()) moveTo(0); return true;
            case Input.KEYCODE_MOVE_END: if (r != null && !r.tiles.isEmpty()) moveTo(r.tiles.size() - 1); return true;
        }
        // a letter or a digit typed: the next game of the row whose name starts with it
        char ch = e == null ? 0 : Input.typed(e.getUnicodeChar(), e.getMetaState());
        if (ch != 0 && r != null) { typeJump(r, ch); return true; }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        code = visual(code);
        // the held key let go: the row glides on to where the focus is, then that tile grows (see flat)
        if (held && code == heldCode) { held = false; invalidate(); }
        return super.onKeyUp(code, e);
    }

    /** the row is gliding flat (a key held, or let go and the row not yet on its tile) */
    boolean gliding() { return flat.target > 0; }

    /** a held key's glide ends once the key is let go and the row has come to the focused tile: it grows there */
    private void land() {
        if (flat.target == 0 || held) return;
        Row r = row();
        if (r != null && Math.abs(pos.value - col) > HELD_LAND) return;
        // the focused tile has all of the growth (none shared along the way: every tile was at rest), and comes in on flat
        resetShares();
        grow.snap(1);
        flat.to(0);
    }

    /** L3 (and the options' row): the sheet of how the shown shelf of games is sorted and filtered */
    private void sortSheet() {
        Row r = row();
        if (r == null || !r.sortable || r.tiles.isEmpty()) return;
        openSheet(OPTIONS, SHEET_SORT);
    }

    /** the Jump back in tab, if it has a game (the one played last is its first), else -1 */
    private int lastGame() {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (Systems.RECENTS.equals(r.id) && r.resume >= 0 && r.resume < r.tiles.size()) return i;
        }
        return -1;
    }

    /**
     * R3 anywhere on Home: the game running brought back (the listener's), else the game played last started, from
     * wherever the player is: the sheet and the page close, the Jump back in tab comes in with that game focused
     * (as L1 or R1 bring it), and it starts there (its card squeezes, the loading indicator on it)
     */
    void resumeLast() {
        if (listener != null && listener.resumeRunning()) return;
        int t = lastGame();
        if (t < 0) return;
        if (sheet != NONE) closeSheet();
        if (page) closePage();
        if (t != tab) setTab(t, t < tab ? -1 : 1);
        int at = rows.get(t).resume;
        if (col != at) moveTo(at);
        open();
        invalidate();
    }

    private void sheetMove(int to) {
        sheetSel = to;
        sheetSelY.to(to);
        a11y();
        invalidate();
    }

    private void open() {
        Tile t = focusedTile();
        Row r = row();
        if (t == null && r != null && r.tiles.isEmpty()) {
            // no games yet: A is the empty panel's Rescan (its pill squeezes)
            squeeze();
            if (listener != null) listener.rescan();
            return;
        }
        if (t == null || r == null) return;
        squeeze();
        if (erring() && errorSetup) {
            // after a failed start that can be set up: A is "Set up"
            clearError();
            if (listener != null) listener.setup();
            return;
        }
        if (listener != null) listener.open(t, r.apps ? -1 : tab);
    }

    private void favourite() {
        Tile t = focusedTile();
        if (!isGame(t) || listener == null) return;
        listener.favourite(t);
        hints();
        a11y();
        invalidate();
    }

    /** the focused item squeezes (press goes to 1; onDraw sends it back to 0 once it is nearly there) */
    private void squeeze() {
        press.to(1);
        invalidate();
    }

    private float downX, downY, downRawX;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float dp = d.dp;
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            int kind = Input.kindOfMotion(e.getSource(), e.getToolType(0), 0);
            if (Input.seen(kind)) inputChanged();
            downX = touchX(e); downRawX = e.getX(); downY = e.getY();
            // (dimmed: the touch only wakes Home, nothing under it acts)
            swallowTouch = wake();
            rightDown = (e.getButtonState() & Input.BUTTON_SECONDARY) != 0;
            longFired = false;
            removeCallbacks(longPress);
            if (!swallowTouch && !rightDown && kind == Input.TOUCH) postDelayed(longPress, LONG_PRESS_MS);
            return true;
        }
        if (act == MotionEvent.ACTION_MOVE) {
            if (Math.abs(touchX(e) - downX) > 16 * dp || Math.abs(e.getY() - downY) > 16 * dp) removeCallbacks(longPress);
            return true;
        }
        if (act == MotionEvent.ACTION_CANCEL) { removeCallbacks(longPress); swallowTouch = rightDown = longFired = false; return true; }
        if (act != MotionEvent.ACTION_UP) return true;
        removeCallbacks(longPress);
        if (swallowTouch || longFired) { swallowTouch = longFired = rightDown = false; return true; }
        if (rightDown) {
            // a right click: what a long press does (the options of what is under it)
            rightDown = false;
            context(e.getX(), e.getY());
            return true;
        }
        float x = touchX(e), y = e.getY(), dx = x - downX, dy = y - downY;
        // touch: no focus ring until a key comes (kept hidden through reloads and refills: focusChanged asks touchHid)
        touchHid = true;
        ringAlpha.to(0);
        if (sheet != NONE) {
            // the sheet: a row of it, or anywhere beside it to close it
            float l = getWidth() - (SHEET_W + 16) * dp, top = sheetRowsTop() - sheetScroll();
            int i = (int) Math.floor((y - top) / sheetRowH());
            if (x >= l && y >= sheetRowsTop() && i >= 0 && i < sheetCount) { sheetMove(i); sheetPress(); }
            else if (x < l) closeSheet();
            return true;
        }
        if (page) {
            // the page: a pill, or above the panel (the picture) to go back
            float pt = panelB() - (24 + PAGE_PILL_H) * dp;
            if (y >= pt && y <= pt + PAGE_PILL_H * dp) {
                for (int i = 0; i < pillCount; i++)
                    if (x >= (SIDE + 24) * dp + pillX[i] && x <= (SIDE + 24) * dp + pillX[i] + pillW[i]) { pillMove(i); pagePress(); break; }
            } else if (y < panelT() - PAGE_COVER_OUT * dp) closePage();
            return true;
        }
        Row r = row();
        if (Math.abs(dx) > 16 * dp && Math.abs(dx) > Math.abs(dy)) {
            // a swipe: along the row it moves the focus by the tiles it crossed; above the row, to the next tab
            int n = rows.size();
            if (r != null && downY > rowBase() - big(r) - 16 * dp) {
                int by = Math.round(-dx / step(r));
                col = Math.max(0, Math.min(r.tiles.size() - 1, col + (by != 0 ? by : dx < 0 ? 1 : -1)));
                focusChanged(true);
            } else if (n > 1) setTab(dx < 0 ? (tab + 1) % n : (tab + n - 1) % n, dx < 0 ? 1 : -1);
            return true;
        }
        // (touch targets of 48 dp: the 40 dp pills' hit boxes reach 4 dp past them, as their nodes' bounds do)
        if (y >= (TAB_TOP - 4) * dp && y <= (TAB_TOP + TAB_H + 4) * dp && x < getWidth() - (SIDE + 52) * dp - statusWidth.value) {
            // a tab of the strip
            float tx = stripLeft() - strip.value;
            for (int i = 0; i < rows.size(); i++) {
                float w = tabW(i);
                if (x >= tx - TAB_GAP * dp / 2 && x < tx + w + TAB_GAP * dp / 2) { if (i != tab) setTab(i, i > tab ? 1 : -1); break; }
                tx += w + TAB_GAP * dp;
            }
            return true;
        }
        float rcy = (rescanT + rescanB) / 2;
        if (r != null && r.tiles.isEmpty() && x >= rescanL && x <= rescanR && y >= Math.min(rescanT, rcy - 24 * dp) && y <= Math.max(rescanB, rcy + 24 * dp)) {
            open();	// (the empty panel's Rescan)
            return true;
        }
        if (y >= (ACTION_TOP - 4) * dp && y <= (ACTION_TOP + ACTION_H + 4) * dp && x >= SIDE * dp && x <= actionRight) {
            open();	// (the hero's action pill: what A does)
            return true;
        }
        if (r == null || y > rowBase() || y < rowBase() - big(r)) return true;
        // a tile: the focus goes to it, and it opens (the row as it is laid out now)
        float p = pos.value, ar = aspect(r), sm = small(r), bg = big(r);
        float tx = SIDE * dp - scroll(r, p);
        for (int k = 0; k < r.tiles.size() && tx < getWidth(); k++) {
            float g = share(k, p), gn = share(k + 1, p);
            float w = (sm + (bg - sm) * g) * ar;
            if (x >= tx && x <= tx + w) {
                col = k;
                focusChanged(true);
                open();
                break;
            }
            tx += w + (GAP + GAP_FOCUS * (g + gn)) * dp;
        }
        return true;
    }

    // ---- every other way in: a keyboard, a mouse or trackpad, other pads, a long press (Input) ----------------------
    // A keyboard's keys reach onKeyDown as the pad's (keyboard: Input.pad, called by Home before anything else takes
    // them); a mouse hovers (a state layer on what it is over, and the hand pointer: the pad's focus stays where it is
    // until a click), scrolls the row with its wheel or a trackpad's two fingers (one notch, one tile, on the row's own
    // spring) and right-clicks for the options of what is under it, as a long press does; another pad's analog
    // triggers are L2 and R2. The foot names the pad's buttons, a keyboard's keys while one is in use, nothing for a
    // mouse, and crossfades between them (out, then in: never two sets over each other, nothing else moves).

    /** the kind of input the foot's hints are drawn for (Input.PAD, KEYS or MOUSE), and their opacity */
    private int footKind = Input.PAD;
    private final Spring footIn = new Spring(1, Tokens.EFFECTS_FAST);
    /** the old hints are out by then (the fast effects spring, critically damped, is within 1% in ~110 ms) */
    static final long FOOT_SWAP_MS = 120;
    private final Runnable footSwap = this::footSwap;

    /** the foot for a kind of input: a touch keeps the pad's (the Thor's screens are touched by the pad's player) */
    private static int footFor(int kind) { return kind == Input.KEYS || kind == Input.MOUSE ? kind : Input.PAD; }

    /** Input.kind changed (here or on the other screen): the foot fades out, its words change, it fades back in */
    void inputChanged() {
        int want = footFor(Input.kind);
        removeCallbacks(footSwap);
        if (want == footKind) { footIn.to(want == Input.MOUSE ? 0 : 1); invalidate(); return; }
        if (footIn.target == 0 && footIn.value < 0.004f) { footSwap(); return; }
        footIn.to(0);
        postDelayed(footSwap, (long) (FOOT_SWAP_MS * Math.max(0f, Spring.durationScale)));
        invalidate();
    }

    private void footSwap() {
        footKind = footFor(Input.kind);
        hints();
        a11y();
        footIn.to(footKind == Input.MOUSE ? 0 : 1);
        invalidate();
    }

    /**
     * A key as the views take it (HomeActivity.dispatchKeyEvent, first): the kind of input noted (alphabetic: from a
     * full keyboard, InputDevice.KEYBOARD_TYPE_ALPHABETIC), and a keyboard's key made the pad's that does the same
     * (Input.pad: Space A, Esc B, Tab the next...). In the options sheet, a list, Tab goes down and Shift+Tab up.
     */
    KeyEvent keyboard(KeyEvent e, boolean alphabetic) {
        int code = e.getKeyCode(), kind = Input.kindOfKey(code, e.getSource(), alphabetic);
        if (e.getAction() == KeyEvent.ACTION_DOWN && Input.seen(kind)) inputChanged();
        // (a pad that sends L2 and R2 as keys: its trigger axes are not taken as well)
        if (code == KEY_L2) trigL.keyed(e.getDeviceId());
        if (code == KEY_R2) trigR.keyed(e.getDeviceId());
        if (kind != Input.KEYS) return e;
        int meta = e.getMetaState(), to = Input.pad(code, meta, rtl);
        if (code == Input.KEYCODE_TAB && sheet != NONE && !page && (meta & Input.META_CTRL_ON) == 0)
            to = (meta & Input.META_SHIFT_ON) != 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN;
        if (to == code) return e;
        return new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), to, e.getRepeatCount(), 0, e.getDeviceId(),
                e.getScanCode(), e.getFlags(), e.getSource());
    }

    /** the key that woke Home from its dim (its up is taken too), 0: none */
    private int wokeBy;

    /** a key while dimmed: it only wakes Home (true: taken, the down and its up) */
    boolean wakeBy(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (wokeBy != 0 && code == wokeBy) return true;	// (its repeats, held)
            if (!wake()) return false;
            wokeBy = code;
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP && code == wokeBy && wokeBy != 0) { wokeBy = 0; return true; }
        return false;
    }

    // another pad's analog triggers as L2 and R2 (Input.Trigger: half way in, let go under 0.3)
    private final Input.Trigger trigL = new Input.Trigger(KEY_L2), trigR = new Input.Trigger(KEY_R2);
    private final Input.Wheel wheel = new Input.Wheel();

    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        int src = e.getSource();
        if (Input.joystick(src)) {
            float lt = Input.trigger(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE));
            float rt = Input.trigger(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
            float travel = Math.max(Math.max(Math.abs(e.getAxisValue(MotionEvent.AXIS_X)), Math.abs(e.getAxisValue(MotionEvent.AXIS_Y))),
                    Math.max(Math.max(Math.abs(e.getAxisValue(MotionEvent.AXIS_HAT_X)), Math.abs(e.getAxisValue(MotionEvent.AXIS_HAT_Y))), Math.max(lt, rt)));
            if (Input.seen(Input.kindOfMotion(src, 0, travel))) inputChanged();
            int l = trigL.update(e.getDeviceId(), lt), r = trigR.update(e.getDeviceId(), rt);
            if ((l > 0 || r > 0) && wake()) return false;
            if (l > 0) onKeyDown(KEY_L2, null);
            if (r > 0) onKeyDown(KEY_R2, null);
            // (the sticks and the hat: not taken, so Android makes them D-pad keys with repeat)
            return false;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_SCROLL && Input.kindOfMotion(src, e.getToolType(0), 0) == Input.MOUSE) {
            if (Input.seen(Input.MOUSE)) inputChanged();
            if (wake()) return true;
            float h = e.getAxisValue(MotionEvent.AXIS_HSCROLL);
            int n = wheel.steps(Input.along(e.getAxisValue(MotionEvent.AXIS_VSCROLL), rtl ? -h : h));
            if (n != 0) scrollBy(n);
            return true;
        }
        return super.onGenericMotionEvent(e);
    }

    /** the wheel's steps (on: positive): along the row, the page's pills or the sheet's rows */
    private void scrollBy(int n) {
        if (page && sheet == NONE) {
            int to = Math.max(0, Math.min(pillCount - 1, pill + n));
            if (pillCount > 0 && to != pill) pillMove(to);
            return;
        }
        if (sheet != NONE) {
            int to = Math.max(0, Math.min(sheetCount - 1, sheetSel + n));
            if (sheetCount > 0 && to != sheetSel) sheetMove(to);
            return;
        }
        Row r = row();
        if (r != null && !r.tiles.isEmpty()) { moveTo(col + n); invalidate(); }
    }

    // the mouse's hover: the item under the pointer (a node's kind and index, -1: none) and the one it left
    private int hoverKind = -1, hoverIndex = -1;
    private final Spring hoverIn = new Spring(0, Tokens.EFFECTS_DEFAULT), hoverOut = new Spring(0, Tokens.EFFECTS_DEFAULT);
    private final Rect hoverR = new Rect(), hoverPrevR = new Rect();
    private float hoverRad, hoverPrevRad;
    private PointerIcon hand;

    /** what a mouse hovering acts on: the tabs, the tiles, the action pill, Rescan, the page's pills, the sheet's rows */
    private static boolean actionable(int kind) {
        return kind == N_TAB || kind == N_TILE || kind == N_ACTION || kind == N_RESCAN || kind == N_PILL || kind == N_OPTION;
    }

    /** the actionable node at x, y (the view's pixels, as seen), or -1 */
    private int actionableAt(float x, float y) {
        int id = nodeHost.nodeAt(x, y);
        return id >= 0 && id < nodeN && actionable(nodeKind[id]) ? id : -1;
    }

    private boolean hover(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_EXIT) { hoverTo(-1); return true; }
        if (a != MotionEvent.ACTION_HOVER_ENTER && a != MotionEvent.ACTION_HOVER_MOVE) return false;
        if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0))) inputChanged();
        wake();
        hoverTo(actionableAt(e.getX(), e.getY()));
        return true;
    }

    private void hoverTo(int id) {
        int kind = id >= 0 ? nodeKind[id] : -1, index = id >= 0 ? nodeIndex[id] : -1;
        if (kind == hoverKind && index == hoverIndex) return;
        int old = hoverKind >= 0 ? nodeOf(hoverKind, hoverIndex) : -1;
        if (old >= 0 && hoverIn.value > 0.004f) {
            // (the one left fades out where it is, as the new one fades in)
            hoverPrevRad = hoverRect(old, hoverPrevR);
            hoverOut.snap(hoverIn.value);
            hoverOut.to(0);
        }
        hoverKind = kind;
        hoverIndex = index;
        hoverIn.snap(0);
        if (kind >= 0) hoverIn.to(1);
        invalidate();
    }

    /** the hovered item's shape: node id's drawn rectangle (out, px) and its corner radius (px); allocates nothing */
    private float hoverRect(int id, Rect out) {
        nodeBounds(id, out);
        float dp = d.dp;
        switch (nodeKind[id]) {
            case N_TAB: {
                // (its pill, not its 48 dp touch box)
                int ix = (int) (TAB_GAP * dp / 2), iy = (int) (4 * dp);
                out.set(out.left + ix, out.top + iy, out.right - ix, out.bottom - iy);
                return (out.bottom - out.top) / 2f;
            }
            case N_ACTION: {
                int cy = (out.top + out.bottom) / 2, h = (int) (ACTION_H * dp / 2);
                out.set(out.left, cy - h, out.right, cy + h);
                return h;
            }
            case N_RESCAN: out.set((int) rescanL, (int) rescanT, (int) Math.ceil(rescanR), (int) Math.ceil(rescanB)); if (rtl) out.set(getWidth() - out.right, out.top, getWidth() - out.left, out.bottom); return (out.bottom - out.top) / 2f;
            case N_PILL: return (out.bottom - out.top) / 2f;
            case N_TILE: { Row r = row(); return r != null && r.apps ? (out.bottom - out.top) / 2f : Tokens.CORNER_MEDIUM * dp; }
            default: return Tokens.CORNER_SMALL * dp;
        }
    }

    /** the hover's state layer (8% of the text's colour) and a quiet outline, over what the pointer is on */
    private void drawHover(Canvas c) {
        if (hoverOut.value > 0.004f) hoverLayer(c, hoverPrevR, hoverPrevRad, hoverOut.value);
        if (hoverKind < 0 || hoverIn.value <= 0.004f) return;
        int id = nodeOf(hoverKind, hoverIndex);
        if (id < 0) return;
        hoverRad = hoverRect(id, hoverR);
        hoverLayer(c, hoverR, hoverRad, hoverIn.value);
    }

    private void hoverLayer(Canvas c, Rect r, float rad, float a) {
        Tokens t = d.t;
        d.fade = 1f;
        d.round(c, r.left, r.top, r.right, r.bottom, rad, Draw.withAlpha(t.onSurface, HOVER_LAYER * a));
        d.outline(c, r.left, r.top, r.right, r.bottom, rad, 1.5f * d.dp, Draw.withAlpha(t.onSurface, HOVER_LINE * a));
    }

    /** M3's hover state layer, and the outline that keeps it seen over bright box art */
    static final float HOVER_LAYER = 0.08f, HOVER_LINE = 0.38f;

    @Override
    public PointerIcon onResolvePointerIcon(MotionEvent e, int pointerIndex) {
        // (the hand over what a click acts on, as the platform's own clickable views show)
        if (actionableAt(e.getX(), e.getY()) >= 0) {
            if (hand == null) hand = PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_HAND);
            return hand;
        }
        return super.onResolvePointerIcon(e, pointerIndex);
    }

    // a long press on the touch screen (and a right click): the options of what is under it
    static final long LONG_PRESS_MS = 400;	// (ViewConfiguration's long press timeout)
    private boolean swallowTouch, rightDown, longFired;
    private final Runnable longPress = () -> { longFired = true; context(downRawX, downY); };

    /**
     * the options of what is at x, y (the view's pixels, as seen): a game's tile, its page (what X opens); an app's
     * tile, the focus to it; anywhere else on Home, the options sheet (what Start opens)
     */
    private void context(float x, float y) {
        if (page || sheet != NONE) return;
        int id = nodeHost.nodeAt(x, y);
        Row r = row();
        if (id >= 0 && id < nodeN && nodeKind[id] == N_TILE && r != null && nodeIndex[id] < r.tiles.size()) {
            int k = nodeIndex[id];
            if (k != col) { col = k; focusChanged(true); }
            if (!r.apps) openPage();
            invalidate();
            return;
        }
        if (options.length > 0) openSheet(OPTIONS);
    }

    /** the next tile of the row (round from the end) whose name starts with ch (a letter or a digit typed) */
    private void typeJump(Row r, char ch) {
        int n = r.tiles.size();
        for (int i = 1; i <= n; i++) {
            int k = (col + i) % n;
            String s = r.tiles.get(k).title;
            if (s != null && !s.isEmpty() && Character.toUpperCase(s.charAt(0)) == ch) {
                moveTo(k);
                invalidate();
                return;
            }
        }
    }

    // ---- screen care (Care: the AMOLED panels): the bar and the foot on a slow orbit, the dim --------------------------
    private int careN;
    private final Spring careX = new Spring(0, Tokens.SPATIAL_SLOW).precision(0.02f), careY = new Spring(0, Tokens.SPATIAL_SLOW).precision(0.02f);
    private final Spring dimIn = new Spring(0, Tokens.EFFECTS_SLOW);

    /** a minute without input: the bar and the foot one step on along their orbit (Care.x, Care.y: px) */
    void careStep() {
        careN = Math.floorMod(careN + 1, Care.CYCLE);
        careX.to(Care.x(careN));
        careY.to(Care.y(careN));
        invalidate();
    }

    /** screen care turned off: back to their places, no dim */
    void careOff() {
        careN = 0;
        careX.to(0);
        careY.to(0);
        wake();
        invalidate();
    }

    /** idle for Care.DIM_MS: dimmed (black over it, Care.DIM) until the next input */
    void dim() {
        if (dimIn.target > 0) return;
        dimIn.to(1);
        invalidate();
    }

    /** undimmed (true: it was dimmed, the input that woke it does nothing else) */
    boolean wake() {
        if (dimIn.target == 0) return false;
        dimIn.to(0);
        invalidate();
        return true;
    }

    // (what the checks ask)
    int footKind() { return footKind; }
    /** the foot's buttons at the right shown without their words, and whether L2 R2 Page is among them */
    boolean footBare() { return footBare; }
    boolean pageHinted() { return pageHint; }
    float footAlpha() { return footIn.value; }
    /** the hovered item as "kind:index" (-1:-1 none), and its layer's opacity now */
    String hovered() { return hoverKind + ":" + hoverIndex; }
    float hoverAlpha() { return hoverIn.value; }
    float careDx() { return careX.value; }
    float careDy() { return careY.value; }
    boolean dimmed() { return dimIn.target > 0; }
    float dimAlpha() { return dimIn.value * Care.DIM; }
    /** node kind:index's rectangle where it is drawn now (px, as seen), or null: not on the screen */
    Rect nodeRect(int kind, int index) {
        int id = nodeOf(kind, index);
        if (id < 0) return null;
        Rect r = new Rect();
        nodeBounds(id, r);
        return r;
    }
    /** the node kinds the checks look for */
    static final int KIND_TAB = 1, KIND_TILE = 8, KIND_PILL = 13, KIND_OPTION = 15;	// (N_TAB, N_TILE, N_PILL, N_OPTION)

    // ---- accessibility: what TalkBack, Switch Access and Select to Speak see (Nodes) -------------------------------
    // The screen as virtual nodes, made again (into these arrays, nothing allocated) whenever what it shows changes:
    // the tabs (a tab strip), the status, the hero (a heading, what A does, the facts), the row (a list of the tiles
    // laid out on the screen, scrolled by L2 and R2), or "No games yet" and Rescan; the game page and its pills, or
    // the options sheet and its rows, over everything else; and the foot's words. Each node's bounds follow the layout
    // as it is drawn (the tiles' as last drawn, the strip's as scrolled); the pad's focus is the tile, the pill or the
    // row it is on, and TalkBack's follows it (and the reverse).
    private final Nodes nodes;
    private final Paint a11yRing;
    private static final int N_STRIP = 0, N_TAB = 1, N_STATUS = 2, N_HERO = 3, N_ACTION = 4, N_ERROR = 5, N_FACTS = 6, N_ROW = 7,
            N_TILE = 8, N_EMPTY = 9, N_RESCAN = 10, N_FOOT = 11, N_PAGE = 12, N_PILL = 13, N_SHEET = 14, N_OPTION = 15, N_NOTICE = 16;
    private static final int NODES_MAX = 128;
    private final int[] nodeKind = new int[NODES_MAX], nodeIndex = new int[NODES_MAX], nodeParent = new int[NODES_MAX];
    private int nodeN;
    // (the right ends of the hero's words and of its chips, measured when the nodes are made: never while drawing)
    private float heroRight, factsRight, errorRight;
    // the shown row's tiles as last drawn: tile k's rectangle (TILES_KEPT at most, the ones on the screen)
    private static final int TILES_KEPT = 48;
    private final int[] drawnK = new int[TILES_KEPT];
    private final float[] drawnL = new float[TILES_KEPT], drawnT = new float[TILES_KEPT], drawnR = new float[TILES_KEPT], drawnB = new float[TILES_KEPT];
    private int drawnN;
    private boolean wasMoving;
    private final Runnable settled = () -> nodes().changed();

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }

    @Override public boolean dispatchHoverEvent(MotionEvent e) { return nodes.hover(e) || hover(e) || super.dispatchHoverEvent(e); }

    /** the accessibility helper (the checks read the tree through it) */
    Nodes nodes() { return nodes; }

    /** whether t was drawn in the last frame (the activity keeps those covers when it gives memory back) */
    public boolean onScreen(Tile t) {
        if (t != null && (t == heroTile || t == pageTile)) return true;
        Row r = row();
        if (r == null || t == null) return false;
        for (int i = 0; i < drawnN; i++) if (drawnK[i] >= 0 && drawnK[i] < r.tiles.size() && r.tiles.get(drawnK[i]) == t) return true;
        return false;
    }

    private void keepTile(int k, float l, float tp, float rt, float b) {
        if (drawnN >= TILES_KEPT) return;
        drawnK[drawnN] = k; drawnL[drawnN] = l; drawnT[drawnN] = tp; drawnR[drawnN] = rt; drawnB[drawnN++] = b;
    }

    private int addNode(int kind, int index, int parent) {
        if (nodeN >= NODES_MAX) return Nodes.HOST;
        nodeKind[nodeN] = kind; nodeIndex[nodeN] = index; nodeParent[nodeN] = parent;
        return nodeN++;
    }

    /** the node of a kind and index, or HOST */
    private int nodeOf(int kind, int index) {
        for (int i = 0; i < nodeN; i++) if (nodeKind[i] == kind && nodeIndex[i] == index) return i;
        return Nodes.HOST;
    }

    /** what the screen shows changed: the nodes made again, the pad's focus told, the pane's title (outside onDraw) */
    private void a11y() {
        nodeN = 0;
        if (getWidth() == 0) return;
        float dp = d.dp;
        if (sheet != NONE) {
            int s = addNode(N_SHEET, 0, Nodes.HOST);
            for (int i = 0; i < sheetCount; i++) addNode(N_OPTION, i, s);
        } else if (page && pageTile != null) {
            int p = addNode(N_PAGE, 0, Nodes.HOST);
            for (int i = 0; i < pillCount; i++) addNode(N_PILL, i, p);
        } else {
            int tabs = addNode(N_STRIP, 0, Nodes.HOST);
            // (the tabs in the strip once it has come to rest: one scrolled out of it is not on the screen)
            float x0 = stripLeft(), avail = stripAvail(), one = (TAB_H + TAB_GAP) * dp, x = x0 - strip.target;
            for (int i = 0; i < rows.size(); i++) {
                float w = i == tab ? tabFull(rows.get(i)) : TAB_H * dp;
                if (x + w / 2 >= x0 && x + w / 2 <= x0 + avail && nodeN < NODES_MAX - TILES_KEPT - 12) addNode(N_TAB, i, tabs);
                x += i == tab ? w + TAB_GAP * dp : one;
            }
            addNode(N_STATUS, 0, Nodes.HOST);
            if (noticeTitle != null && noticeIn.target > 0) addNode(N_NOTICE, 0, Nodes.HOST);
            Row r = row();
            Tile f = focusedTile();
            if (r == null || r.tiles.isEmpty() || f == null) {
                addNode(N_EMPTY, 0, Nodes.HOST);
                addNode(N_RESCAN, 0, Nodes.HOST);
            } else {
                if (f.hero == null) heroLayout(f);
                heroRight = SIDE * dp + Math.max(d.width(f.hero, f.heroSize, d.medium), Math.max(f.hero2 == null ? 0f : d.width(f.hero2, f.heroSize, d.medium),
                        f.hero3 == null ? 0f : d.width(f.hero3, f.heroSize, d.medium)));
                String sys = f.subtitle != null ? f.subtitle : r.apps ? w.pinned : "";
                heroRight = Math.max(heroRight, SIDE * dp + d.width(sys, Tokens.TITLE_MEDIUM, d.medium) + 60 * dp);
                addNode(N_HERO, 0, Nodes.HOST);
                addNode(N_ACTION, 0, Nodes.HOST);
                float cx = SIDE * dp + actionWidth(actionShown()) + 12 * dp;
                if (erring()) {
                    errorRight = cx + d.width(error, Tokens.LABEL_LARGE, d.medium) + 46 * dp;
                    addNode(N_ERROR, 0, Nodes.HOST);
                } else {
                    float e = cx;
                    if (!place.isEmpty()) e += d.width(place, Tokens.LABEL_LARGE, d.medium) + 32 * dp;
                    if (f.meta != null) e += d.width(f.meta, Tokens.LABEL_LARGE, d.medium) + 32 * dp;
                    if (f.favourite) e += d.width(w.favourite, Tokens.LABEL_LARGE, d.medium) + 54 * dp;
                    factsRight = e - 8 * dp;
                    if (factsRight > cx) addNode(N_FACTS, 0, Nodes.HOST);
                }
                int list = addNode(N_ROW, 0, Nodes.HOST);
                // (the tiles on the screen once the row has come to rest on the focus)
                float st = step(r), sc = scroll(r, col), more = (big(r) - small(r)) * aspect(r) + 2 * GAP_FOCUS * dp, W = getWidth();
                for (int k = Math.max(0, col - 24); k < r.tiles.size() && k <= col + 24; k++) {
                    float l = SIDE * dp - sc + k * st + (k > col ? more : 0f), w = (k == col ? big(r) : small(r)) * aspect(r);
                    if (l + w > 0 && l < W) addNode(N_TILE, k, list);
                }
            }
        }
        addNode(N_FOOT, 0, Nodes.HOST);
        nodes.padMoved();
        nodes.changed();
        Row r = row();
        nodes.pane(sheet == OPTIONS ? sheetHead() : page && pageTile != null ? w.detailsTitle : r == null ? null : r.title);
    }

    /** the node's rectangle where it is drawn (px); allocates nothing (the ring asks from onDraw) */
    private void nodeBounds(int id, Rect out) {
        nodeBoundsLtr(id, out);
        // (the bar's and the foot's: where screen care's shift has them now, as drawn; TalkBack's ring and the hover
        // layer stay on their tab, the status or the hints)
        int k = nodeKind[id];
        if (k == N_STRIP || k == N_TAB || k == N_STATUS || k == N_NOTICE || k == N_FOOT) {
            int ox = Math.round(rtl ? -careX.value : careX.value), oy = Math.round(careY.value);
            out.set(out.left + ox, out.top + oy, out.right + ox, out.bottom + oy);
        }
        // (right to left: on the screen as it is drawn, mirrored)
        if (rtl) out.set(getWidth() - out.right, out.top, getWidth() - out.left, out.bottom);
    }

    private void nodeBoundsLtr(int id, Rect out) {
        float dp = d.dp, W = getWidth(), H = getHeight(), touch = 48 * dp;
        int k = nodeIndex[id];
        switch (nodeKind[id]) {
            case N_STRIP: out.set((int) stripLeft(), (int) ((TAB_TOP - 4) * dp), (int) (stripLeft() + stripRoom.value), (int) ((TAB_TOP + TAB_H + 4) * dp)); break;
            case N_TAB: {
                float x = stripLeft() - strip.value;
                for (int i = 0; i < k && i < rows.size(); i++) x += tabW(i) + TAB_GAP * dp;
                out.set((int) (x - TAB_GAP * dp / 2), (int) ((TAB_TOP - 4) * dp), (int) (x + tabW(k) + TAB_GAP * dp / 2), (int) ((TAB_TOP + TAB_H + 4) * dp));
                break;
            }
            case N_STATUS: {
                float right = W - (SIDE + 52) * dp;
                out.set((int) (right - statusWidth.value), (int) ((TAB_TOP - 4) * dp), (int) right, (int) ((TAB_TOP + TAB_H + 4) * dp));
                break;
            }
            case N_NOTICE: {
                noticeLayout();
                out.set((int) noticeL, (int) noticeT, (int) Math.ceil(noticeR), (int) Math.ceil(noticeT + noticeH));
                break;
            }
            case N_HERO: out.set((int) (SIDE * dp), (int) ((BADGE_TOP - 4) * dp - 32 * dp * sysLift.value), (int) heroRight, (int) ((TITLE_BASE + 12) * dp)); break;
            case N_ACTION: out.set((int) (SIDE * dp), (int) ((ACTION_TOP + ACTION_H / 2) * dp - touch / 2), (int) (SIDE * dp + actionW.value), (int) ((ACTION_TOP + ACTION_H / 2) * dp + touch / 2)); break;
            case N_ERROR: case N_FACTS: {
                float l = SIDE * dp + actionW.value + 12 * dp, cy = (ACTION_TOP + ACTION_H / 2) * dp;
                out.set((int) l, (int) (cy - CHIP_H * dp / 2), (int) Math.max(l + 1, nodeKind[id] == N_ERROR ? errorRight : factsRight), (int) (cy + CHIP_H * dp / 2));
                break;
            }
            case N_ROW: { Row r = row(); float b = rowBase(); out.set(0, (int) (b - (r == null ? 0 : big(r)) - 8 * dp), (int) W, (int) (b + 8 * dp)); break; }
            case N_TILE: {
                for (int i = 0; i < drawnN; i++)
                    if (drawnK[i] == k) { out.set((int) drawnL[i], (int) drawnT[i], (int) Math.ceil(drawnR[i]), (int) Math.ceil(drawnB[i])); return; }
                // (not drawn yet: where it is at rest)
                Row r = row();
                if (r == null) { out.set(0, 0, 0, 0); return; }
                float st = step(r), more = (big(r) - small(r)) * aspect(r) + 2 * GAP_FOCUS * dp, h = k == col ? big(r) : small(r);
                float l = SIDE * dp - scroll(r, col) + k * st + (k > col ? more : 0f);
                out.set((int) l, (int) (rowBase() - h), (int) (l + h * aspect(r)), (int) rowBase());
                break;
            }
            case N_EMPTY: out.set((int) (SIDE * dp), (int) emptyTop(), (int) (W - SIDE * dp), (int) (H - (HINT_H + 24) * dp)); break;
            case N_RESCAN: {
                float cy = (rescanT + rescanB) / 2;
                out.set((int) rescanL, (int) Math.min(rescanT, cy - touch / 2), (int) Math.ceil(rescanR), (int) Math.max(rescanB, cy + touch / 2));
                break;
            }
            case N_FOOT: out.set((int) (SIDE * dp), (int) (H - HINT_H * dp), (int) (W - SIDE * dp), (int) H); break;
            case N_PAGE: {
                float rise = pageRise.value * 24 * dp;
                out.set((int) (SIDE * dp), (int) (panelT() + rise - PAGE_COVER_OUT * dp), (int) (W - SIDE * dp), (int) (panelB() + rise));
                break;
            }
            case N_PILL: {
                float rise = pageRise.value * 24 * dp, px = (SIDE + 24) * dp, py = panelB() + rise - (24 + PAGE_PILL_H) * dp;
                out.set((int) (px + pillX[k]), (int) py, (int) Math.ceil(px + pillX[k] + pillW[k]), (int) (py + PAGE_PILL_H * dp));
                break;
            }
            case N_SHEET: case N_OPTION: {
                float pw = SHEET_W * dp, m = 16 * dp, l = W - (pw + m) * sheetSlide.value, top = sheetRowsTop(), rh = sheetRowH();
                if (nodeKind[id] == N_SHEET) out.set((int) l, (int) m, (int) (l + pw), (int) Math.min(H - m, sheetHeight()));
                else {
                    // (scrolled: a row out of the room is clipped to it, as drawn)
                    float rt = top - sheetScroll() + k * rh, bottom = H - m - 8 * dp;
                    out.set((int) (l + 12 * dp), (int) Math.max(top, rt), (int) (l + pw - 12 * dp), (int) Math.max(Math.max(top, rt), Math.min(bottom, rt + rh)));
                }
                break;
            }
            default: out.set(0, 0, 0, 0);
        }
    }

    /** tab i's pill's width as drawn now (opening, closing or shut) */
    private float tabW(int i) {
        float h = TAB_H * d.dp, open = i == tab ? tabOn.value : i == tabBefore ? 1f - tabOn.value : 0f;
        return h + (tabFull(rows.get(i)) - h) * Math.max(0f, open);
    }

    private final Nodes.Host nodeHost = new Nodes.Host() {
        @Override public int nodeCount() { return nodeN; }
        @Override public void bounds(int id, Rect r) { if (id >= 0 && id < nodeN) nodeBounds(id, r); else r.set(0, 0, 0, 0); }

        @Override public void node(int id, Nodes.Node n) {
            if (id < 0 || id >= nodeN) return;
            nodeBounds(id, n.r);
            n.parent = nodeParent[id];
            int k = nodeIndex[id];
            Row r = row();
            Tile f = focusedTile();
            switch (nodeKind[id]) {
                case N_STRIP:
                    n.role = Nodes.TABS; n.text = w.tabs; n.rows = 1; n.cols = rows.size();
                    if (rows.size() > 1) n.flags |= Nodes.SCROLL_FORWARD | Nodes.SCROLL_BACKWARD;
                    break;
                case N_TAB: {
                    Row s = rows.get(k);
                    n.role = Nodes.TAB; n.text = s.title; n.row = 0; n.col = k;
                    n.state = s.tiles.isEmpty() ? null : getResources().getQuantityString(s.apps ? R.plurals.count_apps : R.plurals.count_games,
                            s.tiles.size(), Lang.number(getContext(), s.tiles.size()));
                    n.flags = Nodes.CLICK | (k == tab ? Nodes.SELECTED : 0);
                    break;
                }
                case N_STATUS: {
                    StringBuilder b = new StringBuilder(time);
                    if (!day.isEmpty()) b.append(w.sep).append(day);
                    b.append(w.sep).append(wifi < 0 ? w.noWifi : getContext().getString(R.string.top_status_wifi, Lang.number(getContext(), wifi + 1), Lang.number(getContext(), 4)));
                    if (battery >= 0) b.append(w.sep).append(getContext().getString(R.string.top_status_battery, pct)).append(charging ? w.sep + w.charging : "");
                    n.text = b.toString();
                    break;
                }
                case N_HERO:
                    n.flags = Nodes.HEADING;
                    n.text = f == null ? "" : f.subtitle != null ? getContext().getString(R.string.top_spoken_name, f.title, f.subtitle)
                            : r != null && r.apps ? getContext().getString(R.string.top_spoken_name, f.title, w.pinned) : f.title;
                    break;
                case N_ACTION:
                    n.role = Nodes.BUTTON; n.text = actionShown(); n.flags = Nodes.CLICK;
                    break;
                case N_ERROR:
                    n.text = error; n.flags = Nodes.LIVE;
                    break;
                case N_FACTS: {
                    StringBuilder b = new StringBuilder();
                    if (r != null && r.tiles.size() > 1)
                        b.append(getContext().getString(R.string.top_spoken_place, Lang.number(getContext(), col + 1), Lang.number(getContext(), r.tiles.size())));
                    if (f != null && f.meta != null) b.append(b.length() > 0 ? w.sep : "").append(f.meta);
                    if (f != null && f.favourite) b.append(b.length() > 0 ? w.sep : "").append(w.favState);
                    n.text = b.toString();
                    break;
                }
                case N_ROW:
                    n.role = Nodes.ROW; n.text = r == null ? "" : r.title; n.rows = 1; n.cols = r == null ? 0 : r.tiles.size();
                    if (r != null && col < r.tiles.size() - 1) n.flags |= Nodes.SCROLL_FORWARD;
                    if (col > 0) n.flags |= Nodes.SCROLL_BACKWARD;
                    break;
                case N_TILE: {
                    if (r == null || k >= r.tiles.size()) { n.flags = Nodes.HIDDEN; break; }
                    Tile t = r.tiles.get(k);
                    StringBuilder b = new StringBuilder(t.title == null ? "" : t.title);
                    if (r.big && t.subtitle != null) b.append(w.sep).append(t.subtitle);
                    if (t.meta != null) b.append(w.sep).append(t.meta);
                    if (t.favourite) b.append(w.sep).append(w.favState);
                    n.role = Nodes.BUTTON; n.text = b.toString(); n.row = 0; n.col = k;
                    n.flags = Nodes.CLICK | Nodes.FOCUS | (k == col ? Nodes.SELECTED : 0);
                    n.clickLabel = actionFor(r);
                    if (!r.apps) { n.custom[0] = w.details; n.custom[1] = t.favourite ? w.unfavourite : w.favourite; }
                    break;
                }
                case N_EMPTY:
                    n.flags = Nodes.HEADING;
                    n.text = folder.isEmpty() ? w.whySpoken[emptyWhy] : getContext().getString(R.string.top_empty_spoken, w.whySpoken[emptyWhy], folder);
                    break;
                case N_RESCAN: n.role = Nodes.BUTTON; n.text = w.whyAction[emptyWhy]; n.flags = Nodes.CLICK | Nodes.FOCUS; break;
                case N_NOTICE:
                    n.text = noticeBody == null || noticeBody.isEmpty() ? noticeTitle : getContext().getString(R.string.top_empty_spoken, noticeTitle, noticeBody);
                    break;
                case N_FOOT: n.text = hintLine(); break;
                case N_PAGE: {
                    Tile t = pageTile;
                    n.role = Nodes.GROUP; n.flags = Nodes.HEADING | Nodes.DISMISS;
                    n.text = t == null ? "" : t.title + (t.subtitle != null ? w.sep + t.subtitle : "") + (pageFacts1.isEmpty() ? "" : w.sep + pageFacts1);
                    break;
                }
                case N_PILL: {
                    int what = pills[k];
                    n.row = 0; n.col = k;
                    n.flags = Nodes.CLICK | Nodes.FOCUS | (k == pill ? Nodes.SELECTED : 0);
                    n.role = Nodes.BUTTON;
                    if (what == PILL_FAV) { n.role = Nodes.CHECKBOX; n.text = w.favourite; n.flags |= Nodes.CHECKABLE | (pageTile != null && pageTile.favourite ? Nodes.CHECKED : 0); }
                    else if (what == PILL_PERF) { n.text = w.performance; n.state = pageFacts == null ? null : pageFacts.perf; }
                    else if (what == PILL_EMU) { n.text = w.emulator; n.state = pageFacts == null ? null : pageFacts.emulator; }
                    else if (what == PILL_COLL) n.text = w.collections;
                    else n.text = pillLabel[k];
                    break;
                }
                case N_SHEET: {
                    n.role = Nodes.LIST; n.text = sheetHead(); n.rows = sheetCount; n.cols = 1; n.flags = Nodes.DISMISS;
                    // (the line under the heading, and the note: a result or a question is read with the sheet)
                    n.hint = sheetNote == null || sheetNote.isEmpty() ? sheetLine() : getContext().getString(R.string.top_spoken_name, sheetLine(), sheetNote);
                    break;
                }
                case N_OPTION: {
                    String s = sheetRows[k] == null ? "" : sheetRows[k];
                    n.row = k; n.col = 0; n.role = Nodes.BUTTON;
                    n.flags = Nodes.CLICK | Nodes.FOCUS | (k == sheetSel ? Nodes.SELECTED : 0);
                    // (a switch, "Game backdrops: On": its name, and its state as a switch's)
                    int sw = k < optionSwitch.length ? optionSwitch[k] : -1;
                    String name = k < optionName.length && optionName[k] != null ? optionName[k] : k < options.length && options[k] != null ? options[k] : s;
                    if (sw == MARK_OFF || sw == MARK_ON) { n.role = Nodes.SWITCH; n.text = name; n.flags |= Nodes.CHECKABLE | (sw == MARK_ON ? Nodes.CHECKED : 0); }
                    else if (sw == RADIO_OFF || sw == RADIO_ON) { n.role = Nodes.RADIO; n.text = name; n.flags |= Nodes.CHECKABLE | (sw == RADIO_ON ? Nodes.CHECKED : 0); }
                    else if (sw == CHECK_OFF || sw == CHECK_ON) { n.role = Nodes.CHECKBOX; n.text = name; n.flags |= Nodes.CHECKABLE | (sw == CHECK_ON ? Nodes.CHECKED : 0); }
                    else n.text = name;
                    break;
                }
                default: break;
            }
        }

        @Override public int nodeAt(float x, float y) {
            Rect r = new Rect();
            // (the deepest first: a node's children come after it)
            for (int i = nodeN - 1; i >= 0; i--) {
                nodeBounds(i, r);
                if (x >= r.left && x < r.right && y >= r.top && y < r.bottom) return i;
            }
            return Nodes.HOST;
        }

        @Override public int padFocus() {
            if (sheet != NONE) return nodeOf(N_OPTION, sheetSel);
            if (page && pageTile != null) return nodeOf(N_PILL, pill);
            Row r = row();
            if (r == null || r.tiles.isEmpty()) return nodeOf(N_RESCAN, 0);
            return nodeOf(N_TILE, col);
        }

        @Override public boolean act(int id, int action, float value) {
            if (id < 0 || id >= nodeN) return false;
            int k = nodeIndex[id], n = rows.size();
            boolean click = action == AccessibilityNodeInfo.ACTION_CLICK, focus = action == AccessibilityNodeInfo.ACTION_FOCUS;
            boolean fwd = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, back = action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            Row r = row();
            switch (nodeKind[id]) {
                case N_STRIP:
                    if ((fwd || back) && n > 1) { setTab(fwd ? (tab + 1) % n : (tab + n - 1) % n, fwd ? 1 : -1); return true; }
                    return false;
                case N_TAB:
                    if (!click || k >= n) return false;
                    if (k != tab) setTab(k, k > tab ? 1 : -1);
                    return true;
                case N_ROW:
                    if (r == null || !(fwd || back)) return false;
                    return moveTo(col + (fwd ? 1 : -1) * perScreen(r));
                case N_TILE:
                    if (r == null || k >= r.tiles.size()) return false;
                    if (focus) { moveTo(k); return true; }
                    if (click) { if (k != col) { col = k; focusChanged(true); } open(); return true; }
                    if (action == Nodes.CUSTOM && !r.apps) { moveTo(k); openPage(); return true; }
                    if (action == Nodes.CUSTOM + 1 && !r.apps) { moveTo(k); favourite(); return true; }
                    return false;
                case N_ACTION: case N_RESCAN:
                    if (!click) return false;
                    open();
                    return true;
                case N_PAGE:
                    if (action != AccessibilityNodeInfo.ACTION_DISMISS) return false;
                    closePage();
                    return true;
                case N_PILL:
                    if (k >= pillCount) return false;
                    if (focus) { pillMove(k); return true; }
                    if (click) { pillMove(k); pagePress(); return true; }
                    return false;
                case N_SHEET:
                    if (action != AccessibilityNodeInfo.ACTION_DISMISS) return false;
                    closeSheet();
                    return true;
                case N_OPTION:
                    if (k >= sheetCount) return false;
                    if (focus) { sheetMove(k); return true; }
                    if (click) { sheetMove(k); sheetPress(); return true; }
                    return false;
                default:
                    return false;
            }
        }
    };

    // ---- what the checks ask (tests/preview) -------------------------------------------------------------------------
    /** the foot as last drawn: where its words at the left end and those at the right begin (px) */
    float drawnFootLeft, drawnFootRight;
    /** the options sheet's date below its heading by (px), and its rows' height (px) */
    float sheetGap() { return sheetDateBase() - sheetHeadBase(); }
    float sheetRow() { return sheetRowH(); }
    /** the game page: the facts' baseline above the pills' top by (px; negative: they overlap) */
    float pageRoom() { return (PAGE_PANEL_H - 24 - PAGE_PILL_H) * d.dp + pageTaller - pageFactsY; }
    /** the empty panel's sentence as laid out (null: not drawn yet) and the room it had */
    String[] emptyLines() { return emptyLines; }
    /** a word's width at a size (sp) in the medium face, as the hero draws it */
    float textWidth(String s, float sp) { return d.width(s, sp, d.medium); }
    float emptyRoom() { return emptyFor; }
    /** a text size at this view's font scale (px) */
    float textPx(float sp) { return d.px(sp); }
    int tab() { return tab; }
    int tabCount() { return rows.size(); }
    String tabTitle(int i) { return rows.get(i).title; }
    int column() { return col; }
    boolean sheetOpen() { return sheet != NONE; }
    /** the sheet's panel as last drawn (px: left, top, right, bottom) */
    float[] sheetBox() { float m = 16 * d.dp; return new float[] { drawnSheetL, m, drawnSheetL + SHEET_W * d.dp, Math.min(getHeight() - m, sheetH.value) }; }
    int sheetChosen() { return sheet != NONE ? sheetSel : -1; }
    boolean pageOpen() { return page; }
    /** the game the page is open on, or null */
    Tile pageTile() { return page ? pageTile : null; }
    /** the page's pills as "Play, Favourite, Performance · Balanced, Hide", and the chosen one */
    String pillLine() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < pillCount; i++) b.append(i > 0 ? w.sep : "").append(pillLabel[i].isEmpty() ? (pills[i] == PILL_FAV ? "[star]" : "[shelf]") : pillLabel[i]);	// (not shown: a test's words for an icon chip)
        return b.toString().replace("\u2068", "").replace("\u2069", "");	// (as said: no isolates)
    }
    int pill() { return pill; }
    /** the error chip's words while it shows, else null; and what the action pill says */
    String errorShown() { return erring() ? error : null; }
    String actionLine() { return actionShown(); }
    /** the page's cover as last drawn: its height (px) */
    float drawnPageCover;
    /** the ring is shown (or on its way in), not hidden by a touch */
    boolean ringShown() { return ringAlpha.target > 0; }
    String player() { return player; }
    String place() { return place; }
    /** the heights of the focused tile and of a tile at rest, as last drawn (px) */
    float drawnFocused, drawnRest;
    /**
     * the last frame: the shown row's tiles drawn more than 60% grown, and grown at all (the focused one included);
     * whether the focused tile was drawn, the game page's cover, the row going out, "No games yet"; the action pill's
     * and the status pill's widths (px)
     */
    int drawnBig, drawnGrowing;
    boolean drawnFocusTile, drawnCover, drawnRowOut, drawnEmpty;
    float drawnActionW, drawnStatusW;
    /** the focused tile's left edge as last drawn (px) */
    float focusLeft() { return focL; }
    /** the focus's place along the row as last stepped (in tiles) */
    float rowPos() { return pos.value; }
    /** how visible the hero's words before and the new ones are now (never both: one goes before the other comes) */
    float heroOldAlpha() { return heroPrev == null ? 0f : heroPrevAlpha * heroOutAlpha(heroIn.value); }
    float heroNewAlpha() { return heroInAlpha(heroIn.value); }
    /** the game page's pills' right end, and the panel's inside right edge (px) */
    float pillsRight() { return pillCount == 0 ? 0f : (SIDE + 24) * d.dp + pillX[pillCount - 1] + pillW[pillCount - 1]; }
    float panelInsideRight() { return getWidth() - (SIDE + 24) * d.dp; }
    /** the tabs the strip drew last, and the pills among them that were open to their names */
    int drawnTabs, drawnOpenTabs;
    /** the foot's words, as "A Resume, X Details, ..., L1 R1 System" */
    String hintLine() {
        StringBuilder b = new StringBuilder();
        android.content.res.Resources res = getResources();
        for (int i = 0; i < hintCount; i++) b.append(i > 0 ? w.sep : "").append(res.getString(R.string.top_hint_pair, hintButton[i], hintWord[i]));
        if (letterHint) b.append(b.length() > 0 ? w.sep : "").append(res.getString(R.string.top_hint_pair, w.updown, w.letter));
        if (pageHint) b.append(b.length() > 0 ? w.sep : "").append(res.getString(R.string.top_hint_pair2, key(w.l2), key(w.r2), w.page));
        if (!overlay() && other) b.append(b.length() > 0 ? w.sep : "").append(res.getString(R.string.top_hint_pair, key(w.select_), w.apps));
        if (!overlay() && rows.size() > 1) b.append(b.length() > 0 ? w.sep : "").append(footKind == Input.KEYS
                ? res.getString(R.string.top_hint_pair, key(w.r1), w.system) : res.getString(R.string.top_hint_pair2, w.l1, w.r1, w.system));
        return b.toString();
    }

    /** a sheet or the game page is over the row: the foot names only their buttons */
    private boolean overlay() { return sheet != NONE || page; }

    // ---- drawing -----------------------------------------------------------------------------------------------
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) { focusChanged(false); stripTarget(false); if (page) pageRows(); hints(); a11y(); }

    private float loadT;	// (seconds the loading indicator has been showing, for this frame)

    /** the focused item's scale for a press: 1, down to Tokens.PRESS_SCALE at the squeeze's bottom */
    private float pressScale() { return 1f - (1f - Tokens.PRESS_SCALE) * press.value; }

    /** the entrance: when tile k's springs are released (s): one after another from the first in view */
    private float cardDelay(Row r, float sc, int k) {
        int first = (int) (sc / step(r));
        return ENTER_ROWS + ENTER_CARD_STEP * Math.min(Math.max(0, k - first), ENTER_CARDS);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.elapsedRealtimeNanos();
        if (in.waiting()) {
            // the entrance waits for the boot animation to be gone: black, as it ended, and no frame asked for
            c.drawColor(0xFF000000);
            lastFrame = 0;
            return;
        }
        float dt = lastFrame == 0 ? 0f : (now - lastFrame) / 1e9f;
        lastFrame = now;
        boolean moving = in.frame(now);
        drawnFocusTile = drawnCover = drawnEmpty = drawnNotice = false;
        String shown = actionShown();
        if (shown != actionNow && (actionNow == null || !actionNow.equals(shown))) {
            // what A does changed: the word crossfades, the pill's width glides (the first one: at once)
            actionWas = actionNow;
            actionNow = shown;
            if (actionWas == null) { actionW.snap(actionWidth(shown)); actionIn.snap(1); }
            else { actionW.to(actionWidth(shown)); actionIn.snap(0); actionIn.to(1); }
        }
        press.step(dt);
        if (press.target == 1 && press.value >= 0.8f) press.to(0);	// (the squeeze's bottom: it springs back out)
        moving |= press.moving();
        moving |= pos.step(dt) | grow.step(dt) | leave.step(dt) | ringAlpha.step(dt) | tabOn.step(dt) | strip.step(dt) | rowIn.step(dt)
                | rowSlide.step(dt) | heroIn.step(dt) | heroRise.step(dt) | tint.step(dt) | backIn.step(dt) | loadIn.step(dt)
                | loadPop.step(dt) | sheetIn.step(dt) | sheetSlide.step(dt) | sheetSelY.step(dt) | pageIn.step(dt)
                | pageFade.step(dt) | pageRise.step(dt) | pillSel.step(dt) | errorIn.step(dt)
                | sysLift.step(dt) | actionIn.step(dt) | actionW.step(dt) | stripRoom.step(dt) | statusWidth.step(dt) | r1At.step(dt)
                | artMorph.step(dt) | artTurn.step(dt) | artSwap.step(dt) | artShow.step(dt) | artPop.step(dt) | stripIn.step(dt)
                | footIn.step(dt) | hoverIn.step(dt) | hoverOut.step(dt) | careX.step(dt) | careY.step(dt) | dimIn.step(dt)
                | noticeIn.step(dt) | sheetSwap.step(dt) | sheetH.step(dt);
        if (!stripOld.isEmpty() && !stripIn.moving()) stripOld.clear();
        // a held key: no repeat for a while is a key let go (its up may never come: the focus gone elsewhere)
        if (held && now - heldAt > HELD_END_MS * 1_000_000L) held = false;
        land();
        moving |= flat.step(dt) | held;
        if (error != null && errorIn.target == 0 && !errorIn.moving()) error = null;
        if (noticeTitle != null && noticeIn.target == 0 && !noticeIn.moving()) noticeTitle = noticeBody = null;
        if (!page && pageTile != null && !pageIn.moving() && !pageFade.moving()) { pageTile.pageImage = null; pageTile = null; pageGone = false; }
        if (loadTile != null) {
            // the loading indicator: a function of the time since it came (it moves for as long as it shows)
            if (loadStart == 0) loadStart = now;
            loadT = Spring.durationScale <= 0f ? 0f : (now - loadStart) / 1e9f / Spring.durationScale;
            if (now - loadStart > LOAD_TIMEOUT_MS * 1_000_000L && loadIn.target > 0) loaded(true);
            if (loadIn.target == 0 && !loadIn.moving()) loadTile = null;
            else if (Spring.durationScale > 0f) moving = true;
        }

        Tokens t = d.t;
        float W = getWidth(), H = getHeight(), dp = d.dp;
        // right to left: the frame drawn mirrored about the middle (the bar, the hero, the row and the foot run from
        // the right; text and pictures are turned back where they land: Draw.mirrored). TalkBack's ring after, as is
        int mirror = c.save();
        if (rtl) { c.translate(W, 0); c.scale(-1, 1); }
        d.mirrored = dc.mirrored = rtl;
        // the scene: the focused picture's colour, the picture over it (the one before fading out under it), then
        // the scrims: the surface under the hero's words, under the bar, and rising to solid under the row
        c.drawColor(t.surface);
        int glow = Draw.mix(tintFrom, tintTo, tint.value);
        if (glow != t.surface) {
            d.fill.setColor(glow);
            c.drawRect(0, 0, W, H, d.fill);
        }
        float v = backIn.value;
        if (backPrev != null) d.picture(c, backPrev, 0, 0, W, H, (1 - v) * (softPrev ? Tokens.SCENE_SOFT_ALPHA : Tokens.SCENE_ALPHA), 0f);
        if (backNow != null) d.picture(c, backNow, 0, 0, W, H, v * (softNow ? Tokens.SCENE_SOFT_ALPHA : Tokens.SCENE_ALPHA), 0f);
        if (backPrev != null && !backIn.moving()) {
            if (ownPrev) backPrev.recycle();
            backPrev = null;
        }
        d.unit(c, scrimLeft, 0, 0, W, H);
        d.unit(c, scrimTop, 0, 0, W, 96 * dp);
        d.unit(c, scrimFoot, 0, H * 0.5f, W, H - HINT_H * dp);
        d.fill.setColor(t.surface);
        c.drawRect(0, H - HINT_H * dp, W, H, d.fill);
        if (in.playing()) {
            // the entrance: the scene comes out of black first (the slow effects spring), the rest over it
            d.fill.setColor(Draw.withAlpha(0xFF000000, 1f - in.background()));
            c.drawRect(0, 0, W, H, d.fill);
        }

        drawArt(c);

        // the row: the one shown, fading and sliding in after a change of tab, over the one before fading out
        // (twice as fast: they barely overlap)
        Row r = row();
        float a = rowIn.value;
        // (the same tab's row before its games changed: whole under the new one, going only as that is nearly in)
        float outA = rowSwap ? Math.min(1f, 4f * (1f - a)) : 1f - 2f * a;
        drawnRowOut = rowOut != null && outA > 0.004f;
        if (drawnRowOut) drawRow(c, rowOut, rowOutPos, outA, 0f, false);
        else { rowOut = null; rowSwap = false; }
        if (r != null && !r.tiles.isEmpty()) drawRow(c, r, pos.value, a, rowSlide.value * 48 * dp, true);
        d.fade = 1f;

        boolean empty = r == null || r.tiles.isEmpty();
        if (!empty && emptyOut && !rowIn.moving()) emptyOut = false;
        if (empty || emptyOut && 1f - 2f * a > 0.004f) {
            // "No games yet", or (the first games come) it fading out before they fade in
            d.fade = empty ? in.alpha(ENTER_ROWS) : 1f - 2f * a;
            drawEmpty(c);
            d.fade = 1f;
        }
        drawHero(c);
        drawPage(c);
        // (screen care: the bar and the foot, which never change place, a few px along their slow orbit: Care)
        float ox = careX.value, oy = careY.value;
        int care = c.save();
        if (ox != 0 || oy != 0) c.translate(rtl ? -ox : ox, oy);
        drawBar(c);
        drawFoot(c);
        c.restoreToCount(care);
        drawSheet(c);
        c.restoreToCount(mirror);
        d.mirrored = dc.mirrored = false;
        drawHover(c);
        // TalkBack's focus where the pad's is not (a tab, the hero's words): its own ring, in the text's colour (its
        // bounds are the nodes', on the screen as it is seen)
        nodes.drawRing(c, a11yRing, 2 * dp, 12 * dp);
        // (screen care: Home idle for a while dims, black over it: Care.DIM)
        if (dimIn.value > 0.004f) {
            d.fill.setColor(Draw.withAlpha(0xFF000000, Care.DIM * dimIn.value));
            c.drawRect(0, 0, W, H, d.fill);
        }

        if (moving) postInvalidateOnAnimation();
        else lastFrame = 0;
        // (the motion has settled: the nodes' bounds are told again, once)
        if (wasMoving && !moving && nodes.on()) post(settled);
        wasMoving = moving;
    }

    /**
     * A tab's row with the focus at p along it: each tile's share of the focus's growth (share) widens its place,
     * and the shares sum to 1, so as one tile shrinks another grows and the row keeps its length. The tiles at rest
     * first, then those with a share (the smallest first), then the focused one over them (it grows on its own
     * spring, and may overlap).
     */
    private void drawRow(Canvas c, Row r, float p, float alpha, float slide, boolean current) {
        int n = r.tiles.size();
        float dp = d.dp, W = getWidth(), ar = aspect(r), sm = small(r), bg = big(r), st = sm * ar + GAP * dp;
        float sc = scroll(r, p), more = (bg - sm) * ar;
        int i0 = (int) Math.floor(p), k0 = Math.max(0, Math.min(i0 - 1, (int) (sc / st) - 1)), focus = current ? col : -1;
        // (a held key's glide: every share, and the gaps they widen, scaled down to none: see flat)
        float kp = current ? keep() : 1f;
        dimK = current ? 1f - Math.max(0f, Math.min(1f, flat.value)) : 1f;
        float x = SIDE * dp - sc + slide + k0 * st + (current ? extraBefore(k0, p, more) * kp : 0f);
        int kf = -1, parts = 0;
        if (current) { drawnBig = drawnGrowing = 0; drawnN = 0; }
        float xf = 0, wf = 0;
        float g = share(current, k0, p) * kp;
        for (int k = k0; k < n && x < W; k++) {
            float gn = k + 1 < n ? share(current, k + 1, p) * kp : 0f;
            float h = sm + (bg - sm) * g, w = h * ar;
            float drawn = g + (current && k == leaveK ? leave.value * kp : 0f);
            if (k == focus) { kf = k; xf = x + w / 2; wf = w; }
            else if (drawn > 0.0005f || drawn < -0.0005f) {
                if (parts < partK.length) { partK[parts] = k; partX[parts] = x + w / 2; partG[parts++] = drawn; }
            } else if (x + w > 0) {
                drawTile(c, r, k, x, rowBase() - h, x + w, rowBase(), 0f, alpha, sc, false);
                if (current) keepTile(k, x, rowBase() - h, x + w, rowBase());
                drawnRest = h;
            }
            x += w + (GAP + GAP_FOCUS * (g + gn)) * dp;
            g = gn;
        }
        // the tiles with a share, the smallest first (no allocation: a few, sorted in place)
        for (int i = 1; i < parts; i++)
            for (int j = i; j > 0 && partG[j] < partG[j - 1]; j--) {
                int tk = partK[j]; partK[j] = partK[j - 1]; partK[j - 1] = tk;
                float tx = partX[j]; partX[j] = partX[j - 1]; partX[j - 1] = tx;
                float tg = partG[j]; partG[j] = partG[j - 1]; partG[j - 1] = tg;
            }
        for (int i = 0; i < parts; i++) {
            float gi = Math.max(0f, partG[i]), h = sm + (bg - sm) * gi, w = h * ar;
            if (current && gi > 0.6f) drawnBig++;
            if (current && gi > 0.02f) drawnGrowing++;
            drawTile(c, r, partK[i], partX[i] - w / 2, rowBase() - h, partX[i] + w / 2, rowBase(), gi, alpha, sc, false);
            if (current) keepTile(partK[i], partX[i] - w / 2, rowBase() - h, partX[i] + w / 2, rowBase());
        }
        if (kf >= 0) {
            // the focused tile: its own growth (it overshoots a little: the pop), squeezed by a press about its middle
            float gr = Math.max(0f, focusGrowth(p) * kp), h0 = sm + (bg - sm) * gr, h = h0 * pressScale(), w = h * ar;
            float b = rowBase() - (h0 - h) / 2;
            focL = xf - w / 2; focT = b - h; focR = xf + w / 2; focB = b;
            if (current) keepTile(kf, focL, focT, focR, focB);
            // (while the game page shows its game, its cover is the page's: it flew there from here, and it is the
            // tile again once it has flown back to within a pixel of its place)
            Tile ft = r.tiles.get(kf);
            if (pageTile == null || pageTile != ft || pageGone || coverHome()) {
                drawTile(c, r, kf, xf - w / 2, b - h, xf + w / 2, b, gr, alpha, sc, true);
                drawnFocusTile = true;
            }
            if (gr > 0.6f) drawnBig++;
            if (gr > 0.02f) drawnGrowing++;
            drawnFocused = h;
            drawnFocusedW = wf;
        }
        float fl = current ? Math.max(0f, Math.min(1f, flat.value)) : 0f;
        if (fl > 0.004f) {
            // a held key's glide: the ring at a rest tile's size where the focus's place is (still while the row
            // streams under it), giving way to the focused tile's own as that grows on landing
            float l = SIDE * dp - sc + slide + p * st, w = sm * ar, a = ringAlpha.value * fl;
            if (r.apps) {
                d.shapeGlow(c, l + w / 2, rowBase() - sm / 2, sm / 2, Shapes.CIRCLE, Shapes.CIRCLE, 0f, 0f, a);
                d.shapeRing(c, l + w / 2, rowBase() - sm / 2, sm / 2, Shapes.CIRCLE, Shapes.CIRCLE, 0f, 0f, a);
            } else {
                d.glow(c, l, rowBase() - sm, l + w, rowBase(), Tokens.CARD * dp, a);
                d.focusRing(c, l, rowBase() - sm, l + w, rowBase(), Tokens.CARD * dp, a);
            }
            glideL = l;
        }
        dimK = 1f;
    }

    /** how much of the focus's growth the row shows: all of it, none in a held key's glide (a little more landing) */
    private float keep() { return 1f - Math.min(1f, flat.value); }

    // (the shown row's tiles' dimming, scaled down in a glide: every tile as bright, the ring alone says where)
    private float dimK = 1f;
    /** the strip of tabs fading through after the set of tabs changed; R1 gliding to a new place */
    boolean stripFading() { return !stripOld.isEmpty(); }
    boolean r1Gliding() { return r1At.moving(); }
    /** the options sheet's left edge as last drawn (px) */
    float drawnSheetL;
    /** the app the dock's hero art showed in the last frame (null: none) */
    Tile drawnArt;
    /** the glide ring's left edge as last drawn (px) */
    float glideL;

    private final int[] partK = new int[SHARES + 4];
    private final float[] partX = new float[SHARES + 4], partG = new float[SHARES + 4];
    /** the focused tile's place in the row (its width at its share) as last drawn */
    float drawnFocusedW;

    /** the width the shares of tiles before k0 add to the row (their own growth and the wider gaps beside them) */
    private float extraBefore(int k0, float p, float more) {
        float e = 0f, gf = GAP_FOCUS * d.dp;
        for (int i = -1; i < shareN; i++) {
            int k = i < 0 ? shareCol : shareK[i];
            if (i >= 0 && k == shareCol) continue;
            float g = share(k, p);
            if (k < k0) e += g * (more + gf);
            if (k >= 1 && k <= k0) e += g * gf;
        }
        return e;
    }

    /** the game page's cover has flown back to its tile (within a pixel of the way): the tile is drawn again */
    private boolean coverHome() { return !page && Math.abs(pageIn.value) < 1f; }

    /** one tile in its rectangle; g: its share of the focus (its corners, lift and dimming follow it) */
    private void drawTile(Canvas c, Row r, int k, float l, float tp, float rt, float b, float g, float alpha, float sc, boolean focused) {
        Tokens t = d.t;
        Tile tile = r.tiles.get(k);
        float dp = d.dp, delay = cardDelay(r, sc, k), rise = in.rise(delay) * ENTER_ROW_RISE * dp;
        tp += rise;
        b += rise;
        d.fade = alpha * in.alpha(delay);
        float on = Math.max(0f, Math.min(1f, g)), ring = focused ? ringAlpha.value * on : 0f;
        boolean loading = tile == loadTile && loadIn.value > 0.01f;
        if (r.apps) {
            // the dock's icons: a circle that morphs into the 9-sided cookie as it is focused, a lobe's turn with it
            float cx = (l + rt) / 2, cy = (tp + b) / 2, rad = (b - tp) / 2;
            d.shaped(c, tile, cx, cy, rad, Shapes.CIRCLE, Shapes.COOKIE9, g, 40f * g);
            if (on < 0.99f) d.fillShape(c, Draw.withAlpha(t.surface, Tokens.TILE_DIM * (1 - on) * dimK));
            if (loading) {
                float keep = d.fade;
                d.fade = keep * loadIn.value;
                d.fillShape(c, 0x99000000);
                d.loading(c, loadT, cx, cy, rad * 0.4f * loadPop.value, t.primary);
                d.fade = keep;
            }
            d.shapeGlow(c, cx, cy, rad, Shapes.CIRCLE, Shapes.COOKIE9, g, 40f * g, ring);
            d.shapeRing(c, cx, cy, rad, Shapes.CIRCLE, Shapes.COOKIE9, g, 40f * g, ring);
            return;
        }
        float rad = (Tokens.CARD + (Tokens.CARD_FOCUSED - Tokens.CARD) * on) * dp;
        d.lift(c, l, tp, rt, b, rad, on);
        // box art, or for a game without any a plate with its system's glyph and its name
        if (tile.image != null) d.cover(c, tile, l, tp, rt, b, rad);
        else d.namePlate(c, tile, l, tp, rt, b, rad, small(r) * aspect(r) - 16 * dp);
        if (on < 0.99f) d.round(c, l, tp, rt, b, rad, Draw.withAlpha(t.surface, Tokens.TILE_DIM * (1 - on) * dimK));
        float keep = d.fade;
        if (r.big && on < 0.99f) {
            // a tab of several systems' games: each tile says which, until it is the focused one (the hero says it then)
            d.system(tile);
            d.fade = keep * (1 - on);
            d.badge(c, tile.code, l + 8 * dp, tp + 8 * dp, tile.accent);
            d.fade = keep;
        }
        if (tile.favourite) {
            d.fill.setColor(d.f(t.primary));
            c.drawCircle(rt - 18 * dp, tp + 18 * dp, 10 * dp, d.fill);
            d.star(c, rt - 18 * dp, tp + 18.5f * dp, 6.5f * dp, t.onPrimary);
        }
        if (loading) {
            // a scrim over the tile, and the indicator in primary on it (both fading in and out on an effects spring)
            d.fade = keep * loadIn.value;
            d.round(c, l, tp, rt, b, rad, 0x99000000);
            d.loading(c, loadT, (l + rt) / 2, (tp + b) / 2, Math.min(rt - l, b - tp) * 0.2f * loadPop.value, t.primary);
            d.fade = keep;
        }
        d.glow(c, l, tp, rt, b, rad, ring);
        d.focusRing(c, l, tp, rt, b, rad, ring);
    }

    /** the notice's widest: past it the sentence takes a second line (dp) */
    private static final float NOTICE_W = 400;

    /**
     * the notice's place and lines for the room it has (made again only when the room, the words or the font changed:
     * never while it is drawn): its right edge under the status's, its left never into the hero's half of the width
     */
    private void noticeLayout() {
        Draw d = dc;
        float dp = d.dp, right = getWidth() - (SIDE + 52) * dp, room = Math.min(NOTICE_W * dp, right - (getWidth() * Tokens.SCENE_TEXT + 24 * dp));
        // (made again for another room or another text size: the font scale may be read only as the first frame is drawn)
        if ((noticeFor == room && noticePx == d.px(Tokens.BODY_MEDIUM)) || noticeTitle == null) return;
        noticeFor = room;
        noticePx = d.px(Tokens.BODY_MEDIUM);
        float pad = 16 * dp, inner = Math.max(48 * dp, room - 2 * pad);
        float bodyW = 0;
        int lines = 0;
        java.util.Arrays.fill(noticeLines, null);
        if (noticeBody != null && !noticeBody.isEmpty()) {
            d.text.setTypeface(d.regular);
            d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
            lines = wrap(d, noticeBody, inner, noticeLines);
            for (int i = 0; i < lines; i++) bodyW = Math.max(bodyW, d.width(noticeLines[i], Tokens.BODY_MEDIUM, d.regular));
        }
        d.text.setTypeface(d.medium);
        d.text.setTextSize(d.px(Tokens.LABEL_LARGE));
        String title = d.cut(noticeTitle, inner - 28 * dp);
        noticeTitleCut = title;
        float titleW = 28 * dp + d.width(title, Tokens.LABEL_LARGE, d.medium);
        noticeW = Math.min(room, Math.max(titleW, bodyW) + 2 * pad);
        noticeH = 12 * dp + Math.max(20 * dp, 1.3f * d.px(Tokens.LABEL_LARGE)) + noticeLine() * lines + 12 * dp;
        noticeR = right;
        noticeL = right - noticeW;
        noticeT = (TAB_TOP + TAB_H + 10) * dp;
    }
    private String noticeTitleCut;

    /** the notice's line height: room for the tall scripts' ascents and descents (Arabic, Thai) */
    private float noticeLine() { return Math.max(22 * d.dp, 1.6f * d.px(Tokens.BODY_MEDIUM)); }

    private final String[] wrapPair = new String[2];

    /**
     * s in out.length lines at most of width (the text paint as set): each broken at a space, a word longer than the line
     * with a hyphen (none between Chinese or Japanese characters, which break anywhere), the last line cut if it must;
     * the lines used. Made again only when the room or the words change, never per frame.
     */
    private int wrap(Draw d, String s, float width, String[] out) {
        java.util.Arrays.fill(out, null);
        String rest = s == null ? "" : s.trim();
        int n = 0;
        while (!rest.isEmpty() && n < out.length) {
            if (n == out.length - 1) { out[n++] = d.cut(rest, width); break; }
            d.split(rest, width, wrapPair);
            String head = wrapPair[0];
            if (wrapPair[1] == null) { out[n++] = head; break; }
            boolean hyphen = head.endsWith("-") && !rest.startsWith(head);
            if (hyphen) head = head.substring(0, head.length() - 1);
            if (hyphen && !head.isEmpty() && ideographic(head.codePointBefore(head.length()))) out[n++] = head;
            else out[n++] = wrapPair[0];
            rest = rest.substring(Math.min(rest.length(), head.length())).trim();
        }
        return n;
    }

    /** a character of a script written without spaces, broken anywhere (Han, kana) */
    private static boolean ideographic(int cp) {
        Character.UnicodeScript sc = Character.UnicodeScript.of(cp);
        return sc == Character.UnicodeScript.HAN || sc == Character.UnicodeScript.HIRAGANA || sc == Character.UnicodeScript.KATAKANA
                || (cp >= 0x3000 && cp <= 0x303F) || (cp >= 0xFF00 && cp <= 0xFFEF);
    }

    /** the notice (setNotice) under the status: a calm surface, an "i" in a ring, its title, then what it means */
    private void drawNotice(Canvas c, float right, float top) {
        Draw d = dc;
        Tokens t = d.t;
        noticeLayout();
        float dp = d.dp, keep = d.fade, pad = 16 * dp;
        d.fade = keep * noticeIn.value * (1f - Math.max(sheetIn.value, pageFade.value));
        d.round(c, noticeL, noticeT, noticeR, noticeT + noticeH, Tokens.CORNER_LARGE * dp, t.surfaceContainerHigh);
        float ty = noticeT + 12 * dp + Math.max(20 * dp, 1.3f * d.px(Tokens.LABEL_LARGE)) * 0.75f;
        d.info(c, noticeL + pad + 9 * dp, ty - 5 * dp, 9 * dp, t.tertiary);
        d.label(c, noticeTitleCut, noticeL + pad + 28 * dp, ty, Tokens.LABEL_LARGE, d.medium, t.onSurface);
        float lh = noticeLine(), y = ty;
        for (String l : noticeLines) {
            if (l == null) break;
            y += lh;
            d.label(c, l, noticeL + pad, y, Tokens.BODY_MEDIUM, d.regular, t.onSurfaceVariant);
        }
        drawnNotice = true;
        d.fade = keep;
    }
    boolean drawnNotice;

    /** the status pill ending at right: the time, Wi-Fi, the battery and its percent; returns its left edge */
    private float drawStatus(Canvas c, float right, float top) {
        Draw d = dc;
        Tokens t = d.t;
        float dp = d.dp, tw = d.width(time, Tokens.TITLE_MEDIUM, d.medium), x = right - statusWidth.value, h = TAB_H * dp;
        d.round(c, x, top, right, top + h, Tokens.PILL, t.surfaceContainerHigh);
        float pillL = x;
        drawnStatusW = right - pillL;
        // (its width glides after a change: the words, already in their new widths, stay centred in it meanwhile, so
        // the difference is spread over both paddings and never goes past the pill's ends)
        x += (statusWidth.value - statusW()) / 2;
        // the day, quieter, then the time
        float dw = dayW();
        if (dw > 0) d.label(c, day, x + 16 * dp, top + 25 * dp, Tokens.LABEL_LARGE, d.medium, t.onSurfaceVariant);
        d.label(c, time, x + 16 * dp + dw, top + 25.5f * dp, Tokens.TITLE_MEDIUM, d.medium, t.onSurface);
        float sx = x + 16 * dp + dw + tw + 14 * dp;
        d.wifi(c, sx + 11 * dp, top + 29 * dp, 18 * dp, wifi, t.onSurface);
        d.battery(c, sx + 34 * dp, top + h / 2, 13 * dp, Math.max(battery, 0), charging, t.onSurface);
        d.label(c, pct, sx + 68 * dp, top + 25 * dp, Tokens.LABEL_LARGE, d.medium, t.onSurface);
        return pillL;
    }

    /** the bar: the mark, the tabs between L1 and R1 (the shown one's pill open to its name), the status, the player */
    private void drawBar(Canvas c) {
        Draw d = dc;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), cy = BAR_CY * dp, top = TAB_TOP * dp, h = TAB_H * dp;
        // (the game page dims it, as it dims the row)
        float dim = 1f - PAGE_BAR_DIM * Math.max(0f, Math.min(1f, pageFade.value));
        // the mark first: at the entrance it comes in where the boot animation's mark was (the display's centre, at
        // its size), then flies to its place in the bar on the default spatial spring, carrying the brand from the
        // boot animation to the launcher. It rises (and shrinks) first and goes left after, so it passes above the
        // hero's words rather than over them
        float up = in.at(ENTER_MARK, Tokens.SPATIAL_DEFAULT), left = in.at(ENTER_MARK + ENTER_MARK_LEFT, Tokens.SPATIAL_DEFAULT);
        float mx = (SIDE + 15) * dp, mr = 16 * dp, my0 = getHeight() / 2f + BOOT_MARK_DY;
        d.fade = in.alpha(0f) * dim;
        d.mark(c, W / 2 + (mx - W / 2) * left, my0 + (cy - my0) * up, BOOT_MARK_R + (mr - BOOT_MARK_R) * up);
        // (the entrance: the rest of the bar comes last, fading in as it settles a few dp down into place)
        d.fade = in.alpha(ENTER_CHROME) * dim;
        int save = c.save();
        c.translate(0, in.rise(ENTER_CHROME) * ENTER_CHROME_RISE * dp);
        boolean many = rows.size() > 1;
        if (many) d.button(c, rtl ? w.r1 : w.l1, (SIDE + 48) * dp, cy, 24 * dp, t.surfaceContainerHigh, t.onSurfaceVariant);
        d.avatar(c, W - (SIDE + 20) * dp, cy, 17 * dp, player);
        drawStatus(c, W - (SIDE + 52) * dp, top);
        // (a sheet or the game page over the screen: the notice gives way, it is back as they close)
        if (noticeTitle != null && noticeIn.value * (1f - Math.max(sheetIn.value, pageFade.value)) > 0.004f)
            drawNotice(c, W - (SIDE + 52) * dp, top + h + 10 * dp);
        drawnTabs = drawnOpenTabs = 0;
        float chrome = d.fade, sv = stripIn.value;
        if (!stripOld.isEmpty() && heroOutAlpha(sv) > 0.004f) {
            d.fade = chrome * heroOutAlpha(sv);
            drawStrip(c, stripOld, stripOldTab, stripOldX, stripOldRoom, stripOldR1, false);
        }
        d.fade = chrome * (stripOld.isEmpty() ? 1f : heroInAlpha(sv));
        if (d.fade > 0.004f) drawStrip(c, rows, tab, strip.value, stripRoom.value, r1At.value, true);
        c.restoreToCount(save);
        d.fade = 1f;
    }

    /** the tabs of a list of rows (the shown one open) and R1 after them; current: the strip shown (it counts) */
    private void drawStrip(Canvas c, List<Row> rows, int tab, float stripX, float avail, float r1, boolean current) {
        Draw d = dc;
        Tokens t = d.t;
        float dp = d.dp, cy = BAR_CY * dp, top = TAB_TOP * dp, h = TAB_H * dp;
        float x0 = stripLeft(), x = x0 - stripX, fadeW = STRIP_FADE * dp;
        for (int i = 0; i < rows.size(); i++) {
            Row s = rows.get(i);
            float open = !current ? (i == tab ? 1f : 0f) : i == tab ? tabOn.value : i == tabBefore ? 1f - tabOn.value : 0f;
            float on = Math.max(0f, Math.min(1f, open));
            float w = h + (tabFull(s) - h) * Math.max(0f, open);
            // (a tab standing past the strip's ends fades as it goes: gone STRIP_FADE out, never a cut pill)
            float out = Math.max(x0 - x, x + w - (x0 + avail)), vis = Math.max(0f, Math.min(1f, 1f - out / fadeW)), bar = d.fade;
            vis = vis * vis * (3f - 2f * vis);
            if (vis > 0.004f) {
                d.fade = bar * vis;
                d.round(c, x, top, x + w, top + h, Tokens.PILL, Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, on));
                d.sys(c, s.kind, x + (20 + 5 * on) * dp, cy, 20 * dp, s.accent != 0 ? s.accent : t.primary);
                if (vis > 0.5f && current) drawnTabs++;
                // its name, once the opening pill has room for all of it (fading in over the last 16 dp: never a
                // name cut in the middle of a letter)
                float room = Math.max(0f, Math.min(1f, (w - 46 * dp - s.labelW) / (16 * dp)));
                if (room > 0.004f) {
                    float keep = d.fade;
                    d.fade = keep * room * room;
                    d.label(c, s.label, x + 44 * dp, cy + 5 * dp, Tokens.LABEL_LARGE, d.medium, t.onSecondaryContainer);
                    d.fade = keep;
                    if (on > 0.98f && current) drawnOpenTabs++;
                }
                d.fade = bar;
            }
            x += w + TAB_GAP * dp;
        }
        // R1 after the last tab, or at the strip's end: outside the strip, gliding when the strip changes
        if (rows.size() > 1) d.button(c, rtl ? w.l1 : w.r1, r1, cy, 24 * dp, t.surfaceContainerHigh, t.onSurfaceVariant);
    }

    /** the hero's name at its place: one line in its size, or two lines of the headline size */
    private void heroName(Canvas c, Tile f, float x) {
        float dp = d.dp;
        if (f.hero2 == null) { d.label(c, f.hero, x, TITLE_BASE * dp, f.heroSize, d.medium, d.t.onSurface); return; }
        if (f.hero3 != null) {
            d.label(c, f.hero, x, (TITLE_BASE - 80) * dp, f.heroSize, d.medium, d.t.onSurface);
            d.label(c, f.hero2, x, (TITLE_BASE - 40) * dp, f.heroSize, d.medium, d.t.onSurface);
            d.label(c, f.hero3, x, TITLE_BASE * dp, f.heroSize, d.medium, d.t.onSurface);
            return;
        }
        d.label(c, f.hero, x, (TITLE_BASE - 40) * dp, f.heroSize, d.medium, d.t.onSurface);
        d.label(c, f.hero2, x, TITLE_BASE * dp, f.heroSize, d.medium, d.t.onSurface);
    }

    /** the hero's system line: the badge and the system's name ("App" in the dock), y px up or down */
    private void heroSystem(Canvas c, Tile f, boolean apps, float x, float y) {
        float dp = d.dp;
        d.system(f);
        // (an app: an "APP" badge in primary, and where it is: pinned to the dock)
        float bw = d.badge(c, apps ? w.badgeApp : f.code, x, BADGE_TOP * dp + y, apps ? d.t.primary : f.accent);
        d.label(c, f.subtitle != null ? f.subtitle : apps ? w.pinned : "", x + (bw > 0 ? bw + 10 * dp : 0), SYS_BASE * dp + y,
                Tokens.TITLE_MEDIUM, d.medium, d.t.onSurfaceVariant);
    }

    /** a tile's facts as chips from cx (its play time, that it is a favourite); returns where they end */
    private float heroChips(Canvas c, Tile f, float cx, float cy) {
        float dp = d.dp;
        int chip = Draw.withAlpha(d.t.onSurface, 0.12f);
        // (a notice tall enough to reach the action's row, at a large font: a chip that would run under it is left out;
        // TalkBack still reads the facts)
        float end = Float.MAX_VALUE;
        if (noticeTitle != null && noticeIn.target > 0) { noticeLayout(); if (noticeT + noticeH > cy) end = noticeL - 16 * dp; }
        if (f.meta != null && cx + d.width(f.meta, Tokens.LABEL_LARGE, d.medium) + 24 * dp <= end)
            cx += d.chip(c, f.meta, cx, cy, CHIP_H * dp, chip, d.t.onSurface) + 8 * dp;
        if (f.favourite && cx + d.width(w.favourite, Tokens.LABEL_LARGE, d.medium) + 46 * dp <= end) {
            float fw = d.width(w.favourite, Tokens.LABEL_LARGE, d.medium) + 46 * dp;
            d.round(c, cx, cy, cx + fw, cy + CHIP_H * dp, Tokens.CORNER_SMALL * dp, chip);
            d.star(c, cx + 19 * dp, cy + CHIP_H * dp / 2 + 0.5f * dp, 8 * dp, d.t.primary);
            d.label(c, w.favourite, cx + 34 * dp, cy + CHIP_H * dp / 2 + 5 * dp, Tokens.LABEL_LARGE, d.medium, d.t.onSurface);
            cx += fw + 8 * dp;
        }
        return cx;
    }

    /** the action pill's width for a word */
    private float actionWidth(String word) { return (8 + 24 + 8 + 20) * d.dp + d.width(word, Tokens.TITLE_MEDIUM, d.medium); }

    /**
     * The hero: the focused tile's system and name, then what A does, its place in the row and its facts as chips.
     * The words before go first (fading and lifting away), then the new ones fade in and rise; the system line stays
     * when the system does.
     */
    private void drawHero(Canvas c) {
        Tokens t = d.t;
        // (the first games coming: the whole hero waits for "No games yet" to have gone, then fades in with the row)
        float arrive = emptyOut ? Math.max(0f, Math.min(1f, 2f * rowIn.value - 1f)) : 1f;
        float dp = d.dp, enter = in.alpha(ENTER_HERO) * arrive, x = SIDE * dp, v = heroIn.value;
        float lift = in.rise(ENTER_HERO) * ENTER_HERO_RISE * dp, sysY = -32 * dp * sysLift.value;
        float newA = heroInAlpha(v), oldA = heroPrevAlpha * heroOutAlpha(v);
        Tile p = heroPrev, f = heroTile;
        Row r = row();
        if (p != null && p.hero != null && oldA > 0.004f) {
            int save = c.save();
            c.translate(0, lift - 8 * dp * Math.min(1f, v / HERO_OUT));
            d.fade = oldA * enter;
            if (!heroSteady) heroSystem(c, p, heroPrevApps, x, sysY);
            heroName(c, p, x);
            c.restoreToCount(save);
        }
        if (f == null || r == null) { d.fade = 1f; return; }
        if (f.hero == null) heroLayout(f);	// (a tile that came while the view had no size yet)
        int save = c.save();
        c.translate(0, lift);
        if (heroSteady) {
            d.fade = enter;
            heroSystem(c, f, heroApps, x, sysY);
        }
        // the words fade in (effects) and rise into place (standard spatial); at the entrance they come in as well
        c.translate(0, heroRise.value * 12 * dp);
        d.fade = newA * enter;
        if (!heroSteady) heroSystem(c, f, heroApps, x, sysY);
        heroName(c, f, x);
        c.restoreToCount(save);

        // the action: a filled pill with the button that does it (a tap on it does the same), then the place in the
        // row. They are the same from tile to tile, so they do not fade with the words (they would blink); when what
        // A does changes, its word crossfades (the old one out first) and the pill's width glides
        save = c.save();
        c.translate(0, lift);
        d.fade = enter;
        float y = ACTION_TOP * dp, h = ACTION_H * dp, pw = actionW.value, av = actionIn.value;
        // (A pressed: the pill squeezes with the tile, about its middle)
        int squeeze = c.save();
        float k = pressScale();
        c.translate(x + pw / 2, y + h / 2);
        c.scale(k, k);
        c.translate(-(x + pw / 2), -(y + h / 2));
        d.round(c, x, y, x + pw, y + h, Tokens.PILL, t.primary);
        d.button(c, w.a, x + 8 * dp, y + h / 2, 24 * dp, t.onPrimary, t.primary);
        int clip = c.save();
        c.clipRect(x + 36 * dp, y, x + pw - 8 * dp, y + h);
        if (actionWas != null && heroOutAlpha(av) > 0.004f) {
            d.fade = enter * heroOutAlpha(av);
            d.label(c, actionWas, x + 40 * dp, y + h / 2 + 5.5f * dp, Tokens.TITLE_MEDIUM, d.medium, t.onPrimary);
        }
        d.fade = enter * (actionWas != null ? heroInAlpha(av) : 1f);
        if (actionNow != null) d.label(c, actionNow, x + 40 * dp, y + h / 2 + 5.5f * dp, Tokens.TITLE_MEDIUM, d.medium, t.onPrimary);
        c.restoreToCount(squeeze);
        actionRight = x + pw;
        drawnActionW = pw;
        float cx = x + pw + 12 * dp, cy = y + (ACTION_H - CHIP_H) / 2 * dp;
        int chip = Draw.withAlpha(t.onSurface, 0.12f);
        // a failed start: one chip in the error color instead of the others; they go first, then it comes (and back)
        float er = error != null ? errorIn.value : 0f, others = 1f - Math.min(1f, 2f * er), errA = Math.max(0f, Math.min(1f, 2f * er - 1f));
        if (errA > 0.004f) {
            d.fade = enter * errA;
            float w = d.width(error, Tokens.LABEL_LARGE, d.medium) + 46 * dp;
            d.round(c, cx, cy, cx + w, cy + CHIP_H * dp, Tokens.CORNER_SMALL * dp, t.error);
            d.alert(c, cx + 19 * dp, cy + CHIP_H * dp / 2, 8 * dp, errorInk);
            d.label(c, error, cx + 34 * dp, cy + CHIP_H * dp / 2 + 5 * dp, Tokens.LABEL_LARGE, d.medium, errorInk);
        }
        if (others > 0.004f) {
            d.fade = enter * others;
            String place = this.place;
            if (!place.isEmpty()) cx += d.chip(c, place, cx, cy, CHIP_H * dp, chip, t.onSurface) + 8 * dp;
            // its facts: the play time, and that it is a favourite (the game's before going first)
            if (p != null && oldA > 0.004f) {
                d.fade = oldA * enter * others;
                heroChips(c, p, cx, cy);
            }
            d.fade = newA * enter * others;
            heroChips(c, f, cx, cy);
        }
        c.restoreToCount(save);
        d.fade = 1f;
    }

    /** the foot: what the buttons do where the focus is, at the left; the buttons that go elsewhere, at the right */
    private void drawFoot(Canvas c) {
        Draw d = dc;
        float dp = d.dp, cy = getHeight() - (HINT_H / 2 + 2) * dp, x = SIDE * dp, right = getWidth() - SIDE * dp;
        // (its words for the pad, or a keyboard's keys, crossfading when the kind of input changes; none for a mouse)
        d.fade = in.alpha(ENTER_CHROME) * footIn.value;
        if (d.fade < 0.004f) { d.fade = 1f; return; }
        for (int i = 0; i < hintShown; i++) x += d.hint(c, hintButton[i], hintWord[i], x, cy, i == 0) + 28 * dp;
        drawnFootLeft = x - 28 * dp;
        if (!overlay() && rows.size() > 1) {
            // (L1 and R1 together: one word for the pair)
            String word = footBare ? "" : w.system, r1 = key(w.r1);
            right -= d.hintWidth(r1, word);
            d.hint(c, r1, word, right, cy, false);
            if (footKind != Input.KEYS) {
                right -= d.hintWidth(w.l1, "") + 6 * dp;
                d.hint(c, w.l1, "", right, cy, false);
            }
            right -= 28 * dp;
        }
        if (!overlay() && other) {
            String word = footBare ? "" : w.apps, sel = key(w.select_);
            right -= d.hintWidth(sel, word);
            d.hint(c, sel, word, right, cy, false);
            right -= 28 * dp;
        }
        if (pageHint) {
            String word = footBare ? "" : w.page, l2 = key(w.l2), r2 = key(w.r2);
            right -= d.hintWidth(r2, word);
            d.hint(c, r2, word, right, cy, false);
            right -= d.hintWidth(l2, "") + 6 * dp;
            d.hint(c, l2, "", right, cy, false);
            right -= 28 * dp;
        }
        if (letterHint) {
            right -= d.updownWidth(w.letter);
            d.updown(c, w.letter, right, cy);
        }
        drawnFootRight = right;
        d.fade = 1f;
    }

    private final String[] emptyLines = new String[3];
    private int emptyCount;
    /** the empty panel's folder line drawn (left out when the panel is too short for it), and its pill's box (tests) */
    boolean emptyFolderShown;
    float[] emptyPill() { return new float[] { rescanL, rescanT, rescanR, rescanB }; }
    float emptyBottom() { return getHeight() - (HINT_H + 24) * d.dp; }
    private float emptyFor = -1;

    /** the empty panel's top: below a notice when one shows (safe mode with no games), never under it */
    private float emptyTop() {
        float tp = 96 * d.dp;
        if (noticeTitle != null && noticeIn.target > 0) { noticeLayout(); tp = Math.max(tp, noticeT + noticeH + 16 * d.dp); }
        return tp;
    }

    /** no games yet: a quiet panel where the hero and the row will be, saying where games go */
    private void drawEmpty(Canvas c) {
        drawnEmpty = true;
        Tokens t = d.t;
        float dp = d.dp, l = SIDE * dp, tp = emptyTop(), rt = getWidth() - SIDE * dp;
        float b = getHeight() - (HINT_H + 24) * dp, cx = (l + rt) / 2, cy = (tp + b) / 2;
        d.round(c, l, tp, rt, b, Tokens.CONTAINER * dp, t.surfaceContainerLow);
        d.outline(c, l, tp, rt, b, Tokens.CONTAINER * dp, dp, t.outlineVariant);
        String a = w.whyTitle[emptyWhy], s = w.whyBody[emptyWhy], act = w.whyAction[emptyWhy];
        // (the sentence on up to three lines when the panel is too narrow for it at the font scale: made once for a width)
        float room = rt - l - 64 * dp;
        if (emptyFor != room) {
            emptyFor = room;
            d.text.setTypeface(d.regular);
            d.text.setTextSize(d.px(Tokens.BODY_LARGE));
            emptyCount = wrap(d, s, room, emptyLines);
        }
        float lh = Math.max(24 * dp, 1.5f * d.px(Tokens.BODY_LARGE)), more = lh * Math.max(0, emptyCount - 1);
        // (the whole of it, the icon to the pill, kept inside the panel: moved up when the words grew, and the icon left
        // out when even that is not enough, a notice above and a large font)
        float extra = more + 0.25f * grown(Tokens.TITLE_LARGE) + grown(Tokens.BODY_LARGE) + 1.75f * grown(Tokens.BODY_MEDIUM);
        cy -= 36 * dp;
        if (cy + extra + 140 * dp > b - 16 * dp) cy = b - 16 * dp - 140 * dp - extra;
        boolean icon = cy - 76 * dp >= tp + 16 * dp;
        if (!icon) cy = Math.max(cy, tp + 16 * dp + 0.95f * d.px(Tokens.TITLE_LARGE) - 22 * dp);
        // (still too tall: the folder's line is left out, the pill comes up under the words; TalkBack still says it)
        boolean showFolder = !folder.isEmpty() && cy + extra + 140 * dp <= b - 16 * dp;
        emptyFolderShown = showFolder;
        if (icon) {
            d.fill.setColor(d.f(t.surfaceContainerHighest));
            c.drawCircle(cx, cy - 44 * dp, 32 * dp, d.fill);
            d.stack(c, cx, cy - 44 * dp, 44 * dp, t.primary);
        }
        d.label(c, a, cx - d.width(a, Tokens.TITLE_LARGE, d.regular) / 2, cy + 22 * dp, Tokens.TITLE_LARGE, d.regular, t.onSurface);
        // (apart from the title above by as much as their sizes grew: its descent, their ascent)
        float sy = cy + 50 * dp + 0.25f * grown(Tokens.TITLE_LARGE) + 0.75f * grown(Tokens.BODY_LARGE);
        d.label(c, emptyLines[0], cx - d.width(emptyLines[0], Tokens.BODY_LARGE, d.regular) / 2, sy, Tokens.BODY_LARGE, d.regular, t.onSurfaceVariant);
        for (int i = 1; i < emptyCount; i++)
            d.label(c, emptyLines[i], cx - d.width(emptyLines[i], Tokens.BODY_LARGE, d.regular) / 2, sy + i * lh, Tokens.BODY_LARGE, d.regular, t.onSurfaceVariant);
        // (what follows moves down as the words grow: their descent, the folder's ascent)
        more += sy - (cy + 50 * dp) + 0.25f * grown(Tokens.BODY_LARGE) + 0.75f * grown(Tokens.BODY_MEDIUM);
        cy += more;
        // the folder really used, then the filled pill: A Rescan (it squeezes when pressed)
        if (showFolder)
            d.label(c, folder, cx - d.width(folder, Tokens.BODY_MEDIUM, d.medium) / 2, cy + 76 * dp, Tokens.BODY_MEDIUM, d.medium, t.onSurfaceVariant);
        // (no folder line: the pill under the last line of words, by their descent and a gap)
        cy = showFolder ? cy + grown(Tokens.BODY_MEDIUM) + 100 * dp : sy + (emptyCount - 1) * lh + 0.3f * d.px(Tokens.BODY_LARGE) + 20 * dp;
        float lw = d.width(act, Tokens.TITLE_MEDIUM, d.medium), pw = 40 * dp + lw + 20 * dp, ph = ACTION_H * dp;
        float k = pressScale(), pk = pw * k, h = ph * k, py = cy + (ph - h) / 2;
        rescanL = cx - pk / 2; rescanT = py; rescanR = cx + pk / 2; rescanB = py + h;
        d.round(c, rescanL, rescanT, rescanR, rescanB, Tokens.PILL, t.primary);
        d.button(c, w.a, rescanL + 8 * dp * k, py + h / 2, 24 * dp * k, t.onPrimary, t.primary);
        d.label(c, act, rescanL + 40 * dp * k, py + h / 2 + 5.5f * dp, Tokens.TITLE_MEDIUM, d.medium, t.onPrimary);
    }

    /**
     * A picture across the width from top to bottom, its top and bottom `feather` px fading in (in bands, a few
     * px each): no hard edge where it meets the dimmed screen, and less of a game's own HUD at its top.
     */
    private void featherPicture(Canvas c, Bitmap b, float top, float bottom, float alpha, float feather) {
        final int steps = 12;
        float W = getWidth(), band = feather / steps;
        for (int i = 0; i < steps; i++) {
            float u = (i + 0.5f) / steps, a = alpha * u * u * (3f - 2f * u);
            int save = c.save();
            c.clipRect(0, top + i * band, W, top + (i + 1) * band);
            d.picture(c, b, 0, top, W, bottom, a, 0f);
            c.restoreToCount(save);
            save = c.save();
            c.clipRect(0, bottom - (i + 1) * band, W, bottom - i * band);
            d.picture(c, b, 0, top, W, bottom, a, 0f);
            c.restoreToCount(save);
        }
        int save = c.save();
        c.clipRect(0, top + feather, W, bottom - feather);
        d.picture(c, b, 0, top, W, bottom, alpha, 0f);
        c.restoreToCount(save);
    }

    /**
     * The game page: over the home screen dimmed, the game's screenshot (the scene's picture) stronger, a panel along
     * the foot with its system, its name (one line of the display size, or two of the headline size), its play time
     * and when it was played last, and its pills; its cover stands out of the panel's top at the left, flown there
     * from the row on the page's spatial spring (and back, B). Everything else fades (effects) and rises (standard).
     */
    private void drawPage(Canvas c) {
        Tile f = pageTile;
        if (f == null) return;
        float e = Math.max(0f, Math.min(1f, pageFade.value)), p = pageIn.value / PAGE_SPAN;
        if (e <= 0.004f && Math.abs(p) <= 0.004f) return;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), H = getHeight();
        d.fade = 1f;
        d.fill.setColor(Draw.withAlpha(t.surface, PAGE_DIM * e));
        c.drawRect(0, 0, W, H, d.fill);
        if (backNow != null && !softNow) featherPicture(c, backNow, 80 * dp, H - HINT_H * dp, e * PAGE_ALPHA, 72 * dp);
        float rise = pageRise.value * 24 * dp, pT = panelT() + rise, pB = panelB() + rise, l = SIDE * dp, rt = W - SIDE * dp;
        d.fade = e;
        d.lift(c, l, pT, rt, pB, Tokens.CONTAINER * dp, 1f);
        d.round(c, l, pT, rt, pB, Tokens.CONTAINER * dp, t.surfaceContainerLow);
        float x = pageTextX();
        d.system(f);
        float bw = d.badge(c, f.code, x, pT + 20 * dp, f.accent);
        if (pageSys != null) d.label(c, pageSys, x + bw + 10 * dp, pT + pageSysY, Tokens.TITLE_MEDIUM, d.medium, t.onSurfaceVariant);
        d.label(c, pageName[0], x, pT + pageName1Y, pageNameSize, d.medium, t.onSurface);
        if (pageName[1] != null) d.label(c, pageName[1], x, pT + pageName2Y, pageNameSize, d.medium, t.onSurface);
        d.label(c, pageFacts1, x, pT + pageFactsY, Tokens.BODY_LARGE, d.regular, t.onSurfaceVariant);
        // the pills along the panel's foot; the chosen one's plate (primary) glides between them
        float px = (SIDE + 24) * dp, py = pB - (24 + PAGE_PILL_H) * dp, ph = PAGE_PILL_H * dp;
        for (int i = 0; i < pillCount; i++) d.round(c, px + pillX[i], py, px + pillX[i] + pillW[i], py + ph, Tokens.PILL, t.surfaceContainerHighest);
        float s = Math.max(0f, Math.min(pillCount - 1, pillSel.value));
        int i0 = (int) Math.floor(s), i1 = Math.min(pillCount - 1, i0 + 1);
        float fr = s - i0, sx = pillX[i0] + (pillX[i1] - pillX[i0]) * fr, sw = pillW[i0] + (pillW[i1] - pillW[i0]) * fr;
        if (pillCount > 0) d.round(c, px + sx, py, px + sx + sw, py + ph, Tokens.PILL, t.primary);
        for (int i = 0; i < pillCount; i++) {
            boolean on = Math.abs(pillSel.value - i) < 0.5f;
            int ink = on ? t.onPrimary : t.onSurface;
            float lx = px + pillX[i] + pillPad * dp;
            if (pills[i] == PILL_FAV) {
                d.star(c, lx + 9 * dp, py + ph / 2 + 0.5f * dp, 9 * dp, f.favourite ? ink : Draw.mix(ink, on ? t.primary : t.surfaceContainerHighest, 0.45f));
                lx += 26 * dp;
            } else if (pills[i] == PILL_COLL) {
                d.sys(c, Systems.COLLECTION, lx + 9 * dp, py + ph / 2, 18 * dp, ink);
                lx += 26 * dp;
            }
            if (!pillLabel[i].isEmpty()) d.label(c, pillLabel[i], lx, py + ph / 2 + 5.5f * dp, Tokens.TITLE_MEDIUM, d.medium, ink);
        }
        // the cover: from the tile in the row to its place at the panel's left (and back), on the spatial spring
        float ch = PAGE_COVER_H * dp, cw = ch * coverAspect(f), cl = (SIDE + 24) * dp, cb = pT + (PAGE_COVER_H - PAGE_COVER_OUT) * dp;
        float k = pageGone ? 1f : p;
        float L = focL + (cl - focL) * k, T = focT + (cb - ch - focT) * k, R = focR + (cl + cw - focR) * k, B = focB + (cb - focB) * k;
        float rad = (Tokens.CARD_FOCUSED + (Tokens.CORNER_EXTRA_LARGE - Tokens.CARD_FOCUSED) * Math.max(0f, Math.min(1f, p))) * dp;
        drawnPageCover = B - T;
        drawnCover = !(coverHome() && !pageGone);
        if (coverHome() && !pageGone) { d.fade = 1f; return; }	// (back in the row: the tile is drawn there)
        d.fade = pageGone ? e : 1f;
        d.lift(c, L, T, R, B, rad, 1f);
        if (f.image != null) {
            // (the page's own decode once it is there: Draw.cover draws the tile's image, so it stands in for it)
            Bitmap card = f.image;
            if (f.pageImage != null) f.image = f.pageImage;
            d.cover(c, f, L, T, R, B, rad);
            f.image = card;
        }
        else d.plate(c, f, L, T, R, B, rad, (L + R) / 2, (T + B) / 2, Math.min(R - L, B - T) * 0.3f);
        if (f == loadTile && loadIn.value > 0.01f) {
            // (Play on the page: the indicator is on the cover as it flies home, as it will be on the tile)
            float keep = d.fade;
            d.fade = keep * loadIn.value;
            d.round(c, L, T, R, B, rad, 0x99000000);
            d.loading(c, loadT, (L + R) / 2, (T + B) / 2, Math.min(R - L, B - T) * 0.2f * loadPop.value, t.primary);
            d.fade = keep;
        }
        if (!pageGone) {
            // the focus ring and its glow go as the cover leaves the row and come back as it lands
            float ring = ringAlpha.value * Math.max(0f, 1f - 2.5f * Math.max(0f, Math.min(1f, p)));
            d.glow(c, L, T, R, B, rad, ring);
            d.focusRing(c, L, T, R, B, rad, ring);
        }
        d.fade = 1f;
    }

    /**
     * The sheet: a panel that slides in at the right over a scrim. A game's details (its cover, system, name and
     * facts, then Play and the favourite switch) or the options (the date, then the rows the activity gave). The
     * chosen row's plate glides between rows on a spring.
     */
    private void drawSheet(Canvas c) {
        float a = sheetIn.value;
        if (a <= 0.01f) { if (sheet == NONE) sheetShown = NONE; return; }
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), H = getHeight(), pw = SHEET_W * dp, m = 16 * dp;
        d.fill.setColor(Draw.withAlpha(t.scrim, 0.5f * a));
        c.drawRect(0, 0, W, H, d.fill);
        float l = W - (pw + m) * sheetSlide.value, x = l + 24 * dp;
        drawnSheetL = l;
        // (as tall as its rows need, never more than the screen: four rows are not a full-height panel; a change of
        // menu glides it to the new rows' height)
        float sheetB = Math.min(H - m, sheetH.value);
        d.fade = a;
        d.lift(c, l, m, l + pw, sheetB, Tokens.CONTAINER * dp, 1f);
        d.round(c, l, m, l + pw, sheetB, Tokens.CONTAINER * dp, t.surfaceContainer);
        // a change of menu: the words before fade out where they are, then the new ones fade in (never both)
        float sw = sheetSwap.value, oldA = 1f - Math.min(1f, sw / SHEET_OUT), newA = Math.max(0f, (sw - SHEET_OUT) / (1f - SHEET_OUT));
        int clip = c.save();
        c.clipRect(l, m, l + pw, sheetB);
        if (oldA > 0.004f && sheetOldTitle != null) {
            d.fade = a * oldA;
            sheetWords(c, sheetOldTitle, sheetOldHeadSize, sheetOldSub, sheetOldNote, sheetOldNoteN, sheetOldRows, sheetOldMarks, sheetOldCount, sheetOldTop, -1, l, x, pw, sheetB);
        }
        if (newA > 0.004f) {
            d.fade = a * newA;
            sheetWords(c, sheetHeadShown(), sheetHeadSize, sheetLineShown(), sheetNoteLines, sheetNoteN, sheetRows, sheetMarks, sheetCount, sheetRowsTop(), sheetSelY.value, l, x, pw, sheetB);
        }
        c.restoreToCount(clip);
        d.fade = 1f;
    }

    /** a menu's words in the sheet: its heading, the line under it, its note, its rows (sel: the plate's place, -1 none) */
    private void sheetWords(Canvas c, String head, float headSize, String line, String[] note, int noteN, String[] rowsOf, int[] marks, int count,
            float rowsTop, float sel, float l, float x, float pw, float sheetB) {
        Tokens t = d.t;
        float dp = d.dp;
        d.label(c, head, x, sheetHeadBase(), headSize, d.medium, t.onSurface);
        d.label(c, line, x, sheetDateBase(), Tokens.BODY_MEDIUM, d.regular, t.onSurfaceVariant);
        float nl = sheetNoteLine(), ny = sheetDateBase() + 8 * dp;
        for (int i = 0; i < noteN; i++) d.label(c, note[i], x, ny + (i + 1) * nl, Tokens.BODY_MEDIUM, d.regular, t.onSurface);
        float scroll = sel >= 0 ? sheetScroll() : 0f, top = rowsTop - scroll, rh = sheetRowH();
        // (rows scrolled: kept under the heading's words and inside the panel)
        int clip = c.save();
        if (scroll > 0) c.clipRect(l, rowsTop, l + pw, sheetB - 8 * dp);
        if (sel >= 0) {
            float sy = top + sel * rh;
            d.round(c, l + 12 * dp, sy + 2 * dp, l + pw - 12 * dp, sy + rh - 2 * dp, Tokens.PILL, t.secondaryContainer);
        }
        float base = 0.34f * d.px(Tokens.TITLE_MEDIUM);
        for (int i = 0; i < count; i++) {
            float on = sel < 0 ? 0f : Math.max(0f, 1f - Math.abs(sel - i)), cy = top + i * rh + rh / 2;
            int ink = Draw.mix(t.onSurface, t.onSecondaryContainer, on);
            d.label(c, rowsOf[i], l + 32 * dp, cy + base, Tokens.TITLE_MEDIUM, d.medium, ink);
            int mk = marks[i];
            if (mk < RADIO_OFF) continue;
            // (a radio button or a check box at the row's end: 20 dp, ringed; chosen, filled in the primary colour)
            float cx = l + pw - 44 * dp, r = 10 * dp;
            boolean chosen = mk == RADIO_ON || mk == CHECK_ON;
            int ring = chosen ? t.primary : Draw.mix(ink, t.surfaceContainer, 0.25f);
            if (mk == RADIO_OFF || mk == RADIO_ON) {
                d.outline(c, cx - r, cy - r, cx + r, cy + r, r, 2 * dp, ring);
                if (chosen) d.round(c, cx - 5 * dp, cy - 5 * dp, cx + 5 * dp, cy + 5 * dp, 5 * dp, t.primary);
            } else if (chosen) {
                d.round(c, cx - r + dp, cy - r + dp, cx + r - dp, cy + r - dp, 3 * dp, t.primary);
                d.check(c, cx, cy, 7 * dp, t.onPrimary);
            } else d.outline(c, cx - r + dp, cy - r + dp, cx + r - dp, cy + r - dp, 3 * dp, 2 * dp, ring);
        }
        c.restoreToCount(clip);
    }
}
