package org.hypnos.thormenu;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * ThorMenu's crashes and its safe mode (docs/gaming-lineage/thormenu.md, "Fail soft").
 *
 * ThorMenu is persistent: when it dies the system starts it again at once, so a crash at start-up would repeat
 * forever. Every crash is logged under one tag (TAG: `adb logcat -s ThorMenuCrash` shows them all, with the thread,
 * the mode, the build and the whole stack) and its time kept in a small file in device-protected storage (a line of
 * wall-clock milliseconds a crash, the last KEEP). Two crashes within WINDOW_MS, both since this boot: the next start
 * is in safe mode, with only the essentials (the key, the menu, the rows' backends), and the menu says so. A restart
 * of the Thor leaves it (the crashes before the boot don't count).
 *
 * An exception a top-level dispatcher catches and survives (the worker's jobs, the main thread's posts, a part of the
 * start-up) is logged under the same tag ("caught"), not counted.
 *
 * Pure Java but for the log line (Out), which the host tests replace: the record, its parsing and the rule are
 * tested on a PC (tests/host FailSoft), with garbage, a directory where the file should be and a missing folder.
 */
final class Crash {
    static final String TAG = "ThorMenuCrash";
    /** two crashes this close (ms): safe mode */
    static final long WINDOW_MS = 60_000;
    /** crash times kept */
    static final int KEEP = 8;
    static final String FILE = "thormenu-crashes";
    /** the most read from the file: a record is a few lines; anything longer is not ours */
    private static final int MAX_BYTES = 4096;

    /** where a line goes: android.util.Log on the device, a list in the host tests */
    interface Out { void line(boolean error, String msg, Throwable t); }

    static volatile Out out = (error, msg, t) -> {
        if (error) android.util.Log.e(TAG, msg, t); else android.util.Log.w(TAG, msg, t);
    };

    private Crash() { }

    // ---- the record ----------------------------------------------------------------------------------------------------
    /** the crash times in a record's text, oldest first; anything that isn't a positive number on its line is skipped */
    static long[] parse(String text) {
        if (text == null || text.isEmpty()) return new long[0];
        final String[] lines = text.split("\n");
        long[] t = new long[lines.length];
        int n = 0;
        for (String l : lines) {
            try {
                final long v = Long.parseLong(l.trim());
                if (v > 0) t[n++] = v;
            } catch (NumberFormatException e) {
                // (a torn write, a stray byte: that line only)
            }
        }
        t = Arrays.copyOf(t, n);
        Arrays.sort(t);
        return t.length > KEEP ? Arrays.copyOfRange(t, t.length - KEEP, t.length) : t;
    }

    /** the record's text with one more crash at now (the last KEEP kept) */
    static String add(long[] times, long now) {
        final long[] t = Arrays.copyOf(times, times.length + 1);
        t[times.length] = now;
        Arrays.sort(t);
        final StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, t.length - KEEP); i < t.length; i++) b.append(t[i]).append('\n');
        return b.toString();
    }

    /** crashes since the boot (bootedAt, wall clock) within WINDOW_MS before now */
    static int recent(long[] times, long now, long bootedAt) {
        int n = 0;
        for (long t : times) if (t >= bootedAt && t <= now && now - t <= WINDOW_MS) n++;
        return n;
    }

    /** the start after these crashes is in safe mode: two in the last minute, this boot */
    static boolean safe(long[] times, long now, long bootedAt) { return recent(times, now, bootedAt) >= 2; }

    /** the record as kept (empty: none, unreadable, a directory, garbage), never an exception */
    static long[] read(File f) {
        if (f == null || !f.isFile()) return new long[0];
        try (InputStream in = new FileInputStream(f)) {
            final byte[] b = new byte[MAX_BYTES];
            int n = 0;
            for (int r; n < b.length && (r = in.read(b, n, b.length - n)) > 0;) n += r;
            return parse(new String(b, 0, n, StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException e) {
            return new long[0];
        }
    }

    /** one more crash written (false: it couldn't be: the disk full, the folder gone; the log still has it) */
    static boolean record(File f, long now) {
        if (f == null) return false;
        final String text = add(read(f), now);
        try (OutputStream o = new FileOutputStream(f, false)) {
            o.write(text.getBytes(StandardCharsets.US_ASCII));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** the record emptied (the safe mode's crashes forgotten) */
    static void clear(File f) {
        if (f != null && f.isFile() && !f.delete()) record(f, 0); // (0 is skipped by parse: an empty record)
    }

    // ---- the log -------------------------------------------------------------------------------------------------------
    /** the first line of a crash's report (recent: this one included): enough to tell crashes apart without the stack */
    static String report(String thread, Throwable e, boolean safe, int recent, String build) {
        // (the log's words, in English: "ForLog" keeps them out of tests/host Words' scan for shown words)
        final String modeForLog = safe ? "safe mode" : "normal start";
        final String atForLog = firstOurs(e) == null ? "" : " at " + firstOurs(e);
        final String nextForLog = recent >= 2 && !safe ? "; the next start is in safe mode" : "";
        final String headForLog = "ThorMenu crashed on thread ";
        final String countForLog = " this minute, ";
        return headForLog + thread + " (" + modeForLog + ", crash " + recent + countForLog + build + "): " + e + atForLog + nextForLog;
    }

    /** where in ThorMenu's own code it went wrong (the deepest cause's first frame of ours), or null */
    static StackTraceElement firstOurs(Throwable e) {
        Throwable c = e;
        for (int i = 0; c != null && c.getCause() != null && c.getCause() != c && i < 8; i++) c = c.getCause();
        for (Throwable x : new Throwable[] { c, e }) {
            if (x == null) continue;
            for (StackTraceElement s : x.getStackTrace()) if (s.getClassName().startsWith("org.hypnos.thormenu.")) return s;
        }
        return null;
    }

    /** a top-level dispatcher caught e and goes on (where: "worker", "main", a start-up part's name) */
    static void caught(String where, Throwable e) {
        try { out.line(true, "caught in " + where + ", kept going: " + e, e); } catch (RuntimeException x) { /* (no log) */ }
    }

    /** something degraded calmly (a preference reset, a part left off): one line, no stack */
    static void note(String msg) {
        try { out.line(false, msg, null); } catch (RuntimeException x) { /* (no log) */ }
    }

    /**
     * (device, App.onCreate first) the handler every uncaught exception reaches: the report logged, the crash
     * recorded, then Android's own handler (which ends the process; the system starts it again)
     */
    static void install(final File record, final boolean safe, final String build, final java.util.function.LongSupplier sinceBoot) {
        final Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                final long now = System.currentTimeMillis();
                final long boot = now - sinceBoot.getAsLong();
                out.line(true, report(t.getName(), e, safe, recent(read(record), now, boot) + 1, build), e);
                if (!record(record, now)) out.line(true, "the crash couldn't be recorded (storage full?)", null);
            } catch (Throwable x) {
                // (never in the way of the system's own handler)
            }
            if (system != null) system.uncaughtException(t, e);
        });
    }
}
