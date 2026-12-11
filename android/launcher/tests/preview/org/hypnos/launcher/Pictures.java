package org.hypnos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/**
 * Broken and huge picture files, real ones written to a folder, through what the launcher decodes covers with (Decode,
 * Art.cover's worker) on a BitmapFactory stand-in that decodes with javax.imageio: an empty file, noise, text, a PNG
 * cut inside its header and one cut halfway, a PNG whose header claims 60000 x 60000 (a decompression bomb's shape), a
 * 4000 x 4000 PNG and JPEG, strips 4000 long, one pixel. Checks: nothing throws; what isn't a picture is null; the bomb
 * is refused from its header (never read: a control run of the old decode, without the header check, reads it); a huge
 * one is held at about the box's size, never its own (64 MB for 4000 x 4000); each in a second or two; a strip is
 * no cover (the plate); and the bottom
 * screen draws them all (the search's found games, the Running cards with a 4000 x 4000 picture) with its words intact.
 */
public final class Pictures {
    static int failed, passed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
        if (ok) System.out.println("  ok " + what);
    }

    static byte[] png(BufferedImage i) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(i, "png", o);
        return o.toByteArray();
    }

    static BufferedImage art(int w, int h) {
        BufferedImage i = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x6750A4), w, h, new Color(0xF2B8B5)));
        g.fillRect(0, 0, w, h);
        g.setColor(Color.WHITE);
        g.fillOval(w / 4, h / 4, w / 2, h / 2);
        g.dispose();
        return i;
    }

    static void chunk(DataOutputStream o, String type, byte[] data) throws Exception {
        o.writeInt(data.length);
        byte[] t = type.getBytes("US-ASCII");
        o.write(t);
        o.write(data);
        CRC32 c = new CRC32();
        c.update(t);
        c.update(data);
        o.writeInt((int) c.getValue());
    }

    /** a PNG whose header says w x h, with a few bytes of image data (the shape of a decompression bomb) */
    static byte[] claims(int w, int h) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        o.write(new byte[] { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10 });
        ByteArrayOutputStream ih = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(ih);
        d.writeInt(w); d.writeInt(h); d.writeByte(8); d.writeByte(2); d.writeByte(0); d.writeByte(0); d.writeByte(0);
        chunk(o, "IHDR", ih.toByteArray());
        java.util.zip.Deflater z = new java.util.zip.Deflater(9);
        z.setInput(new byte[4096]);
        z.finish();
        byte[] buf = new byte[8192];
        int n = z.deflate(buf);
        chunk(o, "IDAT", java.util.Arrays.copyOf(buf, n));
        chunk(o, "IEND", new byte[0]);
        return b.toByteArray();
    }

    /** the decode before Decode (Art.cover's worker as it was): no look at the header's size before reading */
    static Bitmap old(String path, int w, int h) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int s = Covers.sample(o.outWidth, o.outHeight, w, h);
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(path, o);
        } catch (RuntimeException | OutOfMemoryError e) { return null; }
    }

    public static void main(String[] a) throws Exception {
        SystemClock.now = 1_000_000_000L;
        File dir = Files.createTempDirectory("hypnos-pictures").toFile();
        try {
            run(dir);
        } finally {
            File[] fs = dir.listFiles();
            if (fs != null) for (File f : fs) f.delete();
            dir.delete();
        }
        System.out.println("pictures: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void run(File dir) throws Exception {
        int w = BottomView.coverW(Preview.DENSITY), h = BottomView.coverH(Preview.DENSITY);
        byte[] good = png(art(600, 800));
        byte[] noise = new byte[4096];
        new Random(7).nextBytes(noise);
        String[][] broken = { { "empty.png", "" }, { "noise.png", null }, { "text.png", "not a picture, a note" }, { "cut-header.png", null } };
        Files.write(new File(dir, "empty.png").toPath(), new byte[0]);
        Files.write(new File(dir, "noise.png").toPath(), noise);
        Files.write(new File(dir, "text.png").toPath(), "not a picture, a note".getBytes("UTF-8"));
        Files.write(new File(dir, "cut-header.png").toPath(), java.util.Arrays.copyOf(good, 20));
        Files.write(new File(dir, "cut-half.png").toPath(), java.util.Arrays.copyOf(good, good.length / 2));
        Files.write(new File(dir, "bomb.png").toPath(), claims(60000, 60000));
        Files.write(new File(dir, "huge.png").toPath(), png(art(4000, 4000)));
        javax.imageio.ImageIO.write(art(4000, 4000), "jpg", new File(dir, "huge.jpg"));
        Files.write(new File(dir, "wide.png").toPath(), png(art(4000, 90)));
        Files.write(new File(dir, "tall.png").toPath(), png(art(90, 4000)));
        Files.write(new File(dir, "one.png").toPath(), png(art(1, 1)));
        Files.write(new File(dir, "good.png").toPath(), good);

        // what isn't a picture: nothing, no exception
        for (String[] b : broken) {
            Bitmap x = Decode.cover(new File(dir, b[0]).getPath(), w, h);
            check(x == null, b[0] + ": not a picture, no cover (and no exception)");
        }
        Bitmap half = Decode.cover(new File(dir, "cut-half.png").getPath(), w, h);
        check(half == null || half.getAllocationByteCount() <= 6L * w * h, "cut-half.png: no cover, or what was there at the box's size");
        check(Decode.cover(new File(dir, "missing.png").getPath(), w, h) == null, "a file that is gone: no cover");

        // the bomb: refused from its header, never read; the old decode (the control) reads it
        int before = BitmapFactory.decoded;
        long t0 = System.nanoTime();
        Bitmap bomb = Decode.cover(new File(dir, "bomb.png").getPath(), w, h);
        check(bomb == null && BitmapFactory.decoded == before, "bomb.png (60000 x 60000 claimed): refused from its header, never read ("
                + (BitmapFactory.decoded - before) + " decodes, " + (System.nanoTime() - t0) / 1_000_000 + " ms)");
        before = BitmapFactory.decoded;
        old(new File(dir, "bomb.png").getPath(), w, h);
        check(BitmapFactory.decoded == before + 1, "control: the old decode reads bomb.png's 3.6 G pixels (" + (BitmapFactory.decoded - before) + " decode)");

        // the huge ones: at about the box's size, in a second or two
        for (String n : new String[] { "wide.png", "tall.png" })
            check(Decode.cover(new File(dir, n).getPath(), w, h) == null, n + " (a 4000 x 90 strip): no cover (a hairline in a card), the plate instead");
        for (String n : new String[] { "huge.png", "huge.jpg", "one.png", "good.png" }) {
            t0 = System.nanoTime();
            Bitmap x = Decode.cover(new File(dir, n).getPath(), w, h);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            check(x != null && x.getAllocationByteCount() <= 6L * w * h && ms < 4000,
                    n + ": decoded to " + (x == null ? "nothing" : x.getWidth() + " x " + x.getHeight() + ", " + x.getAllocationByteCount() / 1024 + " KB")
                            + " for a " + w + " x " + h + " box (" + ms + " ms)");
        }
        // the hero's backdrop (a game's screenshot): the same files through Decode.backdrop, at most its box, 2 bytes a pixel
        int bw = 1920, bh = 540;
        before = BitmapFactory.decoded;
        check(Decode.backdrop(new File(dir, "bomb.png").getPath(), bw, bh) == null && BitmapFactory.decoded == before,
                "a backdrop: bomb.png refused from its header, never read (" + (BitmapFactory.decoded - before) + " decodes)");
        for (String[] b : broken) check(Decode.backdrop(new File(dir, b[0]).getPath(), bw, bh) == null, "a backdrop: " + b[0] + ", none (no exception)");
        Bitmap snap = Decode.backdrop(new File(dir, "huge.png").getPath(), bw, bh);
        check(snap != null && snap.getWidth() <= bw && snap.getHeight() <= bh,
                "a backdrop: huge.png sampled to " + (snap == null ? "nothing" : snap.getWidth() + " x " + snap.getHeight()) + ", within " + bw + " x " + bh);

        Bitmap oldHuge = old(new File(dir, "huge.png").getPath(), w, h);
        System.out.println("  (huge.png sampled alone, without the density scaling: " + (oldHuge == null ? "nothing" : oldHuge.getWidth() + " x " + oldHuge.getHeight() + ", "
                + oldHuge.getAllocationByteCount() / 1024 + " KB") + "; the file itself 4000 x 4000, 62500 KB)");

        // the bottom screen with them: the search's found games and the Running cards, drawn, the words intact
        List<Tile> games = new ArrayList<>();
        String[] names = { "empty.png", "noise.png", "text.png", "cut-header.png", "cut-half.png", "bomb.png", "huge.png", "huge.jpg", "wide.png", "tall.png", "one.png", "good.png" };
        for (String n : names) {
            Tile t = new Tile("Broken " + n, "Pocket Dual", null);
            t.image = Decode.cover(new File(dir, n).getPath(), w, h);
            games.add(t);
        }
        BottomView v = new BottomView(new Context(), Preview.tokens(null), Preview.DENSITY, 1f);
        v.setApps(Robust.apps(Preview.APPS));
        v.setGames(games);
        List<Tile> run = new ArrayList<>();
        Tile big = new Tile("Mango Kart Turbo", "Pocket Dual", null);
        big.image = new Bitmap(art(4000, 4000));	// (a snapshot this large: drawn into its card, never at its size)
        run.add(big);
        for (String n : new String[] { "wide.png", "tall.png", "one.png" }) {
            Tile t = new Tile(n, null, null);
            t.image = Decode.cover(new File(dir, n).getPath(), 328, 152);
            run.add(t);
        }
        run.add(new Tile("No picture", null, null));
        v.setRunning(run);
        v.setListener(Robust.NONE);
        v.setStatus("9:41", 82, false, 3);
        v.hostLayout(Preview.BOTTOM_W, Preview.BOTTOM_H);
        Preview.settle(v);
        v.setQuery("broken");
        Preview.settle(v);
        String err = null;
        try {
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            Robust.words("the search finding the broken and huge covers", Robust.draw(v, img), Preview.BOTTOM_W, Preview.BOTTOM_H, false);
            if (System.getProperty("pictures.out") != null) javax.imageio.ImageIO.write(img, "png", new File(System.getProperty("pictures.out"), "pictures-search.png"));
            v.setQuery("");
            Preview.settle(v);
            Preview.key(v, KeyEvent.KEYCODE_BUTTON_R1);
            Preview.settle(v);
            img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            Robust.draw(v, img);
            if (System.getProperty("pictures.out") != null) javax.imageio.ImageIO.write(img, "png", new File(System.getProperty("pictures.out"), "pictures-running.png"));
        } catch (RuntimeException e) { err = e.toString(); }
        check(err == null, "the bottom screen draws them (found covers, a 4000 x 4000 Running picture)" + (err == null ? "" : ": " + err));
        // and the preview's own loader (a media folder with a broken file in it): no picture, not the run's end
        String perr = null;
        Bitmap pl = null;
        try { pl = Preview.load(new File(dir, "noise.png"), w, h); } catch (RuntimeException e) { perr = e.toString(); }
        check(perr == null && pl == null, "the preview's media loader skips a broken file" + (perr == null ? "" : ": " + perr));
    }
}
