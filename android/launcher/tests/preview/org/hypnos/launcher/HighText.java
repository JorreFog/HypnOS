package org.hypnos.launcher;

import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityManager;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The bottom screen and its tray with the system's High contrast text on (Draw.say), in both palettes at font scale 1
 * and 1.3, drawn with every text logged and checked (HighTextCheck: pure white or black, outlined, 7:1 from the
 * surface around). A control: the same with the setting off is seen by the check.
 *   render <dir>   each state as hightext-<state>-<scale>[-blue].png (the evidence)
 */
public final class HighText {
    static final String[] STATES = { "apps", "search", "nothing", "running", "apps-failed", "running-off", "safe", "status-low", "tray" };
    static final float[] SCALES = { 1f, 1.3f };

    static View view(String s, float fs, int[] palette) {
        return s.equals("tray") ? Robust.tray(fs, palette) : Robust.state(s, fs, palette);
    }

    static List<Canvas.Logged> draw(View v, BufferedImage img) {
        Graphics2D g = img.createGraphics();
        Canvas c = new Canvas(g, img.getWidth(), img.getHeight());
        c.log = new ArrayList<>();
        SystemClock.now += Preview.FRAME;
        v.hostDraw(c);
        g.dispose();
        return c.log;
    }

    public static void main(String[] a) throws Exception {
        File dir = a.length > 1 && a[0].equals("render") ? new File(a[1]) : null;
        if (dir != null) dir.mkdirs();
        HighTextCheck k = new HighTextCheck();
        AccessibilityManager.highTextContrast = false;
        for (String s : new String[] { "apps", "tray" }) {
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            k.check("control " + s, draw(view(s, 1f, null), img), img, Preview.DENSITY);
        }
        boolean control = k.sees();
        System.out.println("HighText control (setting off): " + k.pure + " of " + k.words + " words pure, " + k.outlined + " outlined: the check sees it: " + control);
        k.reset();
        AccessibilityManager.highTextContrast = true;
        int frames = 0;
        for (int[] palette : new int[][] { null, Preview.BLUE }) for (float fs : SCALES) for (String s : STATES) {
            BufferedImage img = new BufferedImage(Preview.BOTTOM_W, Preview.BOTTOM_H, BufferedImage.TYPE_INT_RGB);
            k.check(s + " " + fs + (palette == null ? "" : " blue"), draw(view(s, fs, palette), img), img, Preview.DENSITY);
            frames++;
            if (dir != null) javax.imageio.ImageIO.write(img, "png", new File(dir, "hightext-" + s + "-" + fs + (palette == null ? "" : "-blue") + ".png"));
        }
        AccessibilityManager.highTextContrast = false;
        System.out.println("HighText: " + frames + " frames, " + k.summary());
        if (!control || !k.ok()) { System.out.println("HighText: FAILED"); System.exit(1); }
    }
}
