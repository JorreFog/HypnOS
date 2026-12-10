package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The bottom screen (display 1, 1240x1080 at 60 Hz): the companion, in the top screen's look. A status row with the
 * HypnOS mark, two tabs as pills with a glyph each (L1 and R1 change them), and under them either
 *   Apps     a search bar (a pill) over an alphabetical grid of round icons, as Android 17's app drawer, or
 *   Running  what is running now: the one used last as one large card with its last picture ("Now playing" for the
 *            game being played: its name, system and play time, and Resume), the others as small cards under it,
 *            each with a close button; pick one to go back to it as it was (never a fresh start), or close it.
 * A line at the foot says what the buttons do where the focus is.
 * One custom View like the top screen (TopView): drawn in onDraw, springs for focus and scrolling, nothing drawn when
 * settled. Only the visible icons are drawn (the grid is virtual: no view per app).
 */
public class BottomView extends View {
    public interface Listener {
        void openApp(Tile t);
        void resume(Tile t);
        void close(Tile t);
        void closeAll();
        void search();
        /** X on an app: pinned to the top screen's dock, or taken off it */
        void pin(Tile t);
        void tabChanged(int tab);
        /** A (or a tap) on a game the search found: it starts on the top screen */
        default void openGame(Tile t) { }
        /**
         * the Apps grid's window moved: shownApps() from first, count of them, are on screen or about to be (the grid's
         * scroll target, a row before and after). Called from onDraw: post any work.
         */
        default void appsShown(int first, int count) { }
        /** an app's options: whether it is on the top screen's dock (the row says Pin or Take off) */
        default boolean pinned(Tile t) { return false; }
        /** an app's or game's options: whether it is the one that opens at startup (AutoLaunch) */
        default boolean startsAtBoot(Tile t) { return false; }
        /** Open at startup flipped on t: it becomes the one, or none is */
        default void startAtBoot(Tile t) { }
        /** an app's options: Android's page about it */
        default void info(Tile t) { }
        /** a keyboard typed a letter or a digit with no field open: the search opens with it in it */
        default void typed(char c) { }
        /** safe mode's first option: the launcher started again as usual (HomeActivity.restartNormally) */
        default void restartNormally() { }
        /** the status row's player: Shade.MEDIA_PREV, MEDIA_PLAY (play or pause) or MEDIA_NEXT */
        default void media(int what) { }
        /** the status row's bell (or L3): the notifications */
        default void notices() { }
        /** the status row's quick settings (or R3) */
        default void quick() { }
    }

    public static final int APPS = 0, RUNNING = 1;
    /**
     * What the drawer's list is (setAppsState): still being made (LOADING), made (READY: with apps, or none), or the
     * system would not list it (FAILED: LauncherApps threw; the activity tries again by itself, TaskRules.appsRetry).
     * Each empty grid says which, never "Loading" for ever.
     */
    public static final int APPS_LOADING = 0, APPS_READY = 1, APPS_FAILED = 2;
    /** whether the system lets the Running tab see the open tasks (setRunState): an empty list says which */
    public static final int RUN_OK = 0, RUN_UNAVAILABLE = 1;

    private final Draw d;
    private Listener listener;
    private final List<Tile> apps = new ArrayList<>(), shown = new ArrayList<>(), running = new ArrayList<>(), games = new ArrayList<>();
    /** the most games a search shows (before the apps): one search for the whole device, games first */
    static final int GAMES_MAX = 10;
    private final List<Tile> shownBefore = new ArrayList<>();
    private String query = "";
    private int tab = APPS;
    // focus: area (TABS, SEARCH, ITEMS, CLEAR), index within it
    // (STATUS: the status row's buttons, up from the tabs: the player's, the notifications' bell, the quick settings)
    private static final int TABS = 0, SEARCH = 1, ITEMS = 2, CLEAR = 3, STATUS = 4;
    private int area = ITEMS, index;
    /**
     * The ring's size and corner: fast as the spatial token, critically damped. A ring that overshoots its size grows
     * past the item it is on and, on an item at the screen's edge, past the screen (cut off there).
     */
    static final float[] RING_SIZE = { 1f, Tokens.SPATIAL_FAST[1] };
    private final Spring scroll = new Spring(0, Tokens.SPATIAL_DEFAULT), runScroll = new Spring(0, Tokens.SPATIAL_DEFAULT),
            tabPos = new Spring(0, Tokens.SPATIAL_FAST), ringX = new Spring(0, Tokens.SPATIAL_FAST),
            ringY = new Spring(0, Tokens.SPATIAL_FAST), ringW = new Spring(0, RING_SIZE),
            ringH = new Spring(0, RING_SIZE), ringR = new Spring(0, RING_SIZE),
            grow = new Spring(0, Tokens.SPATIAL_FAST), ringAlpha = new Spring(0, Tokens.EFFECTS_DEFAULT),
            // (the screen without the system's focus, the other screen's after Select: its ring and glow dimmed)
            ringDim = new Spring(1, Tokens.EFFECTS_SLOW);
    /** how strong the ring is while the other screen has the keys */
    static final float RING_AWAY = 0.4f;
    // the item the focus left shrinks back on its own spring (litArea/litIndex: the item grow is for)
    private final Spring growOut = new Spring(0, Tokens.SPATIAL_FAST);
    private int litArea = -1, litIndex = -1, litTab = -1, prevArea = -1, prevIndex = -1, prevTab = -1;
    // a press: the focused item squeezes to Tokens.PRESS_SCALE and springs back
    private final Spring press = new Spring(0, Tokens.SPATIAL_FAST);
    // switching tabs: the new tab's content fades in (effects) and slides in from the side it is on (standard
    // spatial) while the one before fades out
    private final Spring tabIn = new Spring(1, Tokens.EFFECTS_DEFAULT), tabSlide = new Spring(0, Tokens.STANDARD_DEFAULT);
    private int tabBefore = -1;
    // a tab switch overtaking the one before (L1 R1 quickly): the tab going out fades from how opaque it is drawn and
    // stays where it was slid to (beforeFrom, beforeSlide); one coming back starts from how it is drawn (tabIn0)
    private float beforeFrom = 1f, beforeSlide = 0f, tabIn0 = 0f;
    private final Entrance in = new Entrance();
    private boolean ringPlaced, touchHid;	// (touchHid: a touch hid the ring, until a key shows it)
    private long lastFrame;
    private String time = "";
    private int battery = -1, wifi = -1;
    private boolean charging;
    private String pct = "";	// (made when the status changes, not per frame)
    private String runCount;	// (how many are running, for the tab's badge: made when the list changes)
    private int lastSmall = 1;	// (the small card the focus was on last: where down from the large one goes)
    // the foot: what the buttons do where the focus is, as pairs of a button and a word (made when the focus moves)
    private final String[] hintButton = new String[4], hintWord = new String[4];
    private int hintCount;
    private final Paint fade;	// (the background from clear to solid: the grid's ends)
    // the reflow, when a list changes under the eye (a search narrowing the apps, a task closed or come), in three
    // steps that never overlap text: what went (gone, drawn where it was) fades and shrinks away first (reflowIn, an
    // effects spring: no overshoot); then what stays moves from where it was (Tile.was) to its new place on a spatial
    // spring (reflow, 0 to 1); then what is new fades and grows in (reflowEnter, effects). flowPhase: 0 at rest, 1
    // going, 2 moving, 3 coming. gone: at most GONE_MAX, the ones that were in view
    private final Spring reflow = new Spring(1, Tokens.SPATIAL_DEFAULT).precision(0.001f), reflowIn = new Spring(1, Tokens.EFFECTS_FAST),
            reflowEnter = new Spring(1, Tokens.EFFECTS_DEFAULT);
    private int flowPhase;
    private static final int GONE_MAX = 40;
    private final Tile[] gone = new Tile[GONE_MAX];
    private int goneCount, goneTab;
    // the Apps grid's reflow: where each shown app starts from (x: its centre, y: its cell's top, in the grid's own
    // coordinates, unscrolled) and how opaque, so a search typed while the last one still moves carries on from
    // where everything is drawn, never from where it would have settled; and where each gone one is drawn
    private float[] fromX = new float[64], fromY = new float[64], fromA = new float[64], prevX = new float[64],
            prevY = new float[64], prevA = new float[64], prevVX = new float[64], prevVY = new float[64];
    private final float[] goneX = new float[GONE_MAX], goneY = new float[GONE_MAX], goneA = new float[GONE_MAX];
    /** the ring's share of what it is on while the grid reflows (an app coming in: as it comes) */
    private float ringFlow = 1f;
    /** the ring rides on the focused app while the grid reflows (it was on it when the search changed), else it glides to it */
    private boolean ringRides;
    /**
     * Otherwise (the focus went to another app as the grid reflows) the ring rides on it all the same, from where the
     * ring was: an offset from the app, taken at the next frame (ringOffNext) and springing to nothing, so the ring
     * never trails behind an app that is still flying to its cell
     */
    private final Spring ringOffX = new Spring(0, RING_SIZE), ringOffY = new Spring(0, RING_SIZE);
    private boolean ringOffNext;
    /**
     * The app the ring was on taken away by the search: the ring fades out where it is, with it (handStage 1), then
     * fades in on the app the focus went to, riding on it (2); 0: neither
     */
    private final Spring ringHand = new Spring(1, Tokens.EFFECTS_FAST);
    private int handStage;
    /** the search field (BottomActivity's EditText) is open over the pill: it draws the words, the pill does not */
    private boolean editing;
    /** the ring as last drawn (px) and how strong (the checks ask) */
    float drawnL, drawnT, drawnR, drawnB, drawnA;
    private final List<Tile> before = new ArrayList<>();
    /** a new or going item's size at the reflow's start: it grows from (or shrinks to) this */
    private static final float REFLOW_SCALE = 0.8f;

    // ---- an app's or a game's options (a long press, START or the menu key, a right click): a sheet that rises from
    // the foot over a scrim, its rows Open (or Play), Pin to dock (or Take off dock), Open at startup (a switch) and
    // App info; the chosen row's plate glides between rows (spatial), the switch's thumb slides (critically damped)
    // (in safe mode a last row, Restart normally: the way out of it from the bottom screen too, as on the top's options)
    static final int O_OPEN = 0, O_PIN = 1, O_AUTO = 2, O_INFO = 3, O_SAFE = 4;
    private boolean sheet;
    private Tile sheetItem;
    private final int[] sheetKind = new int[5];
    private final String[] sheetWord = new String[5], autoMore = new String[2];
    private int sheetCount, sheetSel;
    private boolean autoOn;
    private String sheetTitle;
    private final Spring sheetIn = new Spring(0, Tokens.EFFECTS_DEFAULT), sheetUp = new Spring(0, Tokens.SPATIAL_DEFAULT).precision(0.0005f),
            sheetSelY = new Spring(0, Tokens.SPATIAL_FAST).precision(0.003f), autoPos = new Spring(0, RING_SIZE).precision(0.002f);
    /** the sheet as last drawn (px; the checks ask) */
    float sheetDrawnT, sheetDrawnB;

    public BottomView(Context c, Tokens t, float density) { this(c, t, density, 1f); }

