package org.hypnos.thormenu;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.List;

/**
 * The menu, drawn by one view in the launcher's Material 3 (Android 17) style, with Theme17's tokens:
 *   - the header: the tabs (Mode, Task, Settings) as a segmented button whose selection slides; the game's name; the
 *     statistics in a chip;
 *   - the current tab's rows in a 28 dp surface container, each row a tonal card (16 dp) with a Material 3 slider,
 *     switch, choice or action;
 *   - the bar: four full-pill buttons (Return to game, Home, Screenshot, Close game).
 * Gamepad focus is one highlight that moves between rows and buttons on a spring: the focused item grows by the same
 * amount on every side (1.06 of its height), its card morphs from 16 to 28 dp; the highlight (secondaryContainer and
 * a 3 dp primary outline 3 dp outside it) keeps its full opacity as it moves, only the words' colour fades (effects).
 *
 * Motion (Material 3 Expressive: springs only, Theme17): the view draws its own way in and out, so the window has no
 * animation of its own. In: the scrim fades in (effects); the panel rises from the bottom edge (the Thor key's
 * edge) and grows from 0.92 (spatial default); then the tabs, the title and chip, each visible row and each bar
 * button fade in and rise, one after another (Theme17.STAGGER_MS apart, each on its own spring). Out (about 215 ms,
 * effects-led): everything fades on effects default while the panel sinks and shrinks a little (standard spatial
 * fast); the host's window goes when the fade is at rest. A tab change is a fade-through: the old page fades out
 * (effects fast) sliding away while the new page's rows come in from the side, staggered, so a page is always on
 * screen. The list scrolls on a spring (standard spatial default); rows that come, go or move when the model changes
 * (an app closed, the list read) fade in, fade out and slide to their new places, the focus staying on its row or
 * button. A press squeezes the item to 0.94 and back (spatial fast); a switch's thumb moves and morphs from a
 * circle to the HypnOS cookie when it turns on (Shapes, the morph spring); a stepped slider's handle springs to its
 * new place; a wait shows Material 3's loading indicator (Shapes.loading) once it lasts 150 ms.
 *
 * Frame pacing: one view and a canvas (nothing to inflate or lay out); onDraw allocates nothing (strings are made
 * when values change; Paint, RectF, Path and the radii are fields; springs are closed-form, Theme17.Spring; shapes
 * are precomputed tables). It invalidates per frame only while a spring is moving or a loading indicator turns.
 * Time is animator time (ValueAnimator.getDurationScale(); 0: every spring at rest at once, the indicator still).
 * Input never waits on an animation: keys act on the model from the first frame.
 *
 * The pad: up and down move through the rows and on to the bar, and round again (up from the first row is the bar,
 * down from the bar the first row); left and right change a row (or move along the bar); A changes a choice or a
 * switch, or runs an action; B closes (back to the game); L1 and R1 change the tab; Y takes a screenshot and X closes
 * the game (asked once), from anywhere in the menu, except on an app's row of the Apps tab, where X closes that app
 * (asked once too: the row says "Press X again"). Every button that does something is drawn where it acts: L1 and
 * R1 beside the tabs, B, Y and X in the bar's buttons, and what the d-pad, A (and X on an app's row) do to the focused
 * item in the line at the foot, beside one plain sentence on what the item is (Row.help). A dimmed row says why on a
 * second line under its label (Row.offShort), and in a whole sentence at the foot while focused (Row.off).
 * Any controller (Xbox, PlayStation, Switch layouts: Android's KEYCODE_BUTTON_* and axes): its left stick and its
 * d-pad's hat move as the d-pad does, repeating while held (Inputs.Stick), L2 and R2 (analog past half way, or
 * digital) move a page. Touch: tap a tab, a row (a choice moves on) or a button; drag a slider; drag the list.
 * A keyboard: the arrows as the d-pad, Tab and Shift+Tab through every item, Enter or Space as A, Esc as B, Page Up
 * and Page Down a page, Home and End the first and last row, Ctrl+Tab (and Ctrl+Page Down) the next tab, Delete as
 * X on an app's row. A mouse or touchpad: the item under the pointer is lit (a hover state layer, not the focus,
 * until clicked), a click is a tap, the wheel or two fingers scroll the list (sprung), a right click is X on an
 * app's row, the pointer is a hand over what acts. The hints follow the last input (Inputs.ofKey, ofPointer): the
 * pad's buttons for a pad, the keys for a keyboard, none for a mouse, crossfading, nothing moving.
 */
final class MenuView extends View {
    interface Callbacks {
        void changed(Row r);     // a row's value changed: apply it
        void action(Row r);      // an action row was pressed
        void footer(int i);      // a bar button
        void tab(int i);         // the tab changed (the switcher reloads)
        void close();            // B, back to the game
        /** X on a row: true if the row has a close of its own (an app on the Apps tab), else X is Close game */
        default boolean closeRow(Row r) { return false; }
        /** the view's size changed (HypnOS settings: Help's layout depends on the room it has) */
        default void resized() { }
    }

    // (the words: string resources, resolved by words() when the view is made and when the configuration changes,
    // never while drawing)
    static final int[] FOOTER = { R.string.menu_resume, R.string.menu_home, R.string.menu_screenshot, R.string.menu_close_game };
    /** the button that does the same from anywhere in the menu (0: none; Home is the Home button's) */
    static final int[] FOOTER_KEY = { R.string.btn_b, 0, R.string.btn_y, R.string.btn_x };
    static final int[] FOOTER_HELP = { R.string.menu_resume_help, R.string.menu_home_help, R.string.menu_screenshot_help,
        R.string.menu_close_game_help };
    static final int RESUME = 0, SCREENSHOT = 2, CLOSE_GAME = 3;
    // what the pad does to the focused item, for the line at the foot
    static final int HINT_ADJUST = R.string.hint_adjust, HINT_CHANGE = R.string.hint_change, HINT_SWITCH = R.string.hint_switch,
        HINT_SELECT = R.string.hint_select, HINT_CLOSE = R.string.hint_close;
    /** an app row's X asking (Menu.closeRow), in place of its value */
    static String askRow() { return Str.t(R.string.menu_ask_row); }

    // the entrance's choreography (ms after the first frame): what comes in when
    static final long TABS_AT = 30, HEADER_AT = 60, ROWS_AT = 90, FOOTER_AT = 120;
    /** the visible rows that stagger (any below them come in with the last) */
    static final int STAGGERED = 9;
    /** a page change fades through: the new page's rows start this long after the old page starts to fade (ms) */
    static final long THROUGH_MS = 30;
    /** words replaced in the same place (the foot's sentence, the chip's, a button's label) wait longer: the old words
     *  are nearly gone (effects fast, under a twentieth) before the new ones come, and what is left of them goes as the
     *  new ones come, so the two never read on top of each other (Material's fade through: out, then in) */
    static final long WORDS_THROUGH_MS = 80;
    /** the rows of a page the view keeps track of as drawn (past it rows don't animate their moves); rows leaving */
    private static final int MAX_ROWS = 64, MAX_LEAVING = 8;

    private final Callbacks cb;
    /** the accessibility services' view of what is drawn (MenuNodes) */
    final MenuNodes nodes = new MenuNodes(this);
    /** the display's density and the font's (density times the font scale): a configuration change can change both */
    private float dp, sp;
    private Theme17 theme;
    private String[] tabs = new String[0];
    private List<Row>[] rows;
    private int tab, sel;           // sel: a row index, or rows.size() + i for bar button i
    /** how many rows sel was counted against (a list that changes keeps a bar button focused where it is) */
    private int selN = -1;
    private String stats = "", title = "";
    /** the title being replaced: it fades out (effects fast) before the new one comes */
    private String titleOld = "";
    /** it was a page's heading (at the left) rather than the menu's game (at the right); when the new one comes in */
    private boolean titleOldHead;
    private long titleInAt = -1;
    private boolean hasGame = true, confirm;
    private Drawable[] icons;       // per row of the iconsTab tab, or null
    private int iconsTab = -1;
    private long iconsAt = -1;
    // the bar's buttons (the Thor menu's by default; HypnOS settings gives its own: setHub)
    private String[] footer, footerKey, footerHelp;
    /** the Thor menu's bar (footer is HypnOS settings' own in hub mode) */
    private String[] menuFooter, menuKeys, menuHelp;
    // the words drawn and said (words()): with no game behind the menu, Close game asking, the foot's hints, badges
    private String noGame, noGameHelp, confirmWord, confirmHelp, offNoGame, hAdjust, hChange, hSwitch, hSelect, hClose,
        pane, kL1, kR1, kX, kA, kEnter, kDel;

