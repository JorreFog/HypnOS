package org.hypnos.thormenu;

/**
 * The in-game strip's contents (docs/gaming-lineage/hud.md): which fields show and their text. Pure Java, tested on
 * the host (tests/hud).
 *
 * Modes: Off; Battery and time; Full (frame rate, temperature, battery, the time it lasts at the current draw
 * (round 10: BatteryLeft), time). A field with nothing to say is left
 * out rather than shown empty: the frame rate when the system gives none (no source, or no report for STALE_MS: the
 * game is paused or draws nothing), the temperature when hypnos-hwd gives none.
 *
 * Nothing here allocates after construction: the text is kept in one char array (text, with each field's start and
 * len), rewritten by format(), which says whether anything changed, so the view is redrawn only when it did.
 *
 * The words around each number ("60 FPS", "41°C", "82%") come from the string resources and the clock's shape from
 * the locale's own pattern (DateFormat.getBestDateTimePattern, 12 or 24 hours), with the locale's digits: Words, made
 * when the strip is shown and when the language changes (Hud.words) and applied by format() char by char, so a tick still allocates nothing.
 */
public final class HudModel {
    public static final int OFF = 0, BASIC = 1, FULL = 2;
    /** the Quick tab's row */
    public static final int[] LABELS = { R.string.hud_off, R.string.hud_basic, R.string.hud_full };
    /** the fields, in the order drawn */
    public static final int FPS = 0, TEMP = 1, BATTERY = 2, LEFT = 3, TIME = 4, FIELDS = 5;
    /** a frame rate older than this is not shown (the system reports about twice a second while frames arrive) */
    public static final long STALE_MS = 2500;
    /** the strip is rewritten at most this often */
    public static final long TICK_MS = 1000;
    /** the temperature is asked of hypnos-hwd every this many ticks */
    public static final int TEMP_EVERY = 3;
    public static final int UNKNOWN = Integer.MIN_VALUE;

    /** (room for the longest words a language has around the numbers: a word longer than that is cut) */
    public static final int CAPACITY = 160;
    public final char[] text = new char[CAPACITY];
    public final int[] start = new int[FIELDS], len = new int[FIELDS];
    /**
     * A field on its way (the frame rate just asked for, the temperature being read): its place is kept in the strip
     * (empty) until it comes or until expect()'s time is up, so the strip doesn't grow once per field as they arrive.
     */
    public final boolean[] reserved = new boolean[FIELDS];
    private final long[] expectUntil = new long[FIELDS];
    /** the battery is low and not charging (drawn in the error color) */
    public boolean low;
    public boolean charging;

    private int mode = OFF;
    // (the frame rate arrives on a binder thread: two volatile words, no lock)
    private volatile float fps = -1;
    private volatile long fpsAt = Long.MIN_VALUE;
    private int temp = UNKNOWN, battery = UNKNOWN, left = UNKNOWN, hour = UNKNOWN, minute;
    private boolean h24 = true;
    // what was shown last: the fields' text and flags, to tell a change
    private final char[] shown = new char[CAPACITY];
    private Words words;

    public HudModel() { words = Words.of(Str.t(R.string.hud_fps), Str.t(R.string.hud_temp), Str.t(R.string.hud_battery),
        Str.t(R.string.hud_time_24), Str.t(R.string.hud_time_12), '0', '-'); }

    /** the words and the clock's shape for the language now (Hud, on a configuration change); shown at the next format */
    public void words(Words w) { words = w; shownLen = -1; }
    public Words words() { return words; }
    private int shownLen = -1, shownFlags;
    private final int[] shownStart = new int[FIELDS], shownFieldLen = new int[FIELDS];

    public int mode() { return mode; }
    /** the battery's charge, 0 to 100 (0 while unknown): the glyph's fill */
    public int batteryPercent() { return battery == UNKNOWN ? 0 : Math.max(0, Math.min(100, battery)); }
    public void mode(int m) { mode = m < OFF || m > FULL ? OFF : m; }

    /** the mode's index kept in range (a stored value from another version) */
    public static int clamp(int m) { return m < OFF || m > FULL ? OFF : m; }