    /** fontScale: the system's (Configuration.fontScale): the words grow with it, and the rows that hold them */
    public BottomView(Context c, Tokens t, float density, float fontScale) {
        super(c);
        fs = Math.max(0.5f, fontScale);
        footScale = footScaleOf[0] = footScaleOf[1] = footScaleOf[2] = footScaleOf[3] = fs;
        java.util.Arrays.fill(footHOf, footFor(1, fs));
        metrics();
        footH.snap(FOOT);
        d = new Draw(t, density, fs);
        words();
        nodes = new Nodes(this, nodeHost);
        a11yRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        a11yRing.setStyle(Paint.Style.STROKE);
        a11yRing.setStrokeWidth(Tokens.FOCUS_OUTLINE * density);
        a11yRing.setColor(t.onSurface);
        fade = Draw.gradient(0, 1, new int[] { Draw.withAlpha(t.surfaceContainerLowest, 0f), t.surfaceContainerLowest }, new float[] { 0f, 1f });
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void setListener(Listener l) { listener = l; }

    private int appsState = APPS_LOADING, runState = RUN_OK;

    /** the drawer's list as made: APPS_LOADING, APPS_READY or APPS_FAILED (an empty grid's words follow it) */
    public void setAppsState(int s) {
        if (s == appsState) return;
        appsState = s;
        nodes.changed();
        invalidate();
    }

    int appsState() { return appsState; }

    /** RUN_OK, or RUN_UNAVAILABLE: the system refused the task list (the empty Running tab says so, not "Nothing running") */
    public void setRunState(int s) {
        if (s == runState) return;
        runState = s;
        nodes.changed();
        invalidate();
    }

    int runState() { return runState; }

    /**
     * Safe mode (Safe.on: the launcher started again after crashing twice within a minute): a calm chip in the status
     * row, "Safe mode", and what it means beside it as far as the row has room; TalkBack says both with the status
     */
    private boolean safe;

    public void setSafe(boolean on) {
        if (on == safe) return;
        safe = on;
        status = null;
        if (sheetItem != null) sheetRows();	// (an open options sheet: Restart normally comes or goes)
        nodes.changed();
        invalidate();
    }

    boolean safe() { return safe; }

    // the safe-mode chip's line as last cut (for a width): cut once, never in every frame
    private String safeCut;
    private float safeAt = -1;

    /** an empty Apps tab's title and line, by what the list is and whether a search found nothing (into out) */
    private void appsEmpty(String[] out) {
        boolean searched = !query.trim().isEmpty();
        if (!apps.isEmpty() || (appsState == APPS_READY && searched)) { out[0] = wNone; out[1] = wNoneMore; }
        else if (appsState == APPS_FAILED) { out[0] = wAppsFailed; out[1] = wAppsFailedMore; }
        else if (appsState == APPS_READY) { out[0] = wAppsNone; out[1] = wAppsNoneMore; }
        else { out[0] = wLoading; out[1] = wLoadingMore; }
    }

    /** the Running tab's empty title and line (into out) */
    private void runEmpty(String[] out) {
        if (runState == RUN_UNAVAILABLE) { out[0] = wRunOff; out[1] = wRunOffMore; }
        else { out[0] = wRunNone; out[1] = wRunNoneMore; }
    }
    // (the empty words picked, reused: nothing allocated in onDraw)
    private final String[] emptyPick = new String[2];

    public void setApps(List<Tile> list) {
        Tile was = tab == APPS ? focusedItem() : null;
        apps.clear();
        apps.addAll(list);
        keys(apps, appKeys);
        appsCame |= !list.isEmpty();
        filter(was, false);
    }

    /**
     * The library's games (Tile.game; the subtitle is the system's name), for the search: a query shows the games it
     * matches first (GAMES_MAX at most), then the apps. Without a query only the apps are shown.
     */
    public void setGames(List<Tile> list) {
        Tile w = tab == APPS ? focusedItem() : null;
        games.clear();
        for (Tile t : list) { t.game = true; games.add(t); }
        keys(games, gameKeys);
        if (!query.trim().isEmpty()) filter(w, false);
    }

    /** the games the search shows now (BottomActivity asks for their covers), into out */
    void shownGames(List<Tile> out) {
        out.clear();
        for (Tile t : shown) if (t.game) out.add(t); else break;
    }

    /**
     * The running tasks (each poll makes new tiles; the same task is the same title and subtitle): a card closed
     * shrinks and fades where it was while the ones after it slide into its place; a new one fades and grows in.
     */
    public void setRunning(List<Tile> list) {
        Tile was = tab == RUNNING ? focusedItem() : null;
        before.clear();
        before.addAll(running);
        running.clear();
        running.addAll(list);
        runningCame = true;
        boolean changed = before.size() != running.size();
        for (int i = 0; i < running.size(); i++) {
            Tile t = running.get(i);
            t.was = -1;
            for (int k = 0; k < before.size(); k++) if (Tile.same(before.get(k), t)) { t.was = k; break; }
            changed |= t.was != i;
        }
        if (changed && tab == RUNNING && ringPlaced && !before.isEmpty()) {
            goneCount = 0;
            goneTab = RUNNING;
            for (int k = 0; k < before.size() && goneCount < GONE_MAX; k++) {
                Tile o = before.get(k);
                boolean stays = false;
                for (Tile t : running) if (Tile.same(o, t)) { stays = true; break; }
                if (!stays) { o.was = k; gone[goneCount++] = o; }
            }
            startReflow();
        } else if (goneTab == RUNNING) endReflow();
        before.clear();
        runCount = running.isEmpty() ? null : Lang.number(getContext(), running.size());
        if (tab == RUNNING) refocus(was);
        // (the focus on the tabs: the Running tab's count changed its width, and the ring goes with it)
        else if (area == TABS && ringPlaced && restoreArea < 0) focusChanged(true);
        hints();
        invalidate();
    }

    /** the search's words: the grid narrows (or widens) with motion, the apps that stay moving to their new places */
    public void setQuery(String q) {
        query = q == null ? "" : q;
        // (the focus stays on the app it is on while the search keeps it: the ring goes with it to its new place)
        filter(tab == APPS ? focusedItem() : null, true);
    }

    private void startReflow() {
        reflow.snap(0);
        reflowIn.snap(0);
        reflowIn.to(1);
        reflowEnter.snap(0);
        flowPhase = 1;
        invalidate();
    }

    private void endReflow() {
        reflow.snap(1);
        kick.snap(0);
        reflowIn.snap(1);
        reflowEnter.snap(1);
        flowPhase = 0;
        for (int i = 0; i < goneCount; i++) gone[i] = null;
        goneCount = 0;
        // (the ring aimed while it rode the reflow, at the scroll of then: aimed again at the item as it rests now, so
        // a scroll during the reflow leaves it no pixel beside its item)
        if (ringPlaced && area == ITEMS && focusRect()) { ringX.to((fr[0] + fr[2]) / 2); ringY.to((fr[1] + fr[3]) / 2); }
    }

    /** the reflow's steps: the next starts once the one before is nearly done (onDraw); true: one started */
    private boolean flowSteps() {
        if (flowPhase == 1 && (goneCount == 0 || reflowIn.value >= 0.6f)) { reflow.to(1); flowPhase = 2; return true; }
        if (flowPhase == 2 && reflow.value >= 0.45f) { reflowEnter.to(1); flowPhase = 3; return true; }
        if (flowPhase == 3 && !reflow.moving() && !kick.moving() && !reflowIn.moving() && !reflowEnter.moving()) endReflow();
        return false;
    }

    private boolean carry;
    private float carrySpeed;
    /** a reflow overtaken by the next: each app's speed (px a second) the reflow's own speed leaves out, carried on the
     *  kick (critically damped, at the spatial default's stiffness: it dies away by itself, never past where it went) */
    private float[] bendX = new float[64], bendY = new float[64];
    private final Spring kick = new Spring(0, new float[] { 1f, Tokens.SPATIAL_DEFAULT[1] }).precision(0.00001f);

    /** an app of the grid at index i of shown: where its cell is (centre x, top y, unscrolled) */
    private float cellX(int i, int cols, float cw) { return SIDE * d.dp + (i % cols) * cw + cw / 2; }
    private float cellY(int i, int cols) { return GRID_TOP * d.dp + (i / cols) * CELL_H * d.dp; }

    /** an app of the grid at index i of shown: where it is drawn now (its centre x, its top y, unscrolled) and how opaque */
    float drawnX(int i) { return nowX(i, cols(), cellW()); }
    Tile shownAt(int i) { return shown.get(i); }
    /** an item's cell's top on the screen (px): its icon's top, at rest */
    float cellTop(int i) { return cellY(i, cols()) - scroll.value; }
    int shownCount() { return shown.size(); }
    float drawnY(int i) { return nowY(i, cols()); }
    private float nowX(int i, int cols, float cw) {
        float x = cellX(i, cols, cw);
        return flowPhase != 0 && goneTab == APPS && shown.get(i).was >= 0 ? fromX[i] + (x - fromX[i]) * reflow.value + bendX[i] * kick.value : x;
    }
    private float nowY(int i, int cols) {
        float y = cellY(i, cols);
        return flowPhase != 0 && goneTab == APPS && shown.get(i).was >= 0 ? fromY[i] + (y - fromY[i]) * reflow.value + bendY[i] * kick.value : y;
    }
    private float nowA(int i) {
        if (flowPhase == 0 || goneTab != APPS) return 1f;
        return shown.get(i).was >= 0 ? fromA[i] + (1f - fromA[i]) * reflowIn.value : reflowEnter.value;
    }

    /** the search field is open over the pill (true) or gone (false): one of the two draws the words, never both */
    public void searchField(boolean open) {
        if (editing == open) return;
        editing = open;
        invalidate();
    }

    /** whether the pill draws the query or its placeholder now (the checks ask: never while the field is open) */
    boolean pillWords() { return !editing; }

    /** the focused app's centre x and top y as drawn now (px, scrolled; the checks ask), or NaN off the Apps grid */
    float focusedDrawnX() { return tab == APPS && area == ITEMS && index < shown.size() ? nowX(index, cols(), cellW()) : Float.NaN; }
    float focusedDrawnY() { return tab == APPS && area == ITEMS && index < shown.size() ? nowY(index, cols()) - scroll.value : Float.NaN; }
    /** the cell's width (px) */
    float cell() { return cellW(); }
    /** how far the focused item has grown, and the one the focus left (0..1; the checks ask) */
    float grown() { return grow.value; }
    /** the Apps grid's scroll as drawn now (px; the checks ask) */
    float scrolled() { return scroll.value; }
    float leftGrown() { return growOut.value; }
    /** the bottom of the grid's view, above the foot's fade (px) */
    float gridBottom() { return GRID_TOP * d.dp + gridView(); }

    public void setStatus(String time, int battery, boolean charging, int wifi) {
        // (the battery's broadcast comes for its voltage and temperature too: nothing drawn changed, no frame)
        if (battery == this.battery && charging == this.charging && wifi == this.wifi && java.util.Objects.equals(time, this.time)) return;
        this.time = time; this.battery = battery; this.charging = charging; this.wifi = wifi;
        pct = battery >= 0 ? Lang.percent(getContext(), battery) : "";
        status = null;
        statusLayout();
        nodes.changed();
        invalidate();
    }

    // ---- the status row's buttons (round 10; docs/gaming-lineage/launcher.md, "Notifications, quick settings and the
    // player"): from the right, the quick settings (the Wi-Fi, battery and time cluster as one button), the bell with
    // the notifications' count, and a player while something plays (its title, the one before, play or pause, the
    // next). Up from the tabs; L3 and R3 open the notifications and the quick settings from anywhere. The player's
    // buttons keep their order right to left too (a tape's direction, as Android's own media controls)
    static final int S_PREV = 0, S_PLAY = 1, S_NEXT = 2, S_BELL = 3, S_QUICK = 4;
    private final int[] sKind = new int[5];
    private final float[] sL = new float[5], sR = new float[5], mL = new float[3];
    private final int[] mKind = new int[3];
    private int sCount, sLast = S_BELL;
    private boolean bellOn, playerOn, playing;
    private int noticeCount;
    private String badge, mediaTitle, mediaCut;
    private float titleL, titleR;
    /** the player coming and going (effects: its opacity), the bell's pulse as a notification comes (spatial: its size) */
    private final Spring playerIn = new Spring(0, Tokens.EFFECTS_DEFAULT), bellPulse = new Spring(0, Tokens.SPATIAL_DEFAULT),
            playIcon = new Spring(0, Tokens.EFFECTS_FAST), bellIn = new Spring(0, Tokens.EFFECTS_DEFAULT);
    /** the status row's buttons' middle and size (dp) */
    static final float S_CY = 25, S_SIZE = 40;

    /** the notifications' bell: shown (the listener has access and isn't off in safe mode), and how many there are */
    public void setNotices(boolean on, int count) {
        if (on == bellOn && count == noticeCount) return;
        bellOn = on; noticeCount = count;
        badge = Shade.badge(count, n -> Lang.number(getContext(), n));
        bellIn.to(on ? 1 : 0);
        if (getWidth() == 0) bellIn.snap(bellIn.target);
        statusLayout();
        status = null;
        nodes.changed();
        invalidate();
    }

    /** a notification came and isn't quiet (quiet while playing): the bell's pulse */
    public void pulse() {
        if (!bellOn) return;
        bellPulse.velocity += 9f;
        invalidate();
    }

    /** the player: shown (Shade.playerShown), its title, playing or paused */
    public void setPlayer(boolean on, String title, boolean playing) {
        if (on == playerOn && playing == this.playing && java.util.Objects.equals(title, mediaTitle)) return;
        playerOn = on; this.playing = playing;
        if (title != null) mediaTitle = title;
        playerIn.to(on ? 1 : 0);
        playIcon.to(playing ? 1 : 0);
        if (getWidth() == 0) { playerIn.snap(playerIn.target); playIcon.snap(playIcon.target); }
        statusLayout();
        // (the foot on play says Pause while it plays)
        if (area == STATUS) hints();
        status = null;
        nodes.changed();
        invalidate();
    }

    /** the status row's buttons placed (px, left to right as laid out), the title cut to its room: never in onDraw */
    private void statusLayout() {
        int was = area == STATUS && index < sCount ? sKind[index] : -1;
        sCount = 0;
        if (getWidth() == 0 || wQuick == null) return;
        float dp = d.dp, W = getWidth(), size = S_SIZE * dp;
        float pw = d.width(pct, Tokens.LABEL_LARGE, d.medium);
        float qr = W - SIDE * dp + 12 * dp, ql = W - SIDE * dp - pw - 72 * dp;
        float x = ql - 8 * dp;
        float bl = 0, br = 0;
        if (bellOn) { br = x; bl = x - size; x = bl - 8 * dp; }
        // (the player's place is kept while it fades out: laid out always, focusable only while it shows)
        for (int k = 2; k >= 0; k--) { mL[k] = x - size; x -= size; }
        // (rtl: the canvas is mirrored, so the one before is laid out on the right to be seen on the left)
        mKind[0] = rtl ? S_NEXT : S_PREV; mKind[1] = S_PLAY; mKind[2] = rtl ? S_PREV : S_NEXT;
        if (playerOn) for (int k = 0; k < 3; k++) { sKind[sCount] = mKind[k]; sL[sCount] = mL[k]; sR[sCount] = mL[k] + size; sCount++; }
        if (bellOn) { sKind[sCount] = S_BELL; sL[sCount] = bl; sR[sCount] = br; sCount++; }
        sKind[sCount] = S_QUICK; sL[sCount] = ql; sR[sCount] = qr; sCount++;
        // the title: from after the time (and the safe chip's room) to the player's first button
        titleL = (SIDE + 32) * dp + d.width(time == null ? "" : time, Tokens.TITLE_MEDIUM, d.medium) + 16 * dp;
        titleR = mL[0] - 8 * dp;
        if (mediaTitle != null && titleR - titleL >= 48 * dp) {
            d.text.setTypeface(d.medium);
            d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
            mediaCut = d.cut(mediaTitle, titleR - titleL);
        } else mediaCut = null;
        if (area == STATUS) {
            // (the player gone from under the focus: to the bell beside it, else the quick settings)
            int k = statusOf(was >= 0 ? was : sLast);
            if (k < 0) k = statusOf(S_BELL);
            index = k >= 0 ? k : sCount - 1;
            if (!ringPlaced || focusRect()) focusChanged(true);
        }
    }

    /** what A does on the status row's button in focus (the foot: the same words TalkBack says for it) */
    private String statusWord() {
        int k = index < sCount ? sKind[index] : S_QUICK;
        return k == S_QUICK ? wQuick : k == S_BELL ? wNotices : k == S_PREV ? wPrev : k == S_NEXT ? wNext : playing ? wPause : wPlayM;
    }

    /** the index of the status row's button kind, or -1 */
    private int statusOf(int kind) {
        for (int i = 0; i < sCount; i++) if (sKind[i] == kind) return i;
        return -1;
    }

    /** A (Enter, a tap, TalkBack's click) on the status row's button i */
    private void statusPress(int i) {
        if (i < 0 || i >= sCount || listener == null) return;
        int k = sKind[i];
        sLast = k;
        if (k == S_QUICK) listener.quick();
        else if (k == S_BELL) listener.notices();
        else listener.media(k == S_PREV ? Shade.MEDIA_PREV : k == S_NEXT ? Shade.MEDIA_NEXT : Shade.MEDIA_PLAY);
    }

    /** the status row's button at x, y (layout px), or -1 */
    private int statusAt(float x, float y) {
        float dp = d.dp;
        if (y < 0 || y > (S_CY + S_SIZE / 2 + 4) * dp) return -1;
        for (int i = 0; i < sCount; i++) if (x >= sL[i] - 4 * dp && x <= sR[i] + 4 * dp) return i;
        return -1;
    }

    /** the status row's buttons as laid out (the checks ask): "prev play next bell quick" */
    String statusLine() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < sCount; i++) b.append(i > 0 ? " " : "").append(new String[] { "prev", "play", "next", "bell", "quick" }[sKind[i]]);	// (not shown: the checks')
        return b.toString();
    }
    /** the status row's button i's middle (px, as laid out; the checks tap it) */
    float statusX(int i) { return (sL[i] + sR[i]) / 2; }
    int statusCount() { return sCount; }
    String badgeWords() { return badge; }

    public void setTab(int t) { setTab(t, false); }

    /** how opaque a tab's content is drawn now: the one shown as it fades in, the one before fading out twice as fast */
    float tabShown(int which) {
        float v = Math.min(1f, tabIn.value);
        if (which == tab) return v;
        if (which != tabBefore) return 0f;
        float k = (v - tabIn0) / Math.max(1e-3f, 1f - tabIn0);
        return beforeFrom * Math.max(0f, 1f - 2f * k);
    }

    /** onTabs: the focus stays on the tabs (left and right along them), else it goes into the tab's content */
    private void setTab(int t, boolean onTabs) {
        if (t == tab) return;
        float back = t == tabBefore ? tabShown(t) : 0f, backSlide = beforeSlide;
        beforeFrom = tabShown(tab);
        beforeSlide = tabSlide.value;
        tabBefore = tab;
        tab = t;
        tabPos.to(t);
        tabIn0 = back;
        tabIn.snap(back);
        tabIn.to(1);
        tabSlide.snap(back > 0f ? backSlide : t > tabBefore ? 1 : -1);
        tabSlide.to(0);
        footMode(false);
        endReflow();	// (a reflow belongs to the tab it was in)
        hovArea = pvArea = -1;	// (the pointer's layer was the tab before's)
        if (onTabs) { area = TABS; index = t; } else { area = ITEMS; index = 0; }
        focusChanged(true);
        if (listener != null) listener.tabChanged(t);
    }

    public int tab() { return tab; }

    /** the apps the search keeps; animate: the ones that stay move, the rest fade (a search typed, not a reload) */
    private void filter(Tile was, boolean animate) {
        windowFirst = -1;
        String q = query.trim().toLowerCase(Locale.ROOT);
        animate &= tab == APPS && ringPlaced && getWidth() > 0;
        int cols = getWidth() > 0 ? cols() : 1;
        float cw = getWidth() > 0 ? cellW() : 1f;
        if (animate) {
            // where each is drawn now (mid-reflow too), before the list changes
            if (prevX.length < shown.size()) {
                prevX = new float[shown.size() + 32]; prevY = new float[prevX.length]; prevA = new float[prevX.length];
                prevVX = new float[prevX.length]; prevVY = new float[prevX.length];
            }
            // (and how fast: a reflow moving when the next search comes goes on at that speed, not from rest)
            boolean flying = flowPhase >= 2 && goneTab == APPS && reflow.value < 1f;
            for (int i = 0; i < shown.size(); i++) {
                prevX[i] = nowX(i, cols, cw); prevY[i] = nowY(i, cols); prevA[i] = nowA(i);
                boolean moves = flying && shown.get(i).was >= 0;
                prevVX[i] = moves ? (cellX(i, cols, cw) - fromX[i]) * reflow.velocity + bendX[i] * kick.velocity : 0f;
                prevVY[i] = moves ? (cellY(i, cols) - fromY[i]) * reflow.velocity + bendY[i] * kick.velocity : 0f;
            }
            carry = flying;
            // where each was (the same tiles: the search filters the one list), and the ones going, if in view
            for (Tile t : apps) t.was = -1;
            for (Tile t : games) t.was = -1;
            for (int i = 0; i < shown.size(); i++) shown.get(i).was = i;
            shownBefore.clear();
            shownBefore.addAll(shown);
        }
        // games first (a query only, GAMES_MAX at most), then the apps
        shown.clear();
        for (int i = 0; !q.isEmpty() && i < games.size() && shown.size() < GAMES_MAX; i++) if (gameKeys.get(i).contains(q)) shown.add(games.get(i));
        for (int i = 0; i < apps.size(); i++) if (q.isEmpty() || appKeys.get(i).contains(q)) shown.add(apps.get(i));
        if (animate) {
            for (int i = 0; i < goneCount; i++) gone[i] = null;
            goneCount = 0;
            goneTab = APPS;
            int first = Math.max(0, (int) (scroll.value / (CELL_H * d.dp)) * cols - cols);
            int last = first + ((int) (getHeight() / (CELL_H * d.dp)) + 2) * cols;
            for (int i = first; i < shownBefore.size() && i <= last && goneCount < GONE_MAX; i++)
                if (!shown.contains(shownBefore.get(i)) && prevA[i] > 0.01f) {
                    goneX[goneCount] = prevX[i]; goneY[goneCount] = prevY[i]; goneA[goneCount] = prevA[i];
                    gone[goneCount++] = shownBefore.get(i);
                }
            // each one that stays starts from where it is drawn
            if (fromX.length < shown.size()) {
                fromX = new float[shown.size() + 32]; fromY = new float[fromX.length]; fromA = new float[fromX.length];
                bendX = new float[fromX.length]; bendY = new float[fromX.length];
            }
            float num = 0f, den = 0f;
            for (int i = 0; i < shown.size(); i++) {
                int w = shown.get(i).was;
                if (w >= 0) {
                    fromX[i] = prevX[w]; fromY[i] = prevY[w]; fromA[i] = prevA[w];
                    float dx = cellX(i, cols, cw) - fromX[i], dy = cellY(i, cols) - fromY[i];
                    num += prevVX[w] * dx + prevVY[w] * dy;
                    den += dx * dx + dy * dy;
                }
            }
            // the reflow's own speed: what fits them all best; what each one's own speed has more (or less) than that
            // goes on in a kick that dies away by itself (kick: 0 to 0, starting at 1 a second, critically damped)
            carrySpeed = carry && den > 1e-3f ? Math.max(0f, num / den) : 0f;
            for (int i = 0; i < shown.size(); i++) {
                int w = shown.get(i).was;
                boolean bent = carry && w >= 0;
                bendX[i] = bent ? prevVX[w] - carrySpeed * (cellX(i, cols, cw) - fromX[i]) : 0f;
                bendY[i] = bent ? prevVY[w] - carrySpeed * (cellY(i, cols) - fromY[i]) : 0f;
            }
            shownBefore.clear();
        }
        boolean rides = animate && was != null && (ringRides || !ringX.moving() && !ringY.moving());
        if (animate) {
            startReflow();
            // a reflow interrupted while it moved: what stays goes on moving now, at the speed that fits it best (the
            // gone ones fade meanwhile), never standing a frame waiting for them
            if (carry) { reflow.velocity = carrySpeed; reflow.to(1); flowPhase = 2; kick.snap(0); kick.velocity = 1f; kick.to(0); }
            else kick.snap(0);
        } else if (goneTab == APPS) endReflow();
        refocus(was);
        ringRides = rides && focusedItem() == was;
        boolean handOff = animate && tab == APPS && was != null && !shown.contains(was) && ringPlaced;
        if (handOff) {
            if (handStage == 0) ringHand.snap(1);
            ringHand.to(0);
            handStage = 1;
        }
        ringOffNext = !ringRides && !handOff;
        hints();
    }

    /**
     * The titles as the search compares them (lower case, Locale.ROOT: the same in every language), made once as a list
     * comes (setApps, setGames), not for every title at every letter typed: keys.get(i) is l.get(i)'s
     */
    private final List<String> appKeys = new ArrayList<>(), gameKeys = new ArrayList<>();
    private void keys(List<Tile> l, List<String> keys) {
        keys.clear();
        for (int i = 0; i < l.size(); i++) keys.add(l.get(i).title == null ? "" : l.get(i).title.toLowerCase(Locale.ROOT));
        keysMade += l.size();
    }
    /** how many titles were lowered for the search since the view was made (the checks ask: per list, not per letter) */
    int keysMade;

    /** the focused app or card, or null (the focus elsewhere) */
    Tile focusedItem() {
        List<Tile> l = tab == APPS ? shown : running;
        return area == ITEMS && index < l.size() ? l.get(index) : null;
    }

    /**
     * The list under the focus changed (a package, a task ended or came forward, a search): the focus stays on what
     * it was on (was; where it was first) if it is still there, else where it was, and the ring follows it there (or
     * to the search bar or the tabs when the list is empty now), never left over a card that is gone.
     */
    private void refocus(Tile was) {
        List<Tile> l = tab == APPS ? shown : running;
        if (restoreArea >= 0) {
            if (!restoreFrom(l)) { clampFocusKeep(); return; }
            focusChanged(false);
            scroll.snap(scroll.target); runScroll.snap(runScroll.target);
            return;
        }
        if (was != null && area == ITEMS && (index >= l.size() || !Tile.same(l.get(index), was)))
            for (int i = 0; i < l.size(); i++) if (Tile.same(l.get(i), was)) { index = i; break; }
        if (!ringPlaced) { clampFocus(); invalidate(); return; }
        focusChanged(true);
        if (touchHid) ringAlpha.to(0);	// (a list made again does not bring back a ring a touch hid)
    }

    // ---- the state kept when the system takes the process down and starts it again, and across a remake (a new
    // density or font scale, a new palette): BottomActivity's onSaveInstanceState. A few numbers and words, no pictures
    // (the lists themselves come back from the system as at any start). The focused item is kept by what it is (its
    // title and subtitle), as refocus keeps it: the lists come later, and may come in another order.
    private static final String S_TAB = "bottom.tab", S_AREA = "bottom.area", S_INDEX = "bottom.index", S_TITLE = "bottom.title",	// (not shown: a Bundle's keys)
            S_SUB = "bottom.sub", S_SCROLL = "bottom.scroll", S_RUN_SCROLL = "bottom.runScroll", S_SMALL = "bottom.small",	// (not shown: a Bundle's keys)
            S_QUERY = "bottom.query", S_EDITING = "bottom.editing";	// (not shown: a Bundle's keys)
    /** a restored focus waiting for its tab's list (-1: none): the area, the item by what it is, where it was */
    private int restoreArea = -1, restoreIndex;
    private String restoreTitle, restoreSub;
    private float restoreScroll, restoreRunScroll;
    /** the lists as the system has given them since the view was made (a restored item not found in them is gone) */
    private boolean appsCame, runningCame;

    /** the tab, the focus (on what), the scrolls and the search's words, into b */
    public void save(android.os.Bundle b) {
        Tile f = focusedItem();
        boolean waiting = restoreArea >= 0;
        b.putInt(S_TAB, tab);
        b.putInt(S_AREA, waiting ? restoreArea : area);
        b.putInt(S_INDEX, waiting ? restoreIndex : index);
        b.putString(S_TITLE, waiting ? restoreTitle : f != null ? f.title : null);
        b.putString(S_SUB, waiting ? restoreSub : f != null ? f.subtitle : null);
        b.putFloat(S_SCROLL, waiting ? restoreScroll : scroll.target);
        b.putFloat(S_RUN_SCROLL, waiting ? restoreRunScroll : runScroll.target);
        b.putInt(S_SMALL, lastSmall);
        b.putString(S_QUERY, query);
        b.putBoolean(S_EDITING, editing);
    }

    /**
     * What save() kept, on a view just made (before its lists): the tab at once, the focus and the scrolls once the
     * tab's list has come (the ring placed there, not gliding from elsewhere). The search's words are the activity's
     * to put back in its field (query()), which tells the view as typing does.
     */
    public void restore(android.os.Bundle b) {
        if (b == null || !b.containsKey(S_TAB)) return;
        tab = b.getInt(S_TAB) == RUNNING ? RUNNING : APPS;
        tabPos.snap(tab);
        tabIn.snap(1); tabSlide.snap(0); tabBefore = -1;
        footMode(true);
        restoreArea = Math.max(TABS, Math.min(CLEAR, b.getInt(S_AREA)));
        restoreIndex = Math.max(0, b.getInt(S_INDEX));
        restoreTitle = b.getString(S_TITLE);
        restoreSub = b.getString(S_SUB);
        restoreScroll = Math.max(0f, b.getFloat(S_SCROLL));
        restoreRunScroll = Math.max(0f, b.getFloat(S_RUN_SCROLL));
        lastSmall = Math.max(1, b.getInt(S_SMALL));
        String q = b.getString(S_QUERY);
        query = q == null ? "" : q;
        editing = b.getBoolean(S_EDITING);
        filter(null, false);
    }

    /**
     * Whether a configuration change needs the view made again (its sizes are worked out from the density and the font
     * scale when it is made): a new density (Display size) or font scale; a language, a direction, night mode do not.
     */
    public static boolean remake(BottomView v, float density, float fontScale) {
        return Math.abs(v.d.dp - density) > 1e-3f || Math.abs(v.fs - Math.max(0.5f, fontScale)) > 1e-3f;
    }

    /** the search's words as kept (the activity puts them back in its field), and whether the field was open */
    public String query() { return query; }
    public boolean searchWasOpen() { return editing; }

    /**
     * The restored focus put back on l (its tab's list as it is now): on the item it was on, found by what it is, once
     * it is there; where it was if the list came without it. False: still waiting (that list has not come yet).
     */
    private boolean restoreFrom(List<Tile> l) {
        boolean came = tab == APPS ? appsCame : runningCame;
        int found = -1;
        if (restoreArea == ITEMS && restoreTitle != null)
            for (int i = 0; i < l.size(); i++)
                if (restoreTitle.equals(l.get(i).title) && java.util.Objects.equals(restoreSub, l.get(i).subtitle)) { found = i; break; }
        if (found < 0 && !came && restoreArea == ITEMS) return false;
        area = restoreArea;
        index = found >= 0 ? found : restoreIndex;
        boolean laid = getWidth() > 0 && getHeight() > 0;
        scroll.snap(laid ? Math.min(restoreScroll, maxScroll()) : restoreScroll);
        runScroll.snap(laid ? Math.min(restoreRunScroll, maxRunScroll()) : restoreRunScroll);
        restoreArea = -1;
        restoreTitle = restoreSub = null;
        ringPlaced = false;	// (placed where it is: no glide from where the view started)
        return true;
    }

    /** waiting for a restored focus: the ring kept off the items' place it will go to (on the tabs meanwhile) */
    private void clampFocusKeep() {
        area = TABS;
        index = tab;
        hints();
        invalidate();
    }

    // ---- geometry (dp) -------------------------------------------------------------------------------------------
    // (on the 8dp grid. Running: the large card, the "Also running" line with Close all at its end, then the small
    // cards: 8 around a picture, the picture, a foot with the name and the close button)
    private static final float SIDE = 24, TABS_TOP = 54, ICON = 64, GAME_W = 48, NOW_H0 = 204,
            // (a small card: three and a part of the fourth across the screen, so the row reads as one that goes on)
            RUN_W = 164, NOW_SCALE = 1.02f;


    // ---- accessibility: what TalkBack, Switch Access and Select to Speak see (Nodes) -------------------------------
    // The screen as virtual nodes, worked out from what it shows (no list kept): the tabs (a tab strip), the status;
    // the Apps tab's search field, its grid (a grid: rows and columns of everything it holds, scrolled by L2 and R2)
    // and the items in its view (a game the search found, an app), or why it is empty; the Running tab's large card,
    // "Also running" (a row of the small cards in view) and Close all, or "Nothing running"; then the foot's words.
    // Ids by position: the grid's and the row's items from the first in view (the scroll's target: they hold still
    // while it moves). Bounds as drawn (the scroll as it is now), at least 48 dp. The pad's focus is the item, tab,
    // field or button it is on; TalkBack's follows it, and the reverse.
    private final Nodes nodes;
    private final Paint a11yRing;
    private static final int N_STRIP = 0, N_TAB_APPS = 1, N_TAB_RUNNING = 2, N_STATUS = 3, N_FIRST = 4;
    private final Rect nodeR = new Rect();
    private String status;
    private final Runnable a11yLater = this::a11y;

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }

    @Override public boolean dispatchHoverEvent(MotionEvent e) { return nodes.hover(e) || super.dispatchHoverEvent(e); }

    /** the accessibility helper (the checks read the tree through it) */
    Nodes nodes() { return nodes; }

    /** what the screen shows or where the focus is changed: told (outside onDraw) */
    private void a11y() {
        nodes.padMoved();
        nodes.changed();
        nodes.pane(sheet ? wOptions : TAB[tab]);
    }

    /** the Apps grid's items in view: the first (an index into shown) and how many (by the scroll's target) */
    private int gridFirst() { return Math.max(0, (int) (scroll.target / (CELL_H * d.dp))) * cols(); }
    private int gridCount() {
        int rows = (int) Math.ceil(gridView() / (CELL_H * d.dp)) + 1;
        return Math.max(0, Math.min(shown.size() - gridFirst(), rows * cols()));
    }
    /** the small cards in view: the first (an index into running, 1 or more) and how many */
    private int rowFirst() { return 1 + Math.max(0, (int) (runScroll.target / ((RUN_W + 16) * d.dp))); }
    private int rowCount() {
        float pitch = (RUN_W + 16) * d.dp;
        int last = 1 + (int) ((runScroll.target + getWidth() - 2 * SIDE * d.dp) / pitch);
        return Math.max(0, Math.min(running.size() - 1, last) - rowFirst() + 1);
    }

    // the nodes after N_FIRST, by tab: Apps: the field, the grid (or the empty words), its items, the foot; Running:
    // the large card, the row and its cards, Close all (or the empty words), the foot
    private int nSearch() { return tab == APPS ? N_FIRST : -1; }
    private int nGrid() { return tab == APPS ? N_FIRST + 1 : -1; }
    private int nLarge() { return tab == RUNNING && !running.isEmpty() ? N_FIRST : -1; }
    private int nRow() { return tab == RUNNING && running.size() > 1 ? N_FIRST + 1 : -1; }
    private int nItems() { return tab == APPS ? N_FIRST + 2 : N_FIRST + 2; }
    private int itemsCount() { return tab == APPS ? (shown.isEmpty() ? 0 : gridCount()) : running.size() > 1 ? rowCount() : 0; }
    private int nClear() { return tab == RUNNING && !running.isEmpty() ? nItems() + itemsCount() : -1; }
    private int nEmpty() { return (tab == APPS && shown.isEmpty()) ? N_FIRST + 1 : (tab == RUNNING && running.isEmpty()) ? N_FIRST : -1; }
    private int nFoot() {
        if (tab == APPS) return nItems() + itemsCount();
        return running.isEmpty() ? N_FIRST + 1 : nClear() + 1;
    }

    /** item id's index in its list (shown or running), or -1 */
    private int itemOf(int id) {
        int k = id - nItems();
        if (k < 0 || k >= itemsCount() || (tab == RUNNING && running.size() < 2)) return -1;
        return tab == APPS ? gridFirst() + k : rowFirst() + k;
    }

    /** two parts of one thing said ("a, b", the locale's way); a when b is null */
    private String two(String a, String b) { return b == null || b.isEmpty() ? a : a == null || a.isEmpty() ? b : getResources().getString(R.string.bottom_two, a, b); }

    private String statusWords() {
        if (status != null) return status;
        android.content.res.Resources r = getResources();
        String s = time == null ? "" : time;
        if (battery >= 0) s = two(s, r.getString(R.string.bottom_status_battery, Lang.percent(getContext(), battery)));
        if (battery >= 0 && charging) s = two(s, r.getString(R.string.bottom_status_charging));
        if (wifi == 0) s = two(s, r.getString(R.string.bottom_status_no_wifi));
        else if (wifi > 0) s = two(s, r.getString(R.string.bottom_status_wifi, Lang.number(getContext(), wifi), Lang.number(getContext(), 4)));
        // (safe mode first: what matters most about the screen now)
        if (safe) s = two(r.getString(R.string.bottom_title_and_more, wSafe, wSafeBody), s);
        return status = s;
    }

    /** the status row's button i as TalkBack has it: a button, what it does; the bell with its count */
    private void statusNode(int i, Nodes.Node n) {
        if (i >= sCount) { n.flags = Nodes.HIDDEN; return; }
        int k = sKind[i];
        n.role = Nodes.BUTTON;
        n.flags = Nodes.CLICK | Nodes.FOCUS | (area == STATUS && index == i && !touchHid ? Nodes.SELECTED : 0);
        if (k == S_QUICK) n.text = wQuick;
        else if (k == S_BELL) { n.text = wNotices; n.state = noticeCount > 0 ? Lang.number(getContext(), noticeCount) : null; }
        else if (k == S_PREV) n.text = wPrev;
        else if (k == S_NEXT) n.text = wNext;
        else { n.text = playing ? wPause : wPlayM; n.hint = mediaTitle; }
    }

    private String footWords() {
        String s = null;
        for (int i = 0; i < hintCount; i++) s = two(s, hintButton[i] + ' ' + hintWord[i]);
        if (pageHint) s = two(s, nL2 + ' ' + nR2 + ' ' + wPage);
        return selOn() ? two(s, nSel + ' ' + wGames) : s == null ? "" : s;
    }

    /** the options' nodes: the sheet (0, its title; dismissed by TalkBack's gesture) and its rows (1..) */
    private void sheetBounds(int id, Rect r) {
        float W = getWidth(), sw = sheetW(), l = (W - sw) / 2, top = sheetTop();
        if (id == 0) { r.set(Math.round(l), Math.round(top), Math.round(l + sw), Math.round(top + sheetH())); return; }
        float rt = sheetRowTop(top, id - 1);
        r.set(Math.round(l + 12 * d.dp), Math.round(rt), Math.round(l + sw - 12 * d.dp), Math.round(rt + sheetRowH(id - 1)));
    }

    private void sheetNode(int id, Nodes.Node n) {
        sheetBounds(id, n.r);
        flip(n.r);
        if (id == 0) { n.role = Nodes.LIST; n.text = sheetItem == null ? wOptions : two(sheetItem.title, wOptions); n.rows = sheetCount; n.cols = 1; n.flags = Nodes.DISMISS; return; }
        int i = id - 1;
        n.parent = 0; n.row = i; n.col = 0;
        n.text = sheetWord[i];
        n.flags = Nodes.CLICK | Nodes.FOCUS | (i == sheetSel ? Nodes.SELECTED : 0);
        if (sheetKind[i] == O_AUTO) {
            n.role = Nodes.SWITCH;
            n.hint = wAutoMore;
            n.flags |= Nodes.CHECKABLE | (autoOn ? Nodes.CHECKED : 0);
        } else n.role = Nodes.BUTTON;
    }

    private void nodeBounds(int id, Rect r) {
        float dp = d.dp, W = getWidth();
        int min = Math.round(48 * dp);
        if (id == N_STRIP) r.set(Math.round(tabX(0)), Math.round(TABS_TOP * dp), Math.round(tabX(1) + tabW(1)), Math.round((TABS_TOP + TABS_H) * dp));
        else if (id == N_TAB_APPS || id == N_TAB_RUNNING) {
            float x = tabX(id - N_TAB_APPS);
            r.set(Math.round(x), Math.round(TABS_TOP * dp), Math.round(x + tabW(id - N_TAB_APPS)), Math.round((TABS_TOP + TABS_H) * dp));
        } else if (id == N_STATUS) r.set(Math.round(SIDE * dp), Math.round(8 * dp), Math.round(W - SIDE * dp), Math.round(TABS_TOP * dp - 2 * dp));
        else if (id == nSearch()) r.set(Math.round(SIDE * dp), Math.round(SEARCH_TOP * dp), Math.round(W - SIDE * dp), Math.round((SEARCH_TOP + SEARCH_H) * dp));
        else if (id == nGrid()) r.set(0, Math.round(GRID_TOP * dp), Math.round(W), Math.round(gridBottom()));
        else if (id == nEmpty()) {
            float top = tab == APPS ? GRID_TOP * dp : NOW_TOP * dp;
            r.set(Math.round(SIDE * dp), Math.round(top), Math.round(W - SIDE * dp), Math.round(top + 200 * dp));
        } else if (id == nLarge()) r.set(Math.round(SIDE * dp), Math.round(NOW_TOP * dp), Math.round(W - SIDE * dp), Math.round((NOW_TOP + NOW_H) * dp));
        else if (id == nRow()) r.set(0, Math.round(RUN_TOP * dp), Math.round(W), Math.round((RUN_TOP + RUN_H) * dp));
        else if (id == nClear()) {
            float w = clearW(), x = W - SIDE * dp - w, y = clearTop();
            r.set(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + CLEAR_H * dp));
        } else if (id == nFoot()) r.set(0, Math.round(footTop()), Math.round(W), getHeight());
        else if (id > nFoot()) {
            int i = id - nFoot() - 1;
            if (i >= sCount) { r.set(0, 0, 0, 0); return; }
            r.set(Math.round(sL[i]), Math.round((S_CY - S_SIZE / 2) * dp), Math.round(sR[i]), Math.round((S_CY + S_SIZE / 2) * dp));
        }
        else {
            int i = itemOf(id);
            if (i < 0) { r.set(0, 0, 0, 0); return; }
            if (tab == APPS) {
                int c = i % cols(), row = i / cols();
                float cw = cellW(), x = SIDE * dp + c * cw, y = GRID_TOP * dp + row * CELL_H * dp - scroll.value;
                // (the icon and its label; clipped where the grid is: under the search field and over the foot)
                r.set(Math.round(x), Math.round(Math.max(y, GRID_TOP * dp)), Math.round(x + cw), Math.round(Math.min(y + CELL_H * dp - 8 * dp, gridBottom())));
                if (r.bottom - r.top < 48 * dp) r.set(0, 0, 0, 0);	// (cut to under 48 dp by the grid's edges: not shown)
                return;
            }
            float x = SIDE * dp + (i - 1) * (RUN_W + 16) * dp - runScroll.value;
            r.set(Math.round(Math.max(0, x)), Math.round(RUN_TOP * dp), Math.round(Math.min(W, x + RUN_W * dp)), Math.round((RUN_TOP + RUN_H) * dp));
            if (r.right - r.left < 48 * dp) r.set(0, 0, 0, 0);
            return;
        }
        if (id != nGrid() && id != nRow() && id != N_STRIP && id != nEmpty() && id != nFoot() && id != N_STATUS) Nodes.atLeast(r, min);
    }

    private final Nodes.Host nodeHost = new Nodes.Host() {
        @Override public int nodeCount() { return getWidth() == 0 ? 0 : sheet ? sheetCount + 1 : nFoot() + 1 + sCount; }

        @Override public void bounds(int id, Rect r) { if (sheet) sheetBounds(id, r); else nodeBounds(id, r); flip(r); }

        @Override public void node(int id, Nodes.Node n) {
            if (sheet) { sheetNode(id, n); return; }
            nodeBounds(id, n.r);
            flip(n.r);
            if (id == N_STRIP) { n.role = Nodes.TABS; n.text = wTabs; n.rows = 1; n.cols = 2; }
            else if (id == N_TAB_APPS || id == N_TAB_RUNNING) {
                int k = id - N_TAB_APPS;
                n.role = Nodes.TAB; n.text = TAB[k]; n.parent = N_STRIP; n.row = 0; n.col = k;
                if (k == RUNNING && runCount != null) n.state = getResources().getString(R.string.bottom_running_count, runCount);
                n.flags = Nodes.CLICK | Nodes.FOCUS | (k == tab ? Nodes.SELECTED : 0);
            } else if (id == N_STATUS) { n.text = statusWords(); }
            else if (id == nSearch()) {
                n.role = Nodes.FIELD; n.text = query.isEmpty() ? wPlaceholder : query; n.hint = query.isEmpty() ? null : wPlaceholder;
                n.flags = Nodes.CLICK | Nodes.FOCUS; n.clickLabel = wSearch;
            } else if (id == nGrid()) {
                int cols = cols();
                n.role = Nodes.GRID; n.text = query.trim().isEmpty() ? TAB[APPS] : wFound;
                n.rows = (shown.size() + cols - 1) / cols; n.cols = cols;
                if (scroll.target < maxScroll() - 1) n.flags |= Nodes.SCROLL_FORWARD;
                if (scroll.target > 1) n.flags |= Nodes.SCROLL_BACKWARD;
            } else if (id == nEmpty()) {
                android.content.res.Resources r = getResources();
                if (tab == RUNNING) runEmpty(emptyPick); else appsEmpty(emptyPick);
                n.text = r.getString(R.string.bottom_title_and_more, emptyPick[0], emptyPick[1]);
            } else if (id == nLarge()) {
                Tile t = running.get(0);
                n.role = Nodes.BUTTON;
                // (the names isolated: a Latin title in an Arabic sentence keeps its own direction)
                String what = two(two(Lang.isolate(t.title), Lang.isolate(t.subtitle)), Lang.isolate(t.meta));
                n.text = getResources().getString(t.subtitle != null ? R.string.bottom_now_playing_said : R.string.bottom_last_opened_said, what);
                n.clickLabel = wResume;
                n.flags = Nodes.CLICK | Nodes.FOCUS | Nodes.DISMISS | (padOn(0) ? Nodes.SELECTED : 0);
                n.custom[0] = wClose;
            } else if (id == nRow()) {
                n.role = Nodes.ROW; n.text = wAlso; n.rows = 1; n.cols = running.size() - 1;
                if (runScroll.target < maxRunScroll() - 1) n.flags |= Nodes.SCROLL_FORWARD;
                if (runScroll.target > 1) n.flags |= Nodes.SCROLL_BACKWARD;
            } else if (id == nClear()) {
                n.role = Nodes.BUTTON; n.text = wCloseAll; n.flags = Nodes.CLICK | Nodes.FOCUS | (area == CLEAR ? Nodes.SELECTED : 0);
            } else if (id == nFoot()) { n.text = footWords(); }
            else if (id > nFoot()) statusNode(id - nFoot() - 1, n);
            else {
                int i = itemOf(id);
                if (i < 0) { n.flags = Nodes.HIDDEN; return; }
                n.role = Nodes.BUTTON;
                n.flags = Nodes.CLICK | Nodes.FOCUS | (padOn(i) ? Nodes.SELECTED : 0);
                if (tab == APPS) {
                    Tile t = shown.get(i);
                    n.parent = nGrid(); n.row = i / cols(); n.col = i % cols();
                    n.text = t.game ? two(t.title, t.subtitle) : t.title;
                    n.clickLabel = t.game ? wPlayTop : wOpen;
                    n.flags |= Nodes.LONG_CLICK; n.longLabel = wOptions;
                    if (!t.game) n.custom[0] = wPinSaid;
                } else {
                    Tile t = running.get(i);
                    n.parent = nRow(); n.row = 0; n.col = i - 1;
                    n.text = t.title; n.clickLabel = wResume;
                    n.flags |= Nodes.DISMISS;
                    n.custom[0] = wClose;
                }
            }
        }

        @Override public int nodeAt(float x, float y) {
            if (rtl) x = getWidth() - x;
            if (sheet) { int row = sheetAt(x, y); return row >= 0 ? 1 + row : row == -1 ? 0 : Nodes.HOST; }
            int found = Nodes.HOST;
            for (int id = nodeCount() - 1; id >= 0; id--) {
                nodeBounds(id, nodeR);
                if (id == N_STRIP || id == nGrid() || id == nRow()) continue;
                if (x >= nodeR.left && x < nodeR.right && y >= nodeR.top && y < nodeR.bottom) { found = id; break; }
            }
            return found;
        }

        @Override public int padFocus() {
            if (getWidth() == 0) return Nodes.HOST;
            if (sheet) return 1 + sheetSel;
            if (area == TABS) return N_TAB_APPS + index;
            if (area == STATUS) return index < sCount ? nFoot() + 1 + index : Nodes.HOST;
            if (area == SEARCH) return nSearch() < 0 ? Nodes.HOST : nSearch();
            if (area == CLEAR) return nClear() < 0 ? Nodes.HOST : nClear();
            if (tab == RUNNING && index == 0) return nLarge() < 0 ? Nodes.HOST : nLarge();
            int k = index - (tab == APPS ? gridFirst() : rowFirst());
            return k >= 0 && k < itemsCount() ? nItems() + k : Nodes.HOST;
        }

        @Override public boolean act(int id, int action, float value) {
            boolean click = action == AccessibilityNodeInfo.ACTION_CLICK, focus = action == AccessibilityNodeInfo.ACTION_FOCUS;
            if (sheet) {
                if (id == 0 && action == AccessibilityNodeInfo.ACTION_DISMISS) { closeSheet(); return true; }
                if (id < 1 || id > sheetCount || !click && !focus) return false;
                if (click) sheetPress(id - 1); else { sheetSel = id - 1; sheetSelY.to(sheetSel); a11y(); invalidate(); }
                return true;
            }
            if (id > nFoot() && id <= nFoot() + sCount) {
                if (!click && !focus) return false;
                area = STATUS; index = id - nFoot() - 1; sLast = sKind[index];
                focusChanged(true);
                if (click) statusPress(index);
                invalidate();
                return true;
            }
            if (id == N_TAB_APPS || id == N_TAB_RUNNING) {
                if (!click && !focus) return false;
                int k = id - N_TAB_APPS;
                if (k != tab) setTab(k, true); else { area = TABS; index = k; focusChanged(true); }
                invalidate();
                return true;
            }
            if (id == nSearch() || id == nClear()) {
                if (!click && !focus) return false;
                area = id == nSearch() ? SEARCH : CLEAR; index = 0;
                focusChanged(true);
                if (click) press();
                invalidate();
                return true;
            }
            if (id == nGrid() || id == nRow()) {
                boolean fwd = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
                if (!fwd && action != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return false;
                // (a page: the focus to the first item past the ones in view, or before them)
                int first = id == nGrid() ? gridFirst() : rowFirst(), count = itemsCount(), n = id == nGrid() ? shown.size() : running.size();
                int to = fwd ? first + count : first - Math.max(1, count - (id == nGrid() ? cols() : 1));
                area = ITEMS; index = Math.max(id == nGrid() ? 0 : 1, Math.min(n - 1, to));
                focusChanged(true);
                invalidate();
                return true;
            }
            int i = id == nLarge() ? 0 : itemOf(id);
            if (i < 0) return false;
            List<Tile> l = tab == APPS ? shown : running;
            Tile t = l.get(i);
            boolean close = tab == RUNNING && (action == AccessibilityNodeInfo.ACTION_DISMISS || action == Nodes.CUSTOM);
            boolean pin = tab == APPS && !t.game && action == Nodes.CUSTOM;
            boolean options = tab == APPS && action == AccessibilityNodeInfo.ACTION_LONG_CLICK;
            if (!click && !focus && !close && !pin && !options) return false;
            if (index != i || area != ITEMS) { area = ITEMS; index = i; focusChanged(true); }
            if (click) press();
            else if (options) openSheet(i);
            else if (close && listener != null) listener.close(t);
            else if (pin && listener != null) listener.pin(t);
            invalidate();
            return true;
        }
    };

    /** the pad's focus is on item i of the tab's list */
    private boolean padOn(int i) { return area == ITEMS && index == i; }

    /** the size a found game's cover is decoded at (px): its card as large as the focus draws it */
    static int coverW(float dp) { return (int) Math.ceil(GAME_W * Tokens.FOCUS_SCALE * dp); }
    static int coverH(float dp) { return (int) Math.ceil(ICON * Tokens.FOCUS_SCALE * dp); }
    /**
     * the widest a Running card's picture is drawn (px): the large card across the screen (width px) at its focus's
     * growth, a small one at its; a picture kept wider than that is memory drawn away
     */
    static int thumbW(boolean large, float width, float dp) {
        return (int) Math.ceil(large ? (width - 2 * SIDE * dp) * NOW_SCALE : RUN_W * Tokens.FOCUS_SCALE * dp);
    }

    /** the apps the grid shows now, in order (the activity gives icons to the ones in its window) */
    List<Tile> shownApps() { return shown; }
    /** the window told again at the next frame (the activity let its icons go) */
    void windowAgain() { windowFirst = -1; invalidate(); }

    // ---- memory given back (BottomActivity.onTrimMemory; docs/gaming-lineage/launcher.md, Memory) --------------------
    /** onTrimMemory's levels (ComponentCallbacks2's values: the view compiles without it) */
    static final int TRIM_RUNNING_MODERATE = 5, TRIM_RUNNING_LOW = 10, TRIM_UI_HIDDEN = 20;

    /**
     * The system asks for memory at a level (ComponentCallbacks2): the pictures this screen holds let go as far as it
     * asks; returns the bytes the view's tiles held that it let go (a picture also in Apps' cache stays there until the
     * activity trims that). Nothing is made again here, nor until it is drawn: a tile drawn without its picture shows
     * its plate, and the grid's window is asked for again (appsShown) when the screen draws next.
     *   RUNNING_MODERATE and up: the pictures of the tab not shown (the Running cards' on Apps, the drawer's on Running)
     *   RUNNING_LOW and up: as well, the drawer's icons outside the rows in view and the games' covers out of view
     *   UI_HIDDEN and up: every picture (nothing of this screen is on a display), as before
     */
    long trim(int level) {
        if (level < TRIM_RUNNING_MODERATE) return 0;
        long freed = 0;
        boolean all = level >= TRIM_UI_HIDDEN, low = level >= TRIM_RUNNING_LOW;
        if (all || tab != RUNNING) for (int i = 0; i < running.size(); i++) freed += drop(running.get(i));
        if (all || tab != APPS) {
            for (int i = 0; i < apps.size(); i++) freed += drop(apps.get(i));
            for (int i = 0; i < games.size(); i++) freed += drop(games.get(i));
            // (the grid's window asked for again when it is drawn next: its icons come back as it shows)
            windowFirst = -1;
        } else if (low) {
            // (the rows in view, and only those, keep theirs: the shown list's, the rest of the apps and games all go)
            int cols = getWidth() > 0 ? cols() : 1;
            float row = CELL_H * d.dp;
            int first = getWidth() > 0 ? Math.max(0, (int) (scroll.value / row) * cols) : 0,
                    last = getWidth() > 0 ? first + ((int) Math.ceil(gridView() / row) + 1) * cols : -1;
            java.util.Set<Tile> keep = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (int i = first; i < last && i < shown.size(); i++) keep.add(shown.get(i));
            for (int i = 0; i < apps.size(); i++) if (!keep.contains(apps.get(i))) freed += drop(apps.get(i));
            for (int i = 0; i < games.size(); i++) if (!keep.contains(games.get(i))) freed += drop(games.get(i));
        }
        if (freed > 0) invalidate();
        return freed;
    }

    private static long drop(Tile t) {
        if (t.image == null) return 0;
        long b = t.image.getAllocationByteCount();
        t.image = null;
        return b;
    }

    /** the Running tab's tiles (the checks ask) */
    List<Tile> runningTiles() { return running; }
    /** the bytes of the pictures the view's tiles hold now (the checks ask) */
    long held() {
        long b = 0;
        for (List<Tile> l : heldLists) for (int i = 0; i < l.size(); i++) if (l.get(i).image != null) b += l.get(i).image.getAllocationByteCount();
        return b;
    }
    @SuppressWarnings("unchecked") private final List<Tile>[] heldLists = new List[] { apps, games, running };
    // the window last told (appsShown), -1: none yet or the list changed
    private int windowFirst = -1, windowCount;
    /**
     * The rows that hold words (dp): at font scale 1 the 8dp grid's values (tabs 40, search 52 at 112, the grid at
     * 200, cells 112, the large card 204 at 118, "Also running" at 356, the small cards at 370, 76 + 38, Close all 32,
     * the foot 44). A larger font grows each row that holds words (the M3 way: the row grows, its words are never cut
     * by it), and on Running the pictures give back what the words take, so the small cards still end above the foot
     * at Android 17's largest scale (2.0). Set once (metrics()); FOOT: the line of button hints at the bottom.
     */
    private float TABS_H, SEARCH_TOP, SEARCH_H, GRID_TOP, CELL_H, NOW_TOP, NOW_H, ALSO_BASE, RUN_TOP, RUN_THUMB, RUN_FOOT,
            RUN_H, CLEAR_H, FOOT;

    /** the font scale the words are drawn at and the rows laid out for (the system's: 0.85 to 2.0) */
    final float fs;

    private void metrics() {
        float g = Math.max(0f, Math.min(1f, fs - 1f));
        TABS_H = 40 + 16 * g;
        SEARCH_TOP = TABS_TOP + TABS_H + 18;
        SEARCH_H = 52 + 16 * g;
        GRID_TOP = SEARCH_TOP + SEARCH_H + 36;
        // (an app's cell: its icon, then two lines of its label, 18sp apart, their descent, a gap, and the room the
        // focused cell's plate takes above the next row's icon: a two-line label never runs into the row below, nor
        // out of its own plate, at any font scale; 112 at least, as before)
        CELL_H = Math.max(112f, ICON + 8 + (32 + LABEL_DESCENT) * fs + 4 + PLATE_TOP);
        NOW_TOP = TABS_TOP + TABS_H + 24;
        // (the Running tab gives a taller foot (the taller of the pad's and a keyboard's: footFit) the room it takes from
        // its large card first, down to NOW_MIN, then from its small cards' pictures)
        float foot1 = 44 + 14 * g;
        int k = hintMode == MODE_KEYS ? 1 : 0;
        FOOT = footHOf[k];
        FOOT_RUN = footHOf[2 + k];
        float give = Math.max(0f, Math.max(footHOf[2], footHOf[3]) - foot1),
                fromCard = Math.min(give, Math.max(0f, NOW_H0 - 40 * g - (NOW_MIN + 24 * g)));
        NOW_H = NOW_H0 - 40 * g - fromCard;
        CLEAR_H = 32 + 14 * g;
        // ("Also running" 3 dp further up from the cards than it was: its descenders clear the focused card's ring)
        ALSO_BASE = NOW_TOP + NOW_H + 31 + 4 * g;
        RUN_TOP = ALSO_BASE + 17 + 12 * g;
        RUN_THUMB = 76 - 20 * g - (give - fromCard);
        RUN_FOOT = 38 + 18 * g;
        RUN_H = 8 + RUN_THUMB + RUN_FOOT;
    }
    /** the tabs' names (Apps, Running), in the person's language (words()) */
    private final String[] TAB = new String[2];

    // ---- the words (res/values/strings_bottom.xml, strings.xml's shared ones): resolved when the view is made and on
    // a configuration change (a new language), never in onDraw; the buttons' names are the hardware's
    private String wPlaceholder, wSearch, wFound, wLoading, wLoadingMore, wNone, wNoneMore, wRunNone, wRunNoneMore,
            wAppsNone, wAppsNoneMore, wAppsFailed, wAppsFailedMore, wRunOff, wRunOffMore, wSafe, wSafeBody,
            wNowPlaying, wLastOpened, wAlso, wCloseAll, wPlay, wOpen, wPin, wResume, wClose, wPage, wGames, wTabs,
            wPlayTop, wPinSaid, bA, bX, bY, bL1, bR1, bL2, bR2, bSelect, bStart,
            wOptions, wAuto, wAutoMore, wUnpin, wInfo, wChoose, wBack, bB, wRestart, wQuick, wNotices, wPrev, wPlayM, wPause, wNext;

    /**
     * The system's High contrast text (Draw.say): read with the words and whenever the window has the focus again (the
     * setting is changed on another screen, and changing it is no configuration change).
     */
    private void highText() {
        boolean h = Lang.highTextContrast(getContext());
        if (h != d.highContrast) { d.highContrast = h; invalidate(); }
    }

    /** right to left (Lang.rtl; with the words): the layout drawn mirrored (Draw.mirror), touches and the pad's sides with it */
    private boolean rtl;

    /** a touch's x in the layout's own terms (mirrored right to left) */
    private float ex(MotionEvent e) { return rtl ? getWidth() - e.getX() : e.getX(); }

    /**
     * The pad's sides keep what they mean on the screen right to left: left (and L1) to what is drawn on the left,
     * which is the layout's right then. The keys' names are swapped the same way where they are drawn (words).
     */
    private int side(int code) {
        if (!rtl) return code;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return KeyEvent.KEYCODE_DPAD_RIGHT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return KeyEvent.KEYCODE_DPAD_LEFT;
            case KeyEvent.KEYCODE_BUTTON_L1: return KeyEvent.KEYCODE_BUTTON_R1;
            case KeyEvent.KEYCODE_BUTTON_R1: return KeyEvent.KEYCODE_BUTTON_L1;
            default: return code;
        }
    }

    /** r as drawn: mirrored about the middle right to left (TalkBack's boxes) */
    private void flip(Rect r) {
        if (!rtl) return;
        int w = getWidth(), l = r.left;
        r.left = w - r.right; r.right = w - l;
    }

    private void words() {
        android.content.res.Resources r = getResources();
        highText();
        rtl = Lang.rtl(getContext());
        TAB[APPS] = r.getString(R.string.apps);
        TAB[RUNNING] = r.getString(R.string.bottom_tab_running);
        wPlaceholder = r.getString(R.string.bottom_search_placeholder);
        wSearch = r.getString(R.string.bottom_search);
        wFound = r.getString(R.string.bottom_found);
        wLoading = r.getString(R.string.bottom_apps_loading);
        wLoadingMore = r.getString(R.string.bottom_apps_loading_more);
        wNone = r.getString(R.string.bottom_search_none);
        wNoneMore = r.getString(R.string.bottom_search_none_more);
        wRunNone = r.getString(R.string.bottom_running_none);
        wRunNoneMore = r.getString(R.string.bottom_running_none_more);
        wAppsNone = r.getString(R.string.bottom_apps_none);
        wAppsNoneMore = r.getString(R.string.bottom_apps_none_more);
        wAppsFailed = r.getString(R.string.bottom_apps_failed);
        wAppsFailedMore = r.getString(R.string.bottom_apps_failed_more);
        wRunOff = r.getString(R.string.bottom_running_unavailable);
        wRunOffMore = r.getString(R.string.bottom_running_unavailable_more);
        wSafe = r.getString(R.string.safe_mode);
        wSafeBody = r.getString(R.string.safe_mode_body);
        safeAt = -1;
        java.util.Locale l = r.getConfiguration().getLocales().get(0);
        // (the badge's capitals, the locale's way: none where the script has none)
        wNowPlaying = r.getString(R.string.bottom_now_playing).toUpperCase(l);
        wLastOpened = r.getString(R.string.bottom_last_opened).toUpperCase(l);
        wAlso = r.getString(R.string.bottom_also_running);
        wCloseAll = r.getString(R.string.bottom_close_all);
        wPlay = r.getString(R.string.action_play);
        wOpen = r.getString(R.string.action_open);
        wPin = r.getString(R.string.bottom_pin);
        wResume = r.getString(R.string.action_resume);
        wClose = r.getString(R.string.action_close);
        wPage = r.getString(R.string.action_page);
        wGames = r.getString(R.string.games);
        wTabs = r.getString(R.string.bottom_tabs);
        wPlayTop = r.getString(R.string.bottom_play_on_top);
        wPinSaid = r.getString(R.string.bottom_pin_said);
        bA = r.getString(R.string.button_a); bX = r.getString(R.string.button_x); bY = r.getString(R.string.button_y);
        bL1 = r.getString(rtl ? R.string.button_r1 : R.string.button_l1); bR1 = r.getString(rtl ? R.string.button_l1 : R.string.button_r1);
        bL2 = r.getString(R.string.button_l2); bR2 = r.getString(R.string.button_r2);
        bSelect = r.getString(R.string.button_select); bStart = r.getString(R.string.button_start);
        // (an item's options: the sheet's rows and its hints)
        wOptions = r.getString(R.string.bottom_options);
        wAuto = r.getString(R.string.bottom_autostart);
        wAutoMore = r.getString(R.string.bottom_autostart_more);
        wUnpin = r.getString(R.string.bottom_unpin);
        wInfo = r.getString(R.string.bottom_app_info);
        wRestart = r.getString(R.string.safe_mode_restart);
        wQuick = r.getString(R.string.bottom_quick);
        wNotices = r.getString(R.string.bottom_notices);
        wPrev = r.getString(R.string.bottom_media_previous);
        wPlayM = r.getString(R.string.bottom_media_play);
        wPause = r.getString(R.string.bottom_media_pause);
        wNext = r.getString(R.string.bottom_media_next);
        wChoose = r.getString(R.string.action_select);
        wBack = r.getString(R.string.action_back);
        bB = r.getString(R.string.button_b);
        keyName[Input.K_ENTER] = r.getString(R.string.key_enter); keyName[Input.K_ESC] = r.getString(R.string.key_esc);
        keyName[Input.K_SHIFT_F10] = r.getString(R.string.key_shift_f10); keyName[Input.K_CTRL_D] = r.getString(R.string.key_ctrl_d);
        keyName[Input.K_MENU] = r.getString(R.string.key_menu); keyName[Input.K_CTRL_TAB] = r.getString(R.string.key_ctrl_tab);
        keyName[Input.K_CTRL_SHIFT_TAB] = r.getString(R.string.key_ctrl_shift_tab); keyName[Input.K_PAGE_UP] = r.getString(R.string.key_page_up);
        keyName[Input.K_PAGE_DOWN] = r.getString(R.string.key_page_down); keyName[Input.K_F6] = r.getString(R.string.key_f6);
        modeNames();
        if (sheetItem != null) sheetRows();
        // (what was made from the old words is made again: the counts, the status, the cuts)
        if (running != null) runCount = running.isEmpty() ? null : Lang.number(getContext(), running.size());
        status = null;
        pillFor = null; emptyFor = null; empty2For = null; factFor = null;
        if (noticeCount > 0) badge = Shade.badge(noticeCount, n -> Lang.number(getContext(), n));
        statusLayout();
    }

    /** a new language (or layout direction): the words again, the foot's hints, the nodes (outside onDraw) */
    @Override protected void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        words();
        if (battery >= 0) pct = Lang.percent(getContext(), battery);
        // (a foot of more or fewer lines: the grid's rows in view change, the focus kept in them)
        if (footFit()) focusChanged(false);
        hints();
        a11y();
        invalidate();
    }
    /** a label's descent under its last baseline (sp: Roboto's 0.264 em at 14sp), and the focused plate's room above its icon (dp) */
    static final float LABEL_DESCENT = 3.7f, PLATE_TOP = 10;
    /** the most the large card's name grows with the font (its headline: Android's own scaling grows large type less) */
    static final float HERO_FONT_MAX = 1.35f;

    private int cols() { return Math.max(3, (int) ((getWidth() / d.dp - 2 * SIDE) / 112)); }
    private float cellW() { return (getWidth() - 2 * SIDE * d.dp) / cols(); }
    /** a tab's pill: its glyph, its name and, on Running, the badge with how many */
    private float tabW(int i) {
        float badge = i == RUNNING && runCount != null ? 20 * d.dp + Math.max(22 * d.sp, d.width(runCount, Tokens.LABEL_MEDIUM, d.medium) + 10 * d.dp) : 18 * d.dp;
        return (14 + 20 + 8) * d.dp + d.width(TAB[i], Tokens.LABEL_LARGE, d.medium) + badge;
    }
    private float tabX(int i) {
        float left = (getWidth() - tabW(0) - tabW(1) - 8 * d.dp) / 2f;
        return i == 0 ? left : left + tabW(0) + 8 * d.dp;
    }
    /**
     * How opaque the scrim over the large card's picture is where its name's capitals begin (70dp above the card's
     * foot): Draw.scrim's stops, 0 to 55% of Tokens.ART_SCRIM over the first 45% and on to all of it (the contrast
     * check asks)
     */
    static float nowScrim() {
        float at = 1f - 70f / NOW_H0;
        return Tokens.ART_SCRIM * (0.55f + 0.45f * (at - 0.45f) / 0.55f);
    }
    private float clearW() { return d.width(wCloseAll, Tokens.LABEL_LARGE, d.medium) + 32 * d.dp; }
    /** Close all's pill's top (px): its middle on the middle of "Also running"'s capitals */
    private float clearTop() { return ALSO_BASE * d.dp - 5 * d.sp - CLEAR_H * d.dp / 2; }

    private int count() {
        if (area == STATUS) return sCount;
        if (area == TABS) return 2;
        if (area == SEARCH || area == CLEAR) return 1;
        return tab == APPS ? shown.size() : running.size();
    }

    private void clampFocus() {
        if (tab == RUNNING && area == SEARCH) area = ITEMS;
        if (tab == APPS && area == CLEAR) area = ITEMS;
        if (tab == RUNNING && area == CLEAR && running.isEmpty()) area = TABS;
        if (area == STATUS && sCount == 0) area = TABS;
        if (area == ITEMS && count() == 0) area = tab == APPS ? SEARCH : running.isEmpty() ? TABS : ITEMS;
        if (area == TABS) index = tab;
        index = Math.max(0, Math.min(index, count() - 1));
    }

    private final float[] fr = new float[5];

    /** the focused thing's rectangle (scroll targets applied) and corner radius, into fr */
    private boolean focusRect() {
        float dp = d.dp;
        switch (area) {
            case TABS: {
                float x = tabX(index);
                set(x, TABS_TOP * dp, x + tabW(index), (TABS_TOP + TABS_H) * dp, TABS_H * dp / 2);
                return true;
            }
            case SEARCH:
                set(SIDE * dp, SEARCH_TOP * dp, getWidth() - SIDE * dp, (SEARCH_TOP + SEARCH_H) * dp, SEARCH_H * dp / 2);
                return true;
            case CLEAR: {
                float w = clearW(), x = getWidth() - SIDE * dp - w, y = clearTop();
                set(x, y, x + w, y + CLEAR_H * dp, CLEAR_H * dp / 2);
                return true;
            }
            case STATUS:
                if (index >= sCount) return false;
                set(sL[index], (S_CY - S_SIZE / 2) * dp, sR[index], (S_CY + S_SIZE / 2) * dp, S_SIZE * dp / 2);
                return true;
            default:
                if (count() == 0) return false;
                if (tab == APPS) {
                    int c = index % cols(), r = index / cols();
                    float cx = SIDE * dp + c * cellW() + cellW() / 2, y = GRID_TOP * dp + r * CELL_H * dp - scroll.target;
                    // (a game's cover: a rounded card; an app's icon: a circle)
                    boolean game = index < shown.size() && shown.get(index).game;
                    float hw = (game ? GAME_W : ICON) * dp / 2;
                    set(cx - hw, y, cx + hw, y + ICON * dp, game ? Tokens.CORNER_LARGE * dp : ICON * dp / 2);
                } else if (index == 0) {
                    set(SIDE * dp, NOW_TOP * dp, getWidth() - SIDE * dp, (NOW_TOP + NOW_H) * dp, Tokens.CARD_FOCUSED * dp);
                } else {
                    float x = SIDE * dp + (index - 1) * (RUN_W + 16) * dp - runScroll.target, y = RUN_TOP * dp;
                    set(x, y, x + RUN_W * dp, y + RUN_H * dp, Tokens.CORNER_LARGE * dp);
                }
                return true;
        }
    }

    private void set(float l, float t, float r, float b, float rad) { fr[0] = l; fr[1] = t; fr[2] = r; fr[3] = b; fr[4] = rad; }

    private void focusChanged(boolean animate) {
        clampFocus();
        a11y();
        float dp = d.dp;
        if (area == ITEMS && tab == APPS && count() > 0) {
            float rowTop = (index / cols()) * CELL_H * dp, view = gridView();
            float want = scroll.target;
            if (rowTop - want < 0) want = rowTop;
            if (rowTop + CELL_H * dp - want > view) want = rowTop + CELL_H * dp - view;
            scroll.set(Tokens.SPATIAL_DEFAULT);
            scroll.to(Math.max(0, want));
        }
        if (area == ITEMS && tab == RUNNING && index > 0) {
            lastSmall = index;
            float x = (index - 1) * (RUN_W + 16) * dp, view = getWidth() - 2 * SIDE * dp, want = runScroll.target;
            if (x - want < 0) want = x;
            if (x + RUN_W * dp - want > view) want = x + RUN_W * dp - view;
            runScroll.set(Tokens.SPATIAL_DEFAULT);
            runScroll.to(Math.max(0, want));
        }
        if (focusRect()) {
            if (!ringPlaced || !animate) {
                ringX.snap((fr[0] + fr[2]) / 2); ringY.snap((fr[1] + fr[3]) / 2); ringW.snap(fr[2] - fr[0]); ringH.snap(fr[3] - fr[1]); ringR.snap(fr[4]);
                ringPlaced = true;
            } else {
                ringX.to((fr[0] + fr[2]) / 2); ringY.to((fr[1] + fr[3]) / 2); ringW.to(fr[2] - fr[0]); ringH.to(fr[3] - fr[1]); ringR.to(fr[4]);
            }
            if (area != litArea || index != litIndex || tab != litTab) {
                // the item left shrinks back from where it was, the new one grows (each on its own spring)
                // (each from where it is drawn at the speed it has: a key back to the item still shrinking regrows it
                // from there, never from nothing; one leaving mid-growth goes on a moment before it turns)
                boolean back = area == prevArea && index == prevIndex && tab == prevTab;
                float gv = grow.value, gs = grow.velocity, ov = back ? growOut.value : 0f, os = back ? growOut.velocity : 0f;
                prevArea = litArea; prevIndex = litIndex; prevTab = litTab;
                growOut.snap(gv); growOut.velocity = gs; growOut.to(0);
                grow.snap(ov); grow.velocity = os; grow.to(1);
                press.snap(0);
                litArea = area; litIndex = index; litTab = tab;
            }
            ringAlpha.to(1);
        } else ringAlpha.to(0);
        hints();
        invalidate();
    }

    /** what the buttons do where the focus is, for the foot (and for the checks) */
    private void hints() {
        hintCount = 0;
        pageHint = false;
        if (sheet) { hint(nA, wChoose); hint(nB, wBack); }
        else if (area == STATUS) hint(nA, statusWord());
        else if (tab == APPS) {
            Tile f = focusedItem();
            if (f != null && f.game) hint(nA, wPlay);
            else if (area == ITEMS && !shown.isEmpty()) { hint(nA, wOpen); hint(nX, wPin); }
            // (on an item: START opens its options; Y's search is on the pill's own disc over the grid already)
            if (f != null) hint(nStart, wOptions);
            else if (area == SEARCH) hint(nA, wSearch);
            // (on the search pill A already says it: one hint per action)
            if (area != SEARCH && f == null) hint(nY, wSearch);
            // a grid longer than the screen: L2 and R2 page through it
            pageHint = area == ITEMS && nL2 != null && getWidth() > 0 && rowsPerScreen() < (shown.size() + cols() - 1) / cols();
        } else if (!running.isEmpty()) {
            if (area == ITEMS) { hint(nA, wResume); hint(nX, wClose); }
            else if (area == CLEAR) hint(nA, wCloseAll);
            if (area != CLEAR) hint(nStart, wCloseAll);
        }
        // (where each is drawn: the foot has the lines the most any place needs (footFit), so all of them fit; the last
        // would go only if a place were left out of footFit's, never two drawn over each other)
        if (getWidth() > 0) {
            d.scaleFor(footScale);
            while (flow(hintButton, hintWord, hintCount, pageHint && tab == APPS, nL2, nR2, wPage, selOn(), nSel, hintX, hintL) > footLines) {
                if (pageHint) pageHint = false; else if (hintCount > 1) hintCount--; else break;
            }
            d.scaleBack();
        }
    }

    // ---- the foot's lines -------------------------------------------------------------------------------------------
    // The hints flow from the foot's start, a line after another when the next does not fit (words are never dropped
    // or cut for room), Select's at the end of the last line. Each tab's foot has the lines its place with the most
    // hints asks for (Apps: an app in a long grid, A, X, START, L2 R2 and Select; a game; the pill; Running: a card, A,
    // X, START and Select; both: an item's options), two at most, as far as the screen has room: the Apps grid gives a
    // second line what it takes, the Running tab gives it from its large card and its small cards' pictures down to
    // what their words need (NOW_MIN, THUMB_MIN). Where that room would not hold them at the system's font scale, the
    // foot's words and buttons are drawn at the largest scale that fits (a long language at 2.0, the pseudo-locales).
    // Worked out for the pad's names and a keyboard's when the words, the font, the width or Select's offer change
    // (footFit, never in onDraw): the foot never changes as the focus moves, and springs to its height as the tab or
    // the kind of input changes. The Running tab is laid out for the taller of its two feet: its cards never move.
    /** the gap between two hints on a line (dp) */
    static final float HINT_GAP = 16;
    /** the most lines the foot has */
    static final int FOOT_MAX_LINES = 2;
    /** the large card's least height (dp, at font scale 1, and 24 more at 2: its badge, name and facts) and the small cards' pictures' */
    static final float NOW_MIN = 140, THUMB_MIN = 28;
    // the lines and the scale the foot's words are drawn at, by tab and kind: [tab * 2 + 0] the pad's names, + 1 a keyboard's
    private final int[] footLinesOf = { 1, 1, 1, 1 };
    private final float[] footScaleOf = { 1f, 1f, 1f, 1f };
    /** the foot's height by tab and kind (dp): a keyboard's never under the pad's (fitMode) */
    private final float[] footHOf = { 44, 44, 44, 44 };
    /** the lines and the font scale of the foot now (the tab's, the kind of input in use's: a mouse keeps the pad's) */
    private int footLines = 1;
    private float footScale = 1f;
    /** the foot's height as drawn (dp): the tab's, sprung there as the tab or the kind of input changes */
    private final Spring footH = new Spring(0, Tokens.SPATIAL_DEFAULT);
    /** the Running tab's foot for the kind in use (dp; FOOT: the Apps tab's) */
    private float FOOT_RUN;
    // where each hint is drawn: its x from the foot's start and its line; 0..3 the hints, 4 L2 R2 Page, 5 Select
    private final float[] hintX = new float[6], prevHintX = new float[6];
    private final int[] hintL = new int[6], prevHintL = new int[6];
    private int prevLines;
    private float prevScale = 1f;
    // (footFit's made-up places, kept: nothing allocated as it runs again)
    private final String[] fitButton = new String[4], fitWord = new String[4];
    private final float[] fitX = new float[6];
    private final int[] fitL = new int[6];

    /** the lines the hints need (1 or more), laid out into xs and ls, at Draw's scale now (outside onDraw: it measures) */
    private int flow(String[] button, String[] word, int count, boolean page, String l2, String r2, String pageWord, boolean selOn,
            String sel, float[] xs, int[] ls) {
        float dp = d.dp, avail = getWidth() - 2 * SIDE * dp, gap = HINT_GAP * dp, x = 0;
        int line = 0;
        for (int i = 0; i <= count; i++) {
            int at = i < count ? i : 4;
            if (i == count && (!page || l2 == null)) break;
            float w = i < count ? d.hintWidth(button[i], word[i]) : d.hintWidth(l2, "") + 6 * dp + d.hintWidth(r2, pageWord);
            if (x > 0 && x + w > avail) { line++; x = 0; }
            xs[at] = x;
            ls[at] = line;
            x += w + gap;
        }
        if (selOn && sel != null) {
            float w = d.hintWidth(sel, wGames);
            // (Select's at the line's end, 16 dp at least from the hint before it)
            if (x > 0 && x - gap + 16 * dp + w > avail) line++;
            xs[5] = avail - w;
            ls[5] = line;
        }
        return line + 1;
    }

    /** the lines the tab's place with the most hints needs, with names a, b, x, y, start, l2, r2, select (null: no such key) */
    private int fitPlaces(int t, String a, String b, String x, String y, String start, String l2, String r2, String sel) {
        boolean s = other && sel != null;
        int n, most = 1;
        if (t == APPS) {
            // (an app in a long grid; a game; the search pill)
            n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wOpen; } if (x != null) { fitButton[n] = x; fitWord[n++] = wPin; }
            if (start != null) { fitButton[n] = start; fitWord[n++] = wOptions; }
            most = Math.max(most, flow(fitButton, fitWord, n, true, l2, r2, wPage, s, sel, fitX, fitL));
            n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wPlay; } if (start != null) { fitButton[n] = start; fitWord[n++] = wOptions; }
            most = Math.max(most, flow(fitButton, fitWord, n, true, l2, r2, wPage, s, sel, fitX, fitL));
            n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wSearch; } if (y != null) { fitButton[n] = y; fitWord[n++] = wSearch; }
            most = Math.max(most, flow(fitButton, fitWord, n, false, l2, r2, wPage, s, sel, fitX, fitL));
        } else {
            // (a card; Close all)
            n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wResume; } if (x != null) { fitButton[n] = x; fitWord[n++] = wClose; }
            if (start != null) { fitButton[n] = start; fitWord[n++] = wCloseAll; }
            most = Math.max(most, flow(fitButton, fitWord, n, false, l2, r2, wPage, s, sel, fitX, fitL));
            n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wCloseAll; }
            most = Math.max(most, flow(fitButton, fitWord, n, false, l2, r2, wPage, s, sel, fitX, fitL));
        }
        // (an item's options)
        n = 0; if (a != null) { fitButton[n] = a; fitWord[n++] = wChoose; } if (b != null) { fitButton[n] = b; fitWord[n++] = wBack; }
        most = Math.max(most, flow(fitButton, fitWord, n, false, l2, r2, wPage, s, sel, fitX, fitL));
        // (the status row's buttons, from either tab: what A does on each)
        if (a != null) for (String w : new String[] { wQuick, wNotices, wPrev, wPlayM, wPause, wNext }) {
            fitButton[0] = a; fitWord[0] = w;
            most = Math.max(most, flow(fitButton, fitWord, 1, false, l2, r2, wPage, s, sel, fitX, fitL));
        }
        return most;
    }

    /** the lines and scale for a tab and one set of names (k: 0 the pad's, 1 a keyboard's) */
    private void fitMode(int t, int k, String a, String b, String x, String y, String start, String l2, String r2, String sel) {
        float g = Math.max(0f, Math.min(1f, fs - 1f)), foot1 = 44 + 14 * g;
        // (the room a taller foot may take: the Apps grid's is its own; the Running tab's what its cards can give)
        float room = t == APPS ? Float.MAX_VALUE : (NOW_H0 - 40 * g) - (NOW_MIN + 24 * g) + (76 - 20 * g) - THUMB_MIN;
        float s = fs;
        int lines;
        // (a keyboard's longer names in the pad's foot first, its words down to font scale 0.85 at least: nothing moves
        // as the kind of input changes; only where they do not fit even so is the foot taller for them)
        if (k == 1) {
            float padH = footHOf[t * 2];
            while (true) {
                d.scaleFor(s);
                lines = fitPlaces(t, a, b, x, y, start, l2, r2, sel);
                d.scaleBack();
                if (lines <= FOOT_MAX_LINES && footFor(lines, s) <= padH + 0.01f) {
                    footLinesOf[t * 2 + 1] = lines;
                    footScaleOf[t * 2 + 1] = s;
                    footHOf[t * 2 + 1] = padH;
                    return;
                }
                if (s <= 0.85f) break;
                s = Math.max(0.85f, s - 0.05f);
            }
            s = fs;
        }
        while (true) {
            d.scaleFor(s);
            lines = fitPlaces(t, a, b, x, y, start, l2, r2, sel);
            d.scaleBack();
            if (lines <= FOOT_MAX_LINES && footFor(lines, s) - foot1 <= room || s <= 0.85f) break;
            s = Math.max(0.85f, s - 0.05f);
        }
        footLinesOf[t * 2 + k] = Math.min(lines, FOOT_MAX_LINES);
        footScaleOf[t * 2 + k] = s;
        footHOf[t * 2 + k] = Math.max(footFor(footLinesOf[t * 2 + k], s), k == 1 ? footHOf[t * 2] : 0f);
    }

    /** the foot's height for lines of hints at a scale (dp) */
    private static float footFor(int lines, float scale) {
        return 44 + 14 * Math.max(0f, Math.min(1f, scale - 1f)) + (lines - 1) * (24 * scale + 8);
    }

    /**
     * The foot's lines and scale for these words, this font, this width and Select's offer, with the pad's names and a
     * keyboard's (outside onDraw); FOOT follows, the grid's rows follow it and the Running tab is laid out for the
     * taller (metrics()).
     */
    private boolean footFit() {
        if (getWidth() == 0 || bA == null) return false;
        for (int t = APPS; t <= RUNNING; t++) {
            fitMode(t, 0, bA, bB, bX, bY, bStart, bL2, bR2, bSelect);
            fitMode(t, 1, keyOf(Input.KEYCODE_BUTTON_A), keyOf(Input.KEYCODE_BUTTON_B), keyOf(Input.KEYCODE_BUTTON_X),
                    keyOf(Input.KEYCODE_BUTTON_Y), keyOf(Input.KEYCODE_BUTTON_START), keyOf(Input.KEYCODE_BUTTON_L2),
                    keyOf(Input.KEYCODE_BUTTON_R2), keyOf(Input.KEYCODE_BUTTON_SELECT));
        }
        return footMode(true);
    }

    /** the foot of the tab and the kind of input in use (snap: at once, else sprung); true: the Apps grid's changed */
    private boolean footMode(boolean snap) {
        int k = tab * 2 + (hintMode == MODE_KEYS ? 1 : 0);
        footLines = footLinesOf[k];
        footScale = footScaleOf[k];
        float was = FOOT;
        metrics();
        float h = tab == APPS ? FOOT : FOOT_RUN;
        if (snap || footH.value == 0) footH.snap(h); else footH.to(h);
        // (an open sheet fitted again over the foot as it is now: sheetRows)
        if (sheet) sheetRows();
        return FOOT != was;
    }
    /** the lines the foot has, and the font scale its words are drawn at (the checks ask) */
    int footLines() { return footLines; }
    float footScale() { return footScale; }

    /** a hint, unless the kind of input in use has no key for it (null: a mouse, a keyboard without the key) */
    private void hint(String button, String word) { if (button != null) { hintButton[hintCount] = button; hintWord[hintCount++] = word; } }

    // ---- every kind of input (Input: docs/gaming-lineage/launcher.md, Input) -----------------------------------------
    // The hints name the keys of what is in use: the pad's buttons (the pad, touch), a keyboard's keys (Input.keyFor:
    // Enter, Esc, Menu, PgUp...; none where the keyboard has nothing), or nothing while a mouse is used (Android's and
    // Steam's way). A change of kind crossfades the foot (the line before fades out where it was while the new one fades
    // in; no line moves) and fades the pad's glyphs elsewhere (L1 and R1 by the tabs, Y on the search pill, A on Resume).
    static final int MODE_PAD = 0, MODE_KEYS = 1, MODE_NONE = 2;
    private int hintMode = MODE_PAD, kindSeen = -1;
    /** the names the hints use now (null: none in this mode) */
    private String nA, nB, nX, nY, nStart, nL2, nR2, nSel;
    // the foot as it was before the kind changed, fading out (footIn: 0 to 1, the new one's share)
    private final String[] prevButton = new String[4], prevWord = new String[4];
    private int prevCount;
    private boolean prevPage, prevSelOn;
    private String prevL2, prevR2, prevPageWord, prevSel, prevPrimary;
    private final Spring footIn = new Spring(1, Tokens.EFFECTS_DEFAULT), padGlyphs = new Spring(1, Tokens.EFFECTS_DEFAULT);
    /** the keyboard's keys' names (strings.xml key_*), by Input.K_* */
    private final String[] keyName = new String[12];

    /** the kind of input in use now, as the hints follow it (MODE_*; the checks ask) */
    int hintMode() { return hintMode; }
    /** how far the foot has crossfaded to the new kind's hints, and how strong the pad's glyphs are (0..1; the checks ask) */
    float footShown() { return footIn.value; }
    float padGlyphsShown() { return padGlyphs.value; }

    private static int modeOf(int kind) { return kind == Input.KEYS ? MODE_KEYS : kind == Input.MOUSE ? MODE_NONE : MODE_PAD; }

    /** the names for the mode (words(), and when the kind changes) */
    private void modeNames() {
        if (hintMode == MODE_PAD) { nA = bA; nB = bB; nX = bX; nY = bY; nStart = bStart; nL2 = bL2; nR2 = bR2; nSel = bSelect; return; }
        if (hintMode == MODE_NONE) { nA = nB = nX = nY = nStart = nL2 = nR2 = nSel = null; return; }
        nA = keyOf(Input.KEYCODE_BUTTON_A); nB = keyOf(Input.KEYCODE_BUTTON_B); nX = keyOf(Input.KEYCODE_BUTTON_X);
        nY = keyOf(Input.KEYCODE_BUTTON_Y); nStart = keyOf(Input.KEYCODE_BUTTON_START); nL2 = keyOf(Input.KEYCODE_BUTTON_L2);
        nR2 = keyOf(Input.KEYCODE_BUTTON_R2); nSel = keyOf(Input.KEYCODE_BUTTON_SELECT);
        if (nL2 == null || nR2 == null) nL2 = nR2 = null;
    }
    private String keyOf(int padCode) { int k = Input.keyFor(padCode); return k == Input.K_NONE ? null : keyName[k]; }

    /**
     * Input.kind may have changed (a key, a touch, the pointer, the wheel; on any screen of the launcher): the hints
     * follow it, crossfading. Called from the input handlers, never while drawing.
     */
    void kindCheck() {
        if (kindSeen == Input.changes) return;
        kindSeen = Input.changes;
        int m = modeOf(Input.kind);
        if (m == hintMode) return;
        // (the line as drawn now goes on fading out from where it is: a second change mid-fade starts from it)
        System.arraycopy(hintButton, 0, prevButton, 0, hintCount);
        System.arraycopy(hintWord, 0, prevWord, 0, hintCount);
        prevCount = hintCount; prevPage = pageHint; prevL2 = nL2; prevR2 = nR2; prevPageWord = wPage;
        prevSelOn = selOn(); prevSel = nSel; prevPrimary = nA;
        System.arraycopy(hintX, 0, prevHintX, 0, 6);
        System.arraycopy(hintL, 0, prevHintL, 0, 6);
        prevLines = footLines; prevScale = footScale;
        hintMode = m;
        modeNames();
        footIn.snap(0);
        footIn.to(1);
        padGlyphs.to(m == MODE_PAD ? 1f : 0f);
        // (a keyboard's names may need another line, or a smaller scale: the foot springs to its height)
        if (footMode(false)) focusChanged(true);
        hints();
        nodes.changed();
        invalidate();
    }

    /** Select's hint is shown (offered, and the mode has a key for it) */
    private boolean selOn() { return other && nSel != null; }

    /** the grid's height that is fully in view: under the search pill, above the foot's fade (a cell is kept in it) */
    private float gridView() { return getHeight() - (GRID_TOP + FOOT + FADE) * d.dp; }
    /** the grid's fades at its ends (dp): it scrolls under the search pill and the foot's hints */
    private static final float FADE = 24;

    private boolean pageHint;

    /** the grid's rows a screen holds (a page: what L2 and R2 move by, in rows) */
    private int rowsPerScreen() { return Math.max(1, (int) ((getHeight() - (GRID_TOP + FOOT) * d.dp) / (CELL_H * d.dp))); }

    /**
     * where the search field goes over the pill (px: its top, its height, its left, its right margin): the words
     * between the glyph and Y's disc, as tall as the pill is at this font scale (BottomActivity's EditText)
     */
    float searchTop() { return SEARCH_TOP * d.dp; }
    float searchHeight() { return SEARCH_H * d.dp; }
    float searchLeft() { return (SIDE + 56) * d.dp; }
    float searchRightMargin() { return (SIDE + 16) * d.dp + 24 * d.sp; }

    // ---- what the checks ask (tests/preview) -------------------------------------------------------------------------
    /** the small cards' foot and the hints' line's top (px): the one above the other at every font scale */
    float runBottom() { return (RUN_TOP + RUN_H) * d.dp; }
    float footTop() { return getHeight() - footH.value * d.dp; }
    /** an app's cell height and its label's second line's baseline under the cell's top (px) */
    float cellHeight() { return CELL_H * d.dp; }
    float labelBaseline2() { return ICON * d.dp + 8 * d.dp + 32 * d.sp; }
    /** the focused cell's plate, above its icon's top and below it (px) */
    float plateAbove() { return PLATE_TOP * d.dp; }
    float plateBelow() { return (CELL_H - PLATE_TOP) * d.dp; }
    /** the foot's words, as "A Resume, X Close, START Close all, SELECT Games" */
    String hintLine() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < hintCount; i++) b.append(hintButton[i]).append(' ').append(hintWord[i]).append(", ");
        if (pageHint) b.append(nL2).append(' ').append(nR2).append(' ').append(wPage).append(", ");
        if (!selOn()) { if (b.length() > 1) b.setLength(b.length() - 2); return b.toString(); }
        return b.append(nSel).append(' ').append(wGames).toString();
    }
    /** the shown items' titles, in order (the search's results) */
    String shownLine() {
        StringBuilder b = new StringBuilder();
        for (Tile t : shown) b.append(b.length() > 0 ? ", " : "").append(t.game ? "game " : "").append(t.title);	// (not shown: the checks')
        return b.toString();
    }
    /** the focused thing: "tabs", "search", "clear", or the item's index */
    String focus() { return area == TABS ? "tabs" : area == SEARCH ? "search" : area == CLEAR ? "clear" : area == STATUS ? "status " + index : String.valueOf(index); }	// (not shown: the checks')

    /** the entrance (the first appearance after the process starts): black until enterPlay() (TopView's) */
    public void enterWait() { in.await(); invalidate(); }

    /** the content first (search, then the grid row by row and icon by icon, or the cards), the tabs and status last */
    public void enterPlay() { in.play(ENTER_CHROME + ENTER_SETTLE); invalidate(); }

    // the entrance's timing (s) and rises (dp), as TopView's
    private static final float ENTER_SEARCH = 0.08f, ENTER_ITEMS = 0.14f, ENTER_ROW_STEP = 0.06f, ENTER_ITEM_STEP = 0.03f,
            ENTER_CHROME = 0.42f, ENTER_SETTLE = 0.45f, ENTER_RISE = 24, ENTER_CHROME_RISE = 8;

    /** the focused item squeezes (press to 1; onDraw sends it back once it is nearly there) */
    private void squeeze() { press.to(1); invalidate(); }

    private float pressScale() { return 1f - (1f - Tokens.PRESS_SCALE) * press.value; }

    // ---- an item's options ------------------------------------------------------------------------------------------

    /** whether the options sheet is open (the checks ask), and the row the pad is on */
    boolean sheetOpen() { return sheet; }
    int sheetRow() { return sheetSel; }
    /** the rows as said ("Open, Pin to dock, Open at startup: on, App info"; the checks ask) */
    String sheetLine() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < sheetCount; i++) {
            b.append(i > 0 ? ", " : "").append(sheetWord[i]);
            if (sheetKind[i] == O_AUTO) b.append(autoOn ? ": on" : ": off");	// (not shown: the checks')
        }
        return b.toString();
    }
    /** row i's middle on the screen (px; the checks tap it) */
    float sheetRowCentre(int i) { return sheetRowTop(sheetTop(), i) + sheetRowH(i) / 2; }
    /** the switch's thumb as drawn (0 off .. 1 on; the checks ask) */
    float autoThumb() { return autoPos.value; }

    /** the options of the item i of the Apps tab (an app, or a game the search found) */
    void openSheet(int i) {
        if (tab != APPS || i < 0 || i >= shown.size()) return;
        if (area != ITEMS || index != i) { area = ITEMS; index = i; focusChanged(true); }
        sheetItem = shown.get(i);
        sheet = true;
        autoOn = listener != null && listener.startsAtBoot(sheetItem);
        autoPos.snap(autoOn ? 1f : 0f);
        sheetRows();
        sheetSel = 0;
        sheetSelY.snap(0);
        sheetIn.to(1);
        sheetUp.to(1);
        hints();
        a11y();
        invalidate();
    }

    void closeSheet() {
        if (!sheet) return;
        sheet = false;
        sheetIn.to(0);
        sheetUp.to(0);
        hints();
        a11y();
        invalidate();
    }

    /** the sheet's rows and words for its item, made when it opens or the language changes (never while drawing) */
    private void sheetRows() {
        Tile t = sheetItem;
        sheetCount = 0;
        if (t.game) { sheetRow(O_OPEN, wPlay); sheetRow(O_AUTO, wAuto); }
        else {
            sheetRow(O_OPEN, wOpen);
            sheetRow(O_PIN, listener != null && listener.pinned(t) ? wUnpin : wPin);
            sheetRow(O_AUTO, wAuto);
            sheetRow(O_INFO, wInfo);
        }
        // (last: A on the first row still opens the app, as outside safe mode; never a restart by habit)
        if (safe) sheetRow(O_SAFE, wRestart);
        sheetSel = Math.max(0, Math.min(sheetSel, sheetCount - 1));
        if (getWidth() == 0) return;
        float dp = d.dp, room = sheetW() - 48 * dp;
        d.text.setTypeface(d.medium);
        d.text.setTextSize(d.px(Tokens.TITLE_LARGE));
        sheetTitle = d.cut(t.title, room);
        d.text.setTypeface(d.regular);
        d.text.setTextSize(d.px(Tokens.BODY_MEDIUM));
        d.split(wAutoMore, room - (52 + 24 + 16) * dp, autoMore);
        // (a large font, a long language: the rows' room around their words given back, a tenth at a time, until the
        // sheet fits between the screen's top and the foot; the words themselves never smaller)
        float fits = getHeight() - footH.target * dp - 16 * dp;
        for (sheetSq = 0f; sheetSq < 1f && sheetH() > fits; ) sheetSq = Math.min(1f, sheetSq + 0.1f);
    }
    /** how much of the rows' room around their words the sheet gives back to fit the screen (0: none, 1: all it can) */
    private float sheetSq;

    private void sheetRow(int kind, String word) { sheetKind[sheetCount] = kind; sheetWord[sheetCount++] = word; }

    /** what A (Enter, a tap, TalkBack's click) does on row i */
    private void sheetPress(int i) {
        if (i < 0 || i >= sheetCount) return;
        sheetSel = i;
        sheetSelY.to(i);
        Tile t = sheetItem;
        switch (sheetKind[i]) {
            case O_OPEN:
                closeSheet();
                if (listener != null) { if (t.game) listener.openGame(t); else listener.openApp(t); }
                break;
            case O_PIN:
                closeSheet();
                if (listener != null) listener.pin(t);
                break;
            case O_SAFE:
                closeSheet();
                if (listener != null) listener.restartNormally();
                break;
            case O_AUTO:
                // (the sheet stays: the switch slides, TalkBack hears the new state)
                if (listener != null) { listener.startAtBoot(t); autoOn = listener.startsAtBoot(t); }
                autoPos.to(autoOn ? 1f : 0f);
                nodes.changed();
                break;
            default:
                closeSheet();
                if (listener != null) listener.info(t);
        }
        invalidate();
    }

    /** a key while the sheet is open: up and down along it, A picks, B (Back, Esc, START, the menu key) closes it */
    private boolean sheetKey(int code) {
        touchHid = false;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: if (sheetSel > 0) sheetSel--; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (sheetSel < sheetCount - 1) sheetSel++; break;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: case KEY_SPACE:
            case KEY_NUMPAD_ENTER:
                sheetPress(sheetSel);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE: case KEY_START: case KEY_MENU:
                closeSheet();
                return true;
            default: return true;	// (the screen under it takes no key while it is open)
        }
        sheetSelY.to(sheetSel);
        a11y();
        invalidate();
        return true;
    }

    // the sheet's size (px), growing with the font: its heading, its rows (Open at startup: two lines more), its foot
    private float sheetW() { return Math.min(getWidth() - 2 * SIDE * d.dp, 560 * d.dp); }
    private float sheetHead() { return (24 + 20 - 16 * sheetSq) * d.dp + 1.25f * d.px(Tokens.TITLE_LARGE); }
    private float sheetRowH(int i) {
        float one = Math.max((56 - 8 * sheetSq) * d.dp, (2.4f - 0.8f * sheetSq) * d.px(Tokens.TITLE_MEDIUM));
        if (sheetKind[i] != O_AUTO) return one;
        return Math.max(one, (24 - 12 * sheetSq) * d.dp + 1.3f * d.px(Tokens.TITLE_MEDIUM) + (autoMore[1] != null ? 2 : 1) * 1.45f * d.px(Tokens.BODY_MEDIUM));
    }
    private float sheetH() {
        float h = sheetHead() + 16 * d.dp;
        for (int i = 0; i < sheetCount; i++) h += sheetRowH(i);
        return h;
    }
    /** the sheet's top as drawn (px): at rest its foot 8 dp over the hints' line, out of sight below the screen shut */
    private float sheetTop() {
        float h = sheetH(), rest = footTop() - 8 * d.dp - h;
        return rest + (1f - sheetUp.value) * (getHeight() - rest);
    }
    /** row i's top (px) in a sheet whose top is top; i may be between rows (the plate gliding) */
    private float sheetRowTop(float top, float i) {
        float y = top + sheetHead();
        int k = 0;
        for (; k < sheetCount - 1 && k + 1 <= i; k++) y += sheetRowH(k);
        return y + (i - k) * sheetRowH(Math.min(k, sheetCount - 1));
    }
    /** the row at x, y (layout px), -1 inside the sheet but on no row, -2 outside it */
    private int sheetAt(float x, float y) {
        float W = getWidth(), sw = sheetW(), l = (W - sw) / 2, top = sheetTop();
        if (x < l || x > l + sw || y < top || y > top + sheetH()) return -2;
        for (int i = 0; i < sheetCount; i++) {
            float rt = sheetRowTop(top, i);
            if (y >= rt && y < rt + sheetRowH(i)) return i;
        }
        return -1;
    }

    private void drawSheet(Canvas c) {
        float a = sheetIn.value;
        if (a <= 0.004f || sheetItem == null) return;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), sw = sheetW(), l = (W - sw) / 2, foot = footTop(), top = sheetTop(), h = sheetH();
        sheetDrawnT = top; sheetDrawnB = top + h;
        d.fade = 1f;
        // (the scrim over what is under it, not over the foot: its line says what the keys do in the sheet)
        d.fill.setColor(Draw.withAlpha(t.scrim, 0.5f * a));
        c.drawRect(-W, 0, 2 * W, foot, d.fill);
        d.fade = a;
        d.lift(c, l, top, l + sw, top + h, Tokens.CONTAINER * dp, 1f);
        d.round(c, l, top, l + sw, top + h, Tokens.CONTAINER * dp, t.surfaceContainer);
        d.label(c, sheetTitle, l + 24 * dp, top + (24 - 8 * sheetSq) * dp + d.px(Tokens.TITLE_LARGE), Tokens.TITLE_LARGE, d.medium, t.onSurface);
        // the chosen row's plate, gliding between rows (and the pad's ring on it, not after a touch)
        float sel = Math.max(0f, Math.min(sheetCount - 1, sheetSelY.value)), pt = sheetRowTop(top, sel);
        int k = Math.min((int) sel, sheetCount - 1);
        float ph = sheetRowH(k) + (sel - k) * (sheetRowH(Math.min(k + 1, sheetCount - 1)) - sheetRowH(k));
        float pl = l + 12 * dp, pr = l + sw - 12 * dp, rad = Tokens.CORNER_LARGE * dp;
        d.round(c, pl, pt + 2 * dp, pr, pt + ph - 2 * dp, rad, t.secondaryContainer);
        if (!touchHid) d.focusRing(c, pl, pt + 2 * dp, pr, pt + ph - 2 * dp, rad, a);
        for (int hk = 0; hk < 2; hk++) {
            int ar = hk == 0 ? hovArea : pvArea, i = hk == 0 ? hovIndex : pvIndex;
            float al = hk == 0 ? hoverIn.value : hoverOut.value;
            if (ar != -2 || i >= sheetCount || al <= 0.004f) continue;
            float rt = sheetRowTop(top, i);
            d.fade = a * al;
            d.round(c, pl, rt + 2 * dp, pr, rt + sheetRowH(i) - 2 * dp, rad, Draw.withAlpha(t.onSurface, HOVER));
        }
        d.fade = a;
        for (int i = 0; i < sheetCount; i++) {
            float rt = sheetRowTop(top, i), rh = sheetRowH(i), on = Math.max(0f, 1f - Math.abs(sheetSelY.value - i));
            int ink = Draw.mix(t.onSurface, t.onSecondaryContainer, on);
            if (sheetKind[i] != O_AUTO) {
                d.label(c, sheetWord[i], l + 32 * dp, rt + rh / 2 + 0.34f * d.px(Tokens.TITLE_MEDIUM), Tokens.TITLE_MEDIUM, d.medium, ink);
                continue;
            }
            float base = rt + (12 - 6 * sheetSq) * dp + d.px(Tokens.TITLE_MEDIUM);
            d.label(c, sheetWord[i], l + 32 * dp, base, Tokens.TITLE_MEDIUM, d.medium, ink);
            int ink2 = Draw.mix(t.onSurfaceVariant, t.onSecondaryContainer, on);
            for (int j = 0; j < 2 && autoMore[j] != null; j++)
                d.label(c, autoMore[j], l + 32 * dp, base + (j + 1) * 1.45f * d.px(Tokens.BODY_MEDIUM), Tokens.BODY_MEDIUM, d.regular, ink2);
            // the switch: its track filled with the primary colour as the thumb slides over and grows
            float p = autoPos.value, tr = l + sw - 28 * dp, tl = tr - 52 * dp, cy = rt + rh / 2;
            float q = Math.max(0f, Math.min(1f, p));
            d.round(c, tl, cy - 16 * dp, tr, cy + 16 * dp, Tokens.PILL, Draw.mix(t.surfaceContainerHighest, t.primary, q));
            if (q < 1f) d.outline(c, tl, cy - 16 * dp, tr, cy + 16 * dp, 16 * dp, 2 * dp, Draw.withAlpha(t.outline, 1f - q));
            d.fill.setColor(d.f(Draw.mix(t.outline, t.onPrimary, q)));
            c.drawCircle(tl + 16 * dp + p * 20 * dp, cy, (8 + 4 * q) * dp, d.fill);
        }
        d.fade = 1f;
    }

    // ---- input -------------------------------------------------------------------------------------------------
    /** Start and the menu key (no constant for them in every SDK the sources build against) */
    private static final int KEY_START = 108, KEY_MENU = 82, KEY_L2 = 104, KEY_R2 = 105, KEY_SPACE = 62, KEY_NUMPAD_ENTER = 160, KEY_F = 34,
            KEY_THUMBL = 106, KEY_THUMBR = 107;

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        int meta = e == null ? 0 : e.getMetaState(), mods = meta & (Input.META_CTRL_ON | Input.META_ALT_ON | Input.META_META_ON);
        kindCheck();
        // a keyboard: a letter or a digit opens the search with it (the field then has the keys); Ctrl+F opens it too
        if (e != null && !sheet && (e.getSource() & Input.SOURCE_GAMEPAD) != Input.SOURCE_GAMEPAD && Input.typed(e.getUnicodeChar(), meta) != 0) {
            if (tab != APPS) setTab(APPS);
            if (listener != null) listener.typed((char) e.getUnicodeChar());
            return true;
        }
        if (code == KEY_F && mods == Input.META_CTRL_ON) code = KeyEvent.KEYCODE_BUTTON_Y;
        // Tab and Shift+Tab: the next and the one before in reading order (through the rows); Home and End: the first
        // and the last; the rest of a keyboard's keys as the pad's (Input.pad: Space A, Esc B, PgUp/PgDn L2/R2, ...)
        if (code == Input.KEYCODE_TAB && mods == 0 && !sheet) { step((meta & Input.META_SHIFT_ON) != 0 ? -1 : 1); return true; }
        if ((code == Input.KEYCODE_MOVE_HOME || code == Input.KEYCODE_MOVE_END) && (mods & ~Input.META_CTRL_ON) == 0 && !sheet) {
            ends(code == Input.KEYCODE_MOVE_END);
            return true;
        }
        if (e != null) code = Input.pad(code, meta, rtl);
        // (an analog trigger's controller that sends L2 and R2 as keys too: its axis left alone from now on)
        if (e != null && (code == KEY_L2 || code == KEY_R2)) (code == KEY_L2 ? trigL : trigR).keyed(e.getDeviceId());
        code = side(code);
        if (sheet) return sheetKey(code);
        touchHid = false;
        ringRides = false;	// (a key moves the focus: the ring glides to what it goes to)
        ringOffNext = true;
        if (handStage == 1) { handStage = 2; ringHand.to(1); }
        int cols = tab == APPS && area == ITEMS ? cols() : 1;
        boolean run = tab == RUNNING && area == ITEMS;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (area == STATUS) { if (index > 0) { index--; sLast = sKind[index]; focusChanged(true); } }
                else if (area == TABS && index > 0) setTab(0, true);
                else if (run) { if (index > 1) { index--; focusChanged(true); } }
                else if (area == ITEMS && index % cols > 0) { index--; focusChanged(true); }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (area == STATUS) { if (index + 1 < sCount) { index++; sLast = sKind[index]; focusChanged(true); } }
                else if (area == TABS && index < 1) setTab(1, true);
                else if (run) { if (index > 0 && index + 1 < count()) { index++; focusChanged(true); } }
                else if (area == ITEMS && index + 1 < count() && (index + 1) % cols != 0) { index++; focusChanged(true); }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                // (Running: from a small card to the large one, from the large one to the tabs)
                if (run && index > 0) index = 0;
                else if (area == ITEMS && tab == APPS && index >= cols) index -= cols;
                else if (area == ITEMS) area = tab == APPS ? SEARCH : TABS;
                else if (area == SEARCH) area = TABS;
                else if (area == TABS && sCount > 0) { area = STATUS; int k = statusOf(sLast); index = k >= 0 ? k : sCount - 1; }
                else if (area == CLEAR) { area = running.isEmpty() ? TABS : ITEMS; index = running.size() > 1 ? lastSmall : 0; }
                focusChanged(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (area == STATUS) { area = TABS; index = tab; }
                else if (area == TABS) { area = tab == APPS ? SEARCH : running.isEmpty() ? TABS : ITEMS; index = 0; }
                else if (area == SEARCH) { area = ITEMS; index = 0; }
                else if (area == ITEMS && tab == APPS && index + cols < count()) index += cols;
                else if (area == ITEMS && tab == APPS && index / cols < (count() - 1) / cols) index = count() - 1;
                else if (run && index == 0 && running.size() > 1) index = Math.min(lastSmall, running.size() - 1);
                else if (run) area = CLEAR;
                focusChanged(true);
                return true;
            // L2 and R2: the Apps grid a screenful up or down (the same column, stopping at the ends)
            case KEY_L2: case KEY_R2:
                if (tab == APPS && area == ITEMS && count() > 0) {
                    int by = rowsPerScreen() * cols, to = index + (code == KEY_R2 ? by : -by);
                    if (to < 0) to = index % cols;
                    if (to > count() - 1) to = count() - 1;
                    if (to != index) { index = to; focusChanged(true); }
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1: setTab(APPS); return true;
            // (the sticks' clicks: the notifications and the quick settings from anywhere on the screen)
            case KEY_THUMBL: if (bellOn && listener != null) { sLast = S_BELL; listener.notices(); } return true;
            case KEY_THUMBR: if (listener != null) { sLast = S_QUICK; listener.quick(); } return true;
            case KeyEvent.KEYCODE_BUTTON_R1: setTab(RUNNING); return true;
            case KeyEvent.KEYCODE_BUTTON_Y: if (tab == APPS && listener != null) listener.search(); return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (tab == RUNNING && area == ITEMS && index < running.size() && listener != null) listener.close(running.get(index));
                if (tab == APPS && area == ITEMS && index < shown.size() && !shown.get(index).game && listener != null) listener.pin(shown.get(index));
                return true;
            case KEY_START: case KEY_MENU:
                if (tab == RUNNING && !running.isEmpty() && listener != null) listener.closeAll();
                // (on an app or a game the search found: its options, as a long press)
                if (tab == APPS && area == ITEMS && index < shown.size()) openSheet(index);
                return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER:
                press();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    /** the focus on the search's first result (down from the open field: BottomActivity) */
    void toResults() {
        if (tab != APPS || shown.isEmpty()) return;
        touchHid = false;
        area = ITEMS;
        index = 0;
        focusChanged(true);
    }

    /** Tab (dir 1) and Shift+Tab (-1): the next thing in reading order, through the grid's rows and the cards */
    private void step(int dir) {
        touchHid = false;
        ringRides = false;
        ringOffNext = true;
        int n = tab == APPS ? shown.size() : running.size();
        if (area == ITEMS) {
            int to = index + dir;
            if (to >= 0 && to < n) index = to;
            else if (to < 0) { area = tab == APPS ? SEARCH : TABS; index = 0; }
            else if (tab == RUNNING) area = CLEAR;
        } else if (area == STATUS) {
            if (dir < 0 && index > 0) index--;
            else if (dir > 0 && index + 1 < sCount) index++;
            else if (dir > 0) { area = TABS; index = tab; }
        } else if (area == TABS) {
            if (dir > 0) { if (tab == APPS) area = SEARCH; else if (n > 0) { area = ITEMS; index = 0; } }
            else if (sCount > 0) { area = STATUS; index = sCount - 1; }
        } else if (area == SEARCH) {
            if (dir > 0 && n > 0) { area = ITEMS; index = 0; } else if (dir < 0) area = TABS;
        } else if (area == CLEAR && dir < 0) { area = ITEMS; index = n - 1; }
        focusChanged(true);
    }

    /** Home and End: the first and the last item of the tab */
    private void ends(boolean last) {
        touchHid = false;
        int n = tab == APPS ? shown.size() : running.size();
        if (n == 0) return;
        area = ITEMS;
        index = last ? n - 1 : 0;
        focusChanged(true);
    }

    private void press() {
        if (area == ITEMS && index < count()) squeeze();
        if (listener == null) return;
        if (area == STATUS) statusPress(index);
        else if (area == TABS) setTab(index);
        else if (area == SEARCH) listener.search();
        else if (area == CLEAR) listener.closeAll();
        else if (tab == APPS && index < shown.size()) {
            Tile t = shown.get(index);
            if (t.game) listener.openGame(t); else listener.openApp(t);
        }
        else if (tab == RUNNING && index < running.size()) listener.resume(running.get(index));
    }

    private float downX, downY;
    private long downAt;
    /** a touch held this long on an app is a long press (ViewConfiguration's default long-press timeout) */
    static final long LONG_PRESS_NS = 400_000_000L;
    // a drag: the list follows the finger (from dragFrom, its scroll when the drag began past the slop), past its ends
    // with resistance; let go, it carries the finger's speed (flingV, px/s, smoothed) on its spring
    private boolean dragging;
    private float dragFrom, dragAt, flingV;
    private long moveAt;
    static final float SLOP = 16, OVER = 0.35f, FLING_S = 0.22f;
    static final float[] FLING = { 1f, Tokens.SPATIAL_DEFAULT[1] };

    /** the farthest the Apps grid and the Running cards scroll (px) */
    private float maxScroll() {
        int rows = (shown.size() + cols() - 1) / cols();
        return Math.max(0, rows * CELL_H * d.dp - gridView());
    }
    private float maxRunScroll() {
        float dp = d.dp;
        return Math.max(0, (running.size() - 1) * (RUN_W + 16) * dp - 16 * dp - (getWidth() - 2 * SIDE * dp));
    }
    /** a scroll the finger asks for, past an end only with resistance */
    private static float resist(float want, float max) {
        return want < 0 ? want * OVER : want > max ? max + (want - max) * OVER : want;
    }

    /** the Apps grid's item at x, y (layout px), or -1 */
    private int itemAt(float x, float y) {
        float dp = d.dp;
        if (tab != APPS || y < GRID_TOP * dp || y > gridBottom() + FADE * dp) return -1;
        int c = (int) Math.floor((x - SIDE * dp) / cellW()), r = (int) Math.floor((y - GRID_TOP * dp + scroll.value) / (CELL_H * dp));
        int i = r * cols() + c;
        return c >= 0 && c < cols() && r >= 0 && i < shown.size() ? i : -1;
    }

    // a long press: the options of what the finger is on (longDone: they opened, the lift does nothing more)
    private boolean longDone;
    private final Runnable longPress = () -> {
        int i = dragging ? -1 : itemAt(downX, downY);
        if (i < 0) return;
        longDone = true;
        touchHid = true;
        openSheet(i);
    };

    /** a touch while the options are open: a row picked on the lift, outside the sheet it closes */
    private boolean sheetTouch(MotionEvent e, int action) {
        // (the finger that held an item open its options: its lift is not a tap on the sheet risen under it)
        if (longDone) { if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) longDone = false; return true; }
        if (action == MotionEvent.ACTION_DOWN) { downX = ex(e); downY = e.getY(); return true; }
        if (action != MotionEvent.ACTION_UP) return true;
        touchHid = true;
        float x = ex(e), y = e.getY();
        // (a lift far from where it went down is a drag, not a tap: nothing)
        if (Math.abs(x - downX) > SLOP * d.dp || Math.abs(y - downY) > SLOP * d.dp) return true;
        int row = sheetAt(x, y);
        if (row == -2) closeSheet();
        else if (row >= 0) sheetPress(row);
        invalidate();
        return true;
    }

    private boolean rightHeld;

    /** a right click at x, y (layout px): an app's or a game's options; on the open sheet, outside it closes it */
    private void secondary(float x, float y) {
        touchHid = true;
        if (sheet) { if (sheetAt(x, y) == -2) closeSheet(); return; }
        int i = itemAt(x, y);
        if (i >= 0) openSheet(i);
    }

    // ---- a mouse's or a trackpad's pointer: hover, its shape, the wheel; a controller's analog triggers ---------------
    // The thing under the pointer gets a state layer (onSurface at 8%, M3's hover), fading in on it as the one it left
    // fades out (effects springs); it is not the pad's focus, which a click moves no more than a tap does.
    private int hovArea = -1, hovIndex, pvArea = -1, pvIndex;
    private final Spring hoverIn = new Spring(0, Tokens.EFFECTS_FAST), hoverOut = new Spring(0, Tokens.EFFECTS_FAST);
    private int hitArea, hitIndex;
    /** a wheel's notch scrolls this far (dp: Android's scaled scroll factor), a trackpad's fraction of one as much less */
    static final float WHEEL_DP = 64;
    private final Input.Trigger trigL = new Input.Trigger(KEY_L2), trigR = new Input.Trigger(KEY_R2);
    private final Input.Wheel sheetWheel = new Input.Wheel();

    /** what is at x, y (layout px) for the pointer: hitArea (TABS, SEARCH, ITEMS, CLEAR; -1 nothing, -2 a sheet's row) */
    private void hit(float x, float y) {
        float dp = d.dp;
        hitArea = -1;
        if (sheet) { int r = sheetAt(x, y); if (r >= 0) { hitArea = -2; hitIndex = r; } return; }
        int si = statusAt(x, y);
        if (si >= 0) { hitArea = STATUS; hitIndex = si; return; }
        float tabPad = Math.max(0f, (48 - TABS_H) / 2) * dp;
        if (y >= TABS_TOP * dp - tabPad && y <= (TABS_TOP + TABS_H) * dp + tabPad) {
            for (int k = 0; k < 2; k++) if (x >= tabX(k) && x < tabX(k) + tabW(k)) { hitArea = TABS; hitIndex = k; }
            return;
        }
        if (tab == APPS) {
            if (y >= SEARCH_TOP * dp && y <= (SEARCH_TOP + SEARCH_H) * dp && x >= SIDE * dp && x <= getWidth() - SIDE * dp) { hitArea = SEARCH; hitIndex = 0; return; }
            int i = y <= gridBottom() ? itemAt(x, y) : -1;
            if (i >= 0) { hitArea = ITEMS; hitIndex = i; }
            return;
        }
        if (running.isEmpty()) return;
        if (y >= NOW_TOP * dp && y <= (NOW_TOP + NOW_H) * dp && x >= SIDE * dp && x <= getWidth() - SIDE * dp) { hitArea = ITEMS; hitIndex = 0; return; }
        if (y >= RUN_TOP * dp && y <= (RUN_TOP + RUN_H) * dp) {
            int i = 1 + (int) Math.floor((x - SIDE * dp + runScroll.value) / ((RUN_W + 16) * dp));
            float cardX = smallX(i);
            if (i >= 1 && i < running.size() && x >= cardX && x <= cardX + RUN_W * dp) { hitArea = ITEMS; hitIndex = i; }
            return;
        }
        float cw = clearW(), cx = getWidth() - SIDE * dp - cw, cy = clearTop();
        if (x >= cx && x <= cx + cw && y >= cy && y <= cy + CLEAR_H * dp) { hitArea = CLEAR; hitIndex = 0; }
    }

    /** the pointer at x, y (layout px), or gone (x NaN): the state layer follows */
    private void hoverTo(float x, float y) {
        if (Float.isNaN(x)) hitArea = -1; else hit(x, y);
        if (hitArea == hovArea && (hitArea == -1 || hitIndex == hovIndex)) return;
        if (hovArea != -1) { pvArea = hovArea; pvIndex = hovIndex; hoverOut.snap(hoverIn.value); hoverOut.to(0); }
        hovArea = hitArea; hovIndex = hitIndex;
        hoverIn.snap(0);
        if (hovArea != -1) hoverIn.to(1);
        invalidate();
    }

    /** what the pointer is over (the checks ask): "tabs 1", "search 0", "items 3", "clear 0", "row 2", or "none" */
    String hovered() {
        return hovArea == -1 ? "none" : (hovArea == -2 ? "row " : hovArea == TABS ? "tabs " : hovArea == SEARCH ? "search " : hovArea == CLEAR ? "clear " : hovArea == STATUS ? "status " : "items ") + hovIndex;	// (not shown: the checks')
    }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        if (!Input.pointer(e.getSource())) return super.onHoverEvent(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_EXIT) { hoverTo(Float.NaN, 0); return true; }
        if (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) {
            if (Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f))) kindCheck();
            hoverTo(ex(e), e.getY());
            return true;
        }
        return super.onHoverEvent(e);
    }

    /** a hand over what a click acts on (Android's own pointer elsewhere) */
    @Override
    public android.view.PointerIcon onResolvePointerIcon(MotionEvent e, int pointer) {
        hit(ex(e), e.getY());
        if (hitArea != -1) return android.view.PointerIcon.getSystemIcon(getContext(), android.view.PointerIcon.TYPE_HAND);
        return super.onResolvePointerIcon(e, pointer);
    }

    /**
     * The wheel and a trackpad's two fingers (ACTION_SCROLL): the grid, or the Running cards, on their spring by
     * WHEEL_DP a notch (a trackpad's fractions as much less), the ring hidden as a drag hides it; on the sheet, the
     * chosen row. A right button's press (ACTION_BUTTON_PRESS) is taken: its options came with its down. A controller's
     * triggers: L2 and R2 past half way (Input.Trigger), never twice from a controller that sends the keys too; the
     * sticks are left to Android, which makes them D-pad keys with repeat (not taken here).
     */
    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        int src = e.getSource();
        if (Input.joystick(src)) {
            float l = Input.trigger(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)),
                    r = Input.trigger(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
            int dl = trigL.update(e.getDeviceId(), l), dr = trigR.update(e.getDeviceId(), r);
            if (dl != 0 || dr != 0) { Input.seen(Input.PAD); kindCheck(); }
            if (dl == 1) onKeyDown(KEY_L2, null);
            if (dr == 1) onKeyDown(KEY_R2, null);
            return false;	// (the same event's sticks: Android's to make into D-pad keys)
        }
        if (!Input.pointer(src)) return super.onGenericMotionEvent(e);
        int a = e.getActionMasked();
        if (a == ACTION_BUTTON_PRESS) return (e.getButtonState() & Input.BUTTON_SECONDARY) != 0;
        if (a != Input.ACTION_SCROLL) return super.onGenericMotionEvent(e);
        if (Input.seen(Input.kindOfMotion(src, e.getToolType(0), 0f))) kindCheck();
        float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL), h = e.getAxisValue(MotionEvent.AXIS_HSCROLL), dp = d.dp;
        if (sheet) {
            int n = sheetWheel.steps(-v);
            if (n != 0) { sheetSel = Math.max(0, Math.min(sheetCount - 1, sheetSel + n)); sheetSelY.to(sheetSel); a11y(); invalidate(); }
            return true;
        }
        // (a wheel down: the list on; a trackpad's sideways move on Running, as the person's eye reads it)
        if (tab == APPS) {
            scroll.set(Tokens.SPATIAL_DEFAULT);
            scroll.to(Math.max(0, Math.min(maxScroll(), scroll.target - v * WHEEL_DP * dp)));
        } else {
            runScroll.set(Tokens.SPATIAL_DEFAULT);
            runScroll.to(Math.max(0, Math.min(maxRunScroll(), runScroll.target + ((rtl ? -h : h) - v) * WHEEL_DP * dp)));
        }
        ringAlpha.to(0);
        touchHid = true;
        post(a11yLater);
        invalidate();
        return true;
    }

    private final float[] hr = new float[5];

    /** the state layer's rectangle for what the pointer is over (as drawn now: the scrolls' values), into hr */
    private boolean hoverRect(int a, int i) {
        float dp = d.dp, W = getWidth();
        if (a == TABS && i >= 0 && i < 2) { float x = tabX(i); hr[0] = x; hr[1] = TABS_TOP * dp; hr[2] = x + tabW(i); hr[3] = (TABS_TOP + TABS_H) * dp; hr[4] = TABS_H * dp / 2; return true; }
        if (a == SEARCH) { hr[0] = SIDE * dp; hr[1] = SEARCH_TOP * dp; hr[2] = W - SIDE * dp; hr[3] = (SEARCH_TOP + SEARCH_H) * dp; hr[4] = SEARCH_H * dp / 2; return true; }
        if (a == CLEAR) { float w = clearW(), x = W - SIDE * dp - w, y = clearTop(); hr[0] = x; hr[1] = y; hr[2] = x + w; hr[3] = y + CLEAR_H * dp; hr[4] = CLEAR_H * dp / 2; return true; }
        if (a == STATUS) {
            if (i >= sCount) return false;
            hr[0] = sL[i]; hr[1] = (S_CY - S_SIZE / 2) * dp; hr[2] = sR[i]; hr[3] = (S_CY + S_SIZE / 2) * dp; hr[4] = S_SIZE * dp / 2;
            return true;
        }
        if (a != ITEMS) return false;
        if (tab == APPS) {
            if (i >= shown.size()) return false;
            int cols = cols();
            float cw = cellW(), cx = SIDE * dp + (i % cols) * cw + cw / 2, y = GRID_TOP * dp + (i / cols) * CELL_H * dp - scroll.value;
            hr[0] = cx - cw / 2 + 4 * dp; hr[1] = y - PLATE_TOP * dp; hr[2] = cx + cw / 2 - 4 * dp; hr[3] = y + (CELL_H - PLATE_TOP) * dp; hr[4] = Tokens.CONTAINER * dp;
            return true;
        }
        if (i >= running.size()) return false;
        if (i == 0) { hr[0] = SIDE * dp; hr[1] = NOW_TOP * dp; hr[2] = W - SIDE * dp; hr[3] = (NOW_TOP + NOW_H) * dp; hr[4] = Tokens.CARD_FOCUSED * dp; return true; }
        float x = smallX(i);
        hr[0] = x; hr[1] = RUN_TOP * dp; hr[2] = x + RUN_W * dp; hr[3] = (RUN_TOP + RUN_H) * dp; hr[4] = Tokens.CORNER_LARGE * dp;
        return true;
    }

    /** M3's hover state layer: onSurface at 8% */
    static final float HOVER = 0.08f;

    /** the pointer's state layers, the one it is on and the one it left (grid: under the icons, from drawApps) */
    private void drawHover(Canvas c, boolean grid) {
        float base = d.fade;
        for (int k = 0; k < 2; k++) {
            int a = k == 0 ? hovArea : pvArea, i = k == 0 ? hovIndex : pvIndex;
            float al = k == 0 ? hoverIn.value : hoverOut.value;
            if (a < 0 || al <= 0.004f || (a == ITEMS && tab == APPS) != grid || !hoverRect(a, i)) continue;
            d.fade = base * al;
            d.round(c, hr[0], hr[1], hr[2], hr[3], hr[4], Draw.withAlpha(d.t.onSurface, HOVER));
        }
        d.fade = base;
    }

    /** MotionEvent.ACTION_BUTTON_PRESS (a mouse's button, delivered to onGenericMotionEvent) */
    private static final int ACTION_BUTTON_PRESS = 11;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float dp = d.dp;
        int action = e.getActionMasked();
        long now = SystemClock.elapsedRealtimeNanos();
        if (action == MotionEvent.ACTION_DOWN) { Input.seen(Input.kindOfMotion(e.getSource(), e.getToolType(0), 0f)); kindCheck(); }
        // a mouse's right button: the options of what it is on (Android's secondary click as a long press), on its down;
        // its up and moves are nothing more
        if (action == MotionEvent.ACTION_DOWN && (e.getButtonState() & Input.BUTTON_SECONDARY) != 0) { secondary(ex(e), e.getY()); rightHeld = true; return true; }
        if (rightHeld) { if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) rightHeld = false; return true; }
        if (sheet || action == MotionEvent.ACTION_DOWN && sheetIn.value > 0.5f) return sheetTouch(e, action);
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ex(e); downY = e.getY(); downAt = now;
            dragging = false; flingV = 0;
            longDone = false;
            // (held still on an app or a game: its options open while the finger is still down, as Android's long press)
            removeCallbacks(longPress);
            if (tab == APPS && itemAt(downX, downY) >= 0) postDelayed(longPress, LONG_PRESS_NS / 1_000_000L);
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) { removeCallbacks(longPress); dragging = false; return true; }
        boolean apps = tab == APPS;
        float along = apps ? e.getY() : ex(e), along0 = apps ? downY : downX;
        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging && Math.abs(along - along0) > SLOP * dp) {
                // past the slop: the list takes the finger from here (no jump by the slop), the ring goes
                dragging = true;
                removeCallbacks(longPress);
                dragFrom = apps ? scroll.value : runScroll.value;
                dragAt = along; moveAt = now; flingV = 0;
                ringAlpha.to(0);
                touchHid = true;
            }
            if (dragging) {
                float dt = (now - moveAt) / 1e9f;
                if (dt > 0) { flingV = 0.6f * flingV + 0.4f * (along - dragAt) / dt; moveAt = now; dragAt = along; }
                float want = dragFrom - (along - (apps ? downY : downX) - Math.signum(along - along0) * SLOP * dp);
                Spring sp = apps ? scroll : runScroll;
                sp.snap(resist(want, apps ? maxScroll() : maxRunScroll()));
                invalidate();
            }
            return true;
        }
        if (action != MotionEvent.ACTION_UP) return true;
        removeCallbacks(longPress);
        post(a11yLater);
        if (longDone) return true;	// (the options opened while it was held: the lift is theirs)
        if (dragging) {
            // let go: on at the finger's speed, to where that speed carries it (within the ends), on the spring
            dragging = false;
            Spring sp = apps ? scroll : runScroll;
            float max = apps ? maxScroll() : maxRunScroll();
            // (a finger at rest a moment before it lifts flings nothing)
            if ((now - moveAt) / 1e9f > 0.1f) flingV = 0;
            sp.set(FLING);	// (critically damped: a fling to an end stops there, never past it)
            float to = Math.max(0, Math.min(max, sp.value - flingV * FLING_S));
            // (at most the speed that comes to rest at an end without passing it)
            float cap = (float) Math.sqrt(FLING[1]) * Math.abs(to - sp.value);
            sp.velocity = Math.max(-cap, Math.min(cap, -flingV));
            sp.to(to);
            invalidate();
            return true;
        }
        float x = ex(e), y = e.getY(), dx = x - downX, dy = y - downY;
        ringAlpha.to(0);	// (touch: no focus ring until a key comes)
        touchHid = true;
        if (Math.abs(dx) > 16 * dp || Math.abs(dy) > 16 * dp) {
            // (a swipe with no moves between: where it ended)
            if (tab == APPS) scroll.to(Math.max(0, Math.min(maxScroll(), scroll.target - dy)));
            else runScroll.to(Math.max(0, Math.min(maxRunScroll(), runScroll.target - dx)));
            invalidate();
            return true;
        }
        // the status row's buttons: the player's, the bell, the quick settings
        int si = statusAt(x, y);
        if (si >= 0) { statusPress(si); return true; }
        // (touch targets of 48 dp: the tabs' reach past their pills as their nodes' bounds do)
        float tabPad = Math.max(0f, (48 - TABS_H) / 2) * dp;
        if (y >= TABS_TOP * dp - tabPad && y <= (TABS_TOP + TABS_H) * dp + tabPad) {
            if (x >= tabX(0) && x < tabX(0) + tabW(0) + 4 * dp) setTab(APPS);
            else if (x >= tabX(1) - 4 * dp && x < tabX(1) + tabW(1)) setTab(RUNNING);
            return true;
        }
        if (tab == APPS) {
            if (y >= SEARCH_TOP * dp && y <= (SEARCH_TOP + SEARCH_H) * dp) { if (listener != null) listener.search(); return true; }
            int i = itemAt(x, y);
            if (i >= 0 && listener != null) {
                // held: its options (the long press's timer did not get to it), else opened (a game: played)
                Tile t = shown.get(i);
                if (SystemClock.elapsedRealtimeNanos() - downAt >= LONG_PRESS_NS) openSheet(i);
                else if (t.game) listener.openGame(t);
                else listener.openApp(t);
            }
            return true;
        }
        if (running.isEmpty() || listener == null) return true;
        // the large card; a small card (its close button at the right of its foot); Close all
        if (y >= NOW_TOP * dp && y <= (NOW_TOP + NOW_H) * dp) { listener.resume(running.get(0)); return true; }
        float top = RUN_TOP * dp;
        if (y >= top && y <= top + RUN_H * dp) {
            int i = 1 + (int) Math.floor((x - SIDE * dp + runScroll.value) / ((RUN_W + 16) * dp));
            if (i < 1 || i >= running.size()) return true;
            float cardX = SIDE * dp + (i - 1) * (RUN_W + 16) * dp - runScroll.value;
            if (x > cardX + (RUN_W - 48) * dp && y > top + (8 + RUN_THUMB) * dp) listener.close(running.get(i));
            else listener.resume(running.get(i));
            return true;
        }
        float cy = clearTop();
        if (x >= getWidth() - SIDE * dp - clearW() - 8 * dp && y >= cy - 8 * dp && y <= cy + (CLEAR_H + 8) * dp) listener.closeAll();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) { footFit(); if (sheetItem != null) sheetRows(); statusLayout(); focusChanged(false); }

    /** the system's focus came to this screen's window or went to the other screen's (Select): the ring dims there */
    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        ringDim.to(has ? 1f : RING_AWAY);
        if (has) highText();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!rtl) { paint(c); return; }
        // right to left: the layout mirrored about the middle, its words and pictures the right way round (Draw.mirror)
        int save = c.save();
        c.scale(-1f, 1f, getWidth() / 2f, 0f);
        d.mirrored = true;
        paint(c);
        d.mirrored = false;
        c.restoreToCount(save);
    }

    private void paint(Canvas c) {
        long now = SystemClock.elapsedRealtimeNanos();
        if (in.waiting()) {
            // the entrance waits for the boot animation to be gone: black, and no frame asked for
            c.drawColor(0xFF000000);
            lastFrame = 0;
            return;
        }
        float dt = lastFrame == 0 ? 0f : (now - lastFrame) / 1e9f;
        lastFrame = now;
        boolean moving = in.frame(now);
        press.step(dt);
        if (press.target == 1 && press.value >= 0.8f) press.to(0);	// (the squeeze's bottom: it springs back out)
        moving |= press.moving();
        ringFlow = 1f;
        if (flowPhase != 0 && goneTab == APPS && tab == APPS && area == ITEMS && ringPlaced && index < shown.size()) {
            // the grid reflowing under the focus: the ring (and the cell's plate) go with the focused app as it moves,
            // never ahead of it to a cell it has not reached; an app coming in brings its ring in with it
            int cols = cols();
            float cw = cellW();
            float x = nowX(index, cols, cw), y = nowY(index, cols) - scroll.target + ringH.target / 2;
            if (handStage == 1 && ringHand.value <= 0.02f && flowPhase >= 2) {
                // faded out where it was: it comes in on the app the focus went to, wherever that one is drawn
                handStage = 2;
                ringHand.to(1);
                ringOffX.snap(0); ringOffY.snap(0);
                ringX.snap(x); ringY.snap(y);
                ringOffNext = false;
            }
            if (handStage != 1 && !ringRides && ringOffNext) {
                // (the offset takes the ring's speed with it: a ring still moving goes on, it never stops a frame)
                ringOffX.snap(ringX.value - x); ringOffY.snap(ringY.value - y);
                ringOffX.velocity = ringX.velocity; ringOffY.velocity = ringY.velocity;
                ringOffX.to(0); ringOffY.to(0);
            }
            if (handStage != 1) {
                ringOffNext = false;
                // (aimed at the app too: when the reflow ends with some offset left, the ring springs on to it from there)
                if (ringRides) { ringX.snap(x); ringY.snap(y); }
                else { ringX.snap(x + ringOffX.value); ringY.snap(y + ringOffY.value); ringX.to(x); ringY.to(y); }
            }
            ringFlow = handStage == 1 ? ringHand.value : nowA(index) * (handStage == 2 ? ringHand.value : 1f);
        } else if (flowPhase != 0 && goneTab == RUNNING && tab == RUNNING && area == ITEMS && ringPlaced && index < running.size()) {
            // a card closed: the ring slides with the small card it is on, and comes in with a card that comes in
            Tile f = running.get(index);
            if (index > 0 && f.was >= 1) {
                float pitch = (RUN_W + 16) * d.dp, at = (f.was - 1) + (index - f.was) * reflow.value;
                ringX.to(SIDE * d.dp + at * pitch - runScroll.target + RUN_W * d.dp / 2);
            } else if (f.was != index) ringFlow = reflowEnter.value;
        }
        moving |= scroll.step(dt) | runScroll.step(dt) | tabPos.step(dt) | ringX.step(dt) | ringY.step(dt)
                | ringW.step(dt) | ringH.step(dt) | ringR.step(dt) | grow.step(dt) | growOut.step(dt) | ringAlpha.step(dt)
                | tabIn.step(dt) | tabSlide.step(dt) | reflow.step(dt) | kick.step(dt) | reflowIn.step(dt) | reflowEnter.step(dt) | ringDim.step(dt)
                | ringOffX.step(dt) | ringOffY.step(dt) | ringHand.step(dt) | sheetIn.step(dt) | sheetUp.step(dt) | sheetSelY.step(dt)
                | autoPos.step(dt) | footIn.step(dt) | footH.step(dt) | padGlyphs.step(dt) | hoverIn.step(dt) | hoverOut.step(dt)
                | playerIn.step(dt) | bellPulse.step(dt) | playIcon.step(dt) | bellIn.step(dt);
        if (handStage != 0 && flowPhase == 0) {
            // the reflow over (or never on this tab) with the hand-over not done: it finishes on the focus's own place
            if (handStage == 1) { handStage = 2; ringHand.to(1); ringX.snap(ringX.target); ringY.snap(ringY.target); }
            ringFlow = ringHand.value;
            if (!ringHand.moving()) handStage = 0;
            moving = true;
        }
        moving |= flowSteps() | flowPhase != 0;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth();
        c.drawColor(t.surfaceContainerLowest);
        if (in.playing()) {
            // the entrance: the background comes out of black first, the rest over it
            d.fill.setColor(Draw.withAlpha(0xFF000000, 1f - in.background()));
            c.drawRect(0, 0, W, getHeight(), d.fill);
        }

        // the tabs' contents: the one shown fading in and sliding from its side, the one before fading out (twice as
        // fast: they barely overlap). The apps grid first: its top edge hides only the grid scrolling under it.
        float v = tabIn.value;
        for (int which = APPS; which <= RUNNING; which++) {
            float a = tabShown(which);
            if (a <= 0.01f) continue;
            int save = c.save();
            c.translate((which == tab ? tabSlide.value : beforeSlide) * 32 * dp, 0);
            if (which == APPS) drawApps(c, which == tab, a); else drawRunning(c, which == tab, a);
            c.restoreToCount(save);
        }
        d.fade = 1f;

        // status row and tabs over the content (last at the entrance)
        d.fade = in.alpha(ENTER_CHROME);
        int save = c.save();
        c.translate(0, in.rise(ENTER_CHROME) * ENTER_CHROME_RISE * dp);
        d.mark(c, (SIDE + 11) * dp, 24.5f * dp, 12 * dp);
        d.label(c, time, (SIDE + 32) * dp, 30 * dp, Tokens.TITLE_MEDIUM, d.medium, t.onSurface);
        String pct = this.pct;
        float pw = d.width(pct, Tokens.LABEL_LARGE, d.medium);
        // (the quick settings' button: a tonal pill under the Wi-Fi, battery and percentage it holds)
        if (sCount > 0) d.round(c, sL[sCount - 1], (S_CY - S_SIZE / 2) * dp, sR[sCount - 1], (S_CY + S_SIZE / 2) * dp, S_SIZE * dp / 2, t.surfaceContainerHigh);
        d.label(c, pct, W - SIDE * dp - pw, 30 * dp, Tokens.LABEL_LARGE, d.medium, t.onSurface);
        d.battery(c, W - SIDE * dp - pw - 32 * dp, 25 * dp, 11 * dp, Math.max(0, battery), charging, t.onSurface);
        d.wifi(c, W - SIDE * dp - pw - 52 * dp, 33 * dp, 16 * dp, wifi, t.onSurface);
        drawStatusButtons(c);
        if (safe) drawSafe(c, (SIDE + 32) * dp + d.width(time, Tokens.TITLE_MEDIUM, d.medium) + 16 * dp, (sCount > 0 ? sL[0] : W - SIDE * dp - pw - 60 * dp) - 8 * dp);
        drawTabs(c);
        c.restoreToCount(save);
        d.fade = 1f;
        if (!sheet) drawHover(c, false);

        // the focus ring, gliding between things
        if (ringPlaced && ringAlpha.value > 0.01f) {
            boolean large = area == ITEMS && tab == RUNNING && index == 0;
            float g = grow.value, k = large ? (NOW_SCALE - 1) * g : area == ITEMS ? (Tokens.FOCUS_SCALE - 1) * g : 0f, ps = area == ITEMS ? pressScale() : 1f;
            float w = ringW.value * (1 + k) * ps, h = ringH.value * (1 + k) * ps;
            float cx = ringX.value, cy = ringY.value;
            float sy = area == ITEMS && tab == APPS ? scroll.target - scroll.value : 0;
            float sx = area == ITEMS && tab == RUNNING && index > 0 ? runScroll.target - runScroll.value : 0;
            float rad = ringR.value * (1 + k) * ps;
            // (it comes in with what it is on: the focused item at the entrance, the tab's content when switching)
            float delay = area == ITEMS ? itemDelay(index) : area == SEARCH ? ENTER_SEARCH : ENTER_CHROME;
            float lift = in.rise(delay) * (area == TABS ? ENTER_CHROME_RISE : ENTER_RISE) * dp;
            d.fade = in.alpha(delay) * (area == TABS ? 1f : v);
            if (area != TABS) sx += tabSlide.value * 32 * dp;
            // (never past the screen's sides: a ring grown at the edge is moved in, not cut off)
            float l = cx - w / 2 + sx, r = cx + w / 2 + sx, edge = 4 * dp;
            if (l < edge) { r += edge - l; l = edge; }
            if (r > W - edge) { l -= r - (W - edge); r = W - edge; }
            float alpha = ringAlpha.value * ringDim.value * ringFlow * (1f - sheetIn.value);
            drawnL = l; drawnT = cy - h / 2 + sy + lift; drawnR = r; drawnB = cy + h / 2 + sy + lift; drawnA = alpha;
            // (the glow: on the things picked with A, not on the tabs and the search pill over the grid)
            if (area == ITEMS || area == CLEAR) d.glow(c, l, cy - h / 2 + sy + lift, r, cy + h / 2 + sy + lift, rad, alpha);
            d.focusRing(c, l, cy - h / 2 + sy + lift, r, cy + h / 2 + sy + lift, rad, alpha);
            d.fade = 1f;
        }
        drawSheet(c);
        // TalkBack's focus, where it is not on the pad's (that one has the ring above)
        // (its boxes are the screen's, mirrored already: drawn in the screen's terms)
        int unflip = c.save();
        if (rtl) c.scale(-1f, 1f, getWidth() / 2f, 0f);
        nodes.drawRing(c, a11yRing, (Tokens.FOCUS_GAP + Tokens.FOCUS_OUTLINE / 2) * dp, Tokens.CORNER_LARGE * dp);
        c.restoreToCount(unflip);
        // (a finger dragging the list keeps the frame clock: its lift starts the fling that very frame, never one late)
        if (moving) postInvalidateOnAnimation(); else if (!dragging) lastFrame = 0;
    }

    /** the entrance: when item i of the shown tab comes in (s): row by row, item by item, from the first in view */
    private float itemDelay(int i) {
        if (tab == RUNNING) {
            // (the large card, then the small ones from the first in view)
            int first = (int) (runScroll.value / ((RUN_W + 16) * d.dp));
            return ENTER_ITEMS + (i == 0 ? 0f : ENTER_ROW_STEP * Math.min(Math.max(1, i - first), 6));
        }
        int cols = cols(), first = (int) (scroll.value / (CELL_H * d.dp));
        return ENTER_ITEMS + ENTER_ROW_STEP * Math.min(Math.max(0, i / cols - first), 8) + ENTER_ITEM_STEP * (i % cols);
    }

    private void drawTabs(Canvas c) {
        Tokens t = d.t;
        float dp = d.dp, y = TABS_TOP * dp, h = TABS_H * dp, cy = y + h / 2;
        // two pills, as the top screen's strip: a glyph and a name each, the one shown in the secondary container
        // (the color follows the selection on a spring); Running says how many
        float sel = tabPos.value;
        for (int i = 0; i < 2; i++) {
            float bx = tabX(i), w = tabW(i), on = Math.max(0f, Math.min(1f, 1f - Math.abs(sel - i)));
            int ink = Draw.mix(t.onSurfaceVariant, t.onSecondaryContainer, on);
            d.round(c, bx, y, bx + w, y + h, Tokens.PILL, Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, on));
            d.sys(c, i == APPS ? Systems.APPS : Systems.RUNNING, bx + 24 * dp, cy, 18 * dp, ink);
            d.label(c, TAB[i], bx + 42 * dp, cy + 5 * d.sp, Tokens.LABEL_LARGE, d.medium, ink);
            String n = i == RUNNING ? runCount : null;
            if (n != null) {
                float sp = d.sp, nw = d.width(n, Tokens.LABEL_MEDIUM, d.medium), bw = Math.max(22 * sp, nw + 10 * dp), x = bx + w - 12 * dp - bw;
                d.round(c, x, cy - 10 * sp, x + bw, cy + 10 * sp, Tokens.PILL, Draw.mix(t.surfaceContainerHighest, t.primary, on));
                d.label(c, n, x + bw / 2 - nw / 2, cy + 4.3f * sp, Tokens.LABEL_MEDIUM, d.medium, Draw.mix(t.onSurface, t.onPrimary, on));
            }
        }
        // the shoulder buttons that switch the tabs, beside them
        // (the pad's: they fade while a keyboard or a mouse is in use)
        float f0 = d.fade;
        d.fade = f0 * padGlyphs.value;
        if (d.fade > 0.004f) {
            d.button(c, bL1, tabX(0) - 14 * dp - d.hintWidth(bL1, ""), cy, 24 * d.sp, t.surfaceContainerHigh, t.onSurfaceVariant);
            d.button(c, bR1, tabX(1) + tabW(1) + 14 * dp, cy, 24 * d.sp, t.surfaceContainerHigh, t.onSurfaceVariant);
        }
        d.fade = f0;
    }

    // the pill's words as last cut (the query or its placeholder, for a width): cut again only when either changes
    private String pillFor, pillCut;
    private float pillAt = -1;

    /** the query (or the placeholder) cut with an ellipsis to the pill, between its glyph and Y's disc */
    String queryShown() {
        String s = query.isEmpty() ? wPlaceholder : query;
        float w = getWidth() - (2 * SIDE + 56 + 28) * d.dp - 24 * d.sp;
        if (s != pillFor || w != pillAt) {
            d.text.setTypeface(d.regular);
            d.text.setTextSize(Tokens.BODY_LARGE * d.sp);
            pillCut = d.cut(s, w);
            pillFor = s;
            pillAt = w;
        }
        return pillCut;
    }

    /** the search pill's placeholder (BottomActivity's field shows the same) */
    String placeholder() { return wPlaceholder; }

    private void drawSearch(Canvas c) {
        Tokens t = d.t;
        float dp = d.dp, y = SEARCH_TOP * dp, h = SEARCH_H * dp, W = getWidth();
        d.round(c, SIDE * dp, y, W - SIDE * dp, y + h, Tokens.PILL, t.surfaceContainerHigh);
        d.search(c, SIDE * dp + 30 * dp, y + h / 2, 20 * dp, t.onSurfaceVariant);
        // (while the search field is open it draws the words and the cursor there: the pill draws none)
        if (!editing) {
            d.label(c, queryShown(), SIDE * dp + 56 * dp, y + h / 2 + 6 * d.sp, Tokens.BODY_LARGE, d.regular, query.isEmpty() ? t.onSurfaceVariant : t.onSurface);
        }
        float f0 = d.fade;
        d.fade = f0 * padGlyphs.value;
        if (d.fade > 0.004f) d.button(c, bY, W - SIDE * dp - 16 * dp - 24 * d.sp, y + h / 2, 24 * d.sp, t.surfaceContainerHighest, t.onSurfaceVariant);
        d.fade = f0;
    }

    /**
     * One app of the grid: its icon (top at y, centred on cx) scaled by k, morphed by g (its share of the focus) from
     * a circle into the 9-sided cookie, and its label under it on up to two lines, lit with the focus
     */
    private void drawIcon(Canvas c, Tile tile, float cx, float y, float k, float g, float cw) {
        Tokens t = d.t;
        float dp = d.dp, s = ICON * dp;
        float rad = s / 2 * (1 + (Tokens.FOCUS_SCALE - 1) * g) * k;
        if (tile.game) {
            // a game the search found: its cover as a small card (a plate with its system's glyph without one),
            // growing with the focus as an icon does, its system's badge at its corner
            float hh = rad, hw = GAME_W / ICON * rad, cr = (Tokens.CORNER_LARGE + 4 * g) * dp;
            if (tile.image != null) d.cover(c, tile, cx - hw, y + s / 2 - hh, cx + hw, y + s / 2 + hh, cr);
            else d.plate(c, tile, cx - hw, y + s / 2 - hh, cx + hw, y + s / 2 + hh, cr, cx, y + s / 2, hh * 0.8f);
        } else
        d.shaped(c, tile, cx, y + s / 2, rad, Shapes.CIRCLE, Shapes.COOKIE9, g, 40f * g);
        // the label, centered on up to two lines: broken for the medium weight (the wider), lit with the focus
        float lw = cw - 16 * dp, on = Math.max(0f, Math.min(1f, g));
        d.text.setTypeface(d.medium);
        d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
        if (tile.linesFor != lw || tile.line1 == null) {
            d.lines(tile, lw);
            // (a first word wider than the cell, a long name or a large font: cut on its own line with an ellipsis,
            // never broken in two without a hyphen; the words after it on the second line)
            String n = tile.title == null ? "" : tile.title.trim();
            if (tile.line2 != null && tile.line1.indexOf(' ') < 0 && tile.line1.length() < n.length() && n.charAt(tile.line1.length()) != ' ') {
                int sp = n.indexOf(' ');
                tile.line1 = d.cut(sp < 0 ? n : n.substring(0, sp), lw);
                tile.line2 = sp < 0 ? null : d.cut(n.substring(sp + 1).trim(), lw);
            }
        }
        if (on <= 0.5f) d.text.setTypeface(d.regular);
        d.text.setColor(d.f(Draw.mix(t.onSurfaceVariant, t.onSurface, on)));
        d.words(c, tile.line1, cx - d.text.measureText(tile.line1) / 2, y + s + 8 * dp + 14 * d.sp);
        if (tile.line2 != null) d.words(c, tile.line2, cx - d.text.measureText(tile.line2) / 2, y + s + 8 * dp + 32 * d.sp);
    }
    /** the Apps tab: the grid, its edges, the search pill. current: the tab shown (the focus is in it); a: its opacity */
    private void drawApps(Canvas c, boolean current, float a) {
        Tokens t = d.t;
        float dp = d.dp, top = GRID_TOP * dp, cw = cellW(), W = getWidth(), H = getHeight();
        int cols = cols();
        int first = Math.max(0, (int) (scroll.value / (CELL_H * dp)) * cols - cols);
        // (the window the scroll is going to, a row either side: icons held for it alone)
        int wf = Math.max(0, (int) (scroll.target / (CELL_H * dp)) * cols - cols), wc = ((int) Math.ceil(gridView() / (CELL_H * dp)) + 2) * cols;
        if (listener != null && (wf != windowFirst || wc != windowCount)) { windowFirst = wf; windowCount = wc; listener.appsShown(wf, wc); }
        // the reflow (a search typed): this tab's, else at rest
        boolean mine = goneTab == APPS;
        float ri = mine ? reflowIn.value : 1f;
        boolean flowing = mine && flowPhase != 0;
        if (mine) {
            // what the search took away: where it was drawn, fading and shrinking first (effects: no overshoot)
            for (int k = 0; k < goneCount; k++) {
                float y = goneY[k] - scroll.value;
                if (y > H || y < top - CELL_H * dp) continue;
                d.fade = a * goneA[k] * (1f - ri);
                drawIcon(c, gone[k], goneX[k], y, REFLOW_SCALE + (1f - REFLOW_SCALE) * (1f - ri), 0f, cw);
            }
        }
        if (shown.isEmpty()) {
            // nothing to show: say why, with the stack glyph on a tonal disc (fading in as the last apps go)
            d.fade = a * in.alpha(ENTER_ITEMS) * ri;
            // (the search looks through games and apps alike; with no apps, why: loading, none, or not listed)
            appsEmpty(emptyPick);
            String s1 = emptyPick[0], s2 = emptyPick[1];
            float cy = top + 72 * dp;
            d.fill.setColor(d.f(t.surfaceContainerHigh));
            c.drawCircle(W / 2, cy, 40 * dp, d.fill);
            d.search(c, W / 2, cy, 32 * dp, t.primary);
            emptyWords(c, s1, s2, cy);
        } else {
            boolean lit = current && area == ITEMS && ringAlpha.target > 0;
            if (lit && ringPlaced) {
                // the focused cell's plate: it glides with the ring, under the icons
                d.fade = a * in.alpha(itemDelay(index));
                float cx = ringX.value, y = ringY.value - ringH.value / 2 + scroll.target - scroll.value + in.rise(itemDelay(index)) * ENTER_RISE * dp;
                d.round(c, cx - cw / 2 + 4 * dp, y - PLATE_TOP * dp, cx + cw / 2 - 4 * dp, y + (CELL_H - PLATE_TOP) * dp, Tokens.CONTAINER * dp,
                        Draw.withAlpha(t.surfaceContainerHigh, ringAlpha.value * ringFlow));
            }
            if (current) drawHover(c, true);
            boolean leftHere = prevTab == APPS && prevArea == ITEMS && growOut.value > 0.001f;
            // (while the grid reflows an app may come from a row out of view: every app is placed, those out of view skipped)
            for (int i = flowing ? 0 : first; i < shown.size(); i++) {
                int col = i % cols, row = i / cols;
                float delay = current ? itemDelay(i) : 0f;
                Tile tile = shown.get(i);
                float cx = SIDE * dp + col * cw + cw / 2, y = top + row * CELL_H * dp, k = 1f, al = 1f;
                if (flowing) {
                    // an app the search kept: from where it was drawn to its new cell (spatial); one it brought back
                    // fades and grows in where it goes, once the others have moved
                    cx = nowX(i, cols, cw);
                    y = nowY(i, cols);
                    al = nowA(i);
                    if (tile.was < 0) k = REFLOW_SCALE + (1f - REFLOW_SCALE) * reflowEnter.value;
                }
                y += -scroll.value + in.rise(delay) * ENTER_RISE * dp;
                if (y > H) { if (flowing) continue; break; }
                if (y < top - CELL_H * dp) continue;
                d.fade = a * in.alpha(delay) * al;
                boolean focused = lit && index == i, leaving = !focused && leftHere && prevIndex == i;
                // focused: it grows and morphs from a circle into the 9-sided cookie (a lobe's turn as it does),
                // on the focus's spatial spring; the one left goes back to a circle on its own
                float g = focused ? grow.value : leaving ? growOut.value : 0f;
                drawIcon(c, tile, cx, y, k * (focused ? pressScale() : 1f), g, cw);
            }
        }
        // the grid's ends: solid under the status, the tabs and the search, then fading (it scrolls under them)
        d.fade = 1f;
        float edge = (SEARCH_TOP + SEARCH_H + 12) * dp;
        d.fill.setColor(t.surfaceContainerLowest);
        c.drawRect(-W, 0, 2 * W, edge, d.fill);
        d.unit(c, fade, -W, edge + FADE * dp, 2 * W, edge);
        // and at the foot: the grid fades out above the line that says what the buttons do
        float foot = footH.value;
        d.unit(c, fade, -W, H - (foot + FADE) * dp, 2 * W, H - foot * dp);
        c.drawRect(-W, H - foot * dp, 2 * W, H, d.fill);
        if (in.playing() && current) {
            // (the entrance's black, again over the edges just drawn: the top's and the foot's)
            d.fill.setColor(Draw.withAlpha(0xFF000000, 1f - in.background()));
            c.drawRect(-W, 0, 2 * W, edge + FADE * dp, d.fill);
            c.drawRect(-W, H - (foot + FADE) * dp, 2 * W, H, d.fill);
        }
        d.fade = a * in.alpha(ENTER_SEARCH);
        int save = c.save();
        c.translate(0, in.rise(ENTER_SEARCH) * ENTER_RISE * dp);
        drawSearch(c);
        c.restoreToCount(save);
        drawFoot(c);
        d.fade = 1f;
    }

    /** the foot: what the buttons do where the focus is, at the left; Select, which leaves this screen, at the right */
    private void drawFoot(Canvas c) {
        float base = d.fade, k = Math.max(0f, Math.min(1f, footIn.value));
        // (the kind of input changed: the line before fades out where it was as the new one fades in)
        if (k < 1f) {
            d.fade = base * (1f - k);
            drawHints(c, prevButton, prevWord, prevCount, prevPrimary, prevPage, prevL2, prevR2, prevPageWord, prevSelOn, prevSel, prevHintX, prevHintL, prevLines, prevScale);
        }
        d.fade = base * k;
        drawHints(c, hintButton, hintWord, hintCount, nA, pageHint, nL2, nR2, wPage, selOn(), nSel, hintX, hintL, footLines, footScale);
        d.fade = base;
    }

    private void drawHints(Canvas c, String[] button, String[] word, int count, String primary, boolean page, String l2, String r2,
            String pageWord, boolean selOn, String sel, float[] xs, int[] ls, int lines, float scale) {
        if (d.fade <= 0.004f) return;
        // (each where hints() laid it out: flow(); the lines centred in the foot as drawn, a button's disc and 8 dp apart)
        float dp = d.dp, x0 = SIDE * dp, step = (24 * scale + 8) * dp, cy0 = getHeight() - footH.value * dp / 2 - (lines - 1) * step / 2;
        d.scaleFor(scale);
        for (int i = 0; i < count; i++) d.hint(c, button[i], word[i], x0 + xs[i], cy0 + ls[i] * step, i == 0 && button[i] == primary);
        // (L2 and R2 page the grid)
        if (page && tab == APPS && l2 != null) {
            float x = x0 + xs[4], cy = cy0 + ls[4] * step;
            x += d.hint(c, l2, "", x, cy, false) + 6 * dp;
            d.hint(c, r2, pageWord, x, cy, false);
        }
        if (selOn && sel != null) d.hint(c, sel, wGames, x0 + xs[5], cy0 + ls[5] * step, false);
        d.scaleBack();
    }

    /**
     * Whether Select can hand the pad to the top screen (Screens.selectOffered: its Home there, its display on): the foot
     * offers it only then, and its room goes to the other hints meanwhile. Told by BottomActivity as displays change.
     */
    public void setOther(boolean on) {
        if (on == other) return;
        other = on;
        if (footFit()) focusChanged(false);
        hints();
        nodes.changed();
        invalidate();
    }
    private boolean other = true;

    /**
     * The Running tab: the task used last as one large card (its last picture under a scrim, what it is, its name,
     * its system and play time when it is a game, and Resume), the others as small cards with a close button each,
     * and Close all. current: the tab shown (the focus is in it); a: its opacity
     */
    private void drawRunning(Canvas c, boolean current, float a) {
        Tokens t = d.t;
        float dp = d.dp, W = getWidth();
        // the reflow (a task closed or come): this tab's, else at rest
        boolean mine = goneTab == RUNNING;
        float rp = mine ? reflow.value : 1f, ri = mine ? reflowIn.value : 1f, re = mine ? reflowEnter.value : 1f;
        if (mine) {
            // a card closed: where it was, shrinking and fading away (effects: no overshoot) as the others close up
            for (int k = 0; k < goneCount; k++) {
                Tile tile = gone[k];
                float s = REFLOW_SCALE + (1f - REFLOW_SCALE) * (1f - ri);
                if (tile.was == 0) drawLarge(c, tile, a * (1f - ri), s, 0f, 0f, false);
                else drawSmall(c, tile, smallX(tile.was), 0f, a * (1f - ri), s, 0f);
            }
        }
        if (running.isEmpty()) {
            d.fade = a * in.alpha(ENTER_ITEMS) * ri;
            runEmpty(emptyPick);
            String s1 = emptyPick[0], s2 = emptyPick[1];
            float cy = (NOW_TOP + 104) * dp;
            d.fill.setColor(d.f(t.surfaceContainerHigh));
            c.drawCircle(W / 2, cy, 40 * dp, d.fill);
            d.stack(c, W / 2, cy, 52 * dp, t.primary);
            emptyWords(c, s1, s2, cy);
            drawFoot(c);
            d.fade = 1f;
            return;
        }
        boolean lit = current && area == ITEMS && ringAlpha.target > 0, leftHere = prevTab == RUNNING && prevArea == ITEMS && growOut.value > 0.001f;

        // the large card (a task new to it fades and grows in)
        Tile np = running.get(0);
        float delay = current ? itemDelay(0) : 0f, lift = in.rise(delay) * ENTER_RISE * dp;
        boolean focused = lit && index == 0, leaving = !focused && leftHere && prevIndex == 0, fresh = mine && np.was != 0;
        float g = focused ? grow.value : leaving ? growOut.value : 0f;
        drawLarge(c, np, a * in.alpha(delay) * (fresh ? re : 1f), (fresh ? REFLOW_SCALE + (1f - REFLOW_SCALE) * re : 1f) * (focused ? pressScale() : 1f), g, lift, true);

        // the others: small cards with their last picture (or a plate), their name and a close button; those that
        // stay slide from where they were to their place, a new one fades and grows in
        for (int i = 1; i < running.size(); i++) {
            Tile tile = running.get(i);
            float x = smallX(i), k = 1f, al = 1f;
            if (mine && tile.was >= 1) x += (smallX(tile.was) - x) * (1f - rp);
            else if (mine) { al = re; k = REFLOW_SCALE + (1f - REFLOW_SCALE) * re; }
            if (x > W || x + RUN_W * dp < 0) continue;
            delay = current ? itemDelay(i) : 0f;
            focused = lit && index == i;
            leaving = !focused && leftHere && prevIndex == i;
            g = focused ? grow.value : leaving ? growOut.value : 0f;
            drawSmall(c, tile, x, in.rise(delay) * ENTER_RISE * dp, a * in.alpha(delay) * al, k * (focused ? pressScale() : 1f), g);
        }
        // "Also running" over them, and Close all at the line's end (they come in after the cards)
        float rest = current ? ENTER_ITEMS + ENTER_ROW_STEP * Math.min(running.size(), 4) : 0f, rise = in.rise(rest) * ENTER_RISE * dp;
        d.fade = a * in.alpha(rest);
        if (running.size() > 1) d.label(c, wAlso, SIDE * dp, ALSO_BASE * dp + rise, Tokens.TITLE_MEDIUM, d.medium, t.onSurfaceVariant);
        float cw = clearW(), x = W - SIDE * dp - cw, y = clearTop() + rise;
        d.round(c, x, y, x + cw, y + CLEAR_H * dp, Tokens.PILL, t.surfaceContainerHigh);
        d.label(c, wCloseAll, x + 16 * dp, y + CLEAR_H * dp / 2 + 5 * d.sp, Tokens.LABEL_LARGE, d.medium, t.onSurface);
        drawFoot(c);
        d.fade = 1f;
    }

    // the empty state's words as last wrapped (for, at): its second line on up to two lines of the screen's width
    private String emptyFor;
    private float emptyAt = -1;
    private final String[] empty2 = new String[2];

    /**
     * Safe mode's chip in the status row, between the clock (from l) and the signal (to r): "Safe mode" on a tonal pill
     * (tertiary container: calm, not an error), then what it means in the row's remaining room, cut there (once per
     * width: safeCut). A row too narrow for the line keeps the chip; one too narrow for the chip cuts its word.
     */
    /** the bell (its count) and the player (its title and buttons): in the status row, over the chrome's fade */
    private void drawStatusButtons(Canvas c) {
        Tokens t = d.t;
        float dp = d.dp, cy = S_CY * dp, base = d.fade;
        for (int i = 0; i < sCount; i++) {
            int k = sKind[i];
            float cx = (sL[i] + sR[i]) / 2;
            if (k == S_BELL) {
                d.fade = base * bellIn.value;
                float g = 1f + 0.12f * Math.max(-1f, Math.min(1f, bellPulse.value));
                d.round(c, sL[i], cy - S_SIZE / 2 * dp, sR[i], cy + S_SIZE / 2 * dp, S_SIZE * dp / 2, t.surfaceContainerHigh);
                d.bell(c, cx, cy - 1 * dp, g * dp, t.onSurface);
                if (badge != null) {
                    // the count: a small primary pill on the bell's shoulder (M3's badge), the language's digits
                    float bw = Math.max(16 * dp, d.width(badge, Tokens.LABEL_SMALL, d.medium) + 8 * dp), bx = cx + 6 * dp, by = cy - 16 * dp;
                    d.round(c, bx, by, bx + bw, by + 16 * dp, 8 * dp, t.primary);
                    d.label(c, badge, bx + (bw - d.width(badge, Tokens.LABEL_SMALL, d.medium)) / 2, by + 8 * dp + 4 * d.sp, Tokens.LABEL_SMALL, d.medium, t.onPrimary);
                }
            }
        }
        if (playerIn.value > 0.004f && mediaTitle != null) {
            d.fade = base * playerIn.value;
            float size = S_SIZE * dp;
            for (int j = 0; j < 3; j++) {
                int k = mKind[j];
                float cx = mL[j] + size / 2;
                if (k == S_PLAY) {
                    d.round(c, cx - 18 * dp, cy - 18 * dp, cx + 18 * dp, cy + 18 * dp, 18 * dp, t.primary);
                    d.media(c, Draw.MEDIA_PLAY, playIcon.value, cx, cy, dp, t.onPrimary);
                } else d.media(c, k == S_PREV ? Draw.MEDIA_PREV : Draw.MEDIA_NEXT, 0f, cx, cy, dp, t.onSurface);
            }
        }
        if (mediaCut != null && playerIn.value > 0.004f) {
            d.fade = base * playerIn.value;
            d.label(c, mediaCut, titleL, cy + 5 * d.sp, Tokens.LABEL_LARGE, d.medium, t.onSurfaceVariant);
        }
        d.fade = base;
    }

    private void drawSafe(Canvas c, float l, float r) {
        Tokens t = d.t;
        float dp = d.dp, pad = 12 * dp, h = 28 * dp, top = 24.5f * dp - h / 2, base = 24.5f * dp + 5 * d.sp;
        if (r - l < 2 * pad + 16 * dp) return;
        float ww = d.width(wSafe, Tokens.LABEL_LARGE, d.medium), cw = Math.min(ww + 2 * pad, r - l);
        d.round(c, l, top, l + cw, top + h, Tokens.PILL, t.tertiaryContainer);
        // (the chip's word, whole or cut to the chip: the same cache as the line's, keyed by its own width)
        String word = wSafe;
        if (ww > cw - 2 * pad) {
            d.text.setTypeface(d.medium);
            d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
            if (safeAt != -2 - cw) { safeAt = -2 - cw; safeCut = d.cut(wSafe, cw - 2 * pad); }
            word = safeCut;
        }
        d.label(c, word, l + pad, base, Tokens.LABEL_LARGE, d.medium, t.onTertiaryContainer);
        float bl = l + cw + 8 * dp, room = r - bl;
        if (word != wSafe || room < 48 * dp) return;
        d.text.setTypeface(d.regular);
        d.text.setTextSize(Tokens.BODY_MEDIUM * d.sp);
        if (safeAt != room) { safeAt = room; safeCut = d.cut(wSafeBody, room); }
        d.label(c, safeCut, bl, base, Tokens.BODY_MEDIUM, d.regular, t.onSurfaceVariant);
    }

    /** an empty tab's title and what to do, under its disc (cy): centred, the second line wrapped to the screen */
    private void emptyWords(Canvas c, String s1, String s2, float cy) {
        Tokens t = d.t;
        float dp = d.dp, W = getWidth(), max = W - 2 * SIDE * dp;
        float base = cy + 52 * dp + 32 * d.sp;
        d.text.setTypeface(d.regular);
        d.text.setTextSize(Tokens.TITLE_LARGE * d.sp);
        if (emptyFor != s1) { emptyFor = s1; emptyAt = -1; empty1 = d.cut(s1, max); }
        d.label(c, empty1, (W - d.width(empty1, Tokens.TITLE_LARGE, d.regular)) / 2, base, Tokens.TITLE_LARGE, d.regular, t.onSurface);
        d.text.setTextSize(Tokens.BODY_MEDIUM * d.sp);
        if (empty2For != s2 || emptyAt != max) { empty2For = s2; emptyAt = max; d.split(s2, max, empty2); }
        base += 26 * d.sp;
        for (int i = 0; i < 2 && empty2[i] != null; i++, base += 20 * d.sp)
            d.label(c, empty2[i], (W - d.width(empty2[i], Tokens.BODY_MEDIUM, d.regular)) / 2, base, Tokens.BODY_MEDIUM, d.regular, t.onSurfaceVariant);
    }
    private String empty1, empty2For;

    /** a small card's left edge at rest: card i of the list (1, the first under the large one), scrolled */
    private float smallX(int i) { return SIDE * d.dp + (i - 1) * (RUN_W + 16) * d.dp - runScroll.value; }

    /**
     * The large card: the task's last picture under a scrim (or a plate), what it is, its name, its system and play
     * time when it is a game, and Resume. alpha: its opacity; s: a scale about its centre (a press, the reflow); g: its
     * share of the focus (it grows by NOW_SCALE); lift: the entrance's rise; actions: Resume drawn (not on a closing one)
     */
    // the large card's facts' line as last cut (for a fact and a width)
    private String factFor, factCut;
    private float factAt = -1;

    private void drawLarge(Canvas c, Tile np, float alpha, float s, float g, float lift, boolean actions) {
        if (alpha <= 0.004f) return;
        Tokens t = d.t;
        float dp = d.dp, W = getWidth();
        d.fade = alpha;
        float k = (1 + (NOW_SCALE - 1) * g) * s;
        float w0 = W - 2 * SIDE * dp, w = w0 * k, h = NOW_H * dp * k, cx = W / 2, cy = (NOW_TOP + NOW_H / 2) * dp + lift;
        float l = cx - w / 2, tp = cy - h / 2, rt = cx + w / 2, b = cy + h / 2, rad = Tokens.CARD_FOCUSED * dp;
        boolean art = np.image != null;
        d.lift(c, l, tp, rt, b, rad, 0.5f + 0.5f * Math.max(0f, Math.min(1f, g)));
        if (art) d.art(c, np, l, tp, rt, b, rad, b - tp);
        else d.plate(c, np, l, tp, rt, b, rad, cx, tp + h * 0.36f, 72 * dp);
        int ink = art ? 0xFFFFFFFF : d.onContainer(np), ink2 = art ? 0xD9FFFFFF : Draw.withAlpha(d.onContainer(np), 0.85f);
        // (a task that is a game has its system as the subtitle: BottomActivity names the game being played)
        String what = np.subtitle != null ? wNowPlaying : wLastOpened;
        float sw = d.width(what, Tokens.LABEL_MEDIUM, d.medium) + 20 * dp;
        float sp = d.sp;
        d.round(c, l + 16 * dp, tp + 16 * dp, l + 16 * dp + sw, tp + 16 * dp + 24 * sp, Tokens.PILL, t.primary);
        d.label(c, what, l + 26 * dp, tp + 16 * dp + 16.3f * sp, Tokens.LABEL_MEDIUM, d.medium, t.onPrimary);
        float aw = (8 + 8 + 20) * dp + 24 * sp + d.width(wResume, Tokens.TITLE_MEDIUM, d.medium), ah = 16 * dp + 24 * sp;
        // (the facts' line and the name over it, from the card's foot up, as tall as their words)
        float factBase = b - 16 * dp - 7.5f * sp;
        boolean facts = np.subtitle != null || np.meta != null;
        d.text.setTypeface(d.medium);
        // (the name is the card's headline: it grows with the font less than the rest, as Android's own scaling
        // treats large type, so a long name still has a line of its own at the largest scale)
        d.text.setTextSize(Tokens.HEADLINE_MEDIUM * d.dp * Math.min(fs, HERO_FONT_MAX));
        d.text.setColor(d.f(ink));
        d.textIn(c, np, l + 20 * dp, facts ? factBase - 12.5f * dp - 14 * sp : b - 28 * dp, w0 - 60 * dp - aw);
        if (facts) {
            d.system(np);
            float bw = np.subtitle != null ? d.badge(c, np.code, l + 20 * dp, factBase - 14.5f * sp, np.accent) : 0;
            String fact = np.meta != null ? np.meta : np.subtitle;
            float fx = l + 20 * dp + (bw > 0 ? bw + 8 * dp : 0), room = w0 - 56 * dp - aw - (bw > 0 ? bw + 8 * dp : 0);
            // (cut to what is left of Resume, once per fact and width: a long play time or system never runs under it)
            if (fact != factFor || room != factAt) {
                d.text.setTypeface(d.medium);
                d.text.setTextSize(Tokens.LABEL_LARGE * d.sp);
                factCut = d.cut(fact, room);
                factFor = fact;
                factAt = room;
            }
            d.label(c, factCut, fx, factBase, Tokens.LABEL_LARGE, d.medium, ink2);
        }
        if (!actions) return;
        float ax = rt - 20 * dp - aw, ay = b - 20 * dp - ah;
        d.round(c, ax, ay, ax + aw, ay + ah, Tokens.PILL, t.primary);
        float f0 = d.fade;
        d.fade = f0 * padGlyphs.value;
        if (d.fade > 0.004f) d.button(c, bA, ax + 8 * dp, ay + ah / 2, 24 * sp, t.onPrimary, t.primary);
        d.fade = f0;
        d.label(c, wResume, ax + 16 * dp + 24 * sp, ay + ah / 2 + 5.5f * sp, Tokens.TITLE_MEDIUM, d.medium, t.onPrimary);
    }

    /**
     * A small card at x (its left edge at rest): its last picture (or a plate), its name and a close button. lift: the
     * entrance's rise; alpha: its opacity; s: a scale about its centre (a press, the reflow); g: its share of the focus
     */
    private void drawSmall(Canvas c, Tile tile, float x, float lift, float alpha, float s, float g) {
        if (alpha <= 0.004f) return;
        Tokens t = d.t;
        float dp = d.dp, top = RUN_TOP * dp;
        d.fade = alpha;
        float k = (1 + (Tokens.FOCUS_SCALE - 1) * g) * s;
        float w = RUN_W * dp * k, h = RUN_H * dp * k, cx = x + RUN_W * dp / 2, cy = top + lift + RUN_H * dp / 2;
        float l = cx - w / 2, tp = cy - h / 2, rad = Tokens.CORNER_LARGE * dp * k;
        float on = Math.max(0f, Math.min(1f, g));
        d.shadow(c, l, tp, l + w, tp + h, rad, g);
        d.round(c, l, tp, l + w, tp + h, rad, Draw.mix(t.surfaceContainerHigh, t.secondaryContainer, on));
        float pad = 8 * dp * k, thumbH = RUN_THUMB * dp * k, foot = tp + pad + thumbH + RUN_FOOT * dp * k / 2;
        if (tile.image != null) d.art(c, tile, l + pad, tp + pad, l + w - pad, tp + pad + thumbH, rad - pad, 0);
        else d.plate(c, tile, l + pad, tp + pad, l + w - pad, tp + pad + thumbH, rad - pad, cx, tp + pad + thumbH / 2, 48 * dp * k);
        int name = Draw.mix(t.onSurface, t.onSecondaryContainer, on);
        d.text.setTypeface(d.medium);
        d.text.setTextSize(Tokens.TITLE_SMALL * d.sp);
        d.text.setColor(d.f(name));
        d.textIn(c, tile, l + 14 * dp, foot + 1 * dp + 4 * (d.sp - dp), RUN_W * dp - 60 * dp);
        float bx = l + w - 24 * dp * k, by = foot - 4 * dp;
        d.fill.setColor(d.f(Draw.mix(t.surfaceContainerHighest, Draw.withAlpha(t.onSecondaryContainer, 0.14f), on)));
        c.drawCircle(bx, by, 12 * dp * k, d.fill);
        d.cross(c, bx, by, 8 * dp * k, name);
    }
}
