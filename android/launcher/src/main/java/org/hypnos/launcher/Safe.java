package org.hypnos.launcher;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The launcher's crash guard and safe mode (docs/gaming-lineage/launcher.md, "Fail soft"). Plain Java: the host checks
 * it as it is (tests/java/SafeTest).
 *
 * The launcher is persistent and HOME: when it crashes, Android starts it again at once, and a crash at every start is
 * a crash loop with no launcher on either screen. So:
 *   - a crash on any thread is caught at the top (App installs guard() as the default handler, before anything else
 *     runs): its report (the thread, the exception and its causes with their stacks, what the launcher was doing) is
 *     logged line by line under one tag, TAG, kept in files/last-crash.txt for the bring-up report, and its time is
 *     added to files/crashes; then the handler before (Android's: the process ends, the system starts it again);
 *   - at the next start, CRASHES crashes or more within WINDOW_MS of this boot (decide()) start the launcher in safe
 *     mode: on is true, the extras that were not needed to show and start games stay off (the window gestures, Open at
 *     startup, the first run, the backdrops, the stick lights: Core.start and the screens read on), each screen says
 *     so with a calm notice (safe_mode in res/values), and the options' "Restart normally" (leave()) starts it again as
 *     usual. A start more than WINDOW_MS after the crashes is a normal one again.
 * Nothing here throws: a full disk, a crashes file that is garbage or huge, a files/ folder that can't be made each
 * leave the launcher starting as usual (not in safe mode), with what could be logged logged.
 */
final class Safe {
    /** the one tag of every crash report line and of the safe mode's own lines (logcat -s hypnos-crash) */
    static final String TAG = "hypnos-crash";	// (not shown: the log's tag)
    /** CRASHES within WINDOW_MS (this boot's elapsed time) before a start: that start is in safe mode */
    static final long WINDOW_MS = 60_000;
    static final int CRASHES = 2;
    /** the crash times kept (the newest), and the most of the crashes file ever read */
    static final int KEEP = 8;
    static final int READ_MAX = 16 * 1024;
    /** a report's most characters (a stack overflow's thousands of frames are cut, the causes kept) */
    static final int REPORT_MAX = 24 * 1024;
    static final String TIMES = "crashes", REPORT = "last-crash.txt";	// (not shown: files' names)

    /** this process started in safe mode */
    static volatile boolean on;
    /** the crashes counted within the window when it started */
    static volatile int recent;

    /**
     * Safe mode or not for a start now (elapsed ms since this boot), in boot number boot: the crashes recorded in dir
     * in the same boot within WINDOW_MS before now. Sets on and recent.
     */
    static boolean decide(File dir, long boot, long now) {
        int n = 0;
        for (long[] c : times(dir)) if (c[0] == boot && now - c[1] >= 0 && now - c[1] <= WINDOW_MS) n++;
        recent = n;
        on = n >= CRASHES;
        return on;
    }

    /** the recorded crashes, oldest first, as {boot, elapsed ms}: the lines that read as two numbers, the rest skipped */
    static List<long[]> times(File dir) {
        List<long[]> out = new ArrayList<>();
        String s = read(new File(dir, TIMES), READ_MAX);
        if (s == null) return out;
        for (String l : s.split("\n")) {
            long[] c = parse(l);
            if (c != null) out.add(c);
        }
        return out;
    }

    /** a line of the crashes file as {boot, elapsed ms}, or null (a line that isn't a crash's) */
    private static long[] parse(String l) {
        String[] f = l.split("\t");
        if (f.length < 2) return null;
        try { return new long[] { Long.parseLong(f[0].trim()), Long.parseLong(f[1].trim()) }; }
        catch (NumberFormatException e) { return null; }
    }

    /** a crash's time and one line saying what it was added to the newest KEEP; its report as last-crash.txt. Never throws */
    static boolean record(File dir, long boot, long now, String summary, String report) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            StringBuilder b = new StringBuilder();
            String prev = read(new File(dir, TIMES), READ_MAX);
            List<String> lines = new ArrayList<>();
            // (the crashes before, the lines that read as one; garbage dropped)
            if (prev != null) for (String l : prev.split("\n")) if (parse(l) != null) lines.add(l);
            lines.add(boot + "\t" + now + "\t" + oneLine(summary));
            for (int i = Math.max(0, lines.size() - KEEP); i < lines.size(); i++) b.append(lines.get(i)).append('\n');
            boolean ok = write(new File(dir, TIMES), b.toString());
            return write(new File(dir, REPORT), report) && ok;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** the crash times forgotten: the next start is a normal one ("Restart normally") */
    static boolean leave(File dir) {
        File f = new File(dir, TIMES);
        on = false;
        return !f.exists() || f.delete();
    }

    /**
     * the default handler for every thread: the report logged line by line (log: under TAG) and recorded, then next
     * (Android's, which ends the process). state says what the launcher was doing; it may throw, the report says so.
     */
    static Thread.UncaughtExceptionHandler guard(File dir, long boot, LongSupplier clock, Supplier<String> state,
            Consumer<String> log, Thread.UncaughtExceptionHandler next) {
        return (t, e) -> {
            try {
                long now = clock.getAsLong();
                String st;
                try { st = state.get(); }
                catch (RuntimeException | LinkageError x) { st = "(the state couldn't be read: " + x + ")"; }	// (not shown: a log)
                String r = report(t, e, st, boot, now, on);
                for (String l : r.split("\n")) log.accept(l);
                if (!record(dir, boot, now, e.toString(), r)) log.accept("(the crash couldn't be recorded in " + dir + ": the disk full or the folder gone)");	// (not shown: a log)
            } catch (Throwable x) {
                // (the guard itself must never be what hides the crash: the next handler always runs)
            } finally {
                if (next != null) next.uncaughtException(t, e);
            }
        };
    }

    /** what a crash report says: the time, the thread, safe mode, the state, the exception's stack and its causes' */
    static String report(Thread t, Throwable e, String state, long boot, long now, boolean safe) {
        StringWriter w = new StringWriter();
        PrintWriter p = new PrintWriter(w);
        p.println("CRASH in thread \"" + (t == null ? "?" : t.getName()) + "\" (boot " + boot + ", " + now + " ms after it"	// (not shown: a log)
                + (safe ? ", in safe mode" : "") + ")");	// (not shown: a log)
        p.println("state: " + oneLine(state));	// (not shown: a log)
        if (e != null) e.printStackTrace(p);
        p.flush();
        String s = w.toString();
        if (s.length() <= REPORT_MAX) return s;
        // (the stack's middle cut: the first frames say where, the last the causes)
        int head = REPORT_MAX * 2 / 3, tail = REPORT_MAX - head - 64;
        return s.substring(0, head) + "\n\t... " + (s.length() - head - tail) + " characters cut ...\n" + s.substring(s.length() - tail);	// (not shown: a log)
    }

    private static String oneLine(String s) {
        if (s == null) return "";
        String o = s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        return o.length() > 300 ? o.substring(0, 300) : o;
    }

    /** the file's first max bytes as UTF-8, or null (none, unreadable) */
    static String read(File f, int max) {
        if (!f.isFile()) return null;
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = in.readNBytes(max);
            return new String(b, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** written whole or not at all (a temporary file renamed over it): a full disk leaves the old one as it was */
    static boolean write(File f, String s) {
        File tmp = new File(f.getPath() + ".new");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException | RuntimeException e) {
            tmp.delete();
            return false;
        }
        if (tmp.renameTo(f)) return true;
        tmp.delete();
        return false;
    }

    private Safe() { }
}
