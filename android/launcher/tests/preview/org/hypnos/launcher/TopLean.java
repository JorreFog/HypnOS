package org.hypnos.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the top screen costs (tests only), with the figures docs/gaming-lineage/launcher.md quotes:
 *   - covers decoded at the size they are drawn (Covers.decoded), the bytes before and after for scans of every size;
 *   - the covers a screen holds bounded in bytes over a row of 2000 games scrolled end to end, and what the system's
 *     asking for memory (trim) leaves;
 *   - idle: a settled screen asks for no frame and posts nothing over a minute but the clock's change, once;
 *   - text measured per frame: none when nothing changed, a few at most when something moves (Draw.measured).
 */
public final class TopLean {
    // the top display: 184 dp (the focused card, the size covers are decoded at) at its density (369 dpi)
    static final float THOR_DENSITY = 369f / 160f;
    static final int CARD = (int) (Tokens.TILE_FOCUSED * THOR_DENSITY);

    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; return; }
        fails++;
        System.out.println("FAIL top lean: " + what);
    }

    static String mb(long b) { return String.format("%.1f MB", b / 1048576.0); }

    /** scans of box art as they come: a libretro thumbnail, scraped scans, a 4000 px one, a small one, odd shapes */
    static final int[][] SOURCES = { { 512, 712 }, { 1000, 1400 }, { 1500, 2000 }, { 2400, 3200 }, { 3000, 4000 }, { 4000, 5300 },
            { 300, 420 }, { 640, 640 }, { 2000, 700 }, { 700, 2400 } };

    static void decoding() {
        long before = 0, after = 0;
        System.out.println("cover decoded for a " + CARD + " px card: source -> before (inSampleSize alone) -> after (and density scaling)");
        for (int[] s : SOURCES) {
            int[] b = Covers.sampledOnly(s[0], s[1], CARD, CARD), a = Covers.decoded(s[0], s[1], CARD, CARD);
            long bb = 4L * b[0] * b[1], ab = 4L * a[0] * a[1];
            before += bb;
            after += ab;
            System.out.println(String.format("  %dx%d -> %dx%d %s -> %dx%d %s", s[0], s[1], b[0], b[1], mb(bb), a[0], a[1], mb(ab)));
            String at = " (" + s[0] + "x" + s[1] + ")";
            boolean whole = Covers.whole(s[0], s[1]), small = whole ? Math.max(s[0], s[1]) < CARD : s[0] < CARD || s[1] < CARD;
            // (a cover cropped to its card covers it; one drawn whole, its longer side the card's)
            check(small ? a[0] == s[0] && a[1] == s[1] : whole ? Math.max(a[0], a[1]) >= CARD : a[0] >= CARD && a[1] >= CARD,
                    "the decoded cover fills the card, never scaled up" + at);
            check(small || (whole ? Math.max(a[0], a[1]) : Math.min(a[0], a[1])) <= CARD + 1, "the decoded cover is no larger than the card needs" + at + ": " + a[0] + "x" + a[1]);
            check(ab <= bb, "never more bytes than inSampleSize alone" + at);
            int smp = Covers.sample(s[0], s[1], CARD, CARD);
            check(Integer.bitCount(smp) == 1 && (whole ? Math.max(s[0], s[1]) / smp >= Math.min(CARD, Math.max(s[0], s[1]))
                    : s[0] / smp >= Math.min(CARD, s[0]) && s[1] / smp >= Math.min(CARD, s[1])), "inSampleSize a power of two that keeps the card filled" + at);
        }
        System.out.println("  all ten: " + mb(before) + " -> " + mb(after));
        check(after * 10 < before * 7, "the ten scans take under 70% of the bytes they took (" + mb(before) + " -> " + mb(after) + ")");
        int[] d = Covers.density(500, 700, CARD, CARD);
        check(d[0] == 500 && d[1] == CARD, "the side that sets the scale is the narrower one's ratio (" + d[0] + " -> " + d[1] + ")");
        check(Covers.density(300, 400, CARD, CARD)[0] == 0, "a picture smaller than the card is not scaled up");
    }

    static final Map<String, Bitmap> pictures = new HashMap<>();
    static Bitmap picture(int w, int h) {
        return pictures.computeIfAbsent(w + "x" + h, k -> new Bitmap(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)));
    }

    /** a row of n games, the view's window (the focus +- two screens of 7 cards) moved over it end to end */
    static void holding() {
        int n = 2000, per = 7;
        int[] worstSrc = SOURCES[2];	// (1500x2000 scans for every game: inSampleSize alone left them 750x1000)
        int[] after = Covers.decoded(worstSrc[0], worstSrc[1], CARD, CARD), before = Covers.sampledOnly(worstSrc[0], worstSrc[1], CARD, CARD);
        List<Tile> row = new ArrayList<>();
        for (int i = 0; i < n; i++) row.add(new Tile("Game " + i, "Super 16", null));
        Covers c = new Covers(Covers.MAX_BYTES);
        long most = 0;
        int mostHeld = 0;
        boolean windowKept = true, letGo = true;
        for (int col = 0; col < n; col += 3) {
            int first = Math.max(0, col - 2 * per), last = Math.min(n - 1, col + 2 * per);
            c.begin();
            for (int k = first; k <= last; k++) {
                Tile t = row.get(k);
                c.near(t);
                if (t.image == null) t.image = picture(after[0], after[1]);	// (Art's decode, come back)
            }
            c.bound();
            most = Math.max(most, c.bytes());
            mostHeld = Math.max(mostHeld, c.size());
            for (int k = first; k <= last; k++) windowKept &= row.get(k).image != null && c.holds(row.get(k));
            for (int k = 0; k < first - 64; k += 50) letGo &= row.get(k).image == null && !c.holds(row.get(k));
        }
        long cache = Covers.CACHE_BYTES;
        long beforeHeld = 160L * 4 * before[0] * before[1];
        System.out.println("2000 games of " + worstSrc[0] + "x" + worstSrc[1] + " scans scrolled end to end: covers held at most " + mb(most) + " (" + mostHeld
                + " cards); with Art's cache, at most " + mb(most + cache) + ". Before: 160 cards by count at " + before[0] + "x" + before[1]
                + ", " + mb(beforeHeld) + " held, " + mb(beforeHeld + cache) + " with the cache");
        check(most <= Covers.MAX_BYTES, "the covers held never pass " + mb(Covers.MAX_BYTES) + " (" + mb(most) + ")");
        check(windowKept, "the cards near the view always keep their covers");
        check(letGo, "cards far behind the view let go of theirs");
        check(most + cache < beforeHeld + cache, "a big library holds fewer bytes than before");
        // a window larger than the bound (a huge display size): it holds what it shows, no more
        Covers tight = new Covers(4L * after[0] * after[1] * 3);
        tight.begin();
        for (int k = 0; k < 10; k++) { Tile t = row.get(k); t.image = picture(after[0], after[1]); tight.near(t); }
        tight.bound();
        check(tight.size() == 10, "a window larger than the bound keeps its cards (" + tight.size() + ")");
        // the system asks for memory: Home hidden keeps what is on the screen, the background keeps nothing
        Tile on = row.get(n - 1);
        c.trim(t -> t == on);
        check(c.size() == 1 && on.image != null, "Home hidden: only the covers on the screen stay (" + c.size() + ")");
        c.trim(null);
        check(c.size() == 0 && on.image == null && c.bytes() == 0, "in the background: no cover held");
    }

    /**
     * the wakes over `seconds` of host time, a second at a time, the delayed posts run: the seconds in which a frame
     * was drawn (asked for, or invalidated; a wake draws until the view settles, a motion's frames one wake)
     */
    static int framesOver(TopView v, int seconds, Runnable atMinute) {
        Canvas none = new Canvas(null, 0, 0);
        int drawn = 0, wakes = 0, inv = v.invalidations;
        boolean wants = false;
        for (int s = 1; s <= seconds; s++) {
            SystemClock.now += 1_000_000_000L;
            v.hostRunDue();
            if (s == 60 && atMinute != null) atMinute.run();
            // (a frame is drawn when one was asked for or the view was invalidated; drawing again until it settles)
            if (wants || inv != v.invalidations) wakes++;
            while (wants || inv != v.invalidations) {
                int before = v.animationFrames;
                inv = v.invalidations;
                v.hostDraw(none);
                drawn++;
                wants = v.animationFrames > before;
                if (wants) SystemClock.now += Preview.FRAME;
                if (drawn > 10_000) return 10_000;
            }
        }
        return wakes;
    }

    static void idle() {
        Paint.realMetrics = true;
        Tokens tk = Preview.tokens(null);
        for (boolean a11y : new boolean[] { false, true }) {
            android.view.accessibility.AccessibilityManager.enabled = a11y;
            String with = a11y ? " (TalkBack on)" : "";
            TopView v = TopStress.top(tk, 1f, Preview.rows(true, true), TopStress.dock(false));
            Preview.settle(v);
            // (a minute and a second: what the clock's change posts, TalkBack's content change 100 ms later, done too)
            int drawn = framesOver(v, 61, () -> v.setStatus("9:42", "Sun, Dec 6", "Sunday, December 6", 82, false, 3));
            check(drawn == 1 && v.hostWaiting() == 0, "a settled screen: one wake in a minute, for the clock, nothing waiting" + with + " (" + drawn + " wakes, " + v.hostWaiting() + " waiting)");
            v.onKeyDown(KeyEvent.KEYCODE_BUTTON_X, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_X));
            Preview.settle(v);
            check(framesOver(v, 60, null) == 0 && v.hostWaiting() == 0, "the game page open and settled: no wake in a minute" + with);
            v.onKeyDown(KeyEvent.KEYCODE_BUTTON_B, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B));
            v.onKeyDown(108, new KeyEvent(KeyEvent.ACTION_DOWN, 108));
            Preview.settle(v);
            check(framesOver(v, 60, null) == 0 && v.hostWaiting() == 0, "the options sheet open and settled: no wake in a minute" + with);
            v.onKeyDown(KeyEvent.KEYCODE_BUTTON_B, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B));
            Preview.settle(v);
            // a failed start: its chip goes after ERROR_MS (one wake), then nothing
            v.failed("Didn't start", false);
            Preview.settle(v);
            int err = framesOver(v, 60, null);
            check(err == 1 && v.hostWaiting() == 0 && v.errorShown() == null, "a start's error: it goes by itself (one wake), then nothing" + with + " (" + err + " wakes)");
            TopView e = TopStress.top(tk, 1f, Preview.rows(true, false), TopStress.dock(false));
            Preview.settle(e);
            check(framesOver(e, 60, null) == 0 && e.hostWaiting() == 0, "no games, settled: no wake in a minute" + with);
        }
        android.view.accessibility.AccessibilityManager.enabled = false;
    }

    static void text() {
        Paint.realMetrics = true;
        TopView v = TopStress.top(Preview.tokens(null), 1f, Preview.rows(true, true), TopStress.dock(false));
        Preview.settle(v);
        Canvas none = new Canvas(null, 0, 0);
        SystemClock.now += Preview.FRAME;
        v.hostDraw(none);
        long m0 = Paint.hostMeasured;
        SystemClock.now += Preview.FRAME;
        v.hostDraw(none);
        check(Paint.hostMeasured == m0, "a frame drawn again with nothing changed measures no text (" + (Paint.hostMeasured - m0) + ")");
        // a move right: the frames while it moves measure no more than a few words a frame (before: about 37)
        v.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        long most = 0;
        for (int i = 0; i < 60; i++) {
            long m = Paint.hostMeasured;
            SystemClock.now += Preview.FRAME;
            v.hostDraw(none);
            if (i > 0) most = Math.max(most, Paint.hostMeasured - m);
        }
        check(most <= 4, "while the row moves, a frame measures at most 4 strings (" + most + ")");
        // no covers (the hero's picture is the plate's letter) and a player's letter in the bar's avatar: the letters'
        // widths kept too (before: two measured in every frame, for as long as anything moved)
        TopView p = TopStress.top(Preview.tokens(null), 1f, Preview.rows(false, true), TopStress.dock(false));
        p.setPlayer("Sam");
        Preview.settle(p);
        p.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
        for (int i = 0; i < 30; i++) { SystemClock.now += Preview.FRAME; p.hostDraw(none); }
        long m1 = Paint.hostMeasured;
        for (int i = 0; i < 30; i++) { SystemClock.now += Preview.FRAME; p.hostDraw(none); }
        check(Paint.hostMeasured == m1, "the plates' and the avatar's letters are not measured again each frame (" + (Paint.hostMeasured - m1) + " over 30)");
    }

    /**
     * The game page's cover (260 dp, larger than the 184 dp card): decoded for the page when it opens (Listener.pageCover),
     * drawn from that and never scaled up once it is there; let go when the page has closed
     */
    static void pageCover() {
        TopView v = TopStress.top(Preview.tokens(null), 1f, Preview.rows(false, true), TopStress.dock(false));
        int[] asked = new int[3];
        v.setListener(new TopView.Listener() {
            @Override public void open(Tile t, int row) { }
            @Override public void focused(Tile t) { }
            @Override public TopView.Page page(Tile t) { return Preview.facts(); }
            @Override public void pageCover(Tile t, int w, int h) { asked[0]++; asked[1] = w; asked[2] = h; }
        });
        Preview.settle(v);
        Tile f = v.focusedTile();
        int card = (int) (Tokens.TILE_FOCUSED * Preview.DENSITY);
        int[] cd = Covers.decoded(1500, 2000, card, card);
        f.image = picture(cd[0], cd[1]);	// (Art's decode for the card)
        TopStress.key(v, KeyEvent.KEYCODE_BUTTON_X);
        int ch = Math.round(260 * Preview.DENSITY);
        check(v.pageOpen() && asked[0] == 1 && asked[2] == ch && Math.abs(asked[1] - ch * 1500f / 2000f) <= 1.5f,
                "the page asks for its cover at its own size, once (" + asked[0] + ": " + asked[1] + "x" + asked[2] + " for " + ch + " px high)");
        Canvas none = new Canvas(null, 0, 0);
        SystemClock.now += Preview.FRAME;
        v.hostDraw(none);
        float before = ch / (float) cd[1];	// (the card's picture on the page: the page's height over its own)
        int[] pd = Covers.decoded(1500, 2000, asked[1], asked[2]);
        v.setPageCover(f, picture(pd[0], pd[1]));
        none = new Canvas(null, 0, 0);
        none.watch = f.pageImage;
        SystemClock.now += Preview.FRAME;
        v.hostDraw(none);
        float after = none.watchScale;
        System.out.println(String.format("the game page's cover: the card's %dx%d would be drawn %.3fx; the page's own %dx%d drawn %.3fx", cd[0], cd[1], before, pd[0], pd[1], after));
        check(after > 0.5f && after <= 1.001f, "the page's cover is never drawn scaled up once its own decode is there (" + after + "x; the card's: " + before + "x)");
        TopStress.key(v, KeyEvent.KEYCODE_BUTTON_B);
        check(!v.pageOpen() && f.pageImage == null, "the page's cover let go once the page has closed");
    }

    public static void main(String[] a) {
        SystemClock.now = 1_000_000_000L;
        decoding();
        holding();
        idle();
        text();
        pageCover();
        System.out.println("top lean: " + passed + " checks passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }
}