    // ---- every kind of input (Inputs) ----------------------------------------------------------------------------
    /** what the last input came from (Inputs.PAD, KEYS, POINTER; a finger changes nothing): the hints are its */
    private int inputKind = Inputs.PAD;
    /** the pad's badges (the bar's, the tabs' shoulders) fade with the kind: their opacity when it changed, and when */
    private float glyphFrom = 1;
    private long glyphAt = -1;
    /** the item under the mouse (a row, n + a bar button, TAB_HOVER + a tab; NO_HOVER), the one it left, since when,
     *  and how lit that one was then (each fades on effects fast: the M3 hover state layer) */
    static final int NO_HOVER = -1, TAB_HOVER = 10000;
    private int hover = NO_HOVER, hoverOld = NO_HOVER;
    private long hoverAt = -1;
    private float hoverOldA;
    /** the M3 hover state layer's opacity (on onSurface) */
    static final float HOVER_LAYER = 0.08f;
    /** a mouse wheel's notch scrolls this far (dp: ViewConfiguration's own scroll factor) */
    static final float WHEEL_DP = 64;
    private final Inputs.Timer repeatTimer = new Inputs.Timer() {
        @Override public void schedule(Runnable r, long ms) { postDelayed(r, ms); }
        @Override public void cancel(Runnable r) { removeCallbacks(r); }
    };
    /** a controller's left stick and its d-pad's hat (each a held direction, repeating), its analog triggers */
    private final Inputs.Stick stick = new Inputs.Stick(repeatTimer, this::padStep), hat = new Inputs.Stick(repeatTimer, this::padStep);
    private final Inputs.Trigger l2 = new Inputs.Trigger(), r2 = new Inputs.Trigger();
    private PointerIcon hand;
    private int wordsOf = -1;
    /**
     * The layout runs right to left (the configuration's direction: Arabic, Hebrew, ar-XB): the whole view is drawn
     * mirrored, the M3 way (rows and their text from the right, the tabs, the bar and the foot's two groups swapped, a
     * slider filling from the right, a switch on at the left), while the words themselves, the app icons and the pad's
     * drawing are drawn the right way round at their mirrored places (counter-flipped). The pad's left and right keep
     * meaning the screen's left and right.
     */
    private boolean rtl;
    /** the system's "High contrast text": every text pure black or white with an outline of the other (glyphs) */
    private boolean hct;
    /** HypnOS settings (HubModel): no game behind it, pages instead of a fixed set of tabs, X and Y do nothing */
    private boolean hub;
    /** the pad's drawing (PadArt): ART_SIDE beside the rows (the Controller page), ART_FULL the page itself (Help) */
    static final int ART_NONE = 0, ART_SIDE = 1, ART_FULL = 2;
    private PadArt art;
    private int artMode, lit, litFrom, forced;
    private long litAt = -1;
    private Guide.Label[] guide;    // ART_FULL: the labels around the drawing (Guide.PAGES[i])
    // the drawing as the last frame drew it: a page change takes the page shown (the new page's drawing is set first)
    private int drawnArt;
    private Guide.Label[] drawnGuide;
    /** the art the rows are laid out beside (artMode, but the leaving page's while that is drawn) */
    private int layoutArt;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG), value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tabP = new Paint(Paint.ANTI_ALIAS_FLAG), titleP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintP = new Paint(Paint.ANTI_ALIAS_FLAG), helpP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subP = new Paint(Paint.ANTI_ALIAS_FLAG);    // a dimmed row's reason, under its label
    private final Paint headP = new Paint(Paint.ANTI_ALIAS_FLAG);   // a settings page's name
    private final RectF rect = new RectF(), ringRect = new RectF();
    private final Path path = new Path(), box = new Path(), shape = new Path(), clip = new Path();
    private final float[] radii = new float[8];

    // layout (px)
    // (worked out from the density and the font scale: metrics(), again on a configuration change)
    private float pad, tabTop, tabH, chipTop, chipH, headerH, footerH, btnH, rowH, gap, inset, trackH;
    /** a group heading's height above its first row; the foot line's height; a shoulder badge's width and its gap */
    private float secH, hintH, keyW, keyGap;
    /** a pad button's badge's half height (10 dp at the default font scale) */
    private float badgeH;
    /** where this page's slider tracks start (the same for every slider of a page; worked out per frame) */
    private float trackX0;

    // motion (uptime ms; -1: not yet / none)
    private long openAt = -1, closeAt = -1, tabAt = -1, focusAt = -1, rowsAt = -1, titleAt = -1, statsAt = -1,
        statsWaitAt = -1, pressAt = -1, releaseAt = -1, confirmAt = -1, chipAt = -1, helpAt = -1;
    private Runnable onClosed;
    private final Runnable closeFallback = this::finishClose;
    private int tabFrom, selFrom = -1, rowsDir, pressed = -1, lastCount = -1;
    private final RectF hl = new RectF(), hlFrom = new RectF(), hlTo = new RectF();
    private float hlRadius, hlFromRadius, hlToRadius;
    /** the highlight's speed when its move started (px/s: left, top, right, bottom, corner), carried from the move a
     *  key interrupted, so it never stops for a frame; and the scroll offset its start was last drawn at */
    private final float[] hlV = new float[5];
    private float hlDy;
    /** the highlight was drawn; it was on a row (it moves with the list's scroll); the scroll it was drawn at */
    private boolean hlValid, hlOnRow, hlFromRow;
    private float hlFromScroll;
    // the list's scroll: where it rests (scroll), where it springs from (scrollFrom, at scrollAt), where it is drawn (sc)
    private float scroll, scrollFrom, sc, scrollV;
    private long scrollAt = -1;
    /** the tabs' selection: where it springs from (in tabs) and the speed it had then (tabs/s), at tabAt */
    private float segFrom, segV;
    // the chip: its width springs from chipFrom (at chipAt) to the new text's; the old text fades out (statsOld)
    private float chipW = -1, chipFrom;
    private String statsOld = "";
    // the foot line: the sentence and the hints, the old ones fading out while the new fade in
    private String help = "", helpOld = "";
    private int hints = -1, hintsOld = -1;
    // the rows as last drawn (for a list that changes: who moved, who went)
    private final Row[] drawn = new Row[MAX_ROWS];
    private int nDrawn, drawnTab = -1;
    private final boolean[] kept = new boolean[MAX_ROWS];
    private Row focusRow;           // the focused row as last drawn (a list that changes keeps it focused)
    // rows taken out of the list, drawn where they were while they fade
    private final Row[] leaving = new Row[MAX_LEAVING];
    private final float[] leavingY = new float[MAX_LEAVING];
    private final long[] leavingAt = new long[MAX_LEAVING];
    private final Drawable[] leavingIcon = new Drawable[MAX_LEAVING];
    private int nLeaving;
    // the page that was shown before a tab or page change, drawn leaving (fading, sliding away) under the new one
    private final Row[] outRows = new Row[MAX_ROWS];
    private final float[] outY = new float[MAX_ROWS];
    private final Drawable[] outIcons = new Drawable[MAX_ROWS];
    private int nOut, outArt, outDir;
    private Guide.Label[] outGuide;
    private long outAt = -1;
    private float outTrackX0;
    // per frame: the time, whether anything still moves, the menu's opacity (the exit), and the item being drawn's
    // opacity and offset
    private long now;
    private boolean moving;
    private float out = 1, a = 1, ox, oy;
    // a switch as drawn: size (spatial fast), position (standard spatial), track color (effects), thumb color (effects
    // fast), shape (morph)
    private float swQ, swX, swE, swT, swM;

    MenuView(Context c, Callbacks cb, Theme17 theme) {
        super(c);
        this.cb = cb;
        this.theme = theme;
        metrics(c.getResources().getDisplayMetrics().density, c.getResources().getConfiguration().fontScale);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        setFocusable(true);
        setFocusableInTouchMode(true);
        words();
        Shapes.outline(shape, Shapes.CIRCLE, Shapes.CIRCLE, 0, 0, 0, 1, 0); // (sizes the morph path's storage now)
    }

    /** (the warm-up's view acts on nothing) */
    private static final Callbacks NONE = new Callbacks() {
        @Override public void changed(Row r) { }
        @Override public void action(Row r) { }
        @Override public void footer(int i) { }
        @Override public void tab(int i) { }
        @Override public void close() { }
    };

    /**
     * ThorMenu's start (Menu.warm: once, a few seconds after the process starts, on the main thread, never while the
     * menu is up): a menu made and drawn off screen into a recording nobody shows (canvas), every tab, a focus move,
     * then dropped. Without it, the first Thor key press after a boot pays for MenuView's classes being loaded and
     * initialised and its drawing run for the first time (tests/perf.sh "cold": about 190 ms between the key and the
     * first frame on the host's JVM, against 0.2 ms for any later press; on the device ART's interpreter until the JIT
     * has seen the code). With it, the first press costs about what any other does. Nothing is kept: rows are the
     * caller's throwaway copy, and the view, its paths and its words are garbage when this returns.
     */
    static void warm(Context c, String[] tabs, List<Row>[] rows, Theme17 t, Canvas canvas, int w, int h) {
        final MenuView v = new MenuView(c, NONE, t);
        v.layout(0, 0, w, h);
        v.setModel(tabs, rows);
        v.setTitle(" ");
        v.setGame(true);
        for (int i = 0; i < tabs.length; i++) {
            v.setTab(i);
            v.setStats(i == 0 ? "" : " "); // (the chip's loading indicator, then the chip)
            v.draw(canvas);
            v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
            v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN));
            v.draw(canvas);
        }
    }

    /**
     * Every size from the density and the font scale (at its start, and again on a configuration change: Settings'
     * display size or font size changed while the view is up).
     */
    private void metrics(float density, float fontScale) {
        dp = density;
        sp = dp * fontScale;
        pad = 16 * dp;
        // (with a larger font every row, tab, chip and button grows with its words, the Material way, from the sizes
        // at the default font scale: a dimmed row's two lines, a button's label, never squeezed into a fixed height)
        tabTop = 12 * dp; tabH = Math.max(44 * dp, 20 * sp + 12 * dp);
        chipTop = tabTop + tabH + 8 * dp; chipH = Math.max(28 * dp, 20 * sp + 8 * dp); headerH = chipTop + chipH + 8 * dp;
        hintH = Math.max(24 * dp, 17 * sp + 4 * dp); secH = Math.max(32 * dp, 20 * sp + 12 * dp); keyGap = 6 * dp;
        btnH = Math.max(44 * dp, 20 * sp + 16 * dp); footerH = btnH + 22 * dp + hintH;
        rowH = Math.max(52 * dp, 35 * sp + 16 * dp); gap = 4 * dp; inset = 8 * dp; trackH = 16 * dp;
        final Typeface medium = Typeface.create(Theme17.FAMILY_MEDIUM, Typeface.NORMAL);
        label.setTextSize(Theme17.BODY_LARGE * sp); label.setTypeface(Typeface.DEFAULT);
        value.setTextSize(Theme17.LABEL_LARGE * sp); value.setTypeface(medium);
        tabP.setTextSize(Theme17.LABEL_LARGE * sp); tabP.setTypeface(medium);
        titleP.setTextSize(Theme17.TITLE_MEDIUM * sp); titleP.setTypeface(medium);
        hintP.setTextSize(Theme17.LABEL_MEDIUM * sp); hintP.setTypeface(medium);
        helpP.setTextSize(Theme17.BODY_MEDIUM * sp); helpP.setTypeface(Typeface.DEFAULT);
        subP.setTextSize(Theme17.LABEL_MEDIUM * sp); subP.setTypeface(Typeface.DEFAULT);
        headP.setTextSize(Theme17.TITLE_LARGE * sp); headP.setTypeface(medium);
        // a pad button's badge: a disc (or a pill for L1, R1) as big as its letters need
        badgeH = Math.max(10 * dp, 10 * sp);
        keyW = Math.max(28 * dp, 28 * sp);
        tabsLaid = null; barLaid = null; fitsClear();
    }

    /** a configuration change: the new colors, and the words again if the language changed */
    void setTheme(Theme17 t) { theme = t; words(); invalidate(); }

    /**
     * A configuration change handled in place (the activities declare locale, fontScale, layoutDirection, density and
     * uiMode: docs/gaming-lineage/thormenu.md, "Surviving the lifecycle"): every size from the new density and font
     * scale, the words and the direction from Str (the caller has run Lang.apply), the colors; the tab, the focus and
     * the list's place kept, the focused row kept in view. Nothing is registered or kept from before: the old
     * drawing's layout and the text-fit cache are dropped with it.
     */
    void configure(float density, float fontScale, Theme17 t) {
        final float scrollDp = scroll / dp;
        metrics(density, fontScale);
        theme = t;
        words();
        if (art != null) { art = new PadArt(dp, sp); art.setHighContrast(hct); }
        nodes.changed();
        clampSel();
        hlValid = false; // (the highlight is where the new sizes put it, not sprung from the old place)
        scrollTo(clampScroll(scrollDp * dp), false);
        keepVisible();
        if (hub) cb.resized(); // (Help's labels round the drawing or as rows: at the new sizes)
        requestLayout();
        invalidate();
    }

    /**
     * What a process death mustn't lose (MenuActivity's and HubActivity's onSaveInstanceState, a few ints in the
     * Bundle, no bitmaps): the tab, the focused item, the list's place (in dp: a density change between keeps it).
     */
    int[] saveState() { return new int[] { tab, sel, Math.round(scroll / dp) }; }

    /** the state saveState gave, on a view made again (its rows set): the same tab, focus and place, at once */
    void restoreState(int[] s) {
        if (s == null || s.length < 3 || rows == null) return;
        tab = tabFrom = Math.max(0, Math.min(s[0], rows.length - 1));
        segFrom = tab; segV = 0; tabAt = -1;
        sel = s[1];
        clampSel();
        hlValid = false;
        scrollTo(clampScroll(s[2] * dp), false);
        keepVisible();
        // (the focused row is this one now, for a list read again later; the foot's words are its)
        selN = nRows();
        focusRow = sel < selN ? cur().get(sel) : null;
        iconsAt = -1;
        focusMoved(sel < selN);
        relight();
        nodes.tabChanged();
        invalidate();
    }

    /** a list place no further than the list's end */
    private float clampScroll(float y) {
        if (rows == null || nRows() == 0) return 0;
        final List<Row> rs = cur();
        final float area = boxBottom() - boxTop() - 2 * inset;
        return Math.max(0, Math.min(y, rowY(rs, rs.size() - 1) + rowH - area));
    }

    /** the words the view draws itself, in the configuration's language (Str): made again when they change */
    private void words() {
        if (wordsOf == Str.generation()) return;
        wordsOf = Str.generation();
        menuFooter = Str.all(FOOTER);
        menuKeys = new String[FOOTER_KEY.length];
        for (int i = 0; i < FOOTER_KEY.length; i++) menuKeys[i] = FOOTER_KEY[i] == 0 ? "" : Str.t(FOOTER_KEY[i]);
        menuHelp = Str.all(FOOTER_HELP);
        if (!hub) { footer = menuFooter; footerKey = menuKeys; footerHelp = menuHelp; }
        noGame = Str.t(R.string.menu_no_game); noGameHelp = Str.t(R.string.menu_no_game_help);
        confirmWord = Str.t(R.string.menu_confirm); confirmHelp = Str.t(R.string.menu_confirm_help);
        offNoGame = Str.t(Options.OFF_NO_GAME);
        hAdjust = Str.t(HINT_ADJUST); hChange = Str.t(HINT_CHANGE); hSwitch = Str.t(HINT_SWITCH); hSelect = Str.t(HINT_SELECT);
        hClose = Str.t(HINT_CLOSE);
        pane = Str.t(R.string.menu_pane);
        // (the window's name for the screen reader in the new language too; a page of HypnOS settings is its title)
        setAccessibilityPaneTitle(hub && !title.isEmpty() ? title : pane);
        kL1 = Str.t(R.string.btn_l1); kR1 = Str.t(R.string.btn_r1); kX = Str.t(R.string.btn_x); kA = Str.t(R.string.btn_a);
        kEnter = Str.t(R.string.key_enter); kDel = Str.t(R.string.key_del);
        rtl = Str.rtl();
    }

    /** "High contrast text" on or off (read when the menu opens and when the setting changes: Lang) */
    void setHighContrast(boolean on) {
        if (on == hct) return;
        hct = on;
        if (art != null) art.setHighContrast(on);
        invalidate();
    }
    boolean highContrast() { return hct; }
    boolean rtl() { return rtl; }

    /** HypnOS settings: its own bar (the first button is the way back, B), no game, X and Y unused */
    void setHub(String[] footer, String[] keys, String[] help) {
        hub = true;
        this.footer = footer; footerKey = keys; footerHelp = help;
        hasGame = false;
        // (the drawing's labels follow the font scale all the way: the drawing gives them room, PadArt.draw)
        art = new PadArt(dp, sp);
        art.setHighContrast(hct);
    }

    /**
     * A page of HypnOS settings in place of the one shown: its tabs (none, or Help's three), its rows, the focus, and
     * the way its rows come in (dir +1: a page opened, from the right, the old page leaving to the left; -1: back; 0:
     * in place: rows that stay move to their new places, rows that went fade out, new rows fade in).
     */
    void setPage(String[] tabs, List<Row>[] rows, int tab, int sel, int dir) {
        if (dir != 0) leave(dir);
        final boolean head = this.tabs.length == 0;
        this.tabs = tabs;
        tabsRoomFor(tabs.length);
        this.rows = rows;
        this.tab = tabFrom = Math.max(0, Math.min(tab, rows.length - 1));
        segFrom = this.tab; segV = 0;
        icons = null; iconsTab = -1; pressed = -1;
        if (dir != 0) {
            this.sel = sel;
            scrollTo(0, false);
            clampSel();
            if (hlValid) {
                titleAt = SystemClock.uptimeMillis(); rowsAt = titleAt + THROUGH_MS; rowsDir = dir;
                titleOld = title; titleOldHead = head; titleInAt = titleAt + (title.isEmpty() ? 0 : WORDS_THROUGH_MS);
            }
            selFrom = -1;
            focusMoved(false);
        } else {
            final int was = this.sel;
            relist(sel);
            if (this.sel != was) { selFrom = was; focusMoved(true); }
        }
        selN = nRows();
        if (getHeight() > 0) keepVisible();
        relight();
        nodes.changed();
        nodes.padMoved();
        invalidate();
    }

    /**
     * Help's labels have their room round the drawing (PadArt.guideScale) in this view, at its font scale: else
     * HubModel lists them as rows. Before the view is laid out, its display's size stands in for its own.
     */
    boolean guideFits(Guide.Label[] labels) {
        if (art == null) return true;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) {
            final android.util.DisplayMetrics m = getContext().getResources().getDisplayMetrics();
            w = m.widthPixels; h = m.heightPixels;
        }
        if (w <= 0 || h <= 0) return true;
        final float top = headerH + inset, bottom = h - footH() - inset;
        return art.guideScale(labels, pad + inset, top, w - pad - inset, bottom) > 0;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (hub && (w != oldW || h != oldH)) cb.resized();
    }

    /** the pad's drawing on this page (ART_*), and the labels around it when it is the page (Help) */
    void setArt(int mode, Guide.Label[] guide) { artMode = layoutArt = mode; this.guide = guide; relight(); invalidate(); }

    /** the controls lit on the drawing whatever the focus (the remap flow's pressed button); 0: the focused row's */
    void setLit(int mask) { forced = mask; release(); relight(); invalidate(); } // (a press the flow took is let go)

    private void relight() {
        final int n = nRows();
        final int want = forced != 0 ? forced : sel < n ? cur().get(sel).lit : 0;
        if (want == lit) return;
        litFrom = lit; lit = want; litAt = SystemClock.uptimeMillis();
    }
    int sel() { return sel; }

    void setModel(String[] tabs, List<Row>[] rows) {
        this.tabs = tabs;
        tabsRoomFor(tabs.length);
        this.rows = rows;
        if (tab >= tabs.length) tab = 0;
        // a page that was empty (loading) and now has rows: they come in, staggered
        final boolean arrived = lastCount == 0 && nRows() > 0 && closeAt < 0;
        final int was = sel;
        relist(-1);
        if (arrived) { rowsAt = SystemClock.uptimeMillis(); rowsDir = 0; }
        if (sel != was && sel < nRows() && was < selN) { selFrom = was; focusMoved(true); }
        selN = nRows();
        relight();
        nodes.changed();
        invalidate();
    }

    /**
     * The current page's list changed (read again, a row gone or come): the focus stays on its row (or bar button),
     * rows that stay spring from where they were drawn to their new places, rows that went fade out where they were,
     * new rows fade in. want >= 0: the focus the caller asks for instead.
     */
    private void relist(int want) {
        final List<Row> rs = cur();
        final int n = rs.size();
        if (want >= 0) sel = want;
        else if (selN >= 0 && sel >= selN) sel = n + (sel - selN); // (a bar button stays the one focused)
        else if (focusRow != null && sel < selN) {
            int at = -1;
            for (int i = 0; i < n && at < 0; i++) if (same(rs.get(i), focusRow)) at = i;
            sel = at >= 0 ? at : Math.min(sel, Math.max(0, n - 1));
            // (its row went: the highlight moves from where it is onto the row that takes its place, as that moves)
            if (at < 0) { selFrom = -1; focusMoved(true); }
        }
        clampSel();
        if (!hlValid || drawnTab != tab || nDrawn == 0) return;
        final long t = SystemClock.uptimeMillis();
        for (int j = 0; j < nDrawn; j++) kept[j] = false;
        for (int i = 0; i < n && i < MAX_ROWS; i++) {
            final Row r = rs.get(i);
            int j = -1;
            for (int q = 0; q < nDrawn && j < 0; q++) if (!kept[q] && same(drawn[q], r)) j = q;
            if (j < 0) { r.bornAt = t; continue; }
            kept[j] = true;
            final Row d = drawn[j];
            final float was = d.lastY + shift(d, t, false), y = rowY(rs, i);
            if (d != r) { r.flipAt = d.flipAt; r.flipQ = d.flipQ; r.flipE = d.flipE; r.flipM = d.flipM; r.bornAt = d.bornAt; }
            if (Math.abs(was - y) > 0.5f) { r.shiftFrom = was - y; r.shiftAt = t; }
            r.lastY = y;
        }
        for (int j = 0; j < nDrawn; j++) {
            if (kept[j]) continue;
            final Row d = drawn[j];
            final float y = d.lastY + shift(d, t, false);
            if (y + rowH < sc || y > sc + boxBottom() - boxTop()) continue; // (out of sight: nothing to see go)
            final int slot = nLeaving < MAX_LEAVING ? nLeaving++ : MAX_LEAVING - 1;
            leaving[slot] = d; leavingY[slot] = y; leavingAt[slot] = t;
            leavingIcon[slot] = icons != null && iconsTab == tab && j < icons.length ? icons[j] : null;
        }
        nDrawn = 0; // (until the next frame draws the new list)
    }

    /** the same row in a list read again: the same object, or the same key and label */
    private static boolean same(Row a, Row b) { return a == b || a.key.equals(b.key) && a.label.equals(b.label); }

    void setTab(int t) {
        if (t != tab && hlValid) {
            leave(t > tab ? 1 : -1);
            // (the selection springs on from where it is drawn, at its speed: a quick second R1 never makes it jump)
            final long now = SystemClock.uptimeMillis();
            final float st = since(tabAt, now);
            final Theme17.Spring sp = Theme17.SPATIAL_DEFAULT;
            final float shown = segFrom + (tab - segFrom) * sp.value(st) + segV * sp.kick(st);
            segV = sp.speed(st, segFrom, tab, segV);
            segFrom = shown;
            tabFrom = tab;
            tabAt = now;
            rowsAt = tabAt + THROUGH_MS;
            rowsDir = t > tab ? 1 : -1;
        } else { tabFrom = t; segFrom = t; segV = 0; }
        tab = t; sel = 0; scrollTo(0, false); focusMoved(false);
        hover = hoverOld = NO_HOVER; // (the rows under the mouse are another page's)
        selN = nRows();
        iconsAt = -1;
        nodes.tabChanged();
        invalidate();
    }
    int tab() { return tab; }

    /** the page shown now starts leaving (a tab or page change): it is drawn fading and sliding away (dir) */
    private void leave(int dir) {
        if (!hlValid || drawnTab < 0) return;
        final long t = SystemClock.uptimeMillis();
        nOut = Math.min(nDrawn, MAX_ROWS);
        for (int i = 0; i < nOut; i++) {
            outRows[i] = drawn[i];
            outY[i] = drawn[i].lastY + shift(drawn[i], t, false) - sc;
            outIcons[i] = icons != null && iconsTab == drawnTab && i < icons.length ? icons[i] : null;
        }
        outArt = drawnArt; outGuide = drawnGuide; outDir = dir; outTrackX0 = trackX0;
        outAt = t;
        nLeaving = 0;
    }

    void setStats(String s) {
        final long t = SystemClock.uptimeMillis();
        if (s.isEmpty()) { if (!stats.isEmpty() || statsWaitAt < 0) statsWaitAt = t; }
        else if (stats.isEmpty()) statsAt = t;
        if (!s.equals(stats)) {
            // (the chip's width springs to the new text's; the old text fades out as the new fades in)
            if (chipW >= 0 && hlValid) { chipFrom = chipW; chipAt = t; statsOld = stats; }
            else statsOld = "";
        }
        if (!s.equals(stats)) nodes.changed();
        stats = s;
        invalidate();
    }

    /**
     * The tag at the end of the statistics' line (round 10: "Game profile" while the game in front's profile holds;
     * "" none). It fades in and out on the effects spring; the chip beside it gives it room on the spatial one.
     */
    void setTag(String s) {
        s = s == null ? "" : s;
        if (s.equals(tag)) return;
        final long t = SystemClock.uptimeMillis();
        if (hlValid) {
            tagFrom = tagShown(t);
            tagOld = tag.isEmpty() ? tagOld : tag;
            tagAt = t;
            if (chipW >= 0) { chipFrom = chipW; chipAt = t; statsOld = ""; }
        } else { tagAt = -1; tagFrom = s.isEmpty() ? 0 : 1; }
        tag = s;
        nodes.changed();
        invalidate();
    }
    String tag() { return tag; }
    private String tag = "", tagOld = "";
    private long tagAt = -1;
    private float tagFrom;

    /** how much of the tag shows at t (0..1): toward 1 while there is one, 0 while not, on effects default */
    private float tagShown(long t) {
        final float to = tag.isEmpty() ? 0 : 1;
        if (tagAt < 0) return to;
        return lerp(tagFrom, to, spring(Theme17.EFFECTS_DEFAULT, since(tagAt, t)));
    }

    /** the tag's width with its padding (0: no tag, or none on its way out) */
    private float tagW(String s) { return s.isEmpty() ? 0 : width(hintP, s) + 20 * dp; }

    void setTitle(String s) {
        s = s == null ? "" : s;
        if (hlValid && !s.equals(title)) {
            final long t = SystemClock.uptimeMillis();
            if (t != titleAt) { titleOld = title; titleOldHead = tabs.length == 0; } // (else a page change just did)
            titleAt = t;
            titleInAt = t + (titleOld.isEmpty() ? 0 : WORDS_THROUGH_MS);
        }
        if (!s.equals(title)) nodes.changed();
        title = s;
        // (a page of HypnOS settings is a pane of its own: its name is said as it opens)
        if (hub) setAccessibilityPaneTitle(s.isEmpty() ? pane : s);
        invalidate();
    }
    /** the icons of the current tab's rows (the Apps tab's); they fade in over their places */
    void setIcons(Drawable[] d) {
        if ((icons == null || iconsTab != tab) && d != null && hlValid) iconsAt = SystemClock.uptimeMillis();
        icons = d; iconsTab = tab;
        invalidate();
    }

    /** is a game behind the menu: without one the first button closes the menu and Close game is off */
    void setGame(boolean has) { if (has != hasGame) nodes.changed(); hasGame = has; if (!has) confirm = false; invalidate(); }

    /** Close game asks ("Press again", in the error color) or no longer does; the button fades between the two */
    void setConfirm(boolean on) {
        on = on && hasGame;
        if (on != confirm && hlValid) confirmAt = SystemClock.uptimeMillis();
        if (on != confirm) nodes.changed();
        confirm = on;
        invalidate();
    }
    void reset() { sel = 0; scrollTo(0, false); }

    /**
     * Close: the exit plays (effects-led, about 215 ms in animator time), then done runs (the host takes the window
     * away); keys are no longer ours meanwhile. If no frame is drawn (the screen went off), done runs anyway, a
     * little after the exit would have ended.
     */
    void animateOut(Runnable done) {
        if (closeAt >= 0) return;
        letGo();
        onClosed = done;
        closeAt = SystemClock.uptimeMillis();
        nodes.detach();
        float s = Math.max(0f, ValueAnimator.getDurationScale());
        postDelayed(closeFallback, (long) (Theme17.EFFECTS_DEFAULT.settleMs * s) + 300);
        invalidate();
    }

    boolean closing() { return closeAt >= 0; }

    private void finishClose() {
        if (onClosed == null) return;
        Runnable r = onClosed;
        onClosed = null;
        removeCallbacks(closeFallback);
        post(r);
    }

    private List<Row> cur() { return rows[tab]; }
    private int nRows() { return rows == null ? 0 : cur().size(); }
    private void clampSel() { sel = Math.max(0, Math.min(sel, nRows() + footer.length - 1)); }

    /** the focus moved: the highlight springs from where it is drawn now (inList: from its row's place in the list) */
    private void focusMoved(boolean inList) {
        final long t = SystemClock.uptimeMillis();
        if (hlValid) {
            // (its speed now, from the move it was making: the new move starts with it)
            final float ft = since(focusAt, t);
            final Theme17.Spring s = Theme17.SPATIAL_FAST;
            hlV[0] = s.speed(ft, hlFrom.left, hlTo.left, hlV[0]);
            hlV[1] = s.speed(ft, hlFrom.top + hlDy, hlTo.top, hlV[1]);
            hlV[2] = s.speed(ft, hlFrom.right, hlTo.right, hlV[2]);
            hlV[3] = s.speed(ft, hlFrom.bottom + hlDy, hlTo.bottom, hlV[3]);
            hlV[4] = s.speed(ft, hlFromRadius, hlToRadius, hlV[4]);
            hlFrom.set(hl.left, hl.top, hl.right, hl.bottom); hlFromRadius = hlRadius;
            hlFromRow = inList && hlOnRow; hlFromScroll = sc;
        }
        focusAt = t;
    }

    /** the list scrolls to target: on a spring from where it is drawn (animate), or at once */
    private void scrollTo(float target, boolean animate) {
        final long t = SystemClock.uptimeMillis();
        if (!animate || !hlValid) { scrollAt = -1; sc = target; scrollV = 0; }
        else if (target != scroll) {
            // (from where it is drawn, at the speed it has: a scroll interrupted by the next key never pauses)
            final float st = since(scrollAt, t);
            final float from = shownScroll(t);
            scrollV = scrollAt < 0 ? 0 : Theme17.STANDARD_SPATIAL_DEFAULT.speed(st, scrollFrom, scroll, scrollV);
            scrollFrom = from; scrollAt = t;
        }
        if (target != scroll) nodes.scrolled();
        scroll = target;
    }

    private float shownScroll(long t) {
        if (scrollAt < 0) return scroll;
        final float st = since(scrollAt, t);
        return scrollFrom + (scroll - scrollFrom) * Theme17.STANDARD_SPATIAL_DEFAULT.value(st) + scrollV * Theme17.STANDARD_SPATIAL_DEFAULT.kick(st);
    }

    /** ms since start, in animator time (the developer option's duration scale; 0: animations off, at the end) */
    private static float since(long start, long now) {
        float s = ValueAnimator.getDurationScale();
        if (start < 0 || s <= 0) return Float.MAX_VALUE;
        return (now - start) / s;
    }

    /** a spring at t: notes whether it still moves (another frame), returns its value */
    private float spring(Theme17.Spring s, float t) {
        if (!s.settled(t)) moving = true;
        return s.value(t);
    }

    /** a row's offset from its place in the list (px) at t: it springs back after a row above it came or went */
    private float shift(Row r, long t, boolean frame) {
        if (r.shiftAt < 0) return 0;
        final float st = since(r.shiftAt, t);
        if (Theme17.STANDARD_SPATIAL_DEFAULT.settled(st)) { if (frame) r.shiftAt = -1; return 0; }
        return r.shiftFrom * (1 - (frame ? spring(Theme17.STANDARD_SPATIAL_DEFAULT, st) : Theme17.STANDARD_SPATIAL_DEFAULT.value(st)));
    }

    /** an item coming in at start: its opacity into a (with the exit's), its rise (px, rise at most) returned */
    private float enter(long start, float rise) {
        final float t = since(start, now);
        a = out * spring(Theme17.EFFECTS_DEFAULT, t);
        return (1 - spring(Theme17.STANDARD_SPATIAL_DEFAULT, t)) * rise;
    }

    /** row i's opacity and offset (a, ox, oy): the entrance (rising) or a page change (from the side), staggered; a
     *  row new to a list already shown fades in */
    private void rowMotion(Row r, int i) {
        // (a page change: the rows come in from the focused one outward, where the highlight already is)
        final int j = Math.max(0, Math.min(STAGGERED, rowsDir != 0 && sel < nRows() ? Math.abs(i - sel) : i - (int) (sc / (rowH + gap))));
        final float off = enter(rowsAt + j * (rowsDir == 0 ? Theme17.STAGGER_MS : 25), 1);
        ox = rowsDir * off * 32 * dp;
        oy = rowsDir == 0 ? off * 16 * dp : 0;
        if (r.bornAt >= 0) {
            final float bt = since(r.bornAt, now);
            if (Theme17.EFFECTS_DEFAULT.settled(bt)) r.bornAt = -1; else a *= spring(Theme17.EFFECTS_DEFAULT, bt);
        }
    }

    /** item's press squeeze: down at pressAt, up at releaseAt (at least 80 ms later), on spatial fast */
    private float squeeze(int item) {
        if (item != pressed) return 1;
        float in = spring(Theme17.SPATIAL_FAST, since(pressAt, now)), back = 0;
        if (releaseAt >= 0) back = spring(Theme17.SPATIAL_FAST, since(Math.max(releaseAt, pressAt + 80), now));
        return 1 - (1 - Theme17.PRESS_SCALE) * (in - back);
    }

    /** how much item i has the focus, on spatial fast (for its round control's emphasis) */
    private float emphasis(int i) {
        if (i != sel && i != selFrom) return 0;
        float f = hlValid ? spring(Theme17.SPATIAL_FAST, since(focusAt, now)) : 1;
        return i == sel ? f : 1 - f;
    }

    /** how much item i's text has the focus's color (onSecondaryContainer): a fade on effects default, both ways */
    private float focusInk(int i) {
        if (i != sel && i != selFrom) return 0;
        float f = hlValid ? spring(Theme17.EFFECTS_DEFAULT, since(focusAt, now)) : 1;
        return i == sel ? f : 1 - f;
    }

    /** a loading indicator's opacity: in once a wait (busyAt) lasts WAIT_SHOWN_AFTER_MS, out once done (idleAt) */
    private float waitAlpha(long busyAt, long idleAt) {
        if (busyAt < 0) return 0;
        final long shownAt = busyAt + Theme17.WAIT_SHOWN_AFTER_MS;
        if (idleAt < busyAt) return spring(Theme17.EFFECTS_DEFAULT, since(shownAt, now));
        final float s = ValueAnimator.getDurationScale();
        if (s <= 0 || idleAt <= shownAt) return 0;
        final float reached = Theme17.EFFECTS_DEFAULT.value((idleAt - shownAt) / s);
        return reached * (1 - spring(Theme17.EFFECTS_DEFAULT, since(idleAt, now)));
    }

    /** a fade between two states on effects default: toward on since at; at rest without a change (at < 0) */
    private float fade(boolean on, long at) {
        if (at < 0) return on ? 1 : 0;
        final float e = spring(Theme17.EFFECTS_DEFAULT, since(at, now));
        return on ? e : 1 - e;
    }

    /** a color at the current item's opacity (a), times its own */
    private int ink(int color) { return Theme17.alpha(color, a); }
    private int ink(int color, float own) { return Theme17.alpha(color, a * own); }

    /** a slider's handle where it is drawn: springing from where it was to its value after a step */
    private float shownValue(Row r, long at) {
        if (r.movedAt < 0 || r.value < 0) return r.value;
        float t = since(r.movedAt, at);
        // (the speed carried from an earlier step may run it on a little at an end of the track: held at the end)
        final float kv = r.fromV * Theme17.STANDARD_SPATIAL_FAST.kick(t);
        final float p = at == now ? spring(Theme17.STANDARD_SPATIAL_FAST, t) : Theme17.STANDARD_SPATIAL_FAST.value(t);
        return Math.max(0f, Math.min(1f, r.from + (r.value - r.from) * p + kv));
    }

    // ---- geometry ---------------------------------------------------------------------------------------------------
    private float boxTop() { return headerH; }
    private float boxBottom() { return getHeight() - footH(); }
    /** the foot's height: one row of buttons or two (layBar) */
    private float footH() { layBar(); return footerH; }
    /** row i's top on screen as drawn: its place, the list's scroll, and its spring after a move */
    private float rowTop(List<Row> rs, int i) { return boxTop() + inset + rowY(rs, i) - sc + shift(rs.get(i), now, true); }
    /** row i's place in its list (px from the list's top): the rows before it, and every group heading down to its own */
    private float rowY(List<Row> rs, int i) {
        float y = i * (rowH + gap);
        for (int j = 0; j <= i && j < rs.size(); j++) if (!rs.get(j).section.isEmpty()) y += secH;
        return y;
    }
    private float rowLeft() { return pad + inset + (layoutArt == ART_SIDE ? paneW() : 0); }
    /** the drawing's share of the page beside the rows */
    private float paneW() { return (getWidth() - 2 * pad - 2 * inset) * 0.4f; }
    private float rowRight() { return getWidth() - pad - inset; }
    // ---- the bar: its buttons in one row, or two when a label wouldn't fit its pill whole (a long language, a large
    // font): each button then twice as wide, the foot taller, the rows' container shorter (layBar)
    private int barRows = 1;
    private String[] barLaid;
    private int barLaidW = -1;
    private boolean barLaidHub;
    private int barCols() { return (footer.length + barRows - 1) / barRows; }
    private float btnW() { layBar(); final int n = barCols(); return (getWidth() - pad * (n + 1)) / n; }
    private float btnLeft(int i) { layBar(); return pad + (i % barCols()) * (btnW() + pad); }
    private float btnTop(int i) { layBar(); return getHeight() - footerH + 10 * dp + (i / barCols()) * (btnH + BAR_GAP * dp); }
    /** the gap between the bar's two rows (dp) */
    private static final float BAR_GAP = 8;
    /** the bar's row of button i */
    private int barRow(int i) { layBar(); return i / barCols(); }
    /** how far the focus highlight may reach along the bar: the end buttons' focused size */
    private float hlBarL() { return btnLeft(0) - btnH / 2 * (Theme17.FOCUS_SCALE - 1); }
    private float hlBarR() { return btnLeft(barCols() - 1) + btnW() + btnH / 2 * (Theme17.FOCUS_SCALE - 1); }

    /**
     * The bar's rows: one, unless a label (any a button can show: Resume's "Close menu" with no game, Close game's
     * question) doesn't fit its pill at its full size; then two, every label whole (the foot grows: footerH). Worked out
     * when the words, the bar or the width change, never while drawing.
     */
    private void layBar() {
        final int w = getWidth();
        if (barLaid == footer && barLaidW == w && barLaidHub == hub) return;
        barLaid = footer; barLaidW = w; barLaidHub = hub;
        barRows = 1;
        if (w > 0 && footer.length > 2 && !barFits(footer.length)) barRows = 2;
        footerH = barRows * btnH + (barRows - 1) * BAR_GAP * dp + 22 * dp + hintH;
    }

    /** every label any button can show fits its pill whole with cols buttons a row */
    private boolean barFits(int cols) {
        final float bw = (getWidth() - pad * (cols + 1)) / cols;
        for (int i = 0; i < footer.length; i++) {
            final float kw = footerKey[i].isEmpty() ? 0 : 2 * badgeH + 6 * dp, room = bw - 24 * dp - kw;
            if (tabP.measureText(footerLabel(i, false)) > room) return false;
            if (!hub && i == CLOSE_GAME && tabP.measureText(confirmWord) > room) return false;
            if (!hub && i == RESUME && tabP.measureText(noGame) > room) return false;
        }
        return true;
    }

    // ---- the tabs: a segmented row, the segments as wide as the widest label wants; where that is too wide for the
    // header, each as wide as its own label wants; where even that is too wide, the row scrolls (Material's scrollable
    // tabs): the selected tab is kept whole in view, springing with the selection, every label whole (layTabs)
    private String[] tabsLaid;
    private int tabsLaidW = -1;
    /** each tab's width and where it starts in the row (tabX[n]: the row's length) */
    private float[] tabWs = new float[8], tabX = new float[9]; // (room for 8 tabs: grown, never in onDraw, by tabsRoomFor)
    /** a tab is never narrower than this (dp): the M3 segmented button's own */
    private static final float TAB_MIN = 96, TAB_PAD = 28;

    private void layTabs() {
        final int w = getWidth();
        if (tabsLaid == tabs && tabsLaidW == w) return;
        tabsLaid = tabs; tabsLaidW = w;
        final int n = tabs.length;
        tabsRoomFor(n);
        float widest = 0;
        final float room = tabsRoom();
        // (one label wider than the whole room, a huge font: its tab takes the room, the label cut with an ellipsis)
        for (int i = 0; i < n; i++) { tabWs[i] = Math.min(Math.max(room, TAB_MIN * dp), Math.max(TAB_MIN * dp, tabP.measureText(tabs[i]) + TAB_PAD * dp)); widest = Math.max(widest, tabWs[i]); }
        if (widest * n <= room) for (int i = 0; i < n; i++) tabWs[i] = widest;
        tabX[0] = 0;
        for (int i = 0; i < n; i++) tabX[i + 1] = tabX[i] + tabWs[i];
    }

    /** the tab arrays hold n tabs (grown when the words are set, so never while drawing) */
    private void tabsRoomFor(int n) { if (tabWs.length < n) { tabWs = new float[n]; tabX = new float[n + 1]; } }

    /** the header's room for the tabs: between the L1 and the R1 badges at the screen's edges */
    private float tabsRoom() { return getWidth() - 2 * pad - 2 * (keyW + keyGap); }
    /** the tabs' row is longer than its room: it scrolls */
    private boolean tabsScroll() { layTabs(); return tabs.length > 0 && tabX[tabs.length] > tabsRoom() + 0.5f; }
    /** where the row starts on screen */
    private float tabsStart() { return pad + keyW + keyGap; }
    /** where the row's room ends on screen (the R1 badge past it) */
    private float tabsEnd() { layTabs(); return tabsStart() + Math.min(tabX[tabs.length], tabsRoom()); }
    /** position i (a tab, or between two while the selection springs) in the row, from its start */
    private float tabPos(float i) {
        layTabs();
        final int n = tabs.length;
        if (n == 0) return 0;
        if (i <= 0) return tabWs[0] * i;
        if (i >= n) return tabX[n] + tabWs[n - 1] * (i - n);
        final int j = (int) i;
        return tabX[j] + tabWs[j] * (i - j);
    }
    /** the width of the segment at position i (between two tabs' widths while the selection springs) */
    private float tabWidth(float i) {
        layTabs();
        final int n = tabs.length;
        if (n == 0) return 0;
        final int j = Math.max(0, Math.min(n - 1, (int) Math.floor(i)));
        final int k = Math.max(0, Math.min(n - 1, j + 1));
        final float f = Math.max(0, Math.min(1, i - j));
        return tabWs[j] + (tabWs[k] - tabWs[j]) * f;
    }
    /** how far the row is scrolled with the selection at position i: the selected segment whole and centred where
     *  it can be, the row's ends never past its room's */
    private float tabOff(float i) {
        if (!tabsScroll()) return 0;
        final float room = tabsRoom(), total = tabX[tabs.length];
        return Math.max(0, Math.min(total - room, tabPos(i) + tabWidth(i) / 2 - room / 2));
    }
    /** the selection's position as drawn now (springing to the tab) */
    private float tabShown() { return segFrom + (tab - segFrom) * spring(Theme17.SPATIAL_DEFAULT, since(tabAt, now)) + segV * Theme17.SPATIAL_DEFAULT.kick(since(tabAt, now)); }
    /** tab i's left edge on screen, the row scrolled for the selection at sel */
    private float tabLeft(float i, float sel) { return tabsStart() + tabPos(i) - tabOff(sel); }
    /** tab i's left edge at rest (the selection on its tab) */
    private float tabLeft(float i) { return tabLeft(i, tab); }
    /** where the header's free part starts: past the tabs and the R1 badge */
    private float tabsRight() { return tabs.length == 0 ? 0 : tabsEnd() + keyGap + keyW; }
    /** where a page's slider tracks start: past its longest slider label, and half way across at least (no drawing) */
    private float trackLeft(List<Row> rs, int w) {
        // (the page's labels are measured once, not each frame: kept until the page, its length, the art or the width
        // change)
        if (rs == trackOf && rs.size() == trackN && layoutArt == trackArt && w == trackW) return trackAt;
        float lw = 0;
        for (int i = 0; i < rs.size(); i++) if (rs.get(i).kind == Row.SLIDER) lw = Math.max(lw, label.measureText(rs.get(i).label));
        // (a label too long for that, a German one or a large font: the track keeps most of the row, the label is cut)
        final float past = Math.min(rowLeft() + 16 * dp + lw + 24 * dp, rowLeft() + (rowRight() - rowLeft()) * 0.55f);
        trackOf = rs; trackN = rs.size(); trackArt = layoutArt; trackW = w;
        trackAt = layoutArt == ART_SIDE ? past : Math.max(w * 0.5f, past);
        return trackAt;
    }
    private List<Row> trackOf;
    private int trackN, trackArt, trackW;
    private float trackAt;
    /** where a slider's track ends: before its value column, as wide as its widest value (the track never changes) */
    private float trackRight(Row r) {
        return rowRight() - 16 * dp - Math.max(width(value, r.widest), width(value, r.valueText)) - 16 * dp;
    }

    /** the focused item's rest rectangle and corner, into rect; returns the corner */
    private float focusRect() {
        final int n = nRows();
        if (sel < n) {
            float y = rowTop(cur(), sel);
            rect.set(rowLeft(), y, rowRight(), y + rowH);
            return Theme17.CARD_REST * dp;
        }
        float x = btnLeft(sel - n), y = btnTop(sel - n);
        rect.set(x, y, x + btnW(), y + btnH);
        return btnH / 2;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------
    @Override
    protected void onDraw(Canvas c) {
        final int[] k = theme.c;
        final int w = getWidth(), h = getHeight();
        now = SystemClock.uptimeMillis();
        moving = false;
        if (openAt < 0) { openAt = now; rowsAt = now + ROWS_AT; rowsDir = 0; } // (the entrance starts with its first frame)
        layoutArt = artMode;

        // in: the scrim fades in (effects default); the panel rises from the bottom edge and grows (spatial default)
        // out: everything fades (effects default) while the panel sinks and shrinks a little (standard spatial fast)
        final float ot = since(openAt, now);
        final float scrimIn = spring(Theme17.EFFECTS_DEFAULT, ot);
        final float rise = spring(Theme17.SPATIAL_DEFAULT, ot);
        float drop = 0, shrink = 0;
        out = 1;
        if (closeAt >= 0) {
            final float ct = since(closeAt, now);
            out = 1 - Theme17.EFFECTS_DEFAULT.value(ct);
            final float q = Theme17.STANDARD_SPATIAL_FAST.value(ct);
            drop = q * 24 * dp;
            shrink = q * 0.04f;
            if (Theme17.EFFECTS_DEFAULT.settled(ct)) finishClose(); else moving = true;
        }
        fill.setColor(Theme17.alpha(k[Theme17.SURFACE_DIM], 0.96f * scrimIn * out));
        c.drawRect(0, 0, w, h, fill);
        if (rows == null) { if (moving) postInvalidateOnAnimation(); return; }
        // the list's scroll as drawn: springing to where it rests
        if (scrollAt >= 0) {
            final float st = since(scrollAt, now);
            sc = scrollFrom + (scroll - scrollFrom) * spring(Theme17.STANDARD_SPATIAL_DEFAULT, st)
                + scrollV * Theme17.STANDARD_SPATIAL_DEFAULT.kick(st);
            if (Theme17.STANDARD_SPATIAL_DEFAULT.settled(st)) { scrollAt = -1; scrollV = 0; }
        } else sc = scroll;
        // (right to left: everything below is drawn mirrored; the words, icons and the pad's drawing turn back)
        if (rtl) { c.save(); c.scale(-1, 1, w / 2f, 0); }
        c.save();
        final float scale = 0.92f + 0.08f * rise - shrink;
        c.translate(0, (1 - rise) * 64 * dp + drop);
        c.scale(scale, scale, w / 2f, h);

        drawHeader(c, k, w);

        // the rows' container (28 dp): the panel itself, fading in with the scrim
        a = out * scrimIn;
        final float top = boxTop(), bottom = boxBottom();
        rect.set(pad, top, w - pad, bottom);
        fill.setColor(ink(k[Theme17.SURFACE_CONTAINER]));
        c.drawRoundRect(rect, Theme17.CONTAINER * dp, Theme17.CONTAINER * dp, fill);
        // (rows scrolled part-way out are cut by the container's own rounded shape)
        corners(Theme17.CONTAINER * dp, Theme17.CONTAINER * dp, Theme17.CONTAINER * dp, Theme17.CONTAINER * dp);
        box.reset();
        box.addRoundRect(rect, radii, Path.Direction.CW);
        final float boxCx = (rect.left + rect.right) / 2, boxCy = (rect.top + rect.bottom) / 2;
        final float boxL = rect.left, boxT = rect.top, boxR = rect.right, boxB = rect.bottom;

        // the page leaving (a tab or page change): it fades out (effects fast) and slides away while the new one comes
        if (outAt >= 0) drawLeavingPage(c, k, w, top, bottom, true);

        // the pad's drawing: beside the rows with the focused row's controls lit (a color fade and a small pop), or
        // the page itself with its labels (Help); it comes in with the page
        final float lt = since(litAt, now);
        final float lf = spring(Theme17.EFFECTS_DEFAULT, lt), lpop = spring(Theme17.SPATIAL_FAST, lt);
        if (artMode != ART_NONE && art != null) {
            final float pt = since(rowsAt, now);
            final float pa = out * spring(Theme17.EFFECTS_DEFAULT, pt);
            final float px = rowsDir * (1 - spring(Theme17.STANDARD_SPATIAL_DEFAULT, pt)) * 32 * dp;
            drawArt(c, k, artMode, guide, px, pa, lf, lpop, w, top, bottom);
        }

        final List<Row> rs = cur();
        final int n = rs.size();
        trackX0 = trackLeft(rs, w);

        // the focus highlight: from where it was to the focused item, on spatial fast, always at full opacity (only the
        // text's colors fade); it grows as much on every side (never past the container), its corner morphs 16 -> 28
        final float rest = focusRect();
        final float ft = since(focusAt, now);
        final float fp = hlValid ? spring(Theme17.SPATIAL_FAST, ft) : 1;
        final boolean onRow = sel < n;
        final float morph = onRow ? Theme17.CARD_FOCUSED * dp - rest : 0; // (a pill stays a pill)
        final float cx = (rect.left + rect.right) / 2, cy = (rect.top + rect.bottom) / 2;
        final float grow = (rect.bottom - rect.top) / 2 * (Theme17.FOCUS_SCALE - 1);
        final float hw = (rect.right - rect.left) / 2 + grow, hh = (rect.bottom - rect.top) / 2 + grow;
        final float toRadius = rest + morph + (onRow ? 0 : grow);
        hlTo.set(cx - hw, cy - hh, cx + hw, cy + hh);
        hlToRadius = toRadius;
        if (hlValid && fp != 1) {
            final float dy = hlFromRow ? hlFromScroll - sc : 0; // (from a row: from where that row is drawn now)
            // (with the speed it had when the key came: k is the spring's answer to that speed)
            final float kv = Theme17.SPATIAL_FAST.kick(ft);
            hl.set(lerp(hlFrom.left, hlTo.left, fp) + hlV[0] * kv, lerp(hlFrom.top + dy, hlTo.top, fp) + hlV[1] * kv,
                lerp(hlFrom.right, hlTo.right, fp) + hlV[2] * kv, lerp(hlFrom.bottom + dy, hlTo.bottom, fp) + hlV[3] * kv);
            hlRadius = Math.max(0, lerp(hlFromRadius, toRadius, fp) + hlV[4] * kv);
            hlDy = dy;
        } else {
            hl.set(hlTo.left, hlTo.top, hlTo.right, hlTo.bottom);
            hlRadius = toRadius;
            hlDy = 0;
            for (int i = 0; i < hlV.length; i++) hlV[i] = 0;
            if (!hlValid) { hlFrom.set(hl.left, hl.top, hl.right, hl.bottom); hlFromRadius = hlRadius; } // (placed: no move)
        }
        if (onRow) {
            // (the spring's overshoot, a long move such as round from the last row to the first, or a page change from
            // a row beside the pad's drawing: the outline is held inside the container, never cut by its edge)
            final float ring = (Theme17.FOCUS_GAP + Theme17.FOCUS_OUTLINE) * dp;
            final float l = boxL + ring, t = boxT + ring, r = boxR - ring, b = boxB - ring;
            if (hl.left < l) hl.left = l;
            if (hl.right > r) hl.right = r;
            if (hl.top < t) { hl.bottom = Math.max(hl.bottom, t + 2 * hlRadius); hl.top = t; }
            if (hl.bottom > b) { hl.top = Math.min(hl.top, b - 2 * hlRadius); hl.bottom = b; }
            if (hl.right - hl.left < 2 * hlRadius) hl.right = hl.left + 2 * hlRadius;
            // (nor through a group heading by the row it lands on: the overshoot of a move up onto a heading's first
            // row stops at the row, and so does one down onto the last row before a heading; passing one on the way
            // is fine, the headings are drawn over it)
            if (fp != 1) {
                final float dy = hlFromRow ? hlFromScroll - sc : 0;
                final float up = hlTo.top - 1 * dp, fall = hlTo.bottom + 1 * dp;
                if (hlFrom.top + dy > hlTo.top && !rs.get(sel).section.isEmpty() && hl.top < up) {
                    hl.bottom = Math.max(hl.bottom, up + 2 * hlRadius); hl.top = up;
                }
                if (hlFrom.bottom + dy < hlTo.bottom && sel + 1 < n && !rs.get(sel + 1).section.isEmpty() && hl.bottom > fall) {
                    hl.top = Math.min(hl.top, fall - 2 * hlRadius); hl.bottom = fall;
                }
            }
        } else if (hl.left < hlBarL() || hl.right > hlBarR()) {
            // (a bar button: the spring's overshoot along the bar is held at the end buttons, inside the screen)
            final float l = hlBarL(), r = hlBarR();
            if (hl.left < l) { hl.right = Math.max(hl.right, l + 2 * hlRadius); hl.left = l; }
            if (hl.right > r) { hl.left = Math.min(hl.left, r - 2 * hlRadius); hl.right = r; }
        }
        if (!onRow && hl.bottom > cy + hh) {
            // (a bar button: the spring's overshoot on the way down is held at the button, off the foot's line and the
            // screen's edge)
            hl.top = Math.min(hl.top, cy + hh - 2 * hlRadius);
            hl.bottom = cy + hh;
        }
        hlValid = true;
        hlOnRow = onRow;

        // the rows: cards (and the rows going away), the highlight, then their content and the group headings (over
        // the highlight as it passes); each row on its own entrance (or page) spring, and squeezed while pressed
        final float rowCx = (rowLeft() + rowRight()) / 2;
        c.save();
        c.clipPath(box);
        drawLeavingRows(c, k, top);
        for (int i = 0; i < n; i++) {
            final Row r = rs.get(i);
            final float y = rowTop(rs, i);
            if (i < MAX_ROWS) { drawn[i] = r; r.lastY = y - top - inset + sc; }
            if (y + rowH < top || y > bottom) continue;
            rowMotion(r, i);
            float sq = squeeze(i);
            c.save();
            c.translate(ox, oy);
            c.scale(sq, sq, rowCx, y + rowH / 2);
            rect.set(rowLeft(), y, rowRight(), y + rowH);
            fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGH]));
            c.drawRoundRect(rect, Theme17.CARD_REST * dp, Theme17.CARD_REST * dp, fill);
            hoverLayer(c, k, i, Theme17.CARD_REST * dp); // (the mouse over it: the hover state layer)
            c.restore();
        }
        for (int i = n; i < nDrawn; i++) drawn[i] = null;
        nDrawn = Math.min(n, MAX_ROWS);
        drawnTab = tab;
        focusRow = sel < n ? rs.get(sel) : null;
        c.restore();
        if (onRow) {
            rowMotion(rs.get(sel), sel);
            if (rowsDir != 0) { a = out; ox = 0; oy = 0; } // (a page change: the highlight moves on its own spring)
            float sq = squeeze(sel);
            c.save();
            c.translate(ox, oy);
            c.scale(sq, sq, (hl.left + hl.right) / 2, (hl.top + hl.bottom) / 2);
            drawHighlight(c, k);
            c.restore();
        }
        // (the leaving page's words over the highlight, which has already moved onto the new page's first row)
        if (outAt >= 0) drawLeavingPage(c, k, w, top, bottom, false);
        c.save();
        c.clipPath(box);
        final float iconIn = icons != null && iconsTab == tab ? fade(true, iconsAt) : 0;
        for (int i = 0; i < n; i++) {
            final Row r = rs.get(i);
            final float y = rowTop(rs, i);
            if (y + rowH < top || y - secH > bottom) continue;
            rowMotion(r, i);
            // the group this row opens: its heading above it, with the row (not squeezed with it); it shows only with
            // its row (fading as the row goes under the container's edge: no heading alone at the bottom)
            if (!r.section.isEmpty()) {
                final float with = Math.max(0f, Math.min(1f, (bottom - inset - (y + rowH / 3)) / (rowH / 2)));
                value.setColor(ink(k[Theme17.PRIMARY], with));
                drawFit(c, r.section, rowLeft() + 16 * dp + ox, y - secH / 2 + value.getTextSize() / 3 + oy, rowRight() - rowLeft() - 32 * dp, value);
            }
            if (y > bottom) continue;
            float sq = squeeze(i);
            c.save();
            c.translate(ox, oy);
            c.scale(sq, sq, rowCx, y + rowH / 2);
            final Drawable icon = icons != null && iconsTab == tab && i < icons.length ? icons[i] : null;
            drawRow(c, k, r, icon, iconIn, y, focusInk(i), emphasis(i));
            c.restore();
        }
        c.restore();
        lastCount = n;
        // an empty page is one still loading (the switcher's list): the loading indicator in its middle
        if (n == 0 && artMode != ART_FULL) drawLoading(c, boxCx, boxCy, 19 * dp, rowsAt, k[Theme17.PRIMARY], out * waitAlpha(rowsAt, -1));

        drawBar(c, k, n);
        drawFoot(c, k, w, h, rs, n);
        c.restore();
        if (rtl) c.restore();
        // the accessibility focus on an item the pad's highlight can't be on (a tab, the title, the chip, the drawing):
        // a ring of its own round it (on a row or a button the highlight is there already, and moves with it)
        if (nodes.focus() != MenuNodes.NONE && nodes.ring(ringRect)) {
            final float o = 2 * dp;
            rect.set(ringRect.left - o, ringRect.top - o, ringRect.right + o, ringRect.bottom + o);
            stroke.setColor(Theme17.alpha(k[Theme17.TERTIARY], out));
            stroke.setStrokeWidth(Theme17.FOCUS_OUTLINE * dp);
            c.drawRoundRect(rect, Theme17.CORNER_M * dp, Theme17.CORNER_M * dp, stroke);
        }
        layoutArt = drawnArt = artMode;
        drawnGuide = guide;
        if (moving) postInvalidateOnAnimation();
    }

    /** the title at y (the menu's game at the right, past the tabs; a page of HypnOS settings' name at the left) */
    private void drawTitle(Canvas c, int[] k, String s, boolean head, float y, int w) {
        if (s.isEmpty()) return;
        titleP.setColor(ink(k[Theme17.ON_SURFACE]));
        // (too long for its room, a 60-letter game: cut with an ellipsis, never by the edge)
        if (head) {
            headP.setColor(ink(k[Theme17.ON_SURFACE]));
            drawFit(c, s, pad + 8 * dp, y + (headP.getTextSize() - titleP.getTextSize()) / 3, w - 2 * pad - 8 * dp, headP);
        } else {
            final float room = w - pad - (tabsRight() + pad);
            if (room <= 0) return;
            drawFit(c, s, w - pad - fitWidth(titleP, s, room), y, room, titleP);
        }
    }

    /** the header: the segmented tabs (the selection slides on spatial default, the labels' colors fade), the game,
     *  the statistics chip (its width springs, its text fades; a loading indicator in it while they are on their way) */
    private void drawHeader(Canvas c, int[] k, int w) {
        float dy = enter(openAt + TABS_AT, 12 * dp);
        c.save();
        c.translate(0, dy);
        final float tt = since(tabAt, now);
        final float tp = spring(Theme17.SPATIAL_DEFAULT, tt);
        final float te = spring(Theme17.EFFECTS_DEFAULT, tt);
        final float selAt = segFrom + (tab - segFrom) * tp + segV * Theme17.SPATIAL_DEFAULT.kick(tt);
        if (tabs.length > 0) {
            // (a row too long for the header scrolls inside its outline, the selection kept in view: tabOff)
            final boolean scroll = tabsScroll();
            final float segX = tabLeft(selAt, selAt), segWd = tabWidth(selAt);
            rect.set(tabsStart(), tabTop, tabsEnd(), tabTop + tabH);
            if (scroll) { c.save(); clip.reset(); corners(tabH / 2, tabH / 2, tabH / 2, tabH / 2); clip.addRoundRect(rect, radii, Path.Direction.CW); c.clipPath(clip); }
            rect.set(segX + 4 * dp, tabTop + 4 * dp, segX + segWd - 4 * dp, tabTop + tabH - 4 * dp);
            fill.setColor(ink(k[Theme17.SECONDARY_CONTAINER]));
            c.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, fill);
            for (int i = 0; i < tabs.length; i++) {
                final float l = tabLeft(i, selAt);
                if (i > 0) { stroke.setColor(ink(k[Theme17.OUTLINE_VARIANT])); stroke.setStrokeWidth(dp); c.drawLine(l, tabTop + 10 * dp, l, tabTop + tabH - 10 * dp, stroke); }
                if (hover == TAB_HOVER + i || hoverOld == TAB_HOVER + i) {
                    rect.set(l + 4 * dp, tabTop + 4 * dp, l + tabWs[i] - 4 * dp, tabTop + tabH - 4 * dp);
                    hoverLayer(c, k, TAB_HOVER + i, rect.height() / 2);
                }
                float on = i == tab ? te : i == tabFrom ? 1 - te : 0;
                tabP.setColor(ink(Theme17.blend(k[Theme17.ON_SURFACE], k[Theme17.ON_SECONDARY_CONTAINER], on)));
                final float tr = tabWs[i] - 16 * dp, tw = fitWidth(tabP, tabs[i], tr), lx = l + (tabWs[i] - tw) / 2;
                // (scrolled: a label part out of the row's room isn't drawn, never cut mid-letter by the edge; its
                // segment and divider show there is more, and it is whole again as the row brings it in)
                if (scroll && (lx < tabsStart() + 6 * dp || lx + tw > tabsEnd() - 6 * dp)) continue;
                drawFit(c, tabs[i], lx, tabTop + tabH / 2 + tabP.getTextSize() / 3, tr, tabP);
            }
            if (scroll) c.restore();
            rect.set(tabsStart(), tabTop, tabsEnd(), tabTop + tabH);
            stroke.setColor(ink(k[Theme17.OUTLINE]));
            stroke.setStrokeWidth(dp);
            c.drawRoundRect(rect, tabH / 2, tabH / 2, stroke);
            // the shoulder buttons that change the tab, beside the tabs (as on the launcher's bottom screen); a
            // keyboard's or a mouse's last: faded out where they are (nothing else moves)
            final float tabsA = a, glyphs = padGlyphs(now, true);
            if (glyphs > 0) {
                a = tabsA * glyphs;
                badge(c, rtl ? kR1 : kL1, pad + keyW / 2, tabTop + tabH / 2, ink(k[Theme17.SURFACE_CONTAINER_HIGH]), ink(k[Theme17.ON_SURFACE_VARIANT]));
                badge(c, rtl ? kL1 : kR1, tabsEnd() + keyGap + keyW / 2, tabTop + tabH / 2, ink(k[Theme17.SURFACE_CONTAINER_HIGH]), ink(k[Theme17.ON_SURFACE_VARIANT]));
                a = tabsA;
            }
        }
        c.restore();

        dy = enter(openAt + HEADER_AT, 12 * dp);
        final float ha = a;
        // (a new title fades through: the old one goes on effects fast, then the new one fades and rises in)
        final float nt = since(titleAt, now);
        final float baseY = tabTop + tabH / 2 + titleP.getTextSize() / 3 + dy;
        if (!titleOld.isEmpty()) {
            if (Theme17.EFFECTS_FAST.settled(nt)) titleOld = "";
            else {
                a = ha * (1 - spring(Theme17.EFFECTS_FAST, nt));
                drawTitle(c, k, titleOld, titleOldHead, baseY, w);
            }
        }
        final float it = since(titleInAt, now);
        a = ha * spring(Theme17.EFFECTS_DEFAULT, it);
        drawTitle(c, k, title, tabs.length == 0, baseY + (1 - spring(Theme17.STANDARD_SPATIAL_DEFAULT, it)) * 8 * dp, w);
        c.save();
        c.translate(0, dy);
        // the chip: a pill as wide as its text; while the statistics are awaited, a round one with the indicator in it
        final float wait = waitAlpha(statsWaitAt, stats.isEmpty() ? -1 : statsAt);
        final float ct = since(chipAt, now);
        // (a new line fades through: the old one goes on effects fast, the new one comes a little after)
        final float here = stats.isEmpty() ? 0 : spring(Theme17.EFFECTS_DEFAULT, since(statsAt, now));
        final float textIn = here * (statsOld.isEmpty() ? 1 : spring(Theme17.EFFECTS_DEFAULT, ct - WORDS_THROUGH_MS));
        final float oldOut = statsOld.isEmpty() ? 0
            : (1 - spring(Theme17.EFFECTS_FAST, ct)) * (1 - spring(Theme17.EFFECTS_DEFAULT, ct - WORDS_THROUGH_MS));
        if (oldOut <= 0 && !statsOld.isEmpty() && Theme17.EFFECTS_DEFAULT.settled(ct - WORDS_THROUGH_MS)) statsOld = "";
        // (the tag at the line's end takes its room first: the chip's text is cut short of it, never under it)
        final float tagRoom = tag.isEmpty() ? 0 : tagW(tag) + 8 * dp;
        final float statsRoom = Math.max(0, w - 2 * pad - 24 * dp - tagRoom);
        final float target = stats.isEmpty() ? chipH : fitWidth(value, stats, statsRoom) + 24 * dp;
        chipW = chipAt < 0 ? target : lerp(chipFrom, target, spring(Theme17.STANDARD_SPATIAL_DEFAULT, ct));
        final float pill = Math.max(Math.max(here, oldOut), wait);
        if (pill > 0.004f) {
            a = ha * pill;
            rect.set(pad, chipTop, pad + chipW, chipTop + chipH);
            fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGH]));
            c.drawRoundRect(rect, chipH / 2, chipH / 2, fill);
            c.save();
            c.clipRect(rect.left, rect.top, Math.max(rect.left, rect.right - 12 * dp), rect.bottom);
            value.setColor(k[Theme17.ON_SURFACE_VARIANT]);
            if (oldOut > 0) {
                a = ha * oldOut;
                value.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
                drawFit(c, statsOld, pad + 12 * dp, chipTop + chipH / 2 + value.getTextSize() / 3, statsRoom, value);
            }
            if (textIn > 0) {
                // (the new text comes in once the old one has mostly gone, and past the indicator going)
                a = ha * textIn * (1 - wait);
                value.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
                drawFit(c, stats, pad + 12 * dp, chipTop + chipH / 2 + value.getTextSize() / 3, statsRoom, value);
            }
            c.restore();
        }
        drawLoading(c, pad + chipH / 2, chipTop + chipH / 2, 9 * dp, statsWaitAt, k[Theme17.PRIMARY], ha * wait);
        // the tag: a small pill at the line's end, in the primary container's colors, fading in and out
        final float tagA = tagShown(now);
        final String tagS = tag.isEmpty() ? tagOld : tag;
        if (tagA > 0.004f && !tagS.isEmpty()) {
            a = ha * tagA;
            final float tw = tagW(tagS), th = Math.min(chipH, hintP.getTextSize() * 2.2f);
            rect.set(w - pad - tw, chipTop + (chipH - th) / 2, w - pad, chipTop + (chipH + th) / 2);
            fill.setColor(ink(k[Theme17.PRIMARY_CONTAINER]));
            c.drawRoundRect(rect, th / 2, th / 2, fill);
            hintP.setColor(ink(k[Theme17.ON_PRIMARY_CONTAINER]));
            drawFit(c, tagS, rect.left + 10 * dp, chipTop + chipH / 2 + hintP.getTextSize() * 0.36f, tw - 20 * dp, hintP);
            a = ha;
        } else if (tag.isEmpty() && !tagOld.isEmpty() && tagAt >= 0 && Theme17.EFFECTS_DEFAULT.settled(since(tagAt, now))) {
            tagOld = "";
        }
        c.restore();
    }

    /** the pad's drawing in the container: mode ART_SIDE beside the rows, ART_FULL the page (with its labels) */
    private void drawArt(Canvas c, int[] k, int mode, Guide.Label[] labels, float px, float alpha, float lf, float lpop, int w,
            float top, float bottom) {
        c.save();
        c.clipPath(box);
        c.translate(px, 0);
        // (a picture of the pad, never mirrored: right to left it stands at its mirrored place the right way round)
        if (rtl) c.scale(-1, 1, mode == ART_SIDE ? pad + inset + (paneW() - 2 * gap) / 2 : w / 2f, 0);
        if (mode == ART_SIDE) art.draw(c, k, pad + inset, top + inset, pad + inset + paneW() - 2 * gap, bottom - inset, lit, litFrom, lf, lpop, alpha, null);
        else art.draw(c, k, pad + inset, top + inset, w - pad - inset, bottom - inset, lit, litFrom, lf, lpop, alpha, labels);
        c.restore();
    }

    /** the page that was shown before a tab or page change: fading out and sliding the other way, under the new one;
     *  cards: its drawing and its rows' cards, else its rows' words */
    private void drawLeavingPage(Canvas c, int[] k, int w, float top, float bottom, boolean cards) {
        final float t = since(outAt, now);
        if (!cards && Theme17.EFFECTS_DEFAULT.settled(t)) {
            outAt = -1;
            for (int i = 0; i < nOut; i++) { outRows[i] = null; outIcons[i] = null; }
            nOut = 0;
            return;
        }
        // (the words and the drawing go fast, before the new page's come: no words over words; the cards, shapes
        // under the new page's own, linger on effects default: the panel doesn't flash empty between the two pages)
        if (!cards && Theme17.EFFECTS_FAST.settled(t)) { spring(Theme17.EFFECTS_DEFAULT, t); return; }
        final float oa = out * (1 - spring(cards ? Theme17.EFFECTS_DEFAULT : Theme17.EFFECTS_FAST, t));
        final float dx = -outDir * spring(Theme17.STANDARD_SPATIAL_FAST, t) * 24 * dp;
        layoutArt = outArt;
        if (cards && outArt != ART_NONE && art != null && !Theme17.EFFECTS_FAST.settled(t))
            drawArt(c, k, outArt, outGuide, dx, out * (1 - spring(Theme17.EFFECTS_FAST, t)), 1, 1, w, top, bottom);
        final float keep = trackX0;
        trackX0 = outTrackX0;
        c.save();
        c.clipPath(box);
        c.translate(dx, 0);
        for (int i = 0; i < nOut; i++) {
            final Row r = outRows[i];
            final float y = outY[i] + top + inset;
            if (y + rowH < top || y - secH > bottom) continue;
            a = oa;
            if (cards) {
                rect.set(rowLeft(), y, rowRight(), y + rowH);
                fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGH]));
                c.drawRoundRect(rect, Theme17.CARD_REST * dp, Theme17.CARD_REST * dp, fill);
                continue;
            }
            if (!r.section.isEmpty()) {
                value.setColor(ink(k[Theme17.PRIMARY]));
                drawFit(c, r.section, rowLeft() + 16 * dp, y - secH / 2 + value.getTextSize() / 3, rowRight() - rowLeft() - 32 * dp, value);
            }
            drawRow(c, k, r, outIcons[i], outIcons[i] != null ? 1 : 0, y, 0, 0);
        }
        c.restore();
        trackX0 = keep;
        layoutArt = artMode;
    }

    /** rows taken out of the list (an app closed): where they were, fading out (effects fast) and shrinking a little */
    private void drawLeavingRows(Canvas c, int[] k, float top) {
        for (int i = 0; i < nLeaving; i++) {
            final float t = since(leavingAt[i], now);
            if (Theme17.EFFECTS_FAST.settled(t)) {
                nLeaving--;
                leaving[i] = leaving[nLeaving]; leavingY[i] = leavingY[nLeaving]; leavingAt[i] = leavingAt[nLeaving];
                leavingIcon[i] = leavingIcon[nLeaving];
                leaving[nLeaving] = null; leavingIcon[nLeaving] = null;
                i--;
                continue;
            }
            a = out * (1 - spring(Theme17.EFFECTS_FAST, t));
            final float s = 1 - 0.06f * spring(Theme17.STANDARD_SPATIAL_FAST, t);
            final float y = leavingY[i] + top + inset - sc;
            c.save();
            c.scale(s, s, (rowLeft() + rowRight()) / 2, y + rowH / 2);
            rect.set(rowLeft(), y, rowRight(), y + rowH);
            fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGH]));
            c.drawRoundRect(rect, Theme17.CARD_REST * dp, Theme17.CARD_REST * dp, fill);
            drawRow(c, k, leaving[i], leavingIcon[i], leavingIcon[i] != null ? 1 : 0, y, 0, 0);
            c.restore();
        }
    }

    /** the bar: full pills; the way back filled (primary), the rest tonal; each in on its own spring. Each shows the
     *  button that does the same from anywhere in the menu (B, Y, X). Close game asking fades to the error color. */
    private void drawBar(Canvas c, int[] k, int n) {
        for (int i = 0; i < footer.length; i++) {
            final int item = n + i;
            final float by = enter(openAt + FOOTER_AT + i * Theme17.STAGGER_MS, 16 * dp);
            final float sq = squeeze(item);
            final boolean closeBtn = !hub && i == CLOSE_GAME, off = closeBtn && !hasGame;
            final float ask = closeBtn ? fade(confirm, confirmAt) : 0;
            if (off) a *= 0.38f;
            final float base = a;
            c.save();
            c.translate(0, by);
            c.scale(sq, sq, btnLeft(i) + btnW() / 2, btnTop(i) + btnH / 2);
            rect.set(btnLeft(i), btnTop(i), btnLeft(i) + btnW(), btnTop(i) + btnH);
            final int rest = k[i == RESUME ? Theme17.PRIMARY : Theme17.SURFACE_CONTAINER_HIGH];
            fill.setColor(ink(Theme17.blend(rest, k[Theme17.ERROR], ask)));
            c.drawRoundRect(rect, btnH / 2, btnH / 2, fill);
            hoverLayer(c, k, item, btnH / 2);
            final float f = focusInk(item);
            if (sel == item) {
                drawHighlight(c, k);
                // (asking, the focused button's fill is the error color too, the outline stays the focus's)
                if (ask > 0) { fill.setColor(ink(k[Theme17.ERROR], ask)); c.drawRoundRect(hl, hlRadius, hlRadius, fill); }
            }
            final int on = Theme17.blend(Theme17.blend(k[i == RESUME ? Theme17.ON_PRIMARY : Theme17.ON_SURFACE], k[Theme17.ON_SECONDARY_CONTAINER], f),
                k[Theme17.SURFACE_DIM], ask);
            final int under = Theme17.blend(Theme17.blend(rest, k[Theme17.SECONDARY_CONTAINER], f), k[Theme17.ERROR], ask);
            // the label: Close game and its question fade through (the old one goes quickly, the new one comes after)
            float asking = confirm ? 1 : 0, plain = 1 - asking;
            if (closeBtn && confirmAt >= 0) {
                final float t = since(confirmAt, now);
                final float coming = spring(Theme17.EFFECTS_DEFAULT, t - WORDS_THROUGH_MS);
                final float going = (1 - spring(Theme17.EFFECTS_FAST, t)) * (1 - coming);
                asking = confirm ? coming : going;
                plain = confirm ? going : coming;
            }
            if (plain > 0) { a = base * plain; barLabel(c, i, footerLabel(i, false), on, under); }
            if (asking > 0) { a = base * asking; barLabel(c, i, footerLabel(i, true), on, under); }
            c.restore();
        }
    }

    private void barLabel(Canvas c, int i, String text, int on, int under) {
        final String key = footerKey[i];
        final float kw = key.isEmpty() ? 0 : 2 * badgeH + 6 * dp, room = btnW() - 24 * dp - kw, size = tabP.getTextSize();
        // (a label longer than its pill, at a large font: a little smaller, then cut with an ellipsis)
        float tw = width(tabP, text);
        if (tw > room) { tabP.setTextSize(size * Math.max(MIN_HELP_SIZE, room / tw)); tw = fitWidth(tabP, text, room); }
        final float tx = btnLeft(i) + (btnW() - tw - kw) / 2, bcy = btnTop(i) + btnH / 2;
        // (the pad's button that does the same from anywhere: faded out while a keyboard or a mouse was the last input;
        // its room is kept, so the label never moves)
        if (kw > 0) {
            final float la = a, glyphs = padGlyphs(now, true);
            if (glyphs > 0) { a = la * glyphs; badge(c, key, tx + badgeH, bcy, ink(on), ink(under)); a = la; }
        }
        tabP.setColor(ink(on));
        drawFit(c, text, tx + kw, bcy + tabP.getTextSize() / 3, room, tabP);
        tabP.setTextSize(size);
    }

    private String footerLabel(int i, boolean asking) {
        return hub ? footer[i] : i == RESUME && !hasGame ? noGame : i == CLOSE_GAME && asking ? confirmWord : menuFooter[i];
    }

    // the foot line's hints, as bits: what the pad offers on the focused item
    private static final int H_USABLE = 1, H_ARROWS = 2, H_BAR = 4, H_CLOSE = 8, H_ASKS = 16,
        H_SLIDER = 32, H_CHOICE = 64, H_TOGGLE = 128,
        // (and whose they are: a keyboard's keys, or none for a mouse; else the pad's buttons)
        H_KEYS = 256, H_MOUSE = 512;

    /** the line at the foot: what the focused item is (its help) and what the pad does to it; a change crossfades */
    private void drawFoot(Canvas c, int[] k, int w, int h, List<Row> rs, int n) {
        final float ly = h - hintH / 2 - 6 * dp + enter(openAt + FOOTER_AT + footer.length * Theme17.STAGGER_MS, 8 * dp);
        final float base = a;
        final Row fr = sel < n ? rs.get(sel) : null;
        final String line = fr != null ? fr.footLine() : footerHint(sel - n);
        // (a row that only shows a fact, and one waiting for a button of the pad, offer nothing)
        final boolean usable = fr == null ? hub || sel - n != CLOSE_GAME || hasGame
            : fr.enabled && !fr.info && !(fr.prompt && !fr.asking.isEmpty());
        int bits = (usable ? H_USABLE : 0) | (fr == null ? H_BAR : 0);
        if (fr != null) {
            if (fr.kind == Row.SLIDER) bits |= H_SLIDER | H_ARROWS;
            else if (fr.kind == Row.CHOICE) bits |= H_CHOICE | H_ARROWS;
            else if (fr.kind == Row.TOGGLE) bits |= H_TOGGLE;
            if (fr.closable) bits |= H_CLOSE | (fr.asking.isEmpty() ? 0 : H_ASKS);
        }
        if (inputKind == Inputs.KEYS) bits |= H_KEYS;
        else if (inputKind == Inputs.POINTER) bits |= H_MOUSE;
        if (!line.equals(help) || bits != hints) {
            if (hints >= 0 && hlValid) { helpOld = help; hintsOld = hints; helpAt = now; }
            help = line; hints = bits;
        }
        // (fade through: the old line goes on effects fast, the new one comes on effects default a little after)
        final float ht = since(helpAt, now);
        final float gone = helpAt < 0 ? 1 : spring(Theme17.EFFECTS_FAST, ht);
        final float e = helpAt < 0 ? 1 : spring(Theme17.EFFECTS_DEFAULT, ht - WORDS_THROUGH_MS);
        if (e >= 1) { helpOld = ""; hintsOld = -1; }
        // (only what changed fades: the same buttons' hints under a new sentence, or the same sentence with new hints,
        // stay as they are)
        final boolean sameText = help.equals(helpOld), sameHints = hints == hintsOld;
        final float old = base * (1 - gone) * (1 - e);
        if (hintsOld >= 0 && gone < 1) footLine(c, k, w, ly, helpOld, hintsOld, sameText ? 0 : old, sameHints ? 0 : old);
        footLine(c, k, w, ly, help, hints, sameText ? base : base * e, sameHints ? base : base * e);
        a = base;
    }

    /** the foot's line: the sentence at opacity words, the buttons' hints at the right at opacity keys */
    private void footLine(Canvas c, int[] k, int w, float ly, String text, int bits, float words, float keys) {
        float hx = w - pad - 8 * dp;
        a = keys;
        helpP.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
        final boolean kb = (bits & H_KEYS) != 0;
        if ((bits & H_MOUSE) != 0) bits &= ~(H_CLOSE | H_USABLE); // (a mouse: the sentence alone, as Android's)
        if ((bits & H_CLOSE) != 0 && kb) {
            // a keyboard's: Delete closes the app (asks once)
            hx -= width(helpP, hClose);
            text(c, hClose, hx, ly + helpP.getTextSize() / 3, helpP);
            hx -= 6 * dp;
            final boolean asks = (bits & H_ASKS) != 0;
            hx -= keycap(c, kDel, hx, ly, ink(k[asks ? Theme17.ERROR : Theme17.OUTLINE]), ink(k[asks ? Theme17.ERROR : Theme17.ON_SURFACE])) + 16 * dp;
        } else if ((bits & H_CLOSE) != 0) {
            // a row X closes (an app on the Apps tab): X and its word first, at the right end, then A's
            hx -= width(helpP, hClose);
            text(c, hClose, hx, ly + helpP.getTextSize() / 3, helpP);
            hx -= 6 * dp + badgeH;
            final boolean asks = (bits & H_ASKS) != 0;
            badge(c, kX, hx, ly, ink(k[asks ? Theme17.ERROR : Theme17.SURFACE_CONTAINER_HIGHEST]), ink(k[asks ? Theme17.SURFACE_DIM : Theme17.ON_SURFACE]));
            hx -= badgeH + 16 * dp;
        }
        if ((bits & H_USABLE) != 0) {
            // right to left: the word, then the button (A for a row that A acts on; the d-pad's sides for the others)
            helpP.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
            final boolean bar = (bits & H_BAR) != 0; // (the bar: the sides move along it, A presses)
            final String word = bar ? hSelect : (bits & H_SLIDER) != 0 ? hAdjust : (bits & H_CHOICE) != 0 ? hChange
                : (bits & H_TOGGLE) != 0 ? hSwitch : hSelect;
            hx -= width(helpP, word);
            text(c, word, hx, ly + helpP.getTextSize() / 3, helpP);
            if (kb) {
                // (a keyboard's: the arrows' key, or Enter)
                hx -= 6 * dp;
                if ((bits & H_ARROWS) != 0 && !bar) hx -= arrowsCap(c, hx, ly, ink(k[Theme17.OUTLINE]), ink(k[Theme17.ON_SURFACE])) + 12 * dp;
                else hx -= keycap(c, kEnter, hx, ly, ink(k[Theme17.OUTLINE]), ink(k[Theme17.ON_SURFACE])) + 12 * dp;
            } else {
                hx -= 6 * dp + badgeH;
                if ((bits & H_ARROWS) != 0 && !bar) sides(c, hx, ly, ink(k[Theme17.ON_SURFACE]));
                else badge(c, kA, hx, ly, ink(k[Theme17.SURFACE_CONTAINER_HIGHEST]), ink(k[Theme17.ON_SURFACE]));
                hx -= badgeH + 12 * dp;
            }
        }
        if (words <= 0) return;
        a = words;
        helpP.setColor(ink(k[Theme17.ON_SURFACE_VARIANT]));
        // a sentence longer than its room: a size a little smaller, and if that is not enough, cut with an ellipsis (at a
        // word; a word with no space in it at a letter: never run on under the buttons' words)
        final float x0 = pad + 8 * dp, room = hx - x0, size = helpP.getTextSize();
        if (room <= 0) return;
        final float tw = width(helpP, text);
        if (tw > room) helpP.setTextSize(size * Math.max(MIN_HELP_SIZE, room / tw));
        drawFit(c, text, x0, ly + size / 3, room, helpP);
        helpP.setTextSize(size);
    }

    /** the foot's sentence shrinks to this much of its size before it is cut */
    private static final float MIN_HELP_SIZE = 0.85f;
    static final String ELLIPSIS = "\u2026";

    // ---- words in a room: cut with an ellipsis, never by the edge of what they are on ---------------------------------
    // (worked out when the words, their room or their size change, and kept: a frame looks its answer up, it doesn't
    // measure the words again, nor allocate)
    private static final int FITS = 128;
    private final String[] fitS = new String[FITS];
    private final Paint[] fitP = new Paint[FITS]; // (a paint per typeface: one text's width at one size differs between them)
    private final float[] fitRoom = new float[FITS], fitSize = new float[FITS], fitW = new float[FITS], fitCut = new float[FITS];
    private final int[] fitEnd = new int[FITS];
    private int fitNext;
    private final boolean[] fitRtl = new boolean[FITS];
    /** the fits forgotten (the sizes changed) */
    private void fitsClear() { java.util.Arrays.fill(fitS, null); fitNext = 0; }
    /** the last fit's width (the words kept and the ellipsis), and the words kept's alone (where the ellipsis goes);
     *  its words read right to left (the ellipsis at their left) */
    private float fitWidth, fitCutW;
    private boolean fitBack;

    /**
     * How much of s fits in room at p's size: s.length() if all of it, else where to cut it before the ellipsis (at
     * the last space when that keeps most of it, never inside a character's surrogate pair; 0: not even a letter).
     * fitWidth is then the width drawn.
     */
    private int fit(Paint p, String s, float room) {
        final float size = p.getTextSize();
        for (int i = 0; i < FITS; i++) {
            if (fitS[i] == s && fitP[i] == p && fitRoom[i] == room && fitSize[i] == size) {
                fitWidth = fitW[i]; fitCutW = fitCut[i]; fitBack = fitRtl[i];
                return fitEnd[i];
            }
        }
        final int n = s.length();
        int end;
        float w = p.measureText(s), cut = w;
        if (w <= room) end = n;
        else {
            final float dots = p.measureText(ELLIPSIS);
            int lo = 0, hi = n;
            while (lo < hi) { // (the most characters that fit with the ellipsis)
                final int mid = (lo + hi + 1) >>> 1;
                if (p.measureText(s, 0, mid) + dots <= room) lo = mid; else hi = mid - 1;
            }
            end = Fit.safeEnd(s, lo);
            cut = end == 0 ? 0 : p.measureText(s, 0, end);
            w = end == 0 ? 0 : cut + dots;
        }
        final int slot = fitNext;
        fitNext = (fitNext + 1) % FITS;
        fitS[slot] = s; fitP[slot] = p; fitRoom[slot] = room; fitSize[slot] = size; fitEnd[slot] = end; fitW[slot] = w; fitCut[slot] = cut;
        fitRtl[slot] = end < n && backwards(s);
        fitWidth = w; fitCutW = cut; fitBack = fitRtl[slot];
        return end;
    }

    /**
     * s at (x, y) in room: whole, or cut with an ellipsis (after the words kept in their reading order: at the left of
     * a right-to-left text); returns the width drawn. Mirrored (rtl), the words turn back round the middle of their box,
     * so the box lands at its mirrored place and reads the right way.
     */
    private float drawFit(Canvas c, String s, float x, float y, float room, Paint p) {
        final int end = fit(p, s, room);
        final float w = fitWidth, cut = fitCutW;
        final boolean back = fitBack;
        if (end <= 0 && end != s.length()) return w;
        if (rtl) { c.save(); c.scale(-1, 1, x + w / 2, y); }
        if (end == s.length()) glyphs(c, s, 0, end, x, y, p);
        else if (back) {
            glyphs(c, ELLIPSIS, 0, 1, x, y, p);
            glyphs(c, s, 0, end, x + w - cut, y, p);
        } else {
            glyphs(c, s, 0, end, x, y, p);
            glyphs(c, ELLIPSIS, 0, 1, x + cut, y, p);
        }
        if (rtl) c.restore();
        return w;
    }

    /** s whole at (x, y) (its width from the fit table: no measure per frame), the right way round when mirrored */
    private void text(Canvas c, String s, float x, float y, Paint p) {
        if (!rtl) { glyphs(c, s, 0, s.length(), x, y, p); return; }
        final float w = width(p, s);
        c.save();
        c.scale(-1, 1, x + w / 2, y);
        glyphs(c, s, 0, s.length(), x, y, p);
        c.restore();
    }

    /**
     * The glyphs themselves: as they are, or with "High contrast text" on, pure white (a light text) or pure black (a
     * dark one) over an outline of the other, as the framework draws a TextView's text then (its opacity kept: a fade
     * still fades). Nothing is allocated: the paint is changed and put back.
     */
    private void glyphs(Canvas c, String s, int start, int end, float x, float y, Paint p) {
        if (!hct) { text(c, s, start, end, x, y, p); return; }
        // (a text meant to be read, at 2/3 of its opacity or more, reads at full; a dimmed row's stays dimmed: a fade
        // still fades, faster)
        final int col = p.getColor(), alpha = Math.min(255, (col >>> 24) * 3 / 2) << 24;
        final boolean light = luma(col) >= 128;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp, p.getTextSize() * HCT_OUTLINE));
        p.setColor(alpha | (light ? 0x000000 : 0xFFFFFF));
        text(c, s, start, end, x, y, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha | (light ? 0xFFFFFF : 0x000000));
        text(c, s, start, end, x, y, p);
        p.setColor(col);
    }

    /** a whole string drawn as one (what the host's canvas records whole: the checks find it by its words) */
    private static void text(Canvas c, String s, int start, int end, float x, float y, Paint p) {
        if (start == 0 && end == s.length()) c.drawText(s, x, y, p);
        else c.drawText(s, start, end, x, y, p);
    }

    /** the outline's width under "High contrast text", a share of the text's size */
    static final float HCT_OUTLINE = 0.16f;

    /** s reads right to left: its first strong character (past any isolated name) is right to left */
    static boolean backwards(String s) {
        int isolated = 0;
        for (int i = 0; i < s.length(); i++) {
            final char ch = s.charAt(i);
            if (ch >= '\u2066' && ch <= '\u2068') { isolated++; continue; }
            if (ch == '\u2069') { if (isolated > 0) isolated--; continue; }
            if (isolated > 0) continue;
            switch (Character.getDirectionality(ch)) {
                case Character.DIRECTIONALITY_LEFT_TO_RIGHT: case Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING:
                case Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE:
                    return false;
                case Character.DIRECTIONALITY_RIGHT_TO_LEFT: case Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC:
                case Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING: case Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE:
                    return true;
                default:
                    break;
            }
        }
        return false;
    }

    /** s's width as drawFit would draw it in room */
    private float fitWidth(Paint p, String s, float room) { fit(p, s, room); return fitWidth; }

    /** s's whole width at p's size: measured once, then from the fit table (onDraw measures the same words each frame) */
    private float width(Paint p, String s) { return fitWidth(p, s, Float.MAX_VALUE); }

    /** a pad button's badge centred on (cx, cy): its name on a disc (A, B, X, Y) or a short pill (L1, R1) */
    private void badge(Canvas c, String name, float cx, float cy, int bg, int fg) {
        final float hh = badgeH, hw = name.length() > 1 ? keyW / 2 : hh;
        rect.set(cx - hw, cy - hh, cx + hw, cy + hh);
        fill.setColor(bg);
        c.drawRoundRect(rect, hh, hh, fill);
        hintP.setColor(fg);
        text(c, name, cx - width(hintP, name) / 2, cy + hintP.getTextSize() * 0.36f, hintP);
    }

    /**
     * A keyboard key, its right edge at right, centred on cy: its name in an outlined key (the M3 way a key is shown:
     * outline, no fill), as wide as the name needs and never narrower than a pad's shoulder badge. Returns its width.
     */
    private float keycap(Canvas c, String name, float right, float cy, int edge, int fg) {
        final float hh = badgeH, wd = Math.max(keyW, width(hintP, name) + 12 * dp);
        rect.set(right - wd, cy - hh, right, cy + hh);
        stroke.setColor(edge);
        stroke.setStrokeWidth(dp);
        c.drawRoundRect(rect, 4 * dp, 4 * dp, stroke);
        hintP.setColor(fg);
        text(c, name, right - wd / 2 - width(hintP, name) / 2, cy + hintP.getTextSize() * 0.36f, hintP);
        return wd;
    }

    /** the keyboard's left and right arrows as one key (the d-pad's sides in an outlined key); returns its width */
    private float arrowsCap(Canvas c, float right, float cy, int edge, int fg) {
        final float hh = badgeH, wd = Math.max(keyW, 2 * 8 * dp + 2 * 2 * dp + 10 * dp);
        rect.set(right - wd, cy - hh, right, cy + hh);
        stroke.setColor(edge);
        stroke.setStrokeWidth(dp);
        c.drawRoundRect(rect, 4 * dp, 4 * dp, stroke);
        sides(c, right - wd / 2, cy, fg);
        return wd;
    }

    /** the d-pad's left and right, as two small triangles centred on (cx, cy) */
    private void sides(Canvas c, float cx, float cy, int color) {
        final float r = 5 * dp, g = 2 * dp;
        fill.setColor(color);
        path.rewind();
        path.moveTo(cx - g - 1.6f * r, cy); path.lineTo(cx - g, cy - r); path.lineTo(cx - g, cy + r); path.close();
        path.moveTo(cx + g + 1.6f * r, cy); path.lineTo(cx + g, cy - r); path.lineTo(cx + g, cy + r); path.close();
        c.drawPath(path, fill);
    }

    /** the focus: secondaryContainer and a primary outline FOCUS_GAP outside it, at the item's opacity (never faded) */
    private void drawHighlight(Canvas c, int[] k) {
        fill.setColor(ink(k[Theme17.SECONDARY_CONTAINER]));
        c.drawRoundRect(hl, hlRadius, hlRadius, fill);
        final float off = (Theme17.FOCUS_GAP + Theme17.FOCUS_OUTLINE / 2) * dp;
        rect.set(hl.left - off, hl.top - off, hl.right + off, hl.bottom + off);
        stroke.setColor(ink(k[Theme17.PRIMARY]));
        stroke.setStrokeWidth(Theme17.FOCUS_OUTLINE * dp);
        c.drawRoundRect(rect, hlRadius + off, hlRadius + off, stroke);
    }

    /**
     * Material 3's loading indicator (Shapes.loading) centred on (x, y), radius px, running since start; alpha 0:
     * nothing. With animations off it is the HypnOS cookie, still.
     */
    private void drawLoading(Canvas c, float x, float y, float radius, long start, int color, float alpha) {
        if (alpha <= 0.004f) return;
        final float s = ValueAnimator.getDurationScale();
        if (s <= 0) Shapes.outline(shape, Shapes.COOKIE9, Shapes.COOKIE9, 1, x, y, radius, 0);
        else {
            Shapes.loading(shape, Math.max(0, now - start) / s, x, y, radius);
            moving = true;
        }
        fill.setColor(Theme17.alpha(color, alpha));
        c.drawPath(shape, fill);
    }

    /**
     * A row's content (its card is drawn already): its icon (an app's: a placeholder disc until it comes; iconIn its
     * fade), label, the reason it is dimmed, its value or control. f: how focused (the text's color fade); em: the
     * focus's spatial emphasis (a switch's thumb).
     */
    private void drawRow(Canvas c, int[] k, Row r, Drawable icon, float iconIn, float y, float f, float em) {
        final float cy = y + rowH / 2;
        final float alpha = r.enabled ? 1f : 0.38f;
        final int on = Theme17.blend(k[Theme17.ON_SURFACE], k[Theme17.ON_SECONDARY_CONTAINER], f);
        final int onVar = Theme17.blend(k[Theme17.ON_SURFACE_VARIANT], k[Theme17.ON_SECONDARY_CONTAINER], f);
        float lx = rowLeft() + 16 * dp;
        if (r.app || icon != null) {
            // (the slot is kept whether the icon is here yet or not: the label never jumps)
            final float s = 36 * dp;
            final float in = icon == null ? 0 : iconIn;
            if (in < 1) {
                fill.setColor(ink(k[Theme17.SURFACE_CONTAINER_HIGHEST], 1 - in));
                c.drawCircle(lx + s / 2, cy, s / 2 - 2 * dp, fill);
            }
            if (icon != null && in > 0) {
                icon.setBounds((int) lx, (int) (cy - s / 2f), (int) lx + (int) s, (int) (cy - s / 2f) + (int) s);
                icon.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, a * in))));
                // (an app's icon is never mirrored)
                if (rtl) { c.save(); c.scale(-1, 1, lx + s / 2, cy); }
                icon.draw(c);
                if (rtl) c.restore();
            }
            lx += s + 16 * dp;
        }
        // a dimmed row says why on a second line under its label (short; the whole sentence is at the foot)
        final String sub = r.subLine();
        final float right = rowRight() - 16 * dp;
        final boolean toggle = r.kind == Row.TOGGLE && r.enabled;
        // X asking on this row (an app to close): the question on a pill in the error color, faded in over the value
        final boolean asks = !r.asking.isEmpty();
        if (asks != r.askWas) { r.askAt = hlValid ? now : -1; r.askWas = asks; }
        if (asks) r.askShown = r.asking;
        final float ask = toggle ? 0 : fade(asks, r.askAt);
        // a dimmed row whose reason is under its label shows no value (it has none to give); a slider keeps its track
        final boolean quiet = !r.enabled && !sub.isEmpty();
        final String shown = r.valueText;
        // the value takes what it needs up to half the row (a long one is cut); the label the rest, cut if it must be
        // (never under the value, the switch or the track); the profiled game's note only where it fits whole
        final float maxV = (right - lx) * 0.5f;
        final float vw = quiet || toggle ? 0 : fitWidth(value, shown, maxV);
        // (the question takes the row but its start: a long one is cut)
        final float askRoom = Math.max(0, right - lx - 32 * dp);
        final float aw = ask > 0 && !r.askShown.isEmpty() ? fitWidth(value, r.askShown, askRoom) + 16 * dp : 0;
        final float labelRight = r.kind == Row.SLIDER ? trackX0 - 16 * dp
            : right - (toggle ? 52 * dp : Math.max(vw, aw)) - (toggle || vw > 0 || aw > 0 ? 16 * dp : 0);
        final float by = sub.isEmpty() ? cy + label.getTextSize() / 3 : cy - 2 * sp;
        label.setColor(ink(on, alpha));
        final float lw = drawFit(c, r.label, lx, by, labelRight - lx, label);
        if (!sub.isEmpty()) {
            subP.setColor(ink(onVar, 0.8f));
            drawFit(c, sub, lx, cy + 16 * sp, (quiet ? right : labelRight) - lx, subP);
        }
        if (!r.hint.isEmpty() && lw >= width(label, r.label)) { // (the profiled game)
            final float hx = lx + lw + 12 * dp;
            if (labelRight - hx >= width(value, r.hint)) {
                value.setColor(ink(onVar, alpha));
                text(c, r.hint, hx, by, value);
            }
        }
        // waiting on the backend (applying, cleaning): the loading indicator left of the value, once it lasts
        final float wait = a * waitAlpha(r.busyAt, r.idleAt);
        if (toggle) {
            drawSwitch(c, k, r, right, cy, em);
            drawLoading(c, right - 52 * dp - 20 * dp, cy, 10 * dp, r.busyAt, k[Theme17.PRIMARY], wait);
            return;
        }
        // a choice stepped: its new value fades in and slides in from the side it came from
        float va = 1, vx = 0;
        if (r.kind == Row.CHOICE && r.movedAt >= 0) {
            float t = since(r.movedAt, now);
            va = spring(Theme17.EFFECTS_FAST, t);
            vx = r.dir * (1 - spring(Theme17.STANDARD_SPATIAL_FAST, t)) * 12 * dp;
        }
        final float row = a;
        if (ask > 0 && !r.askShown.isEmpty()) {
            a = row * ask;
            final float qw = fitWidth(value, r.askShown, askRoom), ph = Math.max(14 * dp, value.getTextSize() * 0.8f);
            rect.set(right - qw - 12 * dp, cy - ph, right + 4 * dp, cy + ph);
            fill.setColor(ink(k[r.prompt ? Theme17.PRIMARY : Theme17.ERROR]));
            c.drawRoundRect(rect, ph, ph, fill);
            value.setColor(ink(k[r.prompt ? Theme17.ON_PRIMARY : Theme17.SURFACE_DIM]));
            drawFit(c, r.askShown, right - qw - 4 * dp, cy + value.getTextSize() / 3, askRoom, value);
            a = row;
            if (ask >= 1) return;
        }
        a = row * (1 - ask);
        if (!quiet) {
            value.setColor(ink(onVar, alpha * va));
            drawFit(c, shown, right - vw + vx, cy + value.getTextSize() / 3, maxV, value);
        }
        drawLoading(c, right - vw - 20 * dp, cy, 10 * dp, r.busyAt, k[Theme17.PRIMARY], wait * (1 - ask));
        if (r.kind == Row.SLIDER) drawSlider(c, k, shownValue(r, now), trackX0, trackRight(r), cy, alpha, f);
        a = row;
    }

    /** a switch as drawn at t (into swQ, swX, swE, swT, swM): from where its last flip started to its state now */
    private void switchState(Row r, long t, boolean frame) {
        final float to = r.on ? 1 : 0;
        if (r.flipAt < 0) { swQ = swX = swE = swT = swM = to; return; }
        final float ft = since(r.flipAt, t);
        swQ = r.flipQ + (to - r.flipQ) * value(Theme17.SPATIAL_FAST, ft, frame);
        swX = r.flipQ + (to - r.flipQ) * value(Theme17.STANDARD_SPATIAL_FAST, ft, frame);
        swE = r.flipE + (to - r.flipE) * value(Theme17.EFFECTS_DEFAULT, ft, frame);
        swT = r.flipE + (to - r.flipE) * value(Theme17.EFFECTS_FAST, ft, frame);
        swM = r.flipM + (to - r.flipM) * value(Theme17.MORPH, ft, frame);
    }

    private float value(Theme17.Spring s, float t, boolean frame) { return frame ? spring(s, t) : s.value(t); }

    /**
     * The Material 3 switch, 52x32: on, a primary track and an onPrimary thumb of 24 dp; off, an outlined
     * surfaceContainerHighest track and an outline thumb of 16 dp. Flipped, the thumb moves (standard spatial: it stays
     * in its track) and grows (spatial fast); the track's color fades on effects default and the thumb's on effects
     * fast, kept apart from the track's (it never melts into it); the thumb's shape morphs from a circle to the HypnOS
     * cookie (on) or back (off) on the morph spring, turning a quarter turn as it does. Flipped again mid-motion,
     * every part turns round where it is. Focused (emphasis), the thumb grows 2 dp.
     */
    private void drawSwitch(Canvas c, int[] k, Row r, float right, float cy, float emphasis) {
        switchState(r, now, true);
        final float e = Math.max(0f, Math.min(1f, swE)), te = Math.max(0f, Math.min(1f, swT));
        rect.set(right - 52 * dp, cy - 16 * dp, right, cy + 16 * dp);
        final int track = Theme17.blend(k[Theme17.SURFACE_CONTAINER_HIGHEST], k[Theme17.PRIMARY], e);
        fill.setColor(ink(track));
        c.drawRoundRect(rect, 16 * dp, 16 * dp, fill);
        if (e < 1) {
            stroke.setColor(ink(k[Theme17.OUTLINE], 1 - e));
            stroke.setStrokeWidth(2 * dp);
            rect.set(rect.left + dp, rect.top + dp, rect.right - dp, rect.bottom - dp);
            c.drawRoundRect(rect, 15 * dp, 15 * dp, stroke);
        }
        final float x = lerp(right - 36 * dp, right - 16 * dp, Math.max(0f, Math.min(1f, swX)));
        final float radius = (lerp(8, 12, Math.max(0f, Math.min(1.05f, swQ))) + 2 * emphasis) * dp;
        final float m = Math.max(0f, swM);
        Shapes.outline(shape, Shapes.CIRCLE, Shapes.COOKIE9, m, x, cy, radius, 90 * m);
        int thumb = Theme17.blend(k[Theme17.OUTLINE], k[Theme17.ON_PRIMARY], te);
        // (mid-flip the thumb's color and the track's would cross: the thumb is pushed the way it is going until the
        // two stand apart)
        final float apart = Math.abs(luma(thumb) - luma(track)), need = 64;
        if (apart < need) thumb = Theme17.blend(thumb, r.on ? k[Theme17.ON_PRIMARY] : k[Theme17.ON_SURFACE], (need - apart) / need);
        fill.setColor(ink(thumb));
        c.drawPath(shape, fill);
    }

    private static float luma(int c) {
        return 0.2126f * ((c >> 16) & 0xFF) + 0.7152f * ((c >> 8) & 0xFF) + 0.0722f * (c & 0xFF);
    }

    /**
     * The Material 3 (Expressive) slider: a 16 dp track; the active part primary, the rest secondaryContainer, each
     * rounded on its outer end (8 dp) and nearly square by the handle (2 dp), 6 dp gaps around a 4 dp handle; a stop
     * dot at the end. f: how focused the row is.
     */
    private void drawSlider(Canvas c, int[] k, float v, float x0, float x1, float cy, float alpha, float f) {
        final float half = trackH / 2, g = 6 * dp, hw = 2 * dp;
        final float hx = v < 0 ? x0 : x0 + (x1 - x0) * Math.max(0f, Math.min(1f, v));
        if (v >= 0 && hx - g > x0) {
            rect.set(x0, cy - half, hx - g, cy + half);
            corners(half, 2 * dp, 2 * dp, half);
            fill.setColor(ink(k[Theme17.PRIMARY], alpha));
            drawCorners(c);
        }
        float ix0 = v < 0 ? x0 : hx + g;
        if (ix0 < x1) {
            rect.set(ix0, cy - half, x1, cy + half);
            corners(v < 0 ? half : 2 * dp, half, half, v < 0 ? half : 2 * dp);
            // (on a focused row, itself secondaryContainer, the inactive part darkens to stay visible)
            fill.setColor(ink(Theme17.blend(k[Theme17.SECONDARY_CONTAINER], k[Theme17.SURFACE_CONTAINER_HIGHEST], f), alpha));
            drawCorners(c);
            fill.setColor(ink(k[Theme17.PRIMARY], alpha));
            c.drawCircle(x1 - half, cy, 2 * dp, fill);
        }
        if (v >= 0) {
            rect.set(hx - hw, cy - 18 * dp, hx + hw, cy + 18 * dp);
            fill.setColor(ink(k[Theme17.PRIMARY], alpha));
            c.drawRoundRect(rect, hw, hw, fill);
        }
    }

    /** the radii of rect's corners: top-left, top-right, bottom-right, bottom-left */
    private void corners(float tl, float tr, float br, float bl) {
        radii[0] = radii[1] = tl; radii[2] = radii[3] = tr; radii[4] = radii[5] = br; radii[6] = radii[7] = bl;
    }

    private void drawCorners(Canvas c) {
        path.reset();
        path.addRoundRect(rect, radii, Path.Direction.CW);
        c.drawPath(path, fill);
    }

    private static float lerp(float a, float b, float f) { return a + (b - a) * f; }

    /**
     * The list scrolls (on a spring) so the focused row, with its group's heading, is in view. Scrolled down, it rests
     * on a row's edge (or its heading's) at the top: the first row in view is a whole one, never cut through its text.
     */
    private void keepVisible() {
        if (sel >= nRows()) return;
        final List<Row> rs = cur();
        final float area = boxBottom() - boxTop() - 2 * inset;
        // (a group's first row brings its heading into view with it)
        final float y = rowY(rs, sel), head = rs.get(sel).section.isEmpty() ? 0 : secH;
        float to = scroll;
        if (y - head < scroll) to = y - head;
        else if (y + rowH > scroll + area) {
            final float need = y + rowH - area;
            to = y - head;
            for (int i = 0; i <= sel; i++) {
                final float top = rowY(rs, i) - (rs.get(i).section.isEmpty() ? 0 : secH);
                if (top >= need) { to = top; break; }
            }
        }
        scrollTo(Math.max(0, to), true);
    }

    // ---- presses and steps: what the springs start from ------------------------------------------------------------
    private void press(int item) {
        pressed = item;
        pressAt = SystemClock.uptimeMillis();
        releaseAt = -1;
    }

    private void release() {
        if (pressed >= 0 && releaseAt < 0) { releaseAt = SystemClock.uptimeMillis(); invalidate(); }
    }

    /** r is about to be stepped: note where its motion starts (a slider's handle, a switch's thumb as drawn) */
    private void stepping(Row r) {
        long t = SystemClock.uptimeMillis();
        if (r.kind == Row.SLIDER) {
            // (a step mid-spring, as a held button's repeats: on from where the handle is, at its speed, no pause)
            final float shown = r.value < 0 ? 0.5f : shownValue(r, t);
            r.fromV = r.value < 0 || r.movedAt < 0 ? 0 : Theme17.STANDARD_SPATIAL_FAST.speed(since(r.movedAt, t), r.from, r.value, r.fromV);
            r.from = shown;
        }
        if (r.kind == Row.TOGGLE) {
            switchState(r, t, false);
            r.flipQ = Math.max(0f, Math.min(1f, swX));
            r.flipE = Math.max(0f, Math.min(1f, swE));
            r.flipM = Math.max(0f, Math.min(1f, swM));
        }
    }

    /** r was stepped (by the pad or a tap): its motion starts now */
    private static void stepped(Row r, int dir) {
        long t = SystemClock.uptimeMillis();
        if (r.kind == Row.TOGGLE) r.flipAt = t;
        else { r.movedAt = t; r.dir = dir; }
    }

    // ---- the pad, a keyboard, any controller --------------------------------------------------------------------------
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (rows == null || closing()) return super.dispatchKeyEvent(e);
        final int code = e.getKeyCode();
        if (!isOurs(code)) return super.dispatchKeyEvent(e);
        final boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // (the hints follow what was pressed: a controller's buttons, or a keyboard's keys; a key no device pressed,
        // the back gesture's, changes nothing)
        if (down) { final int kind = Inputs.ofKey(code, e.getSource(), e.getDeviceId()); if (kind >= 0) setInput(kind); }
        return key(code, down, e.getRepeatCount(), e.isShiftPressed(), e.isCtrlPressed()) || super.dispatchKeyEvent(e);
    }

    /** a controller's stick or hat held in a direction (Inputs.Stick): the d-pad's press, or its repeat */
    private void padStep(int code, int repeat) {
        if (rows == null || closing()) return;
        setInput(Inputs.PAD);
        key(code, true, repeat, false, false);
    }

    /**
     * A key of the menu's, from whatever pressed it (the pad, a keyboard, a stick): what it does. Returns whether it
     * was taken.
     */
    private boolean key(int code, boolean down, int repeat, boolean shift, boolean ctrl) {
        if (!down) {
            if (isPress(code)) release();
            return true;
        }
        // a held button repeats: only the ways through the list repeat (the d-pad and arrows, Tab, a page); A, B, X,
        // Y, L1 and R1 act once per press, or a held X would answer Close game's question itself, a held A flip a
        // switch back and forth
        if (repeat > 0 && !isDirection(code) && code != KeyEvent.KEYCODE_TAB && !isPage(code)) return true;
        final int n = nRows();
        final int was = sel, tabWas = tab;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                // (up from the first row is the bar: one press from where the menu opens)
                // (a bar in two rows: up from its second row is its first, the same column)
                if (sel >= n && barRow(sel - n) > 0) sel -= barCols();
                else if (sel >= n) sel = Math.max(0, n - 1); else if (sel > 0) sel--; else sel = n;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (sel >= n && barRow(sel - n) == 0 && barRows > 1 && sel - n + barCols() < footer.length) sel += barCols();
                else if (sel < n - 1) sel++; else if (sel < n) sel = n; else sel = 0;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                // (the screen's left and right whatever the layout's direction: mirrored, left is the next button
                // along the bar, and a slider's or a choice's step up, the way its track and its value now run)
                int dir = (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1) * (rtl ? -1 : 1);
                if (sel >= n) { sel = n + Math.max(0, Math.min(footer.length - 1, sel - n + dir)); break; }
                Row r = cur().get(sel);
                if (r.kind == Row.ACTION) break;
                stepping(r);
                if (r.nudge(dir)) { stepped(r, dir); cb.changed(r); nodes.valueChanged(sel); }
                break;
            }
            case KeyEvent.KEYCODE_TAB:
                // (Ctrl+Tab: the next tab, Ctrl+Shift+Tab the one before, as in every tabbed window; Tab alone: every
                // item in reading order, the rows then the bar, and round again; Shift+Tab back)
                if (ctrl) { switchTab(shift ? -1 : 1); break; }
                sel = Options.step(sel, shift ? -1 : 1, n + footer.length);
                break;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_R2: {
                final int dir = code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_BUTTON_L2 ? -1 : 1;
                if (ctrl) { switchTab(dir); break; } // (Ctrl+Page Up and Down: the tabs, as Ctrl+Tab)
                pageBy(dir);
                break;
            }
            case KeyEvent.KEYCODE_MOVE_HOME:
                if (n > 0) sel = 0;
                break;
            case KeyEvent.KEYCODE_MOVE_END:
                if (n > 0) sel = n - 1;
                break;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                press(sel);
                activate();
                break;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                cb.close();
                return true;
            case KeyEvent.KEYCODE_FORWARD_DEL: // (a keyboard's Delete: X on an app's row only, never Close game)
                if (!hub && sel < n && cb.closeRow(cur().get(sel))) press(sel);
                break;
            case KeyEvent.KEYCODE_BUTTON_X: // Close game, from anywhere (it asks once: the button says so)
                // (on an app's row of the Apps tab, X closes that app: the focused thing's second action)
                if (hub) break;
                if (sel < n && cb.closeRow(cur().get(sel))) { press(sel); break; }
                if (hasGame) { press(n + CLOSE_GAME); cb.footer(CLOSE_GAME); }
                break;
            case KeyEvent.KEYCODE_BUTTON_Y: // Screenshot, from anywhere
                if (hub) break;
                press(n + SCREENSHOT);
                cb.footer(SCREENSHOT);
                break;
            case KeyEvent.KEYCODE_BUTTON_L1: // (the tab at the screen's left: mirrored, the next one)
                switchTab(rtl ? 1 : -1);
                break;
            case KeyEvent.KEYCODE_BUTTON_R1:
                switchTab(rtl ? -1 : 1);
                break;
            default:
                return false;
        }
        if (sel != was && tab == tabWas && n == nRows()) { selFrom = was; focusMoved(true); }
        selN = nRows();
        keepVisible();
        relight();
        if (sel != was && tab == tabWas) nodes.padMoved();
        invalidate();
        return true;
    }

    /** a page of rows on (dir 1) or back (-1): the focus moves that far (to the first or last row at most) */
    private void pageBy(int dir) {
        final int n = nRows();
        if (n == 0) return;
        final int page = Math.max(1, (int) ((boxBottom() - boxTop() - 2 * inset) / (rowH + gap)) - 1);
        final int from = sel >= n ? (dir > 0 ? n - 1 : 0) : sel;
        sel = Math.max(0, Math.min(n - 1, from + dir * page));
    }

    private static boolean isPress(int code) {
        return code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
            || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_SPACE || code == KeyEvent.KEYCODE_FORWARD_DEL
            || code == KeyEvent.KEYCODE_BUTTON_X || code == KeyEvent.KEYCODE_BUTTON_Y;
    }

    private static boolean isDirection(int code) {
        return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT
            || code == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    private static boolean isPage(int code) {
        return code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_PAGE_DOWN || code == KeyEvent.KEYCODE_BUTTON_L2
            || code == KeyEvent.KEYCODE_BUTTON_R2;
    }

    /** the keys the menu acts on; any other (a volume key, a letter) is left to the window, the system */
    private static boolean isOurs(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_TAB: case KeyEvent.KEYCODE_SPACE: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MOVE_HOME:
            case KeyEvent.KEYCODE_MOVE_END: case KeyEvent.KEYCODE_FORWARD_DEL:
            case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R2:
                return true;
            default:
                return false;
        }
    }

    /**
     * The last input's kind changed (Inputs): the foot's hints crossfade to its own (drawFoot), the pad's badges fade
     * in or out from where they are (padGlyphs); nothing moves.
     */
    private void setInput(int kind) {
        if (kind == inputKind || kind == Inputs.TOUCH) return;
        final long t = SystemClock.uptimeMillis();
        glyphFrom = padGlyphs(t, false);
        glyphAt = t;
        inputKind = kind;
        invalidate();
    }
    int inputKind() { return inputKind; }

    /** the pad's badges' opacity at t (1 with a pad, 0 with a keyboard or mouse), on effects default from glyphFrom */
    private float padGlyphs(long t, boolean frame) {
        final float to = inputKind == Inputs.PAD ? 1 : 0;
        if (glyphAt < 0) return to;
        final float st = since(glyphAt, t);
        return glyphFrom + (to - glyphFrom) * (frame ? spring(Theme17.EFFECTS_DEFAULT, st) : Theme17.EFFECTS_DEFAULT.value(st));
    }

    /**
     * A controller's axes (Inputs): the left stick and the d-pad's hat move as the d-pad, repeating while held; the
     * analog triggers past half way are L2 and R2 (a page); a mouse's wheel or a touchpad's scroll moves the list.
     */
    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        if (rows == null || closing()) return super.onGenericMotionEvent(e);
        final int src = e.getSource();
        if (Inputs.has(src, Inputs.SOURCE_JOYSTICK) && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            stick.move(e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y));
            hat.move(e.getAxisValue(MotionEvent.AXIS_HAT_X), e.getAxisValue(MotionEvent.AXIS_HAT_Y));
            // (a trigger is LTRIGGER on some controllers and BRAKE on others: whichever is further)
            final int l = l2.move(Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)));
            final int r = r2.move(Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)));
            if (l > 0) padStep(KeyEvent.KEYCODE_BUTTON_L2, 0);
            if (r > 0) padStep(KeyEvent.KEYCODE_BUTTON_R2, 0);
            return true;
        }
        if (Inputs.has(src, Inputs.SOURCE_POINTER) && e.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            setInput(Inputs.POINTER);
            wheel(e.getAxisValue(MotionEvent.AXIS_VSCROLL));
            return true;
        }
        return super.onGenericMotionEvent(e);
    }

    /** the wheel turned by v notches (up positive, Android's way): the list scrolls, sprung; the focus stays */
    private void wheel(float v) {
        if (v == 0 || nRows() == 0) return;
        final float to = clampScroll(scroll - v * WHEEL_DP * dp);
        if (to != scroll) { scrollTo(to, true); invalidate(); }
    }

    /** a held direction, a trigger let go: the menu closing, or the window losing the focus */
    private void letGo() { stick.reset(); hat.reset(); l2.reset(); r2.reset(); }

    private void switchTab(int dir) {
        if (tabs.length < 2) return;
        setTab(Options.step(tab, dir, tabs.length));
        cb.tab(tab);
    }

    private void activate() {
        final int n = nRows();
        if (sel >= n) { if (hub || sel - n != CLOSE_GAME || hasGame) cb.footer(sel - n); return; }
        Row r = cur().get(sel);
        if (!r.enabled || r.info) return;
        if (r.kind == Row.ACTION) { cb.action(r); return; }
        stepping(r);
        if (r.press()) { stepped(r, 1); cb.changed(r); nodes.valueChanged(sel); }
    }

    // ---- touch ------------------------------------------------------------------------------------------------------
    private int dragRow = -1;

    /** the row under y as drawn (the list's scroll where it is now) */
    private int rowAt(float y) {
        final float rel = y - boxTop() - inset + shownScroll(SystemClock.uptimeMillis());
        final List<Row> rs = cur();
        for (int i = 0; i < rs.size(); i++) {
            final float t = rowY(rs, i);
            if (rel >= t && rel < t + rowH + gap) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (rows == null || closing()) return false;
        final float x = rtl ? getWidth() - e.getX() : e.getX(), y = e.getY(); // (mirrored: as drawn)
        final int h = getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                dragRow = -1;
                downRow = -1;
                downBar = -1;
                downY = y;
                listDown = false;
                scrolling = false;
                // (a mouse's click: the hints are the mouse's, none; a finger changes nothing)
                setInput(Inputs.ofPointer(e.getSource(), e.getToolType(0)));
                if (e.getClassification() == CLASSIFICATION_TWO_FINGER_SWIPE) {
                    // (a touchpad's two fingers: the list scrolls with them, nothing is pressed)
                    if (y >= headerH && y <= h - footH()) { listDown = true; startScroll(y); }
                    return true;
                }
                if ((e.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0) { options(hit(x, y)); return true; }
                if (y < headerH) {
                    // (a tab's touch target is 48 dp tall at least, more than it is drawn)
                    final float grow = Math.max(0, (TOUCH_MIN * dp - tabH) / 2);
                    if (tabs.length > 0 && y >= tabTop - grow && y <= tabTop + tabH + grow && x >= tabsStart() && x < tabsEnd()) {
                        int i = 0;
                        while (i < tabs.length - 1 && x >= tabLeft(i + 1, tabShown())) i++;
                        if (i != tab) { setTab(i); cb.tab(i); }
                    }
                    return true;
                }
                if (y > h - footH()) {
                    // (pressed now, done as the finger lifts on it, as a row is: one that slides off is taken back)
                    final int i = barAt(x, y);
                    if (i >= 0 && (hub || i != CLOSE_GAME || hasGame)) { moveFocus(nRows() + i); press(nRows() + i); downBar = i; }
                    return true;
                }
                listDown = true;
                int i = rowAt(y);
                if (i < 0) return true;
                downRow = i;
                moveFocus(i);
                Row r = cur().get(i);
                if (r.kind == Row.SLIDER) { dragRow = i; r.movedAt = -1; slide(r, x); } else press(i);
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragRow >= 0 && dragRow < nRows()) { slide(cur().get(dragRow), x); return true; }
                if (downBar >= 0) { if (barAt(x, y) != downBar) { release(); downBar = -1; } return true; }
                // (a finger, or a touchpad's two, dragged along the list past the tap's slop: the list follows it,
                // and what went down is not pressed)
                if (listDown && !scrolling && Math.abs(y - downY) >= TAP_SLOP * dp) { startScroll(downY); release(); downRow = -1; }
                if (scrolling) {
                    final float to = clampScroll(scrollBase - (y - scrollY0));
                    if (to != scroll) { scrollTo(to, false); invalidate(); }
                }
                return true;
            case MotionEvent.ACTION_UP: {
                release();
                // a tap: the row touched, the finger still where it went down (the row may have scrolled under it
                // into view meanwhile)
                if (dragRow < 0 && downRow >= 0 && downRow == sel && Math.abs(y - downY) < TAP_SLOP * dp) activate();
                if (downBar >= 0 && barAt(x, y) == downBar) cb.footer(downBar);
                dragRow = -1;
                downRow = -1;
                downBar = -1;
                listDown = false;
                scrolling = false;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                release();
                dragRow = -1;
                downRow = -1;
                downBar = -1;
                listDown = false;
                scrolling = false;
                return true;
            default:
                return true;
        }
    }

    /** the bar button at (x, y) as drawn, its half of the gaps beside it counted; -1: none */
    private int barAt(float x, float y) {
        final int h = getHeight();
        if (y <= h - footH() || y >= h - hintH) return -1;
        final int col = (int) ((x - pad / 2) / (btnW() + pad));
        final int row = barRows < 2 || y < btnTop(0) + btnH + BAR_GAP * dp / 2 ? 0 : 1;
        final int i = col < 0 || col >= barCols() ? -1 : row * barCols() + col;
        return i < footer.length ? i : -1;
    }

    /** MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE (API 34): a touchpad's two-finger scroll, as one moving pointer */
    static final int CLASSIFICATION_TWO_FINGER_SWIPE = 3;
    /** a touch moved further than this (dp) is a drag, not a tap */
    static final float TAP_SLOP = 12;
    /** the list followed a drag from scrollBase, the finger then at scrollY0 */
    private boolean listDown, scrolling;
    private float scrollBase, scrollY0;

    private void startScroll(float y) {
        scrolling = true;
        scrollBase = shownScroll(SystemClock.uptimeMillis());
        scrollY0 = y;
        if (scrollBase != scroll) scrollTo(scrollBase, false); // (a sprung scroll caught where it is)
    }

    /**
     * What is at (x, y) as drawn (mirrored already): a row, n + a bar button, TAB_HOVER + a tab; NO_HOVER: nothing
     * that acts (the chip, the title, a gap). The same places a tap finds.
     */
    int hit(float x, float y) {
        if (rows == null) return NO_HOVER;
        final int h = getHeight();
        if (y < headerH) {
            final float grow = Math.max(0, (TOUCH_MIN * dp - tabH) / 2);
            if (tabs.length > 0 && y >= tabTop - grow && y <= tabTop + tabH + grow && x >= tabsStart() && x < tabsEnd()) {
                int i = 0;
                while (i < tabs.length - 1 && x >= tabLeft(i + 1, tab)) i++;
                return TAB_HOVER + i;
            }
            return NO_HOVER;
        }
        if (y > h - footH()) {
            final int i = barAt(x, y);
            return i >= 0 && x >= btnLeft(i) && x <= btnLeft(i) + btnW() ? nRows() + i : NO_HOVER;
        }
        final int i = rowAt(y);
        return i >= 0 && x >= rowLeft() && x <= rowRight() ? i : NO_HOVER;
    }

    /** the item at hit's place acts when clicked (a hand over it): an enabled row, an enabled button, a tab */
    boolean acts(int item) {
        if (item == NO_HOVER) return false;
        if (item >= TAB_HOVER) return true;
        final int n = nRows();
        if (item >= n) return footerEnabled(item - n);
        final Row r = cur().get(item);
        return r.enabled && !r.info;
    }

    /** a right click: the item's second action (X on an app's row: asked once, then closed); elsewhere nothing */
    private void options(int item) {
        if (hub || item == NO_HOVER || item >= TAB_HOVER || item >= nRows()) return;
        moveFocus(item);
        if (cb.closeRow(cur().get(item))) { press(item); release(); nodes.valueChanged(item); invalidate(); }
    }

    // ---- the mouse: hover and the pointer --------------------------------------------------------------------------
    /** explore by touch (a finger hovering says the item under it), and a mouse's hover: its item lit */
    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        final boolean pointer = Inputs.ofPointer(e.getSource(), e.getToolType(0)) == Inputs.POINTER;
        if (pointer && rows != null && !closing()) {
            setInput(Inputs.POINTER);
            final float x = rtl ? getWidth() - e.getX() : e.getX();
            setHover(e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? NO_HOVER : hit(x, e.getY()));
        }
        return nodes.hover(e) || pointer || super.dispatchHoverEvent(e);
    }

    /** the item under the mouse: the one it left fades its layer out as the new one's fades in (effects fast) */
    private void setHover(int item) {
        if (item != NO_HOVER && !acts(item)) item = NO_HOVER;
        if (item == hover) return;
        final long t = SystemClock.uptimeMillis();
        hoverOldA = hover == NO_HOVER ? 0 : hoverA(hover, t, false);
        hoverOld = hover;
        hover = item;
        hoverAt = t;
        invalidate();
    }
    int hover() { return hover; }
    /** (the checks) where the list rests and where it is drawn now; the pad's badges' opacity now */
    float scrollTarget() { return scroll; }
    float scrollShown() { return shownScroll(SystemClock.uptimeMillis()); }
    float padGlyphsNow() { return padGlyphs(SystemClock.uptimeMillis(), false); }

    /** how lit item's hover layer is at t (0..1) */
    private float hoverA(int item, long t, boolean frame) {
        if (item == NO_HOVER) return 0;
        final float st = since(hoverAt, t);
        final float e = hoverAt < 0 ? 1 : frame ? spring(Theme17.EFFECTS_FAST, st) : Theme17.EFFECTS_FAST.value(st);
        if (item == hover) return e;
        if (item == hoverOld) return hoverOldA * (1 - e);
        return 0;
    }

    /** the hover state layer over an item's shape (rect, corner r), at its opacity this frame */
    private void hoverLayer(Canvas c, int[] k, int item, float r) {
        if (item != hover && item != hoverOld) return;
        final float ha = hoverA(item, now, true);
        if (ha <= 0) return;
        fill.setColor(ink(k[Theme17.ON_SURFACE], HOVER_LAYER * ha));
        c.drawRoundRect(rect, r, r, fill);
    }

    /** the pointer over what acts is a hand (Android's own, as over a link) */
    @Override public PointerIcon onResolvePointerIcon(MotionEvent e, int pointerIndex) {
        if (rows != null && !closing() && acts(hit(rtl ? getWidth() - e.getX(pointerIndex) : e.getX(pointerIndex), e.getY(pointerIndex)))) {
            if (hand == null) hand = PointerIcon.getSystemIcon(getContext(), PointerIcon.TYPE_HAND);
            return hand;
        }
        return super.onResolvePointerIcon(e, pointerIndex);
    }

    /** Material's (and Android's) smallest touch target (dp) */
    static final float TOUCH_MIN = 48;

    /** the row a touch went down on (-1: none) and where */
    private int downRow = -1;
    /** the bar button a finger (or a click) went down on, done if it comes up on it too; -1: none */
    private int downBar = -1;
    private float downY;

    private void moveFocus(int i) {
        final boolean moved = i != sel;
        if (moved) { selFrom = sel; sel = i; focusMoved(true); relight(); }
        selN = nRows();
        keepVisible();
        if (moved) nodes.padMoved();
        invalidate();
    }

    /** a slider dragged: the handle follows the finger itself (no spring between them), on the track as drawn */
    private void slide(Row r, float x) {
        final float tx0 = trackX0 > 0 ? trackX0 : trackLeft(cur(), getWidth()), tx1 = trackRight(r);
        if (r.setFraction((x - tx0) / Math.max(1f, tx1 - tx0))) { cb.changed(r); nodes.valueChanged(sel); invalidate(); }
    }

    // ---- the accessibility services (MenuNodes): what is drawn and where, at rest, with the list's scroll as drawn ----
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() { return nodes; }


    String[] tabs() { return tabs; }
    int rowCount() { return nRows(); }
    Row row(int i) { return cur().get(i); }
    int footerCount() { return footer.length; }
    int tabCount() { return tabs.length; }
    String title() { return title; }
    String stats() { return stats; }
    int artMode() { return artMode; }
    Guide.Label[] guide() { return guide; }
    /** bar button i's label as drawn (Close game asking: its question) */
    String footerText(int i) { return footerLabel(i, i == CLOSE_GAME && confirm); }
    boolean footerEnabled(int i) { return hub || i != CLOSE_GAME || hasGame; }
    /** the foot's sentence for bar button i (as drawFoot says it while the button has the focus) */
    String footerHint(int i) {
        return hub ? footerHelp[i] : i == CLOSE_GAME && confirm ? confirmHelp : i == CLOSE_GAME && !hasGame ? offNoGame
            : i == RESUME && !hasGame ? noGameHelp : menuHelp[i];
    }

    /** row i as drawn, cut by the panel's edges; false: not on screen (scrolled out of the panel, or so far that its
     *  label's line is cut: a sliver of a card says nothing) */
    boolean rowBounds(int i, RectF out) {
        final float y = boxTop() + inset + rowY(cur(), i) - sc, cy = y + rowH / 2, ts = label.getTextSize();
        out.set(rowLeft(), Math.max(boxTop(), y), rowRight(), Math.min(boxBottom(), y + rowH));
        mirror(out);
        return cy - ts >= boxTop() && cy + ts / 2 <= boxBottom();
    }

    /** (the accessibility services' bounds) a rectangle as laid out, where it is drawn: mirrored right to left */
    private void mirror(RectF r) {
        if (!rtl) return;
        final float l = r.left;
        r.left = getWidth() - r.right;
        r.right = getWidth() - l;
    }
    /** row i's group heading, above it (cut by the panel's edges as the row is); false: none, or its words cut */
    boolean sectionBounds(int i, RectF out) {
        if (cur().get(i).section.isEmpty()) return false;
        final float y = boxTop() + inset + rowY(cur(), i) - sc, cy = y - secH / 2, ts = value.getTextSize();
        out.set(rowLeft(), Math.max(boxTop(), y - secH), rowRight(), Math.min(boxBottom() - inset, y));
        mirror(out);
        return cy - ts >= boxTop() && cy + ts / 2 <= boxBottom() - inset;
    }
    void barBounds(int i, RectF out) { out.set(btnLeft(i), btnTop(i), btnLeft(i) + btnW(), btnTop(i) + btnH); mirror(out); }
    /** the bar's rows (1, or 2 when a label wouldn't fit its pill in one) */
    int barRows() { layBar(); return barRows; }
    /** the tabs' row scrolls (too long for the header at this font and language) */
    boolean tabsScrolling() { return tabsScroll(); }
    void tabBounds(int i, RectF out) {
        // (as shown: a tab scrolled partly out of the row's room is cut at its edge)
        out.set(Math.max(tabsStart(), tabLeft(i)), tabTop, Math.min(tabsEnd(), tabLeft(i + 1)), tabTop + tabH);
        if (out.right < out.left) out.right = out.left;
        mirror(out);
    }
    void listBounds(RectF out) { out.set(pad, boxTop(), getWidth() - pad, boxBottom()); }
    boolean titleBounds(RectF out) {
        if (title.isEmpty()) return false;
        final boolean head = tabs.length == 0;
        final Paint p = head ? headP : titleP;
        final float base = tabTop + tabH / 2 + titleP.getTextSize() / 3 + (head ? (headP.getTextSize() - titleP.getTextSize()) / 3 : 0);
        float x0, x1;
        if (head) { x0 = pad + 8 * dp; x1 = x0 + fitWidth(p, title, getWidth() - 2 * pad - 8 * dp); }
        else { x1 = getWidth() - pad; x0 = x1 - fitWidth(titleP, title, Math.max(0, x1 - (tabsRight() + pad))); }
        out.set(x0, base - p.getTextSize(), x1, base + p.getTextSize() * 0.3f);
        mirror(out);
        return true;
    }
    boolean chipBounds(RectF out) {
        if (stats.isEmpty()) return false;
        final float room = Math.max(0, getWidth() - 2 * pad - 24 * dp - (tag.isEmpty() ? 0 : tagW(tag) + 8 * dp));
        final float cw = chipW >= 0 ? chipW : fitWidth(value, stats, room) + 24 * dp;
        out.set(pad, chipTop, pad + cw, chipTop + chipH);
        mirror(out);
        return true;
    }
    /** the tag's place (MenuNodes); false: none */
    boolean tagBounds(RectF out) {
        if (tag.isEmpty()) return false;
        out.set(getWidth() - pad - tagW(tag), chipTop, getWidth() - pad, chipTop + chipH);
        mirror(out);
        return true;
    }
    boolean artBounds(RectF out) {
        if (artMode == ART_NONE) return false;
        final float top = boxTop() + inset, bottom = boxBottom() - inset;
        out.set(pad + inset, top, artMode == ART_SIDE ? pad + inset + paneW() - 2 * gap : getWidth() - pad - inset, bottom);
        mirror(out);
        return true;
    }
    /** the list can scroll on (dir 1) or back (-1) */
    boolean canScroll(int dir) {
        final int n = nRows();
        if (n == 0) return false;
        final float area = boxBottom() - boxTop() - 2 * inset, end = rowY(cur(), n - 1) + rowH;
        return dir > 0 ? scroll + area < end - 0.5f : scroll > 0.5f;
    }

    // what an accessibility service does is what the pad (or a finger) does
    void a11yFocusItem(int item) {
        if (closing() || rows == null) return;
        moveFocus(Math.max(0, Math.min(item, nRows() + footer.length - 1)));
    }
    /** A on the item (a bar button: as a tap) */
    boolean a11yClick(int item) {
        if (closing() || rows == null) return false;
        final int n = nRows();
        if (item >= n && !footerEnabled(item - n)) return false;
        if (item < n && (!cur().get(item).enabled || cur().get(item).info)) return false;
        moveFocus(item);
        press(item);
        activate();
        release();
        return true;
    }
    void a11yTab(int i) {
        if (closing() || i == tab || i < 0 || i >= tabs.length) return;
        setTab(i);
        cb.tab(i);
    }
    /** the d-pad's right (1) or left (-1) on row i */
    boolean a11yStep(int i, int dir) {
        if (closing() || rows == null) return false;
        moveFocus(i);
        final Row r = cur().get(i);
        if (r.kind == Row.ACTION) return false;
        stepping(r);
        if (!r.nudge(dir)) return false;
        stepped(r, dir);
        cb.changed(r);
        nodes.valueChanged(i);
        invalidate();
        return true;
    }
    /** a slider set to a fraction of its track (as a finger would) */
    boolean a11yProgress(int i, float f) {
        if (closing() || rows == null) return false;
        moveFocus(i);
        final Row r = cur().get(i);
        stepping(r);
        final float was = r.value;
        if (!r.setFraction(f)) return false;
        stepped(r, r.value > was ? 1 : -1);
        cb.changed(r);
        nodes.valueChanged(i);
        invalidate();
        return true;
    }
    /** X on row i (an app on the Apps tab: asked once, then closed) */
    boolean a11yCloseRow(int i) {
        if (closing() || rows == null || hub) return false;
        moveFocus(i);
        if (!cb.closeRow(cur().get(i))) return false;
        press(i);
        release();
        nodes.valueChanged(i);
        invalidate();
        return true;
    }
    /** B */
    void a11yClose() { if (!closing() && rows != null) cb.close(); }
    /** a page of rows on (dir 1) or back (-1): the focus moves that far, the list follows it */
    boolean a11yScroll(int dir) {
        if (closing() || rows == null || !canScroll(dir)) return false;
        final int n = nRows();
        final int page = Math.max(1, (int) ((boxBottom() - boxTop() - 2 * inset) / (rowH + gap)) - 1);
        final int from = sel >= n ? (dir > 0 ? n - 1 : 0) : sel;
        moveFocus(Math.max(0, Math.min(n - 1, from + dir * page)));
        return true;
    }
}