    /** a frame rate reported at uptime `at` ms (any thread) */
    public void fps(float f, long at) { fps = f; fpsAt = at; }
    /** no frame-rate source (the callback could not be registered), or the game changed: the field goes */
    public void noFps() { fps = -1; fpsAt = Long.MIN_VALUE; }
    public void temp(int celsius) { temp = celsius; }
    /** the minutes the battery lasts at the current draw (BatteryLeft), or UNKNOWN (charging, not known): Full only */
    public void left(int minutes) { left = minutes < 0 ? UNKNOWN : minutes; }
    public void battery(int percent, boolean charging) { battery = percent; this.charging = charging; }
    public void time(int hour, int minute, boolean h24) { this.hour = hour; this.minute = minute; this.h24 = h24; }

    /** field (FPS or TEMP) is expected until uptime `until` ms: its place is kept meanwhile; 0: not expected */
    public void expect(int field, long until) { expectUntil[field] = until; }

    /** whether the mode shows the frame rate and the temperature (what to register and to ask for) */
    public static boolean wantsFps(int mode) { return mode == FULL; }
    public static boolean wantsTemp(int mode) { return mode == FULL; }

    /**
     * Whether the strip is on screen: a mode other than Off, a game in front on the top screen, that screen lit.
     * Off costs nothing: nothing is registered, no window exists, no timer runs (Hud).
     */
    public static boolean visible(int mode, boolean gameOnTop, boolean screenOn) {
        return mode != OFF && gameOnTop && screenOn;
    }

    /** what Hud listens to (listening's bits): its tick, the battery's broadcasts, the frame-rate callback, hwd's STATS */
    public static final int LISTEN_TICK = 1, LISTEN_BATTERY = 2, LISTEN_FPS = 4, LISTEN_TEMP = 8;

    /**
     * What the strip listens to: nothing while it isn't shown or the screen is off (Hud keeps only the screen's own
     * broadcast then, to know when it comes back on); shown and lit, its tick and the battery, and in Full the frame
     * rate and the temperature. Before, the battery's broadcasts (a few a minute while charging) and the frame-rate
     * callback stayed registered with the screen off, each a wakeup of ThorMenu's main thread for nothing.
     */
    public static int listening(int mode, boolean shown, boolean screenOn) {
        if (mode == OFF || !shown || !screenOn) return 0;
        return LISTEN_TICK | LISTEN_BATTERY | (wantsFps(mode) ? LISTEN_FPS : 0) | (wantsTemp(mode) ? LISTEN_TEMP : 0);
    }

    /** the fields' text as of uptime `now` ms; true: something shown changed (redraw), false: nothing did */
    public boolean format(long now) {
        int n = 0;
        for (int i = 0; i < FIELDS; i++) { start[i] = 0; len[i] = 0; }
        if (mode == FULL) {
            float f = fps;
            long at = fpsAt;
            if (f >= 0 && at != Long.MIN_VALUE && now - at <= STALE_MS) {
                start[FPS] = n;
                n = put(n, words.fpsPre);
                n = number(n, Math.min(999, Math.round(f)), 1);
                n = put(n, words.fpsSuf);
                len[FPS] = n - start[FPS];
            }
            if (temp != UNKNOWN) {
                start[TEMP] = n;
                n = put(n, words.tempPre);
                n = number(n, Math.max(-99, Math.min(199, temp)), 1);
                n = put(n, words.tempSuf);
                len[TEMP] = n - start[TEMP];
            }
        }
        if (mode != OFF) {
            if (battery != UNKNOWN) {
                start[BATTERY] = n;
                n = put(n, words.batPre);
                n = number(n, Math.max(0, Math.min(100, battery)), 1);
                n = put(n, words.batSuf);
                len[BATTERY] = n - start[BATTERY];
            }
            if (mode == FULL && left != UNKNOWN && !charging) {
                // (as the clock writes a duration, "3:05 left", in the locale's digits)
                start[LEFT] = n;
                n = put(n, words.leftPre);
                n = number(n, Math.min(99, left / 60), 1);
                if (n < CAPACITY) text[n++] = ':';
                n = number(n, left % 60, 2);
                n = put(n, words.leftSuf);
                len[LEFT] = n - start[LEFT];
            }
            if (hour != UNKNOWN) {
                start[TIME] = n;
                // (the locale's own shape: "09:05" or "9:05", "9.05", "9h05"; the AM/PM marker is left out, as the
                // status bar's clock does)
                final char[] t = h24 ? words.time24 : words.time12;
                for (int k = 0; k < t.length && n < CAPACITY; k++) {
                    final char ch = t[k];
                    if (ch < Words.H1 || ch > Words.M2) { text[n++] = ch; continue; }
                    final int two = (ch - Words.H1) & 1;
                    final int kind = (ch - Words.H1) >> 1;
                    final int v = kind == 0 ? hour : kind == 1 ? (hour % 12 == 0 ? 12 : hour % 12) : kind == 2 ? hour % 12
                        : kind == 3 ? (hour == 0 ? 24 : hour) : minute;
                    n = number(n, v, two == 1 ? 2 : 1);
                }
                len[TIME] = n - start[TIME];
            }
        }
        low = battery != UNKNOWN && battery <= 15 && !charging;
        int flags = (low ? 1 : 0) | (charging ? 2 : 0);
        for (int i = 0; i < FIELDS; i++) {
            reserved[i] = mode == FULL && (i == FPS || i == TEMP || i == LEFT) && len[i] == 0 && now < expectUntil[i];
            if (reserved[i]) flags |= 4 << i;
        }
        boolean changed = n != shownLen || flags != shownFlags;
        for (int i = 0; i < FIELDS && !changed; i++) changed = start[i] != shownStart[i] || len[i] != shownFieldLen[i];
        for (int i = 0; i < n && !changed; i++) changed = text[i] != shown[i];
        if (changed) {
            System.arraycopy(text, 0, shown, 0, n);
            System.arraycopy(start, 0, shownStart, 0, FIELDS);
            System.arraycopy(len, 0, shownFieldLen, 0, FIELDS);
            shownLen = n;
            shownFlags = flags;
        }
        return changed;
    }

