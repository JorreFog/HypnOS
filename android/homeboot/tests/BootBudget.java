package org.hypnos.launcher;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The boot animation against its frame budget (the launcher's tests/java/Budget: 60 Hz, a quarter of the 16.7 ms
 * frame; test-homeboot.sh runs it pinned to one core with a busy sibling, as the launcher's timings).
 *
 * BootAnimation (frameworks/base cmds/bootanimation, lineage-24.0) plays a part whose count is 1 by decoding each frame
 * from the zip as it comes and uploading it into one texture, then sleeping until the frame's time: a frame whose
 * decode and upload take longer than 16.7 ms is late, and the next ones with it. Timed here, the work it does per
 * frame that the host can do: the PNG read from disk (the page cache dropped first, as at a boot: dd iflag=nocache)
 * and decoded (javax.imageio, not AImageDecoder), then turned into RGB_565 (the persist.sys.bootanim.decode.rgb565
 * format home-boot.mk sets) as the upload would take it. Not timed: the GL upload and the compositor.
 *
 *   pacing   every frame of part0 and of part1 (the loop) in desc.txt's order, each decode held to the budget; a
 *            simulated 60 Hz clock counts the frames that would be late (a decode past its frame's time)
 *   first    the first frame's time: desc.txt read and parsed, part0's first frame read and decoded (cold)
 *
 *   java -cp ... org.hypnos.launcher.BootBudget <zip dir>      exits 1 when a check fails
 */
public final class BootBudget {
    static int fails, passed;

    static void check(boolean ok, String what) {
        if (ok) { passed++; System.out.println("ok   " + what); return; }
        fails++;
        System.out.println("FAIL " + what);
    }

    static void drop(List<File> l) {
        try {
            for (File f : l) new ProcessBuilder("dd", "if=" + f.getPath(), "iflag=nocache", "count=0", "status=none")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
        } catch (Exception e) { /* not dropped: said by the cold/warm numbers being alike */ }
    }

    static volatile int sink;

    /** a frame as BootAnimation takes it: read, decoded, made RGB_565 (2 bytes a pixel) */
    static void frame(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        BufferedImage i = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(b));
        int w = i.getWidth(), h = i.getHeight();
        int[] px = i.getRGB(0, 0, w, h, null, 0, w);
        short[] out = new short[w * h];
        for (int k = 0; k < px.length; k++) {
            int c = px[k];
            out[k] = (short) (((c >> 8) & 0xF800) | ((c >> 5) & 0x07E0) | ((c >> 3) & 0x001F));
        }
        sink += out[out.length / 2];
    }

    /** the frames in desc.txt's order, one pass of each line (part0 once, part1 as each of its lines plays it) */
    static List<File> frames(File zip, int passes) throws Exception {
        List<File> l = new ArrayList<>();
        List<String> lines = Files.readAllLines(new File(zip, "desc.txt").toPath());
        int line = 0;
        for (String s : lines.subList(1, lines.size())) {
            String[] p = s.trim().split("\\s+");
            if (p.length < 4 || line++ >= passes) continue;
            File[] fs = new File(zip, p[3]).listFiles((d, n) -> n.endsWith(".png"));
            java.util.Arrays.sort(fs);
            for (File f : fs) l.add(f);
        }
        return l;
    }

    public static void main(String[] a) throws Exception {
        File zip = new File(a[0]);
        List<String> desc = Files.readAllLines(new File(zip, "desc.txt").toPath());
        int fps = Integer.parseInt(desc.get(0).trim().split("\\s+")[2]);
        double frameMs = 1000.0 / fps;
        List<File> all = frames(zip, 3);	// (part0 and two passes of the loop)
        try (Budget.Squeeze q = Budget.squeeze()) {
            System.out.println("boot animation: " + q.what + "; " + fps + " fps, " + all.size() + " frames a run");
            // the first frame, cold: desc.txt and part0's first frame read from a dropped page cache
            List<File> firstFiles = new ArrayList<>();
            firstFiles.add(new File(zip, "desc.txt"));
            firstFiles.add(all.get(0));
            for (int i = 0; i < 3; i++) frame(all.get(0));	// (the decoder's classes loaded: the cache is what is cold)
            drop(firstFiles);
            long t0 = System.nanoTime();
            List<String> d = Files.readAllLines(new File(zip, "desc.txt").toPath());
            int parts = 0;
            for (String s : d.subList(1, d.size())) if (s.trim().split("\\s+").length >= 4) parts++;
            frame(all.get(0));
            double first = (System.nanoTime() - t0) / 1e6;
            System.out.println(String.format("first frame: desc.txt (%d parts) and part0's first frame read cold and decoded in %.2f ms", parts, first));
            check(first <= frameMs, String.format("the first frame is ready within a frame (%.2f ms of %.1f)", first, frameMs));

            // pacing: every frame decoded in turn, held to the budget, a 60 Hz clock counting the late ones
            Budget b = new Budget("boot animation frame decode", frameMs);
            Runnable film = () -> {
                drop(all);	// (each run from a cold page cache: the zip is read once at a boot)
                for (File f : all) {
                    b.begin();
                    try { frame(f); } catch (Exception e) { throw new RuntimeException(e); }
                    b.end();
                }
            };
            b.measure(film, 2, 5);
            boolean ok = b.report();
            // the pacing: on the frames' cpu times, how many would have missed their 16.7 ms (on the worst run)
            int missed = 0;
            for (long[] run : b.runCpu) { int m = 0; for (long ns : run) if (ns / 1e6 > frameMs) m++; missed = Math.max(missed, m); }
            System.out.println("pacing: " + missed + " of " + all.size() + " frames would miss their " + String.format("%.1f", frameMs) + " ms at " + fps + " fps (the worst run)");
            check(ok, "every frame's decode within the budget (" + String.format("%.2f", frameMs / Budget.MARGIN) + " ms at p99)");
            check(missed == 0, "no frame late at " + fps + " fps");
            long biggest = 0;
            for (File f : all) {
                BufferedImage i = javax.imageio.ImageIO.read(f);
                biggest = Math.max(biggest, 2L * i.getWidth() * i.getHeight());
            }
            System.out.println(String.format("the largest frame uploaded: %.1f KB (RGB_565)", biggest / 1024.0));
            if (a.length > 1) b.csv(new File(a[1], "boot-frames.csv"));
            if (a.length > 1) Budget.chart(new File(a[1], "boot-frames.png"), "Boot animation: each frame read, decoded, made RGB_565 (60 fps)", java.util.List.of(b));
        }
        System.out.println("boot budget: " + passed + " passed" + (fails > 0 ? ", " + fails + " failed" : ""));
        if (fails > 0) System.exit(1);
    }

    private BootBudget() { }
}
