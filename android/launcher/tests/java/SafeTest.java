package org.hypnos.launcher;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The crash guard and safe mode on a PC (Safe; docs/gaming-lineage/launcher.md, Fail soft): two crashes within a
 * minute of one boot start the next process in safe mode, one or two far apart (or in another boot) don't; the crashes
 * file garbage, huge, a folder, the disk full or the files folder impossible never throw and never mean safe mode; the
 * guard logs the whole report under one tag, records it and always hands the crash on; the launcher's start installs
 * it before anything else and starts each part on its own (the source, as App and Core are Android's).
 *
 *   java org.hypnos.launcher.SafeTest <src dir>
 */
public final class SafeTest {
    private static int failed, passed;

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else { System.out.println("FAIL safe: " + what); failed++; }
    }

    static File fresh(File root, String name) throws Exception {
        File d = new File(root, name);
        d.mkdirs();
        return d;
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("hypnos-safe").toFile();
        try { run(root, a.length > 0 ? new File(a[0]) : null); }
        finally { delete(root); }
        System.out.println("safe: " + passed + " checks passed" + (failed > 0 ? ", " + failed + " failed" : ""));
        if (failed > 0) System.exit(1);
    }

    static void run(File root, File src) throws Exception {
        final long boot = 7, t = 500_000;
        // ---- counting ----------------------------------------------------------------------------------------------
        File d = fresh(root, "count");
        check(!Safe.decide(d, boot, t) && Safe.recent == 0, "no crash: a normal start");
        Safe.record(d, boot, t, "java.lang.IllegalStateException: one", "report one");
        check(!Safe.decide(d, boot, t + 1000) && Safe.recent == 1, "one crash: a normal start");
        Safe.record(d, boot, t + 20_000, "java.lang.IllegalStateException: two", "report two");
        check(Safe.decide(d, boot, t + 21_000) && Safe.on && Safe.recent == 2, "two crashes within a minute: safe mode (" + Safe.recent + ")");
        check(!Safe.decide(d, boot, t + 20_000 + Safe.WINDOW_MS + 1), "a start more than a minute after them: normal again");
        check(!Safe.decide(d, boot + 1, t + 21_000), "the crashes of another boot don't count");
        check(!Safe.decide(d, boot, t - 5_000), "a crash recorded after the start's time (a clock that went back) doesn't count");
        File far = fresh(root, "far");
        Safe.record(far, boot, t, "x", "x");
        Safe.record(far, boot, t + Safe.WINDOW_MS + 5_000, "x", "x");
        check(!Safe.decide(far, boot, t + Safe.WINDOW_MS + 6_000), "two crashes more than a minute apart: a normal start");
        // the newest KEEP kept, the report of the last
        File many = fresh(root, "many");
        for (int i = 0; i < 20; i++) Safe.record(many, boot, i * 1000L, "crash " + i, "report " + i);
        check(Safe.times(many).size() == Safe.KEEP && Safe.times(many).get(Safe.KEEP - 1)[1] == 19_000L, "the newest " + Safe.KEEP + " crashes kept (" + Safe.times(many).size() + ")");
        check("report 19".equals(Safe.read(new File(many, Safe.REPORT), 100)), "last-crash.txt is the last crash's report");
        // leaving safe mode: the crashes forgotten
        Safe.decide(d, boot, t + 21_000);
        check(Safe.leave(d) && !Safe.on && !Safe.decide(d, boot, t + 21_000), "Restart normally: the next start is a normal one");

        // ---- corrupt, huge, impossible, full --------------------------------------------------------------------------
        File junk = fresh(root, "junk");
        byte[] bytes = new byte[4096];
        new java.util.Random(1).nextBytes(bytes);
        Files.write(new File(junk, Safe.TIMES).toPath(), bytes);
        check(!thrown(() -> Safe.decide(junk, boot, t)) && !Safe.on, "a crashes file of random bytes: no throw, a normal start");
        check(Safe.record(junk, boot, t, "x", "x") && Safe.times(junk).size() == 1, "and the next crash replaces the garbage with one good line");
        File mixed = fresh(root, "mixed");
        Files.write(new File(mixed, Safe.TIMES).toPath(), ("7\t1000\tok\nnot\ta number\n\n\t\t\n7\tx\n7\t2000\tok\n" + "9".repeat(40) + "\t1\n").getBytes(StandardCharsets.UTF_8));
        check(Safe.times(mixed).size() == 2 && Safe.decide(mixed, 7, 30_000), "a file with half its lines broken: the good ones count (" + Safe.times(mixed).size() + ")");
        File huge = fresh(root, "huge");
        StringBuilder hb = new StringBuilder();
        while (hb.length() < 2_000_000) hb.append("7\t1000\tsame\n");
        Files.write(new File(huge, Safe.TIMES).toPath(), hb.toString().getBytes(StandardCharsets.UTF_8));
        long t0 = System.nanoTime();
        boolean hs = Safe.decide(huge, 7, 2000);
        check(hs && (System.nanoTime() - t0) < 500_000_000L, "a 2 MB crashes file: read only its first " + Safe.READ_MAX / 1024 + " KB, at once");
        Safe.record(huge, 7, 3000, "x", "x");
        check(new File(huge, Safe.TIMES).length() < 1024, "and cut back to the newest " + Safe.KEEP + " at the next crash (" + new File(huge, Safe.TIMES).length() + " bytes)");
        File asDir = fresh(root, "asdir");
        new File(asDir, Safe.TIMES).mkdirs();
        check(!thrown(() -> Safe.decide(asDir, boot, t)) && !Safe.on, "a folder where the crashes file should be: no throw, a normal start");
        check(!thrown(() -> Safe.record(asDir, boot, t, "x", "x")), "and recording a crash there doesn't throw");
        File blocker = new File(root, "blocker");
        Files.write(blocker.toPath(), new byte[] { 1 });
        File noDir = new File(blocker, "files");
        check(!thrown(() -> Safe.decide(noDir, boot, t)) && !Safe.record(noDir, boot, t, "x", "x"), "a files folder that can't be made: no throw, recording says it failed");
        // a full disk (ENOSPC for real: the temporary file is /dev/full): the old file left as it was
        File full = fresh(root, "full");
        Safe.record(full, boot, t, "first", "first report");
        String before = Safe.read(new File(full, Safe.TIMES), 4096);
        boolean devFull = new File("/dev/full").exists();
        if (devFull) {
            Files.createSymbolicLink(new File(full, Safe.TIMES + ".new").toPath(), new File("/dev/full").toPath());
            boolean[] r = new boolean[1];
            check(!thrown(() -> r[0] = Safe.record(full, boot, t + 1000, "second", "second report")) && !r[0], "the disk full: recording says it failed, no throw");
            check(before.equals(Safe.read(new File(full, Safe.TIMES), 4096)), "the disk full: the crashes file is left whole, as it was");
            check(Safe.decide(full, boot, t + 2000) == false && Safe.recent == 1, "and the start after counts what was there");
        } else {
            System.out.println("(no /dev/full on this host: the full disk is not checked)");
        }

        // ---- the guard -------------------------------------------------------------------------------------------------
        File g = fresh(root, "guard");
        List<String> logged = new ArrayList<>();
        Throwable[] handed = new Throwable[1];
        Thread.UncaughtExceptionHandler next = (th, e) -> handed[0] = e;
        Thread.UncaughtExceptionHandler h = Safe.guard(g, boot, () -> 123_000L, () -> "home=true library=3/120", logged::add, next);
        RuntimeException boom = new IllegalStateException("the library's row was null", new java.io.IOException("the card went away"));
        Thread main = new Thread("main");
        h.uncaughtException(main, boom);
        String all = String.join("\n", logged);
        check(handed[0] == boom, "the crash is handed on to the handler before (Android's: the process ends, it is started again)");
        check(all.contains("CRASH in thread \"main\"") && all.contains("IllegalStateException: the library's row was null")
                && all.contains("Caused by: java.io.IOException: the card went away") && all.contains("home=true library=3/120")
                && all.contains("at org.hypnos.launcher.SafeTest"), "the report: the thread, the exception, its cause, the state and the stack");
        check(logged.size() > 3 && logged.stream().noneMatch(l -> l.contains("\n")), "logged line by line (" + logged.size() + " lines): logcat's entries stay whole");
        check(Safe.times(g).size() == 1 && Safe.times(g).get(0)[1] == 123_000L && Safe.read(new File(g, Safe.REPORT), 99999).contains("the card went away"),
                "recorded: its time in crashes, its report in last-crash.txt");
        // a state that throws, a log that throws: still handed on
        handed[0] = null;
        Safe.guard(g, boot, () -> 1L, () -> { throw new NullPointerException("half made"); }, logged::add, next).uncaughtException(main, boom);
        check(handed[0] == boom && String.join("\n", logged).contains("the state couldn't be read"), "a state that throws: said in the report, the crash still handed on");
        handed[0] = null;
        Safe.guard(g, boot, () -> 1L, () -> "s", l -> { throw new RuntimeException("no log"); }, next).uncaughtException(main, boom);
        check(handed[0] == boom, "a log that throws: the crash still handed on");
        handed[0] = null;
        Safe.guard(noDir, boot, () -> 1L, () -> "s", logged::add, next).uncaughtException(main, boom);
        check(handed[0] == boom, "nowhere to record: the crash still handed on");
        check(!thrown(() -> Safe.guard(g, boot, () -> 1L, () -> "s", logged::add, null).uncaughtException(main, boom)), "no handler before: nothing thrown");
        // a stack overflow's thousands of frames: the report bounded, its head and its tail kept
        StackOverflowError so = null;
        try { deep(0); } catch (StackOverflowError e) { so = e; }
        String rep = Safe.report(main, new RuntimeException("deep", so), "s", boot, 1, true);
        check(rep.length() <= Safe.REPORT_MAX + 200 && rep.contains("RuntimeException: deep") && rep.contains("characters cut") && rep.contains("in safe mode"),
                "a stack overflow's report: bounded (" + rep.length() + " characters), its head kept, safe mode said");

        // ---- the start, as written ----------------------------------------------------------------------------------
        if (src != null) {
            String app = new String(Files.readAllBytes(new File(src, "App.java").toPath()), StandardCharsets.UTF_8);
            String core = new String(Files.readAllBytes(new File(src, "Core.java").toPath()), StandardCharsets.UTF_8);
            int guard = app.indexOf("setDefaultUncaughtExceptionHandler(Safe.guard("), decide = app.indexOf("Safe.decide("), start = app.indexOf("Core.start(");
            check(guard > 0 && decide > guard && start > decide, "App: the guard installed first, then safe mode decided, then the core started");
            String body = core.substring(core.indexOf("static synchronized void start("), core.indexOf("static boolean part("));
            for (String call : new String[] { "Apps.init(", "Hwd::listen", "Gestures.start(", "Core::watchStorage" }) {
                int i = body.indexOf(call);
                int line = body.lastIndexOf('\n', i);
                check(i > 0 && body.substring(line, i).contains("part("), "Core.start: " + call + " started on its own (part): what it throws is logged, the rest starts");
            }
            check(body.contains("if (!Safe.on) part(\"the window gestures\""), "Core.start: no window gestures in safe mode");
        }
    }

    static int deep(int n) { return deep(n + 1) + 1; }

    static boolean thrown(Runnable r) {
        try { r.run(); return false; }
        catch (Throwable e) { System.out.println("  (threw " + e + ")"); return true; }
    }

    static void delete(File f) {
        File[] l = Files.isSymbolicLink(f.toPath()) ? null : f.listFiles();
        if (l != null) for (File c : l) delete(c);
        f.delete();
    }
}