    /** how many fields show, a kept place counted (0: the strip has nothing to draw) */
    public int fields() {
        int c = 0;
        for (int i = 0; i < FIELDS; i++) if (len[i] > 0 || reserved[i]) c++;
        return c;
    }

    /** a field's text (the tests' and the logs'; allocates) */
    public String field(int i) { return new String(text, start[i], len[i]); }

    /** v in the locale's digits, at least min of them (a leading zero); never past the end of text */
    private int number(int n, int v, int min) {
        if (n + 5 > CAPACITY) return n;
        final char zero = words.zero;
        if (v < 0) { text[n++] = words.minus; v = -v; }
        if (v >= 100) text[n++] = (char) (zero + v / 100);
        if (v >= 10 || min >= 2) text[n++] = (char) (zero + v / 10 % 10);
        text[n++] = (char) (zero + v % 10);
        return n;
    }

    private int put(int n, char[] s) {
        for (int i = 0; i < s.length && n < CAPACITY; i++) text[n++] = s[i];
        return n;
    }

    /**
     * The words around the strip's numbers and the clock's shape in one language, as char arrays (format() copies them
     * without allocating). Made from the resources' templates ("%1$s FPS", "%1$s°C", "%1$s%%": what is before and
     * after the number) and from the locale's time patterns (ICU: "HH:mm", "h:mm a", "H.mm", "a h:mm"), the AM/PM
     * marker and the space next to it dropped.
     */
    public static final class Words {
        // (the clock's fields in a time template: hour 0-23, 1-12, 0-11, 1-24 and the minute, each one digit or two)
        static final char H1 = '\uE000', M2 = '\uE009';
        final char[] fpsPre, fpsSuf, tempPre, tempSuf, batPre, batSuf, leftPre, leftSuf, time24, time12;
        final char zero, minus;

        private Words(String[] fps, String[] temp, String[] bat, String[] left, char[] t24, char[] t12, char zero, char minus) {
            fpsPre = fps[0].toCharArray(); fpsSuf = fps[1].toCharArray();
            leftPre = left[0].toCharArray(); leftSuf = left[1].toCharArray();
            tempPre = temp[0].toCharArray(); tempSuf = temp[1].toCharArray();
            batPre = bat[0].toCharArray(); batSuf = bat[1].toCharArray();
            time24 = t24; time12 = t12;
            this.zero = zero; this.minus = minus;
        }

        /** zero, minus: the locale's digit zero and minus sign (DecimalFormatSymbols) */
        public static Words of(String fps, String temp, String battery, String pattern24, String pattern12, char zero, char minus) {
            return of(fps, temp, battery, Str.t(R.string.hud_left), pattern24, pattern12, zero, minus);
        }

        /** left: the time the battery lasts ("%1$s left") */
        public static Words of(String fps, String temp, String battery, String left, String pattern24, String pattern12, char zero, char minus) {
            return new Words(split(fps), split(temp), split(battery), split(left), time(pattern24), time(pattern12), zero, minus);
        }

        /** a template's text before and after its number ("%1$s" or "%s"; "%%" is a percent sign) */
        static String[] split(String t) {
            String a = t, b = "";
            int at = t.indexOf("%1$s"), w = 4;
            if (at < 0) { at = t.indexOf("%s"); w = 2; }
            if (at >= 0) { a = t.substring(0, at); b = t.substring(at + w); }
            return new String[] { a.replace("%%", "%"), b.replace("%%", "%") };
        }

        /** an ICU time pattern as a template: letters as fields (H1..M2), quoted text as it is, the AM/PM marker out */
        static char[] time(String p) {
            final StringBuilder b = new StringBuilder();
            for (int i = 0; i < p.length(); ) {
                final char c = p.charAt(i);
                if (c == '\'') {
                    int j = p.indexOf('\'', i + 1);
                    if (j < 0) j = p.length();
                    if (j == i + 1) b.append('\''); else b.append(p, i + 1, j);
                    i = j + 1;
                    continue;
                }
                int j = i;
                while (j < p.length() && p.charAt(j) == c) j++;
                final int two = j - i >= 2 ? 1 : 0;
                final int kind = c == 'H' ? 0 : c == 'h' ? 1 : c == 'K' ? 2 : c == 'k' ? 3 : c == 'm' ? 4 : -1;
                if (kind >= 0) b.append((char) (H1 + kind * 2 + two));
                else if (c == 'a' || c == 'b' || c == 'B') { /* the marker: dropped */ }
                else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) { /* seconds and the rest: not on the strip */ }
                else b.append(p, i, j);
                i = j;
            }
            // (the spaces the marker stood beside: "h:mm a" is "h:mm", "a h:mm" is "h:mm")
            int s = 0, e = b.length();
            while (s < e && Character.isWhitespace(b.charAt(s))) s++;
            while (e > s && Character.isWhitespace(b.charAt(e - 1))) e--;
            return b.substring(s, e).toCharArray();
        }
    }

    /** hwd's STATS answer ("cpu=12 cpu_c=47 gpu_c=45 ..."): the hotter of cpu_c and gpu_c in whole degrees, or UNKNOWN */
    public static int tempOf(String stats) {
        if (stats == null) return UNKNOWN;
        int c = value(stats, "cpu_c="), g = value(stats, "gpu_c=");
        return c == UNKNOWN ? g : g == UNKNOWN ? c : Math.max(c, g);
    }

    private static int value(String s, String key) {
        int i = -1;
        for (int from = 0; ; ) {
            int at = s.indexOf(key, from);
            if (at < 0) return UNKNOWN;
            if (at == 0 || s.charAt(at - 1) == ' ') { i = at + key.length(); break; }
            from = at + 1;
        }
        boolean neg = i < s.length() && s.charAt(i) == '-';
        if (neg) i++;
        int v = 0, digits = 0;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9' && digits < 4) { v = v * 10 + (s.charAt(i) - '0'); i++; digits++; }
        if (digits == 0) return UNKNOWN;
        // (a fraction is dropped; millidegrees are not degrees: a value past 200 is no temperature of a running chip)
        if (v > 200) return UNKNOWN;
        return neg ? -v : v;
    }

    /** how late a minute's tick comes after the minute turns (the clock is read then: never just before it turns) */
    public static final long TICK_SLACK_MS = 20;

    /**
     * When the next tick is due, in ms from wallMs (the wall clock): Full each second (its frame rate comes and goes
     * stale); Battery and time when the minute turns (the time is all that changes on its own: the battery comes by
     * broadcast), one wakeup a minute instead of sixty.
     */
    public static long nextTickMs(int mode, long wallMs) {
        if (mode != BASIC) return TICK_MS;
        return 60_000L - Math.floorMod(wallMs, 60_000L) + TICK_SLACK_MS;
    }

    /** the time of day in a zone whose offset from UTC is offsetMs now: {hour, minute} packed as hour * 60 + minute */
    public static int minuteOfDay(long utcMs, int offsetMs) {
        long local = utcMs + offsetMs;
        return (int) Math.floorMod(Math.floorDiv(local, 60_000L), 1440L);
    }
}
